package com.exchange.platform.research.service.impl;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.util.IdGenerator;
import com.exchange.platform.data.client.DataServiceClient;
import com.exchange.platform.data.client.dto.StrategyRunnerPlan;
import com.exchange.platform.data.client.dto.StrategyRunnerResult;
import com.exchange.platform.research.api.response.StrategyVersionView;
import com.exchange.platform.research.entity.StrategyArtifact;
import com.exchange.platform.research.entity.StrategyVersion;
import com.exchange.platform.research.mapper.StrategyImplementationMapper;
import com.exchange.platform.research.mapper.StrategyVersionMapper;
import com.exchange.platform.research.service.StrategyRunnerService;
import com.exchange.platform.research.service.StrategyVersionService;
import com.exchange.platform.research.service.support.StrategyDeclarationRules;
import com.exchange.platform.research.service.support.StrategyRunnerCompiler;
import com.exchange.platform.research.service.support.StrategyRunnerProtocol;
import com.exchange.platform.research.service.support.StrategyRunnerSources;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Trusted S-05 plan assembly; the runtime service owns durable events and decisions. */
@Service
public class StrategyRunnerServiceImpl implements StrategyRunnerService {
    private final StrategyVersionService versions;
    private final StrategyVersionMapper versionRows;
    private final StrategyImplementationMapper artifacts;
    private final StrategyRunnerSources sources;
    private final StrategyRunnerCompiler compiler;
    private final DataServiceClient python;
    private final ObjectMapper json;
    private final com.exchange.platform.research.service.support.StrategyArtifactOperations operations;
    @org.springframework.beans.factory.annotation.Value("${strategy.runner.custom-enabled:false}")
    private boolean customEnabled;
    @org.springframework.beans.factory.annotation.Value("${strategy.check.key:}")
    private String customCapability;

    /** Reuses S fixed versions, M/A clients and the existing Python service. */
    public StrategyRunnerServiceImpl(StrategyVersionService versions, StrategyVersionMapper versionRows,
            StrategyImplementationMapper artifacts, StrategyRunnerSources sources,
            StrategyRunnerCompiler compiler, DataServiceClient python, ObjectMapper json,
            com.exchange.platform.research.service.support.StrategyArtifactOperations operations) {
        this.operations = operations;
        this.versions = versions;
        this.versionRows = versionRows;
        this.artifacts = artifacts;
        this.sources = sources;
        this.compiler = compiler;
        this.python = python;
        this.json = json;
    }

    /** Fixed publication is the only configuration input; event/state are supplied by trusted environment adapters. */
    @Override
    public StrategyRunnerResult evaluate(String strategyId, String version, JsonNode event,
            JsonNode investmentState, JsonNode priorState) {
        return evaluate(strategyId, version, event, investmentState, priorState, plan -> { });
    }

    /** Fixed executable admission is also used when creating or restarting an instance. */
    @Override
    public void validate(String strategyId, String version, JsonNode event) {
        StrategyVersionView root = versions.get(strategyId, version);
        validateEvent(event, root.id());
        collect(root, event.path("environment").asText(), event.path("logicalTime").asText(),
            json.createObjectNode(), new HashSet<>(), 0);
    }

    /**
     * B config admission shares the retained-build matrix with normal Runner admission.
     * No event, investment state or metric evaluation is created.
     */
    @Override
    public JsonNode inspectConfiguration(String strategyId, String version, String environment) {
        ObjectNode fixed = json.createObjectNode();
        collect(versions.get(strategyId, version), environment, null, fixed, new HashSet<>(), 0);
        for (JsonNode entry : fixed) {
            for (JsonNode declaration : entry.path("snapshot").path("implementations")) {
                if ("isolated-python-v1".equals(declaration.path("validator").asText())) {
                    for (JsonNode dependency : declaration.path("dataDependencies")) {
                        if (!"market-assets".equals(dependency.path("code").asText())
                                || !"CURRENT".equals(dependency.path("capability").asText())) {
                            throw new BusinessException(40001, "固定自定义数据声明超出现有受限SDK支持："
                                + dependency.path("code").asText());
                        }
                    }
                }
            }
            for (JsonNode artifact : entry.path("artifacts")) {
                ((ObjectNode) artifact).remove("artifactBase64");
            }
        }
        return fixed;
    }

