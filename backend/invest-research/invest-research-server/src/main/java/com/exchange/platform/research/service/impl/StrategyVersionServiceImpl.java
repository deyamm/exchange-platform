package com.exchange.platform.research.service.impl;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.exchange.platform.analytics.api.request.StrategyMetricResolveRequest;
import com.exchange.platform.analytics.client.StrategyMetricClient;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.common.core.util.IdGenerator;
import com.exchange.platform.data.client.DataServiceClient;
import com.exchange.platform.data.client.dto.StrategyImplementationInspection;
import com.exchange.platform.research.api.request.StrategySaveRequest;
import com.exchange.platform.research.api.response.*;
import com.exchange.platform.research.entity.*;
import com.exchange.platform.research.mapper.*;
import com.exchange.platform.research.service.*;
import com.exchange.platform.research.service.support.StrategyDraftRules;
import com.exchange.platform.research.service.support.StrategyTemplateCatalog;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.*;

/** Owns immutable configuration and closure; remote checks have no business writes. */
@Service
public class StrategyVersionServiceImpl implements StrategyVersionService {
    private static final Set<String> ENVIRONMENTS = Set.of("INDEPENDENT_PORTFOLIO", "DAILY_ACCOUNT", "HISTORICAL_BACKTEST");
    private final StrategyVersionMapper versions;
    private final StrategyIdentityMapper identities;
    private final StrategyDraftMapper drafts;
    private final StrategyImplementationMapper artifacts;
    private final StrategyIdentityService strategies;
    private final StrategyTemplateService templates;
    private final StrategyMetricClient metrics;
    private final DataServiceClient python;
    private final ObjectMapper json;
    private final Clock clock;
    private final com.exchange.platform.research.service.support.StrategyCustomChecks custom;
    private final TransactionTemplate transaction;

    /** Reuses research persistence and A/M/Python adapters without depending on their server internals. */
    public StrategyVersionServiceImpl(StrategyVersionMapper versions, StrategyIdentityMapper identities,
            StrategyDraftMapper drafts, StrategyImplementationMapper artifacts, StrategyIdentityService strategies,
            StrategyTemplateService templates, StrategyMetricClient metrics, DataServiceClient python,
            ObjectMapper json, Clock clock, PlatformTransactionManager manager,
            com.exchange.platform.research.service.support.StrategyCustomChecks custom) {
        this.custom = custom;
        this.versions = versions;
        this.identities = identities;
        this.drafts = drafts;
        this.artifacts = artifacts;
        this.strategies = strategies;
        this.templates = templates;
        this.metrics = metrics;
        this.python = python;
        this.json = json;
        this.clock = clock;
        this.transaction = new TransactionTemplate(manager);
    }

    /** Publication never mutates the raw draft; one identity lock serializes version and revision decisions. */
    @Override
    public StrategyVersionView publish(String id, String version, long revision) {
        StrategyView original = strategies.get(id);
        StrategyTemplateCatalog.identity(original.code(), version);
        if (original.revision() != revision) {
            throw new BusinessException(40901, "草稿已变化，请刷新");
        }
        if (!"ACTIVE".equals(original.status())) {
            throw new BusinessException(40001, "停用策略不能发布");
        }
        ObjectNode snapshot = freeze(original);
        LinkedHashMap<String, StrategyVersion> closure = new LinkedHashMap<>();
        Set<String> direct = new HashSet<>();
        JsonNode compositeChildren = "builtin-composite".equals(snapshot.path("templates").path("COMPLETE").path("implementationCode").asText())
            ? snapshot.path("effective").path("template").path("values").path("children") : json.createArrayNode();
        for (JsonNode child : compositeChildren) {
            StrategyVersion row = versions.byCode(child.path("strategy-code").asText(), child.path("version").asText());
            if (row == null) {
                throw new BusinessException(40001, "子策略固定版本不存在");
            }
            direct.add(row.getId());
            collect(row, original.code(), new HashSet<>(), closure, 0);
        }
        ArrayNode children = snapshot.putArray("closure");
        for (StrategyVersion row : closure.values()) {
            JsonNode fixed = parse(row.getSnapshotJson());
            recheck(fixed);
            intersect(snapshot, fixed);
            children.addObject().put("id", row.getId()).put("strategyCode", fixed.path("identity").path("code").asText())
                .put("version", row.getVersion()).put("direct", direct.contains(row.getId()));
        }
        requireCapabilities(snapshot);
        // A/M are remote owners: this remains optimistic metadata validation, outside all S locks.
        if (!resolveMetrics(snapshot.path("metrics")).equals(snapshot.path("metrics"))) {
            throw new BusinessException(40901, "发布期间指标定义或来源变化");
        }
        for (StrategyVersion row : closure.values()) {
            JsonNode child = parse(row.getSnapshotJson());
            if (!resolveMetrics(child.path("metrics")).equals(child.path("metrics"))) {
                throw new BusinessException(40901, "子版本原指标依赖变化");
            }
        }
        try {
            return transaction.execute(status -> {
                identities.lockArtifactGate();
                if (identities.lock(id) == null || !Long.valueOf(revision).equals(drafts.revision(id))
                        || !"ACTIVE".equals(identities.selectById(id).getStatus())) {
                    throw new BusinessException(40901, "发布前策略状态或草稿修订已变化");
                }
                List<JsonNode> allSnapshots = new ArrayList<>();
                allSnapshots.add(snapshot);
                closure.values().forEach(row -> allSnapshots.add(parse(row.getSnapshotJson())));
                lockTemplates(allSnapshots);
                StrategyVersion row = new StrategyVersion();
                row.setId(IdGenerator.generate("SVR"));
                row.setStrategyId(id);
                row.setVersion(version);
                row.setDraftRevision(revision);
                row.setSnapshotJson(snapshot.toString());
                row.setCreatedAt(now());
                versions.insert(row);
                for (String child : closure.keySet()) {
                    versions.dependency(row.getId(), child, direct.contains(child));
                }
                return view(row);
            });
        } catch (org.springframework.dao.DuplicateKeyException duplicate) {
            throw new BusinessException(40901, "该策略版本已发布，必须使用新版本号");
        }
    }

