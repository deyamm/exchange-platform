package com.exchange.platform.research.service.impl;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.util.IdGenerator;
import com.exchange.platform.common.core.page.PageResult;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.exchange.platform.research.api.request.StrategySaveRequest;
import com.exchange.platform.research.api.response.StrategyTemplateView;
import com.exchange.platform.research.api.response.StrategyView;
import com.exchange.platform.research.entity.StrategyDraft;
import com.exchange.platform.research.entity.StrategyIdentity;
import com.exchange.platform.research.mapper.StrategyDraftMapper;
import com.exchange.platform.research.mapper.StrategyIdentityMapper;
import com.exchange.platform.research.service.StrategyIdentityService;
import com.exchange.platform.research.service.StrategyTemplateService;
import com.exchange.platform.research.service.support.StrategyDraftRules;
import com.exchange.platform.research.service.support.StrategyDeclarationRules;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Owns S-01 identities and S-03 raw drafts; it never creates runtime objects. */
@Service
public class StrategyIdentityServiceImpl implements StrategyIdentityService {
    private static final Set<String> STAGES = Set.of("SELECTION", "TIMING", "POSITION", "EXIT_RISK");
    private final StrategyIdentityMapper identities;
    private final StrategyDraftMapper drafts;
    private final StrategyTemplateService templates;
    private final ObjectMapper json;
    private final Clock clock;
    private final com.exchange.platform.research.service.support.StrategyCustomChecks custom;
    private final TransactionTemplate transaction;

    /** Reuses the existing research transaction, clock, template and JSON services. */
    public StrategyIdentityServiceImpl(StrategyIdentityMapper identities, StrategyDraftMapper drafts,
            StrategyTemplateService templates, ObjectMapper json, Clock clock, PlatformTransactionManager manager,
            com.exchange.platform.research.service.support.StrategyCustomChecks custom) {
        this.custom = custom;
        this.identities = identities;
        this.drafts = drafts;
        this.templates = templates;
        this.json = json;
        this.clock = clock;
        this.transaction = new TransactionTemplate(manager);
    }

    /** Creates identity and first draft atomically after validating fixed template references. */
    @Override
    public StrategyView create(StrategySaveRequest request) {
        validateIdentity(request.code(), request.name(), request.description(), request.styleTags());
        validateTags(request.methodTags());
        DraftCheck check = validateDraft(request.draft());
        JsonNode diagnostics = check.diagnostics();
        LocalDateTime now = now();
        try {
            return transaction.execute(status -> {
            identities.lockArtifactGate();
                StrategyIdentity identity = new StrategyIdentity();
                identity.setId(IdGenerator.generate("STR"));
                identity.setCode(request.code());
                identity.setName(request.name());
                identity.setDescription(request.description() == null ? "" : request.description());
                identity.setStyleTagsJson(request.styleTags().toString());
                identity.setMethodTagsJson(tags(request.methodTags()).toString());
                identity.setStatus("INACTIVE");
                identity.setMode(request.draft().path("mode").asText());
                identity.setCreatedAt(now);
                identity.setUpdatedAt(now);
                lockReferences(check.references());
                lockCompositeReferences(request.draft(), check.references());
                identities.insert(identity);
                StrategyDraft draft = new StrategyDraft();
                draft.setStrategyId(identity.getId());
                draft.setRevision(0L);
                draft.setDraftJson(request.draft().toString());
                draft.setValidationJson(diagnostics.toString());
                draft.setReferencesJson(check.references().toString());
                draft.setUpdatedAt(now);
                drafts.insert(draft);
                return view(identity, draft);
            });
        } catch (org.springframework.dao.DuplicateKeyException duplicate) {
            throw new BusinessException(40901, "策略稳定编码已存在");
        }
    }

    /** Replaces editable identity and raw draft under one identity lock and revision check. */
    @Override
    public StrategyView update(String id, StrategySaveRequest request) {
        return replaceDraft(id, request, false);
    }