    /** Calls the retention callback before sending the unchanged G1 wire plan to Python. */
    @Override
    public StrategyRunnerResult evaluate(String strategyId, String version, JsonNode event,
            JsonNode investmentState, JsonNode priorState, java.util.function.Consumer<JsonNode> retainPlan) {
        return evaluate(strategyId, version, event, investmentState, priorState, retainPlan, response -> { });
    }

    /** Retains only the parsed DTO; transport error bodies never enter original business evidence. */
    @Override
    public StrategyRunnerResult evaluate(String strategyId, String version, JsonNode event,
            JsonNode investmentState, JsonNode priorState, java.util.function.Consumer<JsonNode> retainPlan,
            java.util.function.Consumer<StrategyRunnerResult> retainResponse) {
        StrategyVersionView root = versions.get(strategyId, version);
        validateEvent(event, root.id());
        LocalDateTime logicalTime = LocalDateTime.parse(event.path("logicalTime").asText());
        ArrayNode coverage = sources.read(logicalTime);
        ObjectNode fixed = json.createObjectNode();
        collect(root, event.path("environment").asText(), event.path("logicalTime").asText(),
            fixed, new HashSet<>(), 0);
        ArrayNode assets = compiler.assets(coverage, logicalTime);
        LocalDate calendarStart = LocalDate.parse(StrategyRunnerSources.require(coverage,
            "MASTERDATA:MARKET_ASSET_STOCK").path("start").asText());
        ObjectNode calendar = compiler.calendar(calendarStart, logicalTime.toLocalDate());
        String executionId = IdGenerator.generate("SRC");
        JsonNode previous = priorState == null || priorState.isNull() ? json.createObjectNode() : priorState;
        StrategyRunnerCompiler.Inputs inputs = compiler.metricPlans(fixed, assets, coverage, calendar, executionId, logicalTime, event, previous);
        boolean suspension = compiler.suspensionRequired(fixed, root.id(), "root", event, previous, calendar, logicalTime);
        ObjectNode plan = json.createObjectNode().put("schemaVersion", 1)
            .put("calculationVersion", StrategyRunnerProtocol.VERSION).put("executionId", executionId)
            .put("suspensionRequired", suspension);
        plan.set("event", event.deepCopy());
        plan.set("investmentState", investmentState.deepCopy());
        plan.set("priorState", priorState == null || priorState.isNull() ? json.createObjectNode() : priorState.deepCopy());
        plan.set("versions", fixed);
        plan.set("assets", assets);
        plan.set("referenceAssets", inputs.referenceAssets());
        plan.set("calendar", calendar);
        plan.set("coverage", coverage);
        plan.set("metricPlans", inputs.plans());
        plan.put("planHash", StrategyRunnerProtocol.hash(plan));
        StrategyRunnerPlan wire = json.convertValue(plan, StrategyRunnerPlan.class);
        ObjectNode retainedPlan = plan.deepCopy();
        // Runtime records retain identities, never another executable copy of custom source.
        for (JsonNode entry : retainedPlan.path("versions")) {
            java.util.Iterator<java.util.Map.Entry<String, JsonNode>> fields = entry.path("artifacts").fields();
            while (fields.hasNext()) {
                java.util.Map.Entry<String, JsonNode> field = fields.next();
                if ("isolated-python-v1".equals(entry.path("snapshot").path("implementations")
                        .path(field.getKey()).path("validator").asText())) {
                    ((ObjectNode) field.getValue()).remove("artifactBase64");
                }
            }
        }
        retainPlan.accept(retainedPlan);
        StrategyRunnerResult result;
        try {
            boolean current = false;
            for (JsonNode entry : fixed) {
                for (JsonNode declaration : entry.path("snapshot").path("implementations")) {
                    current |= "isolated-python-v1".equals(declaration.path("validator").asText())
                        || java.util.Set.of("2.1.0", "2.1.1").contains(declaration.path("version").asText());
                }
            }
            Set<String> digests = new java.util.TreeSet<>();
            for (JsonNode entry : fixed) {
                entry.path("artifacts").forEach(a -> digests.add(a.path("expectedDigest").asText()));
            }
            String operation = operations.begin(digests);
            result = current ? python.evaluateCustomStrategy(customCapability, wire) : python.evaluateStrategy(wire);
            operations.completed(operation);
        } catch (feign.FeignException failure) {
            throw new BusinessException(50201, "Runner或受控数据服务不可用，未生成决策");
        }
        retainResponse.accept(result);
        Set<String> targets = new HashSet<>();
        for (JsonNode asset : assets) {
            LocalDate day = logicalTime.toLocalDate();
            if (!LocalDate.parse(asset.path("listDate").asText()).isAfter(day)
                    && (asset.path("delistDate").isNull() || LocalDate.parse(asset.path("delistDate").asText()).isAfter(day))) {
                targets.add(asset.path("assetCode").asText());
            }
        }
        StrategyRunnerProtocol.verify(result, plan, targets);
        // Recheck remote metadata after the read as well. This is optimistic
        // source-definition validation, not a distributed data-content snapshot.
        for (JsonNode entry : fixed) {
            JsonNode snapshot = entry.path("snapshot");
            StrategyVersion row = versionRows.selectById(entry.path("versionId").asText());
            if (row == null || !parse(row.getSnapshotJson()).equals(snapshot)) {
                throw new BusinessException(40901, "计算期间固定版本不可用");
            }
            admit(versions.get(row.getStrategyId(), row.getVersion()), event.path("environment").asText(),
                event.path("logicalTime").asText());
        }
        if (!coverage.equals(sources.read(logicalTime)) || !assets.equals(compiler.assets(coverage, logicalTime))) {
            throw new BusinessException(40901, "计算期间来源覆盖或完整股票范围变化");
        }
        return result;
    }

