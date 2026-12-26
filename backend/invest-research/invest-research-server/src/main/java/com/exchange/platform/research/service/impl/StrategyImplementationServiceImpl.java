package com.exchange.platform.research.service.impl;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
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
import com.exchange.platform.data.client.DataServiceClient;
import com.exchange.platform.data.client.dto.StrategyImplementationInspection;
import com.exchange.platform.data.client.dto.StrategyImplementationInspectionResult;
import com.exchange.platform.research.api.request.StrategyImplementationRegisterRequest;
import com.exchange.platform.research.api.response.StrategyImplementationView;
import com.exchange.platform.research.entity.StrategyImplementationVersion;
import com.exchange.platform.research.mapper.StrategyImplementationMapper;
import com.exchange.platform.research.service.StrategyImplementationService;
import com.exchange.platform.research.service.support.StrategyDeclarationRules;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** S登记事务拥有字节及元数据；远程静态检查在锁外完成，不执行策略。 */
@Service
public class StrategyImplementationServiceImpl implements StrategyImplementationService {
    private final StrategyImplementationMapper mapper;
    private final DataServiceClient python;
    private final ObjectMapper json;
    private final Clock clock;
    private final com.exchange.platform.research.service.support.StrategyCustomChecks custom;
    private final TransactionTemplate transaction;