    /** Resolve exact declarations twice (Java and trusted Python), preserving both original and effective values. */
    private ObjectNode freeze(StrategyView original) {
        ObjectNode snapshot = json.createObjectNode();
        snapshot.put("schemaVersion", 1).put("conditionSemantics", "AND_BEFORE_OR_V1");
        snapshot.set("identity", json.valueToTree(original).deepCopy());
        ((ObjectNode) snapshot.get("identity")).remove(List.of("draft", "references", "validation"));
        snapshot.set("raw", original.draft().deepCopy());
        ObjectNode effective = original.draft().deepCopy();
        snapshot.set("effective", effective);
        ObjectNode fixedTemplates = snapshot.putObject("templates");
        ObjectNode fixedImplementations = snapshot.putObject("implementations");
        Set<String> events = new HashSet<>();
        Set<String> environments = new TreeSet<>(ENVIRONMENTS);
        Set<String> assets = new TreeSet<>(Set.of("STOCK", "INDEX"));
        Iterator<Map.Entry<String, JsonNode>> refs = references(effective).fields();
        while (refs.hasNext()) {
            Map.Entry<String, JsonNode> entry = refs.next();
            JsonNode ref = entry.getValue();
            if (!ref.isObject()) {
                throw new BusinessException(40001, "发布前须选择全部固定模板版本");
            }
            StrategyTemplateView template = templates.check(ref.path("templateCode").asText(), ref.path("version").asText());
            if (!"REFERENCEABLE".equals(template.availability())
                    || "STAGE".equals(original.mode()) && !entry.getKey().equals(template.stage())
                    || "COMPLETE".equals(original.mode()) && !"COMPLETE".equals(template.kind())) {
                throw new BusinessException(40001, "固定模板或实现不可发布");
            }
            ObjectNode local = StrategyDraftRules.complete(ref.path("values"), template.parameters(),
                template.capabilities().path("validator").asText());
            StrategyArtifact retained = artifacts.content(template.implementationDigest());
            if (retained == null) {
                throw new BusinessException(40001, "固定制品原字节缺失");
            }
            JsonNode declaration;
            if (!"BUILTIN".equals(template.source())) {
                JsonNode checked = custom.inspect(template.implementationCode(), template.implementationVersion(),
                    retained.getContent(), template.implementationDigest(), ref.path("values"));
                custom.verify(template.implementationCode(), template.implementationVersion(), retained.getContent(), checked);
                declaration = checked.path("declaration");
                custom.requireFixedDeclaration(template, declaration);
            } else {
                ObjectNode request = json.createObjectNode();
                request.set("inspection", json.valueToTree(new StrategyImplementationInspection(1, template.implementationCode(),
                    template.implementationVersion(), Base64.getEncoder().encodeToString(retained.getContent()), template.implementationDigest())));
                request.set("values", ref.path("values"));
                JsonNode checked;
                try {
                    checked = python.checkStrategyParameters(request);
                } catch (feign.FeignException invalid) {
                    throw new BusinessException(40001, "受信参数检查未通过或服务不可用");
                }
                if (checked == null || !template.implementationDigest().equals(checked.path("digest").asText())
                        || !local.equals(checked.path("effective"))) {
                    throw new BusinessException(40001, "双端参数或固定制品检查不一致");
                }
                declaration = parseBundle(retained.getContent()).path("declaration");
            }
            ((ObjectNode) ref).set("values", local);
            fixedTemplates.set(entry.getKey(), json.valueToTree(template));
            fixedImplementations.set(entry.getKey(), declaration);
            environments.retainAll(strings(template.capabilities().path("environments")));
            assets.retainAll(strings(template.capabilities().path("assetTypes")));
            if ("BUILTIN".equals(template.source()) && local.has("asset-type")) {
                assets.retainAll(Set.of(local.path("asset-type").asText()));
            }
            events.addAll(strings(template.capabilities().path("events")));
        }
        if (!effective.path("events").isObject() || !stringsOfKeys(effective.path("events")).equals(events)) {
            throw new BusinessException(40001, "发布必须补齐模板声明的全部事件周期");
        }
        snapshot.set("environments", json.valueToTree(environments));
        snapshot.set("assetTypes", json.valueToTree(assets));
        Set<String> codes = new TreeSet<>();
        ObjectNode trustedValues = effective.deepCopy();
        references(effective).fields().forEachRemaining(entry -> {
            if (!"BUILTIN".equals(fixedTemplates.path(entry.getKey()).path("source").asText())) {
                ObjectNode references = references(trustedValues);
                references.set(entry.getKey(), json.createObjectNode());
                if ("COMPLETE".equals(trustedValues.path("mode").asText())) {
                    trustedValues.set("template", json.createObjectNode());
                }
            }
        });
        collectMetrics(trustedValues, codes);
        JsonNode trusted = codes.isEmpty() ? json.createObjectNode() : resolveCodes(codes);
        snapshot.set("metrics", trusted);
        // Referenced index indicators do not make an index a tradable asset.
        snapshot.set("assetTypes", json.valueToTree(assets));
        // Frozen executable expression shape reuses A's NONE/constant vocabulary; it is not an evaluation result.
        snapshot.set("conditionGroups", compileConditions(trustedValues, trusted));
        snapshot.put("historicalCoverage", "UNVERIFIED");
        return snapshot;
    }