    /** Only fixed, server-read historical snapshots enter this explicit restoration path. */
    @Override
    public StrategyView restoreDraft(String id, StrategySaveRequest request) {
        return replaceDraft(id, request, true);
    }

    /** Normal edits retain the construction mode; restoration keeps old cross-mode history usable. */
    private StrategyView replaceDraft(String id, StrategySaveRequest request, boolean historical) {
        validateIdentity(request.code(), request.name(), request.description(), request.styleTags());
        validateTags(request.methodTags());
        Long observedRevision = drafts.revision(id);
        if (observedRevision == null) {
            throw new BusinessException(40401, "策略身份不存在");
        }
        if (!observedRevision.equals(request.expectedRevision())) {
            throw new BusinessException(40901, "草稿已被其他请求修改，请刷新后重试");
        }
        // Remote fixed-template checks happen before locks; revision is checked again in the short transaction.
        DraftCheck check = validateDraft(request.draft());
        JsonNode diagnostics = check.diagnostics();
        return transaction.execute(status -> {
            identities.lockArtifactGate();
            StrategyIdentity identity = lockIdentity(id);
            StrategyDraft current = requireDraft(id);
            if (!identity.getCode().equals(request.code())) {
                throw new BusinessException(40901, "策略稳定编码创建后不可修改");
            }
            if (request.expectedRevision() == null || !request.expectedRevision().equals(current.getRevision())) {
                throw new BusinessException(40901, "草稿已被其他请求修改，请刷新后重试");
            }
            if (!historical && !identity.getMode().equals(request.draft().path("mode").asText())) {
                throw new BusinessException(40901, "构建模式创建后不可修改；可复制历史版本建立新策略");
            }
            lockReferences(check.references());
            lockCompositeReferences(request.draft(), check.references());
            LocalDateTime now = now();
            identities.updateEditable(id, request.name(), request.description() == null ? "" : request.description(),
                request.styleTags().toString(), tags(request.methodTags()).toString(), request.draft().path("mode").asText(), now);
            if (drafts.updateDraft(id, current.getRevision(), request.draft().toString(), diagnostics.toString(), check.references().toString(), now) != 1) {
                throw new BusinessException(40901, "草稿修订冲突");
            }
            identity.setName(request.name());
            identity.setDescription(request.description() == null ? "" : request.description());
            identity.setStyleTagsJson(request.styleTags().toString());
            identity.setMethodTagsJson(tags(request.methodTags()).toString());
            identity.setMode(request.draft().path("mode").asText());
            identity.setUpdatedAt(now);
            current.setRevision(current.getRevision() + 1);
            current.setDraftJson(request.draft().toString());
            current.setValidationJson(diagnostics.toString());
            current.setReferencesJson(check.references().toString());
            current.setUpdatedAt(now);
            return view(identity, current);
        });
    }

    /** Copies only identity metadata and raw draft, never runtime/history facts. */
    @Override
    public StrategyView copy(String id, String code, String name) {
        StrategyView original = get(id);
        JsonNode tags = original.styleTags();
        return create(new StrategySaveRequest(code, name, original.description(), tags, original.methodTags(), original.draft(), null));
    }

    /** Stops or reactivates the identity without deleting or rewriting its draft. */
    @Override
    public StrategyView setActive(String id, boolean active) {
        return transaction.execute(status -> {
            identities.lockArtifactGate();
            StrategyIdentity identity = lockIdentity(id);
            if (active) {
                StrategyDraft draft = requireDraft(id);
                JsonNode references = jsonRead(draft.getReferencesJson());
                lockReferences(references);
                lockCompositeReferences(jsonRead(draft.getDraftJson()), references);
                if (identities.unavailablePublishedReferences(id) != 0) {
                    throw new BusinessException(40901, "策略原发布版本或传递子版本代码已清理或缺失，不能启用");
                }
            }
            if (!identity.getStatus().equals(active ? "ACTIVE" : "INACTIVE")) {
                // A disable/re-enable cycle must invalidate calculations started in an earlier generation.
                identities.advanceActivation(id);
            }
            identity.setStatus(active ? "ACTIVE" : "INACTIVE");
            identity.setUpdatedAt(now());
            identities.updateById(identity);
            return view(identity, requireDraft(id));
        });
    }