    /** Rechecks exact dependencies but does not reuse the D3 no-Runner boolean as execution authorization. */
    private void admit(StrategyVersionView fixed, String environment, String asOf) {
        JsonNode observation = versions.checkRuntime(fixed.strategyId(), fixed.version(),
            environment, asOf);
        if (!observation.path("dependenciesComplete").asBoolean() || !observation.path("environmentCompatible").asBoolean()) {
            throw new BusinessException(40001, "原版本依赖失效或运行环境不相容");
        }
        if (!"STOCK".equals(fixed.snapshot().path("assetTypes").path(0).asText())
                || fixed.snapshot().path("assetTypes").size() != 1) {
            throw new BusinessException(40001, "Runner仅支持固定股票投资能力");
        }
    }

    /** Materializes retained bytes and exact child snapshots, rejecting cycles and floating replacement. */
    private void collect(StrategyVersionView view, String environment, String asOf, ObjectNode result,
            Set<String> visiting, int depth) {
        if (depth > 32 || !visiting.add(view.id())) {
            throw new BusinessException(40001, "固定子版本闭包成环或深度超限");
        }
        if (!result.has(view.id())) {
            if (result.size() >= 513) {
                throw new BusinessException(40001, "固定子版本闭包超限");
            }
            admit(view, environment, asOf);
            ObjectNode entry = result.putObject(view.id()).put("versionId", view.id());
            entry.set("snapshot", view.snapshot());
            ObjectNode retained = entry.putObject("artifacts");
            Iterator<Map.Entry<String, JsonNode>> templates = view.snapshot().path("templates").fields();
            while (templates.hasNext()) {
                Map.Entry<String, JsonNode> template = templates.next();
                JsonNode definition = template.getValue();
                StrategyArtifact artifact = artifacts.content(definition.path("implementationDigest").asText());
                JsonNode declaration = view.snapshot().path("implementations").path(template.getKey());
                boolean custom = "isolated-python-v1".equals(declaration.path("validator").asText());
                boolean current = custom || java.util.Set.of("2.1.0", "2.1.1").contains(declaration.path("version").asText());
                if (current && (!customEnabled || customCapability == null || customCapability.length() < 32
                        || customCapability.length() > 128)) {
                    throw new BusinessException(50301, "自定义策略运行未启用");
                }
                if (artifact == null || !custom && !parse(artifact.getContent()).has("execution")) {
                    throw new BusinessException(40001, "原声明版本没有固定投资算法，不自动替换");
                }
                retained.putObject(template.getKey()).put("schemaVersion", 1)
                    .put("implementationCode", definition.path("implementationCode").asText())
                    .put("version", definition.path("implementationVersion").asText())
                    .put("expectedDigest", definition.path("implementationDigest").asText())
                    .put("artifactBase64", Base64.getEncoder().encodeToString(artifact.getContent()));
            }
            for (JsonNode child : view.snapshot().path("closure")) {
                if (!child.path("direct").asBoolean()) {
                    continue;
                }
                StrategyVersion row = versionRows.selectById(child.path("id").asText());
                if (row == null || !row.getVersion().equals(child.path("version").asText())) {
                    throw new BusinessException(40001, "固定子版本缺失");
                }
                StrategyVersionView nested = versions.get(row.getStrategyId(), row.getVersion());
                if (!nested.snapshot().path("identity").path("code").asText().equals(child.path("strategyCode").asText())) {
                    throw new BusinessException(40001, "固定子版本身份不一致");
                }
                collect(nested, environment, asOf, result, visiting, depth + 1);
            }
        }
        visiting.remove(view.id());
    }