    /** Direct and transitive cycles/self references are checked against published snapshots, never mutable drafts. */
    private void collect(StrategyVersion row, String ownCode, Set<String> visiting,
            Map<String, StrategyVersion> closure, int depth) {
        JsonNode fixed = parse(row.getSnapshotJson());
        if (depth > 32 || closure.size() >= 512 || ownCode.equals(fixed.path("identity").path("code").asText())
                || !visiting.add(row.getId())) {
            throw new BusinessException(40001, "子版本自引用、传递环或依赖闭包超限");
        }
        if (!closure.containsKey(row.getId())) {
            closure.put(row.getId(), row);
            for (JsonNode child : fixed.path("closure")) {
                StrategyVersion nested = versions.selectById(child.path("id").asText());
                if (nested == null) {
                    throw new BusinessException(40001, "子版本传递依赖缺失");
                }
                collect(nested, ownCode, visiting, closure, depth + 1);
            }
        }
        visiting.remove(row.getId());
    }

    /** Validates every retained byte in the original root and transitive closure, never a floating replacement. */
    @Override
    public void requireRetained(String versionId) {
        List<String> all = new ArrayList<>(versions.closure(versionId));
        all.add(versionId);
        for (String id : all) {
            StrategyVersion row = versions.selectById(id);
            if (row == null) {
                throw new BusinessException(40901, "固定策略版本缺失");
            }
            for (JsonNode template : parse(row.getSnapshotJson()).path("templates")) {
                if (!template.path("implementationDigest").asText().equals(identities.lockReference(
                        template.path("templateCode").asText(), template.path("version").asText()))) {
                    throw new BusinessException(40901, "ARTIFACT_CLEANED_OR_MISSING：原固定字节不可引用");
                }
            }
        }
    }