    /** Returns the stored draft and diagnostics exactly as saved. */
    @Override
    public StrategyView get(String id) {
        return transaction.execute(status -> {
            StrategyIdentity identity = identities.selectById(id);
            if (identity == null) {
                throw new BusinessException(40401, "策略身份不存在");
            }
            return view(identity, requireDraft(id));
        });
    }

    /** Stable bounded pagination includes descriptive tags, mode and fixed template filters. */
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public PageResult<StrategyView> list(String keyword, String status, String mode, String styleTag, String methodTag,
            int pageNo, int pageSize) {
        if (keyword != null && keyword.length() > 100 || status != null && !Set.of("ACTIVE", "INACTIVE").contains(status)
                || mode != null && !Set.of("STAGE", "COMPLETE").contains(mode)
                || styleTag != null && styleTag.length() > 40 || methodTag != null && methodTag.length() > 40
                || pageNo < 1 || pageSize < 1 || pageSize > 100) {
            throw new BusinessException(40001, "策略筛选或分页条件不合法");
        }
        QueryWrapper<StrategyIdentity> query = new QueryWrapper<StrategyIdentity>()
            .eq(status != null, "status", status).eq(mode != null, "mode", mode)
            .and(keyword != null && !keyword.isBlank(), group -> group.like("code", keyword).or().like("name", keyword));
        if (styleTag != null) {
            query.apply("JSON_CONTAINS(style_tags_json, JSON_QUOTE({0}))", styleTag);
        }
        if (methodTag != null) {
            query.apply("JSON_CONTAINS(method_tags_json, JSON_QUOTE({0}))", methodTag);
        }
        Page<StrategyIdentity> page = identities.selectPage(new Page<>(pageNo, pageSize), query.orderByDesc("updated_at", "id"));
        return new PageResult<>(pageNo, pageSize, page.getTotal(), page.getRecords().stream()
            .map(row -> view(row, requireDraft(row.getId()))).toList());
    }

    /** Validates explicit template references and entered fields while preserving missing-required diagnostics. */
    private DraftCheck validateDraft(JsonNode draft) {
        if (draft == null || !draft.isObject()) {
            throw new BusinessException(40001, "草稿必须是JSON对象");
        }
        String mode = draft.path("mode").asText();
        JsonNode references;
        if ("STAGE".equals(mode) && draft.path("stages").isObject() && StrategyDeclarationRules.keys(draft).stream().allMatch(Set.of("mode", "stages", "events")::contains)) {
            references = draft.path("stages");
            Set<String> keys = new HashSet<>();
            references.fieldNames().forEachRemaining(keys::add);
            if (!keys.equals(STAGES)) {
                throw new BusinessException(40001, "阶段组合必须恰有四个固定阶段");
            }
        } else if ("COMPLETE".equals(mode) && draft.has("template") && (draft.path("template").isObject() || draft.path("template").isNull()) && StrategyDeclarationRules.keys(draft).stream().allMatch(Set.of("mode", "template", "events")::contains)) {
            references = json.createObjectNode().set("COMPLETE", draft.path("template"));
        } else {
            throw new BusinessException(40001, "草稿必须选择阶段组合或完整模板之一");
        }
        com.fasterxml.jackson.databind.node.ArrayNode missing = json.createArrayNode();
        Set<String> events = new HashSet<>();
        com.fasterxml.jackson.databind.node.ObjectNode snapshots = json.createObjectNode();
        references.fields().forEachRemaining(entry -> {
            JsonNode ref = entry.getValue();
            // A null slot is an explicit pending selection, never an empty or fabricated fixed identity.
            if (ref.isNull()) {
                missing.add(entry.getKey() + ".template");
                return;
            }
            if (!ref.isObject() || !ref.path("templateCode").isTextual() || !ref.path("version").isTextual()
                    || !ref.path("values").isObject() || ref.size() != 3) {
                throw new BusinessException(40001, "模板引用必须包含固定标识和参数对象");
            }
            StrategyTemplateView template = templates.check(ref.path("templateCode").asText(), ref.path("version").asText());
            template.capabilities().path("events").forEach(event -> events.add(event.asText()));
            snapshots.set(entry.getKey(), json.valueToTree(template));
            if (!"REFERENCEABLE".equals(template.availability()) || "STAGE".equals(mode) && !entry.getKey().equals(template.stage())
                    || "COMPLETE".equals(mode) && !"COMPLETE".equals(template.kind())) {
                throw new BusinessException(40001, "模板阶段、模式或固定实现不可用");
            }
            int missingBefore = missing.size();
            StrategyDraftRules.validate(ref.path("values"), template.parameters(), entry.getKey(),
                template.capabilities().path("validator").asText(), missing);
            if (!"BUILTIN".equals(template.source()) && missing.size() == missingBefore) {
                custom.validateParameters(template, ref.path("values"));
            }
        });
        validateEvents(draft.path("events"), events, missing);
        return new DraftCheck(missing, snapshots);
    }