    /** 复用既有数据源事务及HTTP适配，不引入通用制品基础设施。 */
    public StrategyImplementationServiceImpl(StrategyImplementationMapper mapper, DataServiceClient python,
            ObjectMapper json, Clock clock, PlatformTransactionManager transactions,
            com.exchange.platform.research.service.support.StrategyCustomChecks custom) {
        this.custom = custom;
        this.mapper = mapper;
        this.python = python;
        this.json = json.copy().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactions);
    }

    /** {@inheritDoc} */
    @Override
    public List<StrategyImplementationRegisterRequest> builtins() {
        try {
            List<com.exchange.platform.data.client.dto.StrategyImplementationBuiltin> catalog = python.getStrategyBuiltins();
            if (catalog == null || catalog.size() > 1000) {
                throw new IllegalArgumentException("目录响应非法");
            }
            return catalog.stream().map(item -> {
                identity(item.implementationCode(), item.version());
                return new StrategyImplementationRegisterRequest(item.implementationCode(), item.version());
            }).toList();
        } catch (RuntimeException failure) {
            throw new BusinessException(50201, "受信内置目录暂不可用");
        }
    }

    /** {@inheritDoc} */
    @Override
    public StrategyImplementationView register(StrategyImplementationRegisterRequest request) {
        identity(request.implementationCode(), request.version());
        StrategyImplementationInspectionResult result = inspect(new StrategyImplementationInspection(
            1, request.implementationCode(), request.version(), null, null));
        JsonNode check = summary(result);
        // 自动提交的独立检查记录先持久化；失败不会留下可用版本或半条字节关联。
        record(request.implementationCode(), request.version(), check);
        if (!passed(result)) {
            boolean serviceFailure = result.diagnostics().stream().anyMatch(item ->
                Set.of("CHECK_SERVICE_UNAVAILABLE", "RESPONSE_MISMATCH").contains(item.code()));
            throw new BusinessException(serviceFailure ? 50201 : 40001, diagnostic(result));
        }
        byte[] bytes = decode(result.artifactBase64());
        return transaction.execute(status -> {
            mapper.lockArtifactGate();
            LocalDateTime time = now();
            JsonNode declaration = result.declaration();
            String kind = declaration.path("kind").asText();
            String stage = declaration.path("stage").isNull() ? null : declaration.path("stage").asText();
            mapper.lockIdentity(request.implementationCode(), kind, stage, time);
            String previousSource = mapper.identitySource(request.implementationCode());
            if (previousSource != null && !"BUILTIN".equals(previousSource)) {
                throw new BusinessException(40901, "同一实现身份不能改变来源");
            }
            if (!(kind + ":" + Objects.toString(stage, "")).equals(mapper.identity(request.implementationCode()))) {
                throw new BusinessException(40901, "同一实现身份不能改变类型或阶段");
            }
            StrategyImplementationVersion existing = find(request.implementationCode(), request.version());
            if (existing != null) {
                if (mapper.cleaned(existing.getDigest()) != 0) {
                    throw new BusinessException(40901, "ARTIFACT_CLEANED：原版本代码已清理");
                }
                if (!"BUILTIN".equals(existing.getSource()) || !existing.getDigest().equals(result.digest()) || !parse(existing.getDeclarationJson()).equals(declaration)) {
                    throw new BusinessException(40901, "同版本异内容，必须创建新版本");
                }
                return view(existing);
            }
            if (mapper.cleaned(result.digest()) != 0) {
                throw new BusinessException(40901, "ARTIFACT_CLEANED：禁止恢复已清理摘要");
            }
            mapper.retain(result.digest(), bytes, time);
            if (!Arrays.equals(bytes, content(result.digest()))) {
                throw new BusinessException(40901, "保留制品内容不符，拒绝关联");
            }
            StrategyImplementationVersion version = new StrategyImplementationVersion();
            version.setId(IdGenerator.generate("SIV"));
            version.setImplementationCode(request.implementationCode());
            version.setVersion(request.version());
            version.setName(declaration.path("name").asText());
            version.setSource("BUILTIN");
            version.setKind(kind);
            version.setStage(stage);
            version.setDigest(result.digest());
            version.setDeclarationJson(declaration.toString());
            version.setRegistrationCheckJson(check.toString());
            version.setCreatedAt(time);
            mapper.insert(version);
            return view(version);
        });
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<StrategyImplementationView> page(String keyword, String kind, String stage, String source,
            int pageNo, int pageSize) {
        if (pageNo < 1 || pageSize < 1 || pageSize > 100 || keyword != null && keyword.length() > 100) {
            throw new BusinessException(40001, "分页或关键词超限");
        }
        filter(kind, Set.of("STAGE", "COMPLETE"));
        filter(stage, Set.of("SELECTION", "TIMING", "POSITION", "EXIT_RISK"));
        filter(source, Set.of("BUILTIN", "UPLOAD", "DEVELOPMENT"));
        QueryWrapper<StrategyImplementationVersion> query = new QueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            query.and(group -> group.like("name", keyword.trim()).or().like("implementation_code", keyword.trim()));
        }
        query.eq(kind != null && !kind.isBlank(), "kind", kind)
            .eq(stage != null && !stage.isBlank(), "stage", stage)
            .eq(source != null && !source.isBlank(), "source", source)
            .orderByAsc("implementation_code").orderByDesc("created_at", "id");
        Page<StrategyImplementationVersion> page = mapper.selectPage(new Page<>(pageNo, pageSize), query);
        return new PageResult<>(pageNo, pageSize, page.getTotal(), page.getRecords().stream().map(this::view).toList());
    }

    /** {@inheritDoc} */
    @Override
    public StrategyImplementationView get(String code, String version) {
        return view(require(code, version));
    }

    /** {@inheritDoc} */
    @Override
    public StrategyImplementationView check(String code, String version) {
        StrategyImplementationVersion original = require(code, version);
        byte[] bytes = content(original.getDigest());
        if (mapper.cleaned(original.getDigest()) != 0) {
            throw new BusinessException(40901, "ARTIFACT_CLEANED：代码已清理，不能复查或执行");
        }
        String artifact = artifactStatus(bytes, original.getDigest());
        StrategyImplementationInspectionResult result;
        if (!artifact.equals("PRESENT")) {
            result = failure(code, version, artifact, artifact, "artifact", "固定制品缺失或内容不符");
        } else if (!"BUILTIN".equals(original.getSource())) {
            JsonNode checked = custom.inspect(code, version, bytes, original.getDigest(), parse(original.getRegistrationCheckJson()).path("sampleValues"));
            JsonNode observation = custom.observation(checked);
            if ("PASSED".equals(checked.path("status").asText())
                    && !parse(original.getDeclarationJson()).equals(checked.path("declaration"))) {
                throw new BusinessException(40001, "原声明与受限复查不一致");
            }
            record(code, version, observation);
            return view(original);
        } else {
            result = inspect(new StrategyImplementationInspection(1, code, version,
                Base64.getEncoder().encodeToString(bytes), original.getDigest()));
            if (result.declaration() != null && !result.declaration().isNull() && !parse(original.getDeclarationJson()).equals(result.declaration())) {
                result = failure(code, version, "PRESENT", "RESPONSE_MISMATCH", "declaration", "检查响应与固定定义不符");
            }
        }
        record(code, version, summary(result));
        return view(original);
    }

    /** Internal immutable persistence; admission owns the enclosing implementation/template transaction. */
    @Override
    public StrategyImplementationView retainCandidate(String code, String version, byte[] bytes, JsonNode check, JsonNode sampleValues, String source) {
        identity(code, version);
        if (!Set.of("UPLOAD", "DEVELOPMENT").contains(source)) {
            throw new BusinessException(40001, "未知受控接入来源");
        }
        StrategyDeclarationRules.validateCandidate(check.path("declaration"), code, version);
        return transaction.execute(status -> {
            mapper.lockArtifactGate();
            JsonNode declaration = check.path("declaration");
            String kind = declaration.path("kind").asText();
            String stage = declaration.path("stage").isNull() ? null : declaration.path("stage").asText();
            LocalDateTime time = now();
            mapper.lockIdentity(code, kind, stage, time);
            // Establish any consistent read only after acquiring the identity lock: a waiter must see the winner.
            custom.verify(code, version, bytes, check);
            String previousSource = mapper.identitySource(code);
            if (!(kind + ":" + Objects.toString(stage, "")).equals(mapper.identity(code))
                    || previousSource != null && !source.equals(previousSource)) {
                throw new BusinessException(40901, "实现身份不能改变来源、类型或阶段");
            }
            record(code, version, custom.observation(check));
            StrategyImplementationVersion existing = find(code, version);
            if (existing != null) {
                if (!source.equals(existing.getSource()) || !existing.getDigest().equals(check.path("digest").asText())
                        || !parse(existing.getDeclarationJson()).equals(declaration)
                        || !Arrays.equals(bytes, content(existing.getDigest()))) {
                    throw new BusinessException(40901, "同版本异内容或原字节缺失，必须创建新版本");
                }
                return view(existing);
            }
            String digest = check.path("digest").asText();
            if (mapper.cleaned(digest) != 0) {
                throw new BusinessException(40901, "ARTIFACT_CLEANED：禁止恢复已清理摘要");
            }
            mapper.retain(digest, bytes, time);
            if (!Arrays.equals(bytes, content(digest))) {
                throw new BusinessException(40901, "保留制品内容不符");
            }
            StrategyImplementationVersion row = new StrategyImplementationVersion();
            row.setId(IdGenerator.generate("SIV"));
            row.setImplementationCode(code);
            row.setVersion(version);
            row.setName(declaration.path("name").asText());
            row.setSource(source);
            row.setKind(kind);
            row.setStage(stage);
            row.setDigest(digest);
            row.setDeclarationJson(declaration.toString());
            ObjectNode registration = (ObjectNode) custom.observation(check);
            registration.set("sampleValues", sampleValues.deepCopy());
            row.setRegistrationCheckJson(registration.toString());
            row.setCreatedAt(time);
            mapper.insert(row);
            return view(row);
        });
    }

    /** Original reads stay available when Python or its execution capability is unavailable. */
    @Override
    public byte[] originalContent(String code, String version) {
        StrategyImplementationVersion row = require(code, version);
        if (mapper.cleaned(row.getDigest()) != 0) {
            throw new BusinessException(40901, "ARTIFACT_CLEANED：原代码已清理，定义和结果仍保留");
        }
        byte[] bytes = content(row.getDigest());
        if (!"PRESENT".equals(artifactStatus(bytes, row.getDigest()))) {
            throw new BusinessException(40001, "原制品缺失或内容不符");
        }
        return bytes;
    }

    /** 网络、错误协议和错配均保存受控诊断；不将旧成功当实时成功。 */
    private StrategyImplementationInspectionResult inspect(StrategyImplementationInspection request) {
        try {
            StrategyImplementationInspectionResult result = python.inspectStrategyImplementation(request);
            if (result == null || result.schemaVersion() != 1 || !"strategy-inspector-v1".equals(result.checkerVersion())
                    || !request.implementationCode().equals(result.implementationCode()) || !request.version().equals(result.version())
                    || !Set.of("PASSED", "FAILED", "NOT_CHECKED").contains(Objects.toString(result.declarationStatus(), ""))
                    || !Set.of("PRESENT", "MISSING", "DIGEST_MISMATCH").contains(Objects.toString(result.artifactStatus(), ""))
                    || !Set.of("SATISFIED", "MISSING", "INCOMPATIBLE", "NOT_CHECKED").contains(Objects.toString(result.dependencyStatus(), ""))
                    || result.diagnostics() == null || result.diagnostics().size() > 100) {
                throw new IllegalArgumentException("检查响应身份或状态错配");
            }
            if (result.artifactBase64() != null) {
                byte[] bytes = decode(result.artifactBase64());
                if (!digest(bytes).equals(result.digest()) || request.expectedDigest() != null && !request.expectedDigest().equals(result.digest())) {
                    throw new IllegalArgumentException("检查响应内容错配");
                }
                if ("PASSED".equals(result.declarationStatus())) {
                    JsonNode bundle = json.readTree(bytes);
                    if (!bundle.isObject() || !(StrategyDeclarationRules.keys(bundle).equals(Set.of("declaration", "configurationChecker"))
                            || StrategyDeclarationRules.keys(bundle).equals(Set.of("declaration", "configurationChecker", "execution")))
                            || !bundle.path("configurationChecker").isTextual() || bundle.path("configurationChecker").asText().isBlank()) {
                        throw new IllegalArgumentException("原制品束协议非法");
                    }
                    if (bundle.has("execution") && (!bundle.path("execution").isObject()
                            || !StrategyDeclarationRules.keys(bundle.path("execution")).equals(
                                Set.of("protocolVersion", "algorithm", "algorithmSource", "runtimeSources"))
                            || !"strategy-runner-v1".equals(bundle.path("execution").path("protocolVersion").asText())
                            || !bundle.path("execution").path("algorithmSource").isTextual())) {
                        throw new IllegalArgumentException("原制品执行内容协议非法");
                    }
                    if (result.declaration() == null || !result.declaration().equals(bundle.path("declaration"))) {
                        throw new IllegalArgumentException("检查响应声明与原字节错配");
                    }
                }
            }
            if ("PASSED".equals(result.declarationStatus())) {
                StrategyDeclarationRules.validate(result.declaration(), request.implementationCode(), request.version());
                if (result.artifactBase64() == null || !"PRESENT".equals(result.artifactStatus())
                        || !StrategyDeclarationRules.PROTOCOL.equals(result.declaration().path("protocolVersion").asText())
                            && "SATISFIED".equals(result.dependencyStatus())) {
                    throw new IllegalArgumentException("缺少原字节或不兼容协议冒报通过");
                }
            }
            if (passed(result) && !result.diagnostics().isEmpty()) {
                throw new IllegalArgumentException("成功与诊断冲突");
            }
            return result;
        } catch (feign.FeignException failure) {
            return failure(request.implementationCode(), request.version(), request.expectedDigest() == null ? "MISSING" : "PRESENT",
                "CHECK_SERVICE_UNAVAILABLE", "inspection", "声明检查服务暂不可用");
        } catch (Exception failure) {
            return failure(request.implementationCode(), request.version(), request.expectedDigest() == null ? "MISSING" : "PRESENT",
                "RESPONSE_MISMATCH", "inspection", "声明检查响应校验失败");
        }
    }

    /** 明确且受控的错误记录，不复制远程异常或本机路径。 */
    private StrategyImplementationInspectionResult failure(String code, String version, String artifact,
            String diagnostic, String path, String message) {
        return new StrategyImplementationInspectionResult(1, "strategy-inspector-v1", code, version, null, null,
            null, "NOT_CHECKED", artifact, "NOT_CHECKED",
            List.of(new StrategyImplementationInspectionResult.Diagnostic(diagnostic, path, message)));
    }

    /** 不持久化重复的大字节响应；每份观测都有上海检查时间。 */
    private JsonNode summary(StrategyImplementationInspectionResult result) {
        ObjectNode summary = json.valueToTree(result);
        summary.remove(List.of("artifactBase64", "declaration"));
        summary.put("artifactFormat", "BUILTIN_BUNDLE_V1");
        summary.put("checkedAt", now().toString());
        summary.put("executionStatus", "NOT_INTEGRATED");
        return summary;
    }

    /** 检查记录在登记事务外新增，SQL失败由调用层显式失败。 */
    private void record(String code, String version, JsonNode check) {
        mapper.recordCheck(code, version, check.toString(), now());
    }

    /** 三项检查同时通过也只表示静态准入，不表示可运行。 */
    private boolean passed(StrategyImplementationInspectionResult result) {
        return "PASSED".equals(result.declarationStatus()) && "PRESENT".equals(result.artifactStatus())
            && "SATISFIED".equals(result.dependencyStatus());
    }

    /** 字段诊断随登记拒绝返回，完整原记录保留在检查表。 */
    private String diagnostic(StrategyImplementationInspectionResult result) {
        if (result.diagnostics().isEmpty()) {
            return "实现静态检查未通过";
        }
        StrategyImplementationInspectionResult.Diagnostic reason = result.diagnostics().get(0);
        return reason.code() + " / " + reason.path() + "：" + reason.message();
    }

    /** 原定义查询与实时网络完全分离，只做本地字节完整性判断。 */
    private StrategyImplementationView view(StrategyImplementationVersion version) {
        return new StrategyImplementationView(version.getImplementationCode(), version.getVersion(), version.getName(),
            version.getSource(), version.getKind(), version.getStage(), version.getDigest(), parse(version.getDeclarationJson()),
            "REGISTERED", mapper.cleaned(version.getDigest()) != 0 ? "CLEANED" : artifactStatus(content(version.getDigest()), version.getDigest()), "NOT_INTEGRATED",
            parse(version.getRegistrationCheckJson()), parse(mapper.latestCheck(version.getImplementationCode(), version.getVersion(), version.getDigest())), version.getCreatedAt());
    }

    /** 严格固定身份，不接受浮动latest或客户端路径。 */
    private void identity(String code, String version) {
        if (code == null || !code.matches("[a-z][a-z0-9-]{0,63}") || version == null
                || !version.matches("[0-9]{1,4}\\.[0-9]{1,4}\\.[0-9]{1,4}")) {
            throw new BusinessException(40001, "必须提供合法实现编码及固定三段版本");
        }
    }

    /** 目录筛选同样拒绝未知枚举。 */
    private void filter(String value, Set<String> allowed) {
        if (value != null && !value.isBlank() && !allowed.contains(value)) {
            throw new BusinessException(40001, "未知实现筛选条件");
        }
    }

    /** 查询唯一键，不退回最新版本。 */
    private StrategyImplementationVersion find(String code, String version) {
        return mapper.selectOne(new QueryWrapper<StrategyImplementationVersion>().eq("implementation_code", code).eq("version", version));
    }

    /** 原元数据不存在时明确拒绝。 */
    private StrategyImplementationVersion require(String code, String version) {
        identity(code, version);
        StrategyImplementationVersion found = find(code, version);
        if (found == null) {
            throw new BusinessException(40401, "固定实现版本不存在");
        }
        return found;
    }

    /** 内部原JSON解析失败不伪造为空成功。 */
    private JsonNode parse(String value) {
        try {
            return value == null ? json.nullNode() : json.readTree(value);
        } catch (Exception failure) {
            throw new BusinessException(50001, "固定实现记录不可读取");
        }
    }

    /** 先限制Base64长度，再分配有界原字节。 */
    private byte[] decode(String value) {
        if (value == null || value.length() > 174764) {
            throw new IllegalArgumentException("制品大小超限");
        }
        byte[] bytes = Base64.getDecoder().decode(value);
        if (bytes.length == 0 || bytes.length > 131072) {
            throw new IllegalArgumentException("制品大小超限");
        }
        return bytes;
    }

    /** 内容摘要只用来验证固定原字节身份。 */
    private String digest(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException("缺少标准SHA-256提供者", failure);
        }
    }

    /** 原元数据仍可读，缺失/损坏不能自动修复或替换。 */
    private String artifactStatus(byte[] bytes, String expected) {
        return bytes == null ? "MISSING" : digest(bytes).equals(expected) ? "PRESENT" : "DIGEST_MISMATCH";
    }

    /** 查询不到制品时保留明确缺失，与空字节损坏区分。 */
    private byte[] content(String digest) {
        com.exchange.platform.research.entity.StrategyArtifact artifact = mapper.content(digest);
        return artifact == null ? null : artifact.getContent();
    }

    /** 新S契约所有记录按上海本地无偏移时间交换。 */
    private LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneId.of("Asia/Shanghai"))
            .truncatedTo(java.time.temporal.ChronoUnit.MICROS);
    }
}
