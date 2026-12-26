package com.exchange.platform.research.service.impl;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.common.core.util.IdGenerator;
import com.exchange.platform.research.api.request.StrategyTemplateRegisterRequest;
import com.exchange.platform.research.api.response.StrategyImplementationView;
import com.exchange.platform.research.api.response.StrategyTemplateView;
import com.exchange.platform.research.entity.StrategyTemplateVersion;
import com.exchange.platform.research.mapper.StrategyTemplateMapper;
import com.exchange.platform.research.service.StrategyImplementationService;
import com.exchange.platform.research.service.StrategyTemplateService;
import com.exchange.platform.research.service.support.StrategyTemplateCatalog;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** 模板拥有固定定义和引用，S-04继续拥有实现及制品。查询不调用Python。 */
@Service
public class StrategyTemplateServiceImpl implements StrategyTemplateService {
    private final StrategyTemplateMapper mapper;
    private final StrategyImplementationService implementations;
    private final StrategyTemplateCatalog catalog;
    private final ObjectMapper json;
    private final Clock clock;
    private final TransactionTemplate transaction;

    /** 沿用research的时钟、事务和S-04所属接口，不引入跨域内部依赖。 */
    public StrategyTemplateServiceImpl(StrategyTemplateMapper mapper, StrategyImplementationService implementations,
            StrategyTemplateCatalog catalog, ObjectMapper json, Clock clock, PlatformTransactionManager manager) {
        this.mapper = mapper;
        this.implementations = implementations;
        this.catalog = catalog;
        this.json = json;
        this.clock = clock;
        this.transaction = new TransactionTemplate(manager);
    }

    /** {@inheritDoc} */
    @Override
    public List<StrategyTemplateRegisterRequest> builtins() {
        List<StrategyTemplateRegisterRequest> result = new ArrayList<>();
        catalog.entries().forEach(item -> result.add(new StrategyTemplateRegisterRequest(
            item.path("templateCode").asText(), item.path("version").asText())));
        return result;
    }

    /** {@inheritDoc} */
    @Override
    public StrategyTemplateView register(StrategyTemplateRegisterRequest request) {
        JsonNode definition = catalog.require(request.templateCode(), request.version());
        StrategyTemplateCatalog.validate(definition);
        String code = definition.path("implementationCode").asText();
        String version = definition.path("implementationVersion").asText();
        // 必须先登记S-04，且新增引用每次显式检查SQL原字节，不用历史成功或浮动latest。
        StrategyImplementationView implementation = implementations.check(code, version);
        validateDefinition(definition, implementation);
        if (!available(implementation)) {
            throw new BusinessException(40001, "固定实现不可引用：制品、声明或精确依赖检查未通过");
        }
        return retain(definition, implementation);
    }

    /** The declaration supplies all executable metadata; callers can only name a fixed template identity. */
    @Override
    public StrategyTemplateView retainCandidate(String code, String version, String description, StrategyImplementationView implementation) {
        StrategyTemplateCatalog.identity(code, version);
        if (!Set.of("UPLOAD", "DEVELOPMENT").contains(implementation.source()) || !available(implementation)
                || description == null || description.length() > 1000) {
            throw new BusinessException(40001, "模板接入来源、检查或说明非法");
        }
        com.fasterxml.jackson.databind.node.ObjectNode definition = json.createObjectNode();
        definition.put("templateCode", code).put("version", version).put("name", implementation.name())
            .put("description", description).put("kind", implementation.kind()).put("source", implementation.source())
            .put("implementationCode", implementation.implementationCode())
            .put("implementationVersion", implementation.version()).put("implementationDigest", implementation.digest());
        definition.set("stage", json.valueToTree(implementation.stage()));
        definition.set("parameters", implementation.declaration().path("parameters"));
        com.fasterxml.jackson.databind.node.ObjectNode capabilities = definition.putObject("capabilities");
        for (String key : List.of("environments", "events", "assetTypes", "dataDependencies", "runtimeDependencies",
                "protocolVersion", "inputContract", "outputContract", "validator")) {
            capabilities.set(key, implementation.declaration().path(key));
        }
        return retain(definition, implementation);
    }

