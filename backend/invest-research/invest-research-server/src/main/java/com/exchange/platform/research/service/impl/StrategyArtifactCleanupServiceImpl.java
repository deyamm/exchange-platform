package com.exchange.platform.research.service.impl;

import com.exchange.platform.research.service.*;

import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.util.IdGenerator;
import com.exchange.platform.research.api.response.StrategyImplementationView;
import com.exchange.platform.research.mapper.StrategyArtifactCleanupMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** S digest-wide preview/confirmation; no version identity, definition or result is deleted. */
@Service
public class StrategyArtifactCleanupServiceImpl implements StrategyArtifactCleanupService {
    private final StrategyArtifactCleanupMapper mapper;
    private final StrategyImplementationService implementations;
    private final ObjectMapper json;
    private final TransactionTemplate transaction;

    /** Fresh current reads follow the same gate used by all reference creation/restoration paths. */
    public StrategyArtifactCleanupServiceImpl(StrategyArtifactCleanupMapper mapper,
            StrategyImplementationService implementations, ObjectMapper json, PlatformTransactionManager manager) {
        this.mapper = mapper;
        this.implementations = implementations;
        this.json = json;
        transaction = new TransactionTemplate(manager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /** A five-minute preview includes all identities sharing the bytes and the original historical impact. */
    public JsonNode preview(String code, String version) {
        return transaction.execute(status -> {
            mapper.lockArtifactGate();
            StrategyImplementationView row = implementations.get(code, version);
            ObjectNode impact = impact(row.digest());
            String id = IdGenerator.generate("SAC");
            mapper.previewInsert(id, code, version, row.digest(), impact.toString());
            return mapperPreview(id);
        });
    }

    /** Matching identity/token/impact are required even when retrying an already confirmed operation. */
    public JsonNode confirm(String code, String version, String id) {
        if (id == null || !id.matches("[A-Za-z0-9-]{1,32}")) {
            throw new BusinessException(40001, "清理预览身份非法");
        }
        return transaction.execute(status -> {
            mapper.lockArtifactGate();
            JsonNode original = mapperPreview(id);
            StrategyImplementationView row = implementations.get(code, version);
            if (!code.equals(original.path("code").asText()) || !version.equals(original.path("version").asText())
                    || !row.digest().equals(original.path("digest").asText())) {
                throw new BusinessException(40901, "清理确认与原身份不符");
            }
            if (!original.path("confirmedAt").isNull()) {
                return original;
            }
            if (original.path("expired").asBoolean()) {
                throw new BusinessException(40901, "清理预览已过期，请重新查看影响");
            }
            ObjectNode current = impact(row.digest());
            if (!current.equals(original.path("impact"))) {
                throw new BusinessException(40901, "引用或文件状态已变化，请重新查看影响");
            }
            if (!current.path("blockers").isEmpty() || current.path("cleaned").asBoolean()) {
                throw new BusinessException(40901, "存在活跃引用、可执行副本或未确认执行占用，禁止清理");
            }
            if (mapper.clean(row.digest()) != 1 || mapper.confirm(id) != 1) {
                throw new BusinessException(40901, "清理状态冲突，事务未提交");
            }
            return mapperPreview(id);
        });
    }

    /** Graph omissions never become permission: SQL closes transitive versions, H and remote operation facts. */
    private ObjectNode impact(String digest) {
        ObjectNode result = json.createObjectNode().put("digest", digest)
            .put("cleaned", mapper.cleaned(digest) != 0);
        result.set("implementations", rows(mapper.implementations(digest)));
        result.set("templates", rows(mapper.templates(digest)));
        result.set("versions", rows(mapper.versions(digest)));
        result.set("drafts", rows(mapper.drafts(digest)));
        result.set("instances", rows(mapper.instances(digest)));
        result.set("bindings", rows(mapper.bindings(digest)));
        result.set("events", rows(mapper.events(digest)));
        result.set("leases", rows(mapper.runs(digest)));
        result.set("pendingAdoptions", rows(mapper.pendingAdoptions(digest)));
        result.set("operations", rows(mapper.operations(digest)));
        result.set("portfolios", rows(mapper.portfolios(digest)));
        result.set("backtestTasks", rows(mapper.backtestTasks(digest)));
        ArrayNode blockers = result.putArray("blockers");
        if (!result.path("cleaned").asBoolean() && mapper.present(digest) != 1) {
            blockers.add("ARTIFACT_MISSING_OR_CORRUPT");
        }
        for (JsonNode implementation : result.path("implementations")) {
            if ("BUILTIN".equals(implementation.path("source").asText())) {
                blockers.add("BUILTIN_DEPLOYMENT_COPY_PRESENT");
                break;
            }
        }
        for (String key : List.of("versions", "drafts")) {
            for (JsonNode ref : result.path(key)) {
                if (!"INACTIVE".equals(ref.path("status").asText())) {
                    blockers.add("ACTIVE_STRATEGY:" + ref.path("id").asText());
                }
            }
        }
        for (JsonNode portfolio : result.path("portfolios")) {
            if (!"ARCHIVED".equals(portfolio.path("status").asText())) {
                blockers.add("RECOVERABLE_PORTFOLIO:" + portfolio.path("id").asText());
            }
        }
        for (JsonNode instance : result.path("instances")) {
            if (!"STOPPED".equals(instance.path("status").asText()) || !instance.path("irreversibleHistory").asBoolean()) {
                blockers.add("RECOVERABLE_INSTANCE:" + instance.path("id").asText());
            }
        }
        for (JsonNode binding : result.path("bindings")) {
            if (binding.path("active").asBoolean()) {
                blockers.add("ACTIVE_H_BINDING:" + binding.path("accountId").asText());
            }
        }
        for (String key : List.of("events", "leases", "pendingAdoptions", "operations", "backtestTasks")) {
            if (!result.path(key).isEmpty()) {
                blockers.add(key.toUpperCase(java.util.Locale.ROOT));
            }
        }
        result.put("canClean", blockers.isEmpty() && !result.path("cleaned").asBoolean());
        return result;
    }

    /** Large/unknown reference sets fail closed without presenting a truncated permission decision. */
    private ArrayNode rows(List<String> values) {
        if (values.size() > 10000) {
            throw new BusinessException(40901, "引用影响超过10000项，无法可靠判断，拒绝清理");
        }
        ArrayNode result = json.createArrayNode();
        values.forEach(value -> result.add(parse(value)));
        return result;
    }

    /** Audits are readable without downloading or executing any original code. */
    private JsonNode mapperPreview(String id) {
        String value = mapper.preview(id);
        if (value == null) {
            throw new BusinessException(40401, "清理预览不存在");
        }
        return parse(value);
    }

    private JsonNode parse(String value) {
        try {
            return json.readTree(value);
        } catch (java.io.IOException invalid) {
            throw new BusinessException(50001, "清理引用或审计记录不可读取，拒绝操作");
        }
    }
}