    /** Requires complete identity/clock fields and refuses unknown event attributes. */
    private void validateEvent(JsonNode event, String versionId) {
        Set<String> keys = Set.of("instanceId", "executionObjectId", "environment", "versionId", "eventId",
            "attemptId", "eventType", "logicalTime", "actualTime", "stateRevision");
        if (event == null || !event.isObject() || !StrategyDeclarationRules.keys(event).equals(keys)
                || !versionId.equals(event.path("versionId").asText()) || !event.path("stateRevision").isIntegralNumber()
                || event.path("stateRevision").asLong(-1) < 0
                || !Set.of("DECISION", "EXIT_RISK").contains(event.path("eventType").asText())) {
            throw new BusinessException(40001, "Runner事件身份或结构非法");
        }
        for (String key : keys) {
            if (!"stateRevision".equals(key) && (!event.path(key).isTextual() || event.path(key).asText().isBlank()
                    || event.path(key).asText().length() > 100)) {
                throw new BusinessException(40001, "Runner事件字段非法:" + key);
            }
        }
        try {
            LocalDateTime logical = LocalDateTime.parse(event.path("logicalTime").asText());
            LocalDateTime actual = LocalDateTime.parse(event.path("actualTime").asText());
            if (actual.isBefore(logical)) {
                throw new java.time.DateTimeException("actual before logical");
            }
        } catch (java.time.DateTimeException invalid) {
            throw new BusinessException(40001, "Runner须使用显式上海本地逻辑时间和实际时间");
        }
    }

    /** Stored snapshots are originals; parse failures cannot fall back to current definitions. */
    private JsonNode parse(String content) {
        try {
            return json.readTree(content);
        } catch (java.io.IOException invalid) {
            throw new BusinessException(40001, "原版本快照损坏");
        }
    }

    /** Retained artifacts are parsed only to locate fixed execution content, never imported. */
    private JsonNode parse(byte[] content) {
        try {
            return json.readTree(content);
        } catch (java.io.IOException invalid) {
            throw new BusinessException(40001, "原制品损坏");
        }
    }
}