    /** No remote calls under these locks; outer admission joins this short local transaction. */
    private StrategyTemplateView retain(JsonNode definition, StrategyImplementationView implementation) {
        String code = implementation.implementationCode();
        String version = implementation.version();
        return transaction.execute(status -> {
            mapper.lockArtifactGate();
            LocalDateTime time = LocalDateTime.ofInstant(clock.instant(), ZoneId.of("Asia/Shanghai"))
                .truncatedTo(java.time.temporal.ChronoUnit.MICROS);
            mapper.lockIdentity(definition.path("templateCode").asText(), definition.path("kind").asText(), nullableStage(definition), time);
            mapper.assignSource(definition.path("templateCode").asText(), definition.path("source").asText());
            if (!definition.path("source").asText().equals(mapper.identitySource(definition.path("templateCode").asText()))) {
                throw new BusinessException(40901, "模板身份不能改变来源");
            }
            if (!(definition.path("kind").asText() + ":" + Objects.toString(nullableStage(definition), ""))
                    .equals(mapper.identity(definition.path("templateCode").asText()))) {
                throw new BusinessException(40901, "同一模板身份不能改变类型或所属阶段");
            }
            if (!implementation.digest().equals(mapper.lockImplementation(code, version))) {
                throw new BusinessException(40901, "固定实现引用在提交前不一致");
            }
            StrategyTemplateVersion candidate = entity(definition, time);
            StrategyTemplateVersion existing = find(definition.path("templateCode").asText(), definition.path("version").asText());
            if (existing != null) {
                if (!same(existing, candidate)) {
                    throw new BusinessException(40901, "同模板版本异内容，必须新增版本");
                }
                return view(existing);
            }
            mapper.insert(candidate);
            return view(candidate);
        });
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<StrategyTemplateView> page(String keyword, String kind, String stage, String source,
            String capability, int pageNo, int pageSize) {
        if (pageNo < 1 || pageSize < 1 || pageSize > 100 || keyword != null && keyword.length() > 100) {
            throw new BusinessException(40001, "分页或关键词超限");
        }
        filter(kind, Set.of("STAGE", "COMPLETE"));
        filter(stage, Set.of("SELECTION", "TIMING", "POSITION", "EXIT_RISK"));
        filter(source, Set.of("BUILTIN", "UPLOAD", "DEVELOPMENT"));
        QueryWrapper<StrategyTemplateVersion> query = new QueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            query.and(group -> group.like("name", keyword.trim()).or().like("template_code", keyword.trim()));
        }
        query.eq(kind != null && !kind.isBlank(), "kind", kind)
            .eq(stage != null && !stage.isBlank(), "stage", stage)
            .eq(source != null && !source.isBlank(), "source", source);
        if (capability != null && !capability.isBlank()) {
            String path;
            if (Set.of("STOCK", "INDEX").contains(capability)) {
                path = "assetTypes";
            } else if (Set.of("INDEPENDENT_PORTFOLIO", "DAILY_ACCOUNT", "HISTORICAL_BACKTEST").contains(capability)) {
                path = "environments";
            } else if (Set.of("DECISION", "EXIT_RISK").contains(capability)) {
                path = "events";
            } else {
                throw new BusinessException(40001, "未知模板能力");
            }
            query.apply("JSON_CONTAINS(capabilities_json, JSON_QUOTE({0}), '$." + path + "')", capability);
        }
        query.orderByAsc("template_code").orderByDesc("created_at", "id");
        Page<StrategyTemplateVersion> page = mapper.selectPage(new Page<>(pageNo, pageSize), query);
        return new PageResult<>(pageNo, pageSize, page.getTotal(), page.getRecords().stream().map(this::view).toList());
    }

    /** {@inheritDoc} */
    @Override
    public StrategyTemplateView get(String code, String version) {
        StrategyTemplateCatalog.identity(code, version);
        StrategyTemplateVersion original = find(code, version);
        if (original == null) {
            throw new BusinessException(40401, "模板固定版本不存在");
        }
        return view(original);
    }

    /** {@inheritDoc} */
    @Override
    public StrategyTemplateView check(String code, String version) {
        StrategyTemplateView original = get(code, version);
        implementations.check(original.implementationCode(), original.implementationVersion());
        return get(code, version);
    }

    /** 按固定复合身份读取，不推断最新版。 */
    private StrategyTemplateVersion find(String code, String version) {
        return mapper.selectOne(new QueryWrapper<StrategyTemplateVersion>().eq("template_code", code).eq("version", version));
    }

    /** 原定义与当前观测分开；依赖失效不影响快照可读。 */
    private StrategyTemplateView view(StrategyTemplateVersion row) {
        String availability = "UNAVAILABLE";
        String diagnostic = "固定实现不存在";
        try {
            StrategyImplementationView implementation = implementations.get(row.getImplementationCode(), row.getImplementationVersion());
            boolean matched = row.getImplementationDigest().equals(implementation.digest());
            availability = matched && available(implementation) ? "REFERENCEABLE" : "UNAVAILABLE";
            diagnostic = !matched ? "固定实现摘要不匹配" : available(implementation) ? "最近静态检查通过；尚无Runner或历史数据可运行证明"
                : "固定制品、声明或精确依赖不可用；请显式复查";
        } catch (BusinessException missing) {
            if (missing.getCode() != 40401) {
                throw missing;
            }
        }
        return new StrategyTemplateView(row.getTemplateCode(), row.getVersion(), row.getName(), row.getDescription(),
            row.getKind(), row.getStage(), row.getSource(), parse(row.getParametersJson()), parse(row.getCapabilitiesJson()),
            row.getImplementationCode(), row.getImplementationVersion(), row.getImplementationDigest(), availability,
            diagnostic, row.getCreatedAt());
    }