    /** The caller holds the cleanup gate; all status writers use that same fence. */
    @Override
    public void requireActiveRetained(String versionId) {
        requireRetained(versionId);
        List<String> all = new ArrayList<>(versions.closure(versionId));
        all.add(versionId);
        for (String id : all) {
            StrategyVersion row = versions.selectById(id);
            StrategyIdentity identity = row == null ? null : identities.selectById(row.getStrategyId());
            if (identity == null || !"ACTIVE".equals(identity.getStatus())) {
                throw new BusinessException(40901, "固定策略或子策略已停用，不能创建组合");
            }
        }
    }

    /** Availability is an observation, never execution admission or an implicit repair. */
    @Override
    public boolean retained(String versionId) {
        return versions.selectById(versionId) != null && versions.missingArtifacts(versionId) == 0;
    }

    /** Keeps an exact original even when deployment, metadata or artifacts are unavailable. */
    @Override
    public StrategyVersionView get(String id, String version) {
        return view(require(id, version));
    }

    /** History listing is bounded and never calls A, M or Python. */
    @Override
    public PageResult<StrategyVersionView> list(String id, int pageNo, int pageSize) {
        if (pageNo < 1 || pageSize < 1 || pageSize > 100) {
            throw new BusinessException(40001, "历史分页条件非法");
        }
        Page<StrategyVersion> page = versions.selectPage(new Page<>(pageNo, pageSize),
            new QueryWrapper<StrategyVersion>().eq("strategy_id", id).orderByDesc("created_at", "id"));
        return new PageResult<>(pageNo, pageSize, page.getTotal(), page.getRecords().stream().map(this::view).toList());
    }

    /** JSON-pointer differences include raw filling, defaults, definitions and trusted dependencies. */
    @Override
    public JsonNode compare(String id, String left, String right) {
        ArrayNode changed = json.createArrayNode();
        differences("", get(id, left).snapshot(), get(id, right).snapshot(), changed);
        return changed;
    }

    /** Explicit observation cannot change a version or declare it runnable without a Runner/data proof. */
    @Override
    public JsonNode check(String id, String version, String environment, String asOf) {
        return check(id, version, environment, asOf, false);
    }

    /** Runtime only checks fixed metadata/bytes here; all custom hooks run in the production OS boundary. */
    @Override
    public JsonNode checkRuntime(String id, String version, String environment, String asOf) {
        return check(id, version, environment, asOf, true);
    }

    private JsonNode check(String id, String version, String environment, String asOf, boolean runtime) {
        if (environment != null && !ENVIRONMENTS.contains(environment)) {
            throw new BusinessException(40001, "未知运行环境");
        }
        if (asOf != null) {
            try { LocalDateTime.parse(asOf); } catch (java.time.format.DateTimeParseException invalid) {
                throw new BusinessException(40001, "时点须为本地ISO日期时间");
            }
        }
        JsonNode fixed = get(id, version).snapshot();
        ArrayNode diagnostics = json.createArrayNode();
        try {
            recheck(fixed, runtime);
            for (JsonNode child : fixed.path("closure")) {
                StrategyVersion dependency = versions.selectById(child.path("id").asText());
                if (dependency == null) { throw new BusinessException(40001, "传递子版本缺失"); }
                recheck(parse(dependency.getSnapshotJson()), runtime);
            }
        } catch (RuntimeException unavailable) {
            diagnostics.add("原依赖失效或检查服务不可用；未替换为新依赖");
        }
        boolean complete = diagnostics.isEmpty();
        boolean compatible = environment == null || strings(fixed.path("environments")).contains(environment);
        if (!compatible) { diagnostics.add("指定环境不相容"); }
        diagnostics.add("尚无Runner/指定时点数据覆盖证明");
        ObjectNode result = json.createObjectNode().put("dependenciesComplete", complete)
            .put("environmentCompatible", compatible).put("runnable", false).put("checkedAt", now().toString());
        if (environment != null) { result.put("environment", environment); }
        if (asOf != null) { result.put("asOf", asOf); }
        result.set("diagnostics", diagnostics);
        return result;
    }

    /** Historical draft restoration uses existing revision and template admission rules. */
    @Override
    public StrategyView restore(String id, String version, long revision) {
        StrategyView current = strategies.get(id);
        JsonNode fixed = get(id, version).snapshot();
        return strategies.restoreDraft(id, new StrategySaveRequest(current.code(), current.name(), current.description(),
            current.styleTags(), current.methodTags(), fixed.path("raw").deepCopy(), revision));
    }