    /** Event cadence is strategy logic, not a runtime schedule or execution object. */
    private void validateEvents(JsonNode configured, Set<String> allowed, com.fasterxml.jackson.databind.node.ArrayNode missing) {
        if (configured.isMissingNode()) {
            allowed.forEach(event -> missing.add("events." + event));
            return;
        }
        if (!configured.isObject() || !allowed.containsAll(StrategyDeclarationRules.keys(configured))) {
            throw new BusinessException(40001, "事件须属于固定模板声明，不能注入运行安排");
        }
        configured.fields().forEachRemaining(entry -> {
            JsonNode period = entry.getValue();
            if (!period.isObject() || !StrategyDeclarationRules.keys(period).equals(Set.of("unit", "interval"))
                    || !period.path("unit").isTextual() || !"TRADING_DAY".equals(period.path("unit").asText())
                    || !period.path("interval").isIntegralNumber() || !period.path("interval").canConvertToInt()
                    || period.path("interval").asInt() < 1 || period.path("interval").asInt() > 1000) {
                throw new BusinessException(40001, "事件周期须为1～1000交易日间隔");
            }
        });
        for (String event : allowed) {
            if (!configured.has(event)) {
                missing.add("events." + event);
            }
        }
    }

    /** Checks stable identity values and a list of text tags. */
    private static void validateIdentity(String code, String name, String description, JsonNode tags) {
        if (code == null || !code.matches("[a-z][a-z0-9-]{0,63}") || name == null || name.isBlank() || name.length() > 100
                || description != null && description.length() > 1000 || tags == null || !tags.isArray()) {
            throw new BusinessException(40001, "策略编码、名称、说明或标签不合法");
        }
        validateTags(tags);
    }

    /** Locks and returns an existing strategy identity. */
    private StrategyIdentity lockIdentity(String id) {
        if (identities.lock(id) == null) {
            throw new BusinessException(40401, "策略身份不存在");
        }
        return identities.selectById(id);
    }

    /** Requires the one mutable draft row owned by the identity. */
    private StrategyDraft requireDraft(String id) {
        StrategyDraft draft = drafts.selectById(id);
        if (draft == null) {
            throw new IllegalStateException("策略草稿缺失: " + id);
        }
        return draft;
    }

    /** Converts persistent JSON into the stable API view. */
    private StrategyView view(StrategyIdentity identity, StrategyDraft draft) {
        try {
            return new StrategyView(identity.getId(), identity.getCode(), identity.getName(), identity.getDescription(),
                json.readTree(identity.getStyleTagsJson()), json.readTree(identity.getMethodTagsJson()), identity.getStatus(), identity.getMode(), draft.getRevision(),
                json.readTree(draft.getDraftJson()), json.readTree(draft.getValidationJson()), referenceViews(draft), identity.getUpdatedAt());
        } catch (java.io.IOException invalid) {
            throw new IllegalStateException("策略草稿持久化JSON不可读", invalid);
        }
    }