    /** 模板能力及参数必须等于实际固定声明，目录内容也要独立复核。 */
    private void validateDefinition(JsonNode definition, StrategyImplementationView implementation) {
        JsonNode declaration = implementation.declaration();
        boolean matched = definition.path("implementationDigest").asText().equals(implementation.digest())
            && definition.path("kind").asText().equals(implementation.kind())
            && Objects.equals(nullableStage(definition), implementation.stage())
            && definition.path("parameters").equals(declaration.path("parameters"));
        for (String key : Set.of("environments", "events", "assetTypes", "dataDependencies", "runtimeDependencies",
                "inputContract", "outputContract", "protocolVersion", "validator")) {
            matched &= definition.path("capabilities").path(key).equals(declaration.path(key));
        }
        if (!matched || !"BUILTIN".equals(implementation.source())) {
            throw new BusinessException(40001, "模板定义、阶段、能力或固定摘要与实现声明不符");
        }
    }

    /** 这里只判断最近静态检查，不宣称历史数据或Runner可用。 */
    private static boolean available(StrategyImplementationView implementation) {
        JsonNode check = implementation.latestCheck() == null ? implementation.registrationCheck() : implementation.latestCheck();
        return "PRESENT".equals(implementation.artifactStatus()) && check != null
            && "PASSED".equals(check.path("declarationStatus").asText())
            && "PRESENT".equals(check.path("artifactStatus").asText())
            && "SATISFIED".equals(check.path("dependencyStatus").asText());
    }

    /** 从受信已核验目录形成独立持久化快照。 */
    private StrategyTemplateVersion entity(JsonNode d, LocalDateTime time) {
        StrategyTemplateVersion row = new StrategyTemplateVersion();
        row.setId(IdGenerator.generate("STV"));
        row.setTemplateCode(d.path("templateCode").asText());
        row.setVersion(d.path("version").asText());
        row.setName(d.path("name").asText());
        row.setDescription(d.path("description").asText());
        row.setKind(d.path("kind").asText());
        row.setStage(nullableStage(d));
        row.setSource(d.path("source").asText());
        row.setParametersJson(d.path("parameters").toString());
        row.setCapabilitiesJson(d.path("capabilities").toString());
        row.setImplementationCode(d.path("implementationCode").asText());
        row.setImplementationVersion(d.path("implementationVersion").asText());
        row.setImplementationDigest(d.path("implementationDigest").asText());
        row.setCreatedAt(time);
        return row;
    }

    /** JSON按结构比较，幂等不依赖对象字段排列或生成id。 */
    private boolean same(StrategyTemplateVersion a, StrategyTemplateVersion b) {
        return Objects.equals(a.getName(), b.getName()) && Objects.equals(a.getDescription(), b.getDescription())
            && Objects.equals(a.getKind(), b.getKind()) && Objects.equals(a.getStage(), b.getStage())
            && Objects.equals(a.getSource(), b.getSource()) && parse(a.getParametersJson()).equals(parse(b.getParametersJson()))
            && parse(a.getCapabilitiesJson()).equals(parse(b.getCapabilitiesJson()))
            && Objects.equals(a.getImplementationCode(), b.getImplementationCode())
            && Objects.equals(a.getImplementationVersion(), b.getImplementationVersion())
            && Objects.equals(a.getImplementationDigest(), b.getImplementationDigest());
    }

    /** 完整型必须保留显式null阶段。 */
    private static String nullableStage(JsonNode node) {
        return node.path("stage").isNull() ? null : node.path("stage").asText();
    }

    /** 空筛选可省略，非空筛选必须使用所属枚举。 */
    private static void filter(String value, Set<String> allowed) {
        if (value != null && !value.isBlank() && !allowed.contains(value)) {
            throw new BusinessException(40001, "未知模板筛选值");
        }
    }

    /** 持久化快照损坏是显式服务错误，不用当前目录补齐。 */
    private JsonNode parse(String value) {
        try {
            return json.readTree(value);
        } catch (java.io.IOException invalid) {
            throw new IllegalStateException("固定模板快照不可读", invalid);
        }
    }
}