    /** A new identity receives only historical metadata and raw configuration, with no version/runtime facts. */
    @Override
    public StrategyView copy(String id, String version, String code, String name) {
        JsonNode fixed = get(id, version).snapshot();
        JsonNode identity = fixed.path("identity");
        return strategies.create(new StrategySaveRequest(code, name, identity.path("description").asText(),
            identity.path("styleTags"), identity.path("methodTags"), fixed.path("raw").deepCopy(), null));
    }

    /** Fresh inspection of exact fixed template, artifact and original A/M metadata. */
    private void recheck(JsonNode fixed) {
        recheck(fixed, false);
    }

    /** No runtime impersonation of the user capability used by upload and publication. */
    private void recheck(JsonNode fixed, boolean runtime) {
        for (JsonNode template : fixed.path("templates")) {
            boolean retainedCustom = runtime && !"BUILTIN".equals(template.path("source").asText());
            StrategyTemplateView current = retainedCustom
                ? templates.get(template.path("templateCode").asText(), template.path("version").asText())
                : templates.check(template.path("templateCode").asText(), template.path("version").asText());
            if (retainedCustom) {
                StrategyArtifact artifact = artifacts.content(current.implementationDigest());
                StrategyImplementationVersion original = artifacts.selectOne(new QueryWrapper<StrategyImplementationVersion>()
                    .eq("implementation_code", current.implementationCode()).eq("version", current.implementationVersion()));
                JsonNode declaration = fixed.path("implementations").path(current.stage() == null ? "COMPLETE" : current.stage());
                if (artifact == null || original == null || !parse(original.getDeclarationJson()).equals(declaration)
                        || !com.exchange.platform.research.service.support.StrategyCustomChecks.digest(artifact.getContent()).equals(current.implementationDigest())
                        || !current.parameters().equals(template.path("parameters"))
                        || !current.capabilities().equals(template.path("capabilities"))) {
                    throw new BusinessException(40001, "固定自定义声明或源码失效");
                }
            }
            if (!"REFERENCEABLE".equals(current.availability()) || !current.implementationDigest().equals(template.path("implementationDigest").asText())) {
                throw new BusinessException(40001, "原模板实现失效");
            }
        }
        if (!resolveMetrics(fixed.path("metrics")).equals(fixed.path("metrics"))) {
            throw new BusinessException(40001, "原指标定义或来源失效");
        }
    }

    /** Locks references in stable order to recheck the retained byte identity at commit. */
    private void lockTemplates(List<JsonNode> snapshots) {
        TreeMap<String, JsonNode> ordered = new TreeMap<>();
        snapshots.forEach(fixed -> fixed.path("templates").forEach(t -> ordered.put(
            t.path("templateCode").asText() + "@" + t.path("version").asText(), t)));
        for (JsonNode template : ordered.values()) {
            if (!template.path("implementationDigest").asText().equals(identities.lockReference(
                    template.path("templateCode").asText(), template.path("version").asText()))) {
                throw new BusinessException(40901, "发布前固定模板或制品变化");
            }
        }
    }

    /** Reuses the exact requested identity set and rejects malformed/unwrapped A responses. */
    private JsonNode resolveCodes(Set<String> codes) {
        try {
            var response = metrics.resolve(new StrategyMetricResolveRequest(new ArrayList<>(codes)));
            if (response == null || response.code() != 0 || response.data() == null || !json.valueToTree(response.data()).isObject()
                    || !stringsOfKeys(json.valueToTree(response.data())).equals(codes)) {
                throw new BusinessException(40001, "可信指标解析不完整");
            }
            return json.valueToTree(response.data());
        } catch (feign.FeignException unavailable) {
            throw new BusinessException(40001, "可信指标服务不可用");
        }
    }

    private JsonNode resolveMetrics(JsonNode fixed) {
        return fixed.isEmpty() ? json.createObjectNode() : resolveCodes(stringsOfKeys(fixed));
    }

    /** Parameter vocabulary is fixed by retained declarations; physical keys cannot enter here. */
    private void collectMetrics(JsonNode node, Set<String> codes) {
        if (node.isObject()) {
            node.fields().forEachRemaining(entry -> {
                if (Set.of("metric-code", "basis-metric").contains(entry.getKey()) && entry.getValue().isTextual()) {
                    codes.add(entry.getValue().asText());
                } else { collectMetrics(entry.getValue(), codes); }
            });
        } else if (node.isArray()) { node.forEach(item -> collectMetrics(item, codes)); }
    }