    /** Rechecks all original references under SQL locks after remote inspection and before committing identity facts. */
    private void lockReferences(JsonNode references) {
        java.util.TreeMap<String, JsonNode> ordered = new java.util.TreeMap<>();
        references.forEach(reference -> ordered.put(reference.path("templateCode").asText() + "@" + reference.path("version").asText(), reference));
        for (JsonNode reference : ordered.values()) {
            String digest = identities.lockReference(reference.path("templateCode").asText(), reference.path("version").asText());
            if (!reference.path("implementationDigest").asText().equals(digest)) {
                throw new BusinessException(40901, "固定模板或原制品在草稿提交前失效");
            }
        }
    }

    /** Gate-held child-byte validation complements the direct template chain for composite drafts. */
    private void lockCompositeReferences(JsonNode draft, JsonNode references) {
        if (!"builtin-composite".equals(references.path("COMPLETE").path("implementationCode").asText())) {
            return;
        }
        for (JsonNode child : draft.path("template").path("values").path("children")) {
            if (identities.retainedChild(child.path("strategy-code").asText(), child.path("version").asText()) == null) {
                throw new BusinessException(40901, "综合草稿固定子版本或传递代码已清理、缺失，不能建立或恢复引用");
            }
        }
    }

    /** Raw values and immutable template/implementation identity are stored separately. */
    private record DraftCheck(JsonNode diagnostics, JsonNode references) { }

    /** Optional method tags default to an empty list; no default is injected into draft values. */
    private static JsonNode tags(JsonNode value) {
        return value == null ? com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.arrayNode() : value;
    }

    /** Both tag categories obey the same descriptive bounded-string protocol. */
    private static void validateTags(JsonNode value) {
        JsonNode actual = tags(value);
        if (!actual.isArray() || actual.size() > 20) {
            throw new BusinessException(40001, "标签须为最多20项文本列表");
        }
        Set<String> seen = new HashSet<>();
        for (JsonNode tag : actual) {
            if (!tag.isTextual() || tag.asText().isBlank() || tag.asText().length() > 40 || !seen.add(tag.asText())) {
                throw new BusinessException(40001, "标签须为唯一非空短文本");
            }
        }
    }

    /** Original reference JSON cannot be silently replaced when enabling an identity. */
    private JsonNode jsonRead(String value) {
        try {
            return json.readTree(value);
        } catch (java.io.IOException invalid) {
            throw new BusinessException(50001, "固定引用记录不可读");
        }
    }

    /** Current metadata observations decorate saved fixed identities; dependency loss never prevents the original draft read. */
    private JsonNode referenceViews(StrategyDraft draft) throws java.io.IOException {
        JsonNode snapshots = json.readTree(draft.getReferencesJson());
        snapshots.fields().forEachRemaining(entry -> {
            com.fasterxml.jackson.databind.node.ObjectNode snapshot = (com.fasterxml.jackson.databind.node.ObjectNode) entry.getValue();
            try {
                StrategyTemplateView current = templates.get(snapshot.path("templateCode").asText(), snapshot.path("version").asText());
                snapshot.put("availability", current.availability());
                snapshot.put("diagnostic", current.diagnostic());
            } catch (BusinessException missing) {
                if (missing.getCode() != 40401) {
                    throw missing;
                }
                snapshot.put("availability", "UNAVAILABLE");
                snapshot.put("diagnostic", "固定模板已缺失，原定义及草稿仍保留");
            }
        });
        return snapshots;
    }

    /** Uses Shanghai logical time at database precision. */
    private LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneId.of("Asia/Shanghai")).truncatedTo(ChronoUnit.MICROS);
    }
}