    /** Converts previous-item connectors to A nextOperator without changing precedence or threshold units. */
    private JsonNode compileConditions(JsonNode node, JsonNode trusted) {
        ArrayNode groups = json.createArrayNode();
        compileAt(node, trusted, "", groups);
        return groups;
    }

    private void compileAt(JsonNode node, JsonNode trusted, String path, ArrayNode groups) {
        if (node.isArray() && !node.isEmpty() && node.get(0).has("metric-code") && node.get(0).has("operator")) {
            ObjectNode group = groups.addObject().put("path", path);
            ArrayNode conditions = group.putArray("conditions");
            for (int i = 0; i < node.size(); i++) {
                JsonNode value = node.get(i);
                String code = value.path("metric-code").asText();
                ObjectNode condition = conditions.addObject().put("id", path + "/" + i).put("operator", value.path("operator").asText());
                ObjectNode left = condition.putObject("left").put("id", "metric-" + code).put("metricCode", code);
                left.putObject("aggregation").put("method", "NONE");
                // Thresholds are expressed in A's normalized output unit; no float conversion or display scaling.
                condition.putObject("right").put("kind", "CONSTANT").put("value", value.path("threshold").asText());
                condition.put("outputUnit", trusted.path(code).path("capabilities").path("outputUnit").asText());
                if (i + 1 < node.size()) { condition.put("nextOperator", node.get(i + 1).path("connector").asText()); }
            }
        } else if (node.isObject()) {
            node.fields().forEachRemaining(entry -> compileAt(entry.getValue(), trusted, path + "/" + entry.getKey(), groups));
        } else if (node.isArray()) {
            for (int i = 0; i < node.size(); i++) { compileAt(node.get(i), trusted, path + "/" + i, groups); }
        }
    }

    private void intersect(ObjectNode own, JsonNode child) {
        for (String key : List.of("environments", "assetTypes")) {
            Set<String> common = strings(own.path(key));
            common.retainAll(strings(child.path(key)));
            own.set(key, json.valueToTree(common));
        }
    }

    private void requireCapabilities(JsonNode fixed) {
        if (fixed.path("environments").isEmpty() || fixed.path("assetTypes").isEmpty()) {
            throw new BusinessException(40001, "模板、指标或子版本资产/环境能力不相容");
        }
    }

    private StrategyVersion require(String id, String version) {
        StrategyVersion row = versions.selectOne(new QueryWrapper<StrategyVersion>().eq("strategy_id", id).eq("version", version));
        if (row == null) { throw new BusinessException(40401, "策略固定版本不存在"); }
        return row;
    }

    private StrategyVersionView view(StrategyVersion row) {
        return new StrategyVersionView(row.getId(), row.getStrategyId(), row.getVersion(), row.getDraftRevision(), parse(row.getSnapshotJson()), row.getCreatedAt());
    }

    private ObjectNode references(ObjectNode draft) {
        return "STAGE".equals(draft.path("mode").asText()) ? (ObjectNode) draft.path("stages")
            : json.createObjectNode().set("COMPLETE", draft.path("template"));
    }

    private Set<String> strings(JsonNode array) {
        Set<String> result = new TreeSet<>();
        array.forEach(item -> result.add(item.asText()));
        return result;
    }

    private Set<String> stringsOfKeys(JsonNode object) {
        Set<String> result = new TreeSet<>();
        object.fieldNames().forEachRemaining(result::add);
        return result;
    }

    private void differences(String path, JsonNode left, JsonNode right, ArrayNode changed) {
        if (left.equals(right)) { return; }
        if (left.isObject() && right.isObject()) {
            Set<String> keys = stringsOfKeys(left);
            keys.addAll(stringsOfKeys(right));
            keys.forEach(key -> differences(path + "/" + key.replace("~", "~0").replace("/", "~1"), left.path(key), right.path(key), changed));
        } else {
            ObjectNode item = changed.addObject().put("path", path);
            item.set("left", left); item.set("right", right);
        }
    }

    private JsonNode parseBundle(byte[] bytes) {
        try { return json.readTree(bytes); } catch (java.io.IOException invalid) { throw new IllegalStateException("原制品JSON损坏", invalid); }
    }

    private JsonNode parse(String value) {
        try { return json.readTree(value); } catch (java.io.IOException invalid) { throw new IllegalStateException("固定版本JSON损坏", invalid); }
    }

    private LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneId.of("Asia/Shanghai")).truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }
}
