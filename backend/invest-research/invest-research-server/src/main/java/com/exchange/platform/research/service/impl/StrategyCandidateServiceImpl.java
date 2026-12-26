package com.exchange.platform.research.service.impl;

import com.exchange.platform.research.service.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.data.client.StrategyCandidateClient;
import com.exchange.platform.data.client.dto.StrategyCandidateInspection;
import com.exchange.platform.research.mapper.StrategyCandidateCheckMapper;
import com.exchange.platform.research.service.support.StrategyDeclarationRules;
import com.exchange.platform.research.service.support.StrategyDraftRules;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** S-04 observation-only candidate checks; no implementation/template/version/asset writes. */
@Service
public class StrategyCandidateServiceImpl implements StrategyCandidateService {
    private final StrategyCandidateClient python;
    private final StrategyCandidateCheckMapper mapper;
    private final ObjectMapper json;
    private final Clock clock;
    private final String capability;
    private final boolean enabled;
    private final com.exchange.platform.research.service.support.StrategyArtifactOperations operations;

    /** A dedicated deployment capability is scoped to checking and development resource access. */
    public StrategyCandidateServiceImpl(StrategyCandidateClient python, StrategyCandidateCheckMapper mapper, ObjectMapper json,
            Clock clock, @Value("${strategy.check.key:}") String capability,
            @Value("${strategy.check.enabled:false}") boolean enabled,
            com.exchange.platform.research.service.support.StrategyArtifactOperations operations) {
        this.operations = operations;
        this.python = python;
        this.mapper = mapper;
        this.json = json.copy().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
        this.clock = clock;
        this.capability = capability;
        this.enabled = enabled;
    }

    /** Defaults are closed; a caller-supplied owner or an internal route name cannot authorize access. */
    public void authorize(String supplied) {
        if (!enabled || capability.length() < 32 || capability.length() > 128) {
            throw new BusinessException(50301, "候选检查未启用");
        }
        if (supplied == null || !MessageDigest.isEqual(capability.getBytes(StandardCharsets.UTF_8),
                supplied.getBytes(StandardCharsets.UTF_8))) {
            throw new BusinessException(40301, "检查调用未授权");
        }
    }

    /** Validate bounded input before HTTP, then independently verify and retain a source-free observation. */
    public JsonNode inspect(byte[] body) {
        JsonNode input;
        try {
            input = json.readTree(body);
        } catch (Exception invalid) {
            throw new BusinessException(40001, "候选检查JSON非法");
        }
        if (input == null || !input.isObject() || !StrategyDeclarationRules.keys(input).equals(
                Set.of("implementationCode", "version", "sourceBase64", "expectedDigest", "values"))
                || !input.path("implementationCode").isTextual() || !input.path("version").isTextual()
                || !input.path("sourceBase64").isTextual() || !input.path("expectedDigest").isTextual()
                || !input.path("values").isObject()
                || !input.path("implementationCode").asText().matches("[a-z][a-z0-9-]{0,63}")
                || !input.path("version").asText().matches("[0-9]{1,4}\\.[0-9]{1,4}\\.[0-9]{1,4}")
                || !input.path("expectedDigest").asText().matches("[a-f0-9]{64}")
                || input.path("sourceBase64").asText().length() > 174764) {
            throw new BusinessException(40001, "候选检查协议非法");
        }
        byte[] source;
        try {
            source = Base64.getDecoder().decode(input.path("sourceBase64").asText());
            if (source.length == 0 || source.length > 131072 || !HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(source)).equals(input.path("expectedDigest").asText())) {
                throw new IllegalArgumentException();
            }
        } catch (Exception invalid) {
            throw new BusinessException(40001, "候选源码编码、大小或摘要非法");
        }
        StrategyCandidateInspection request = new StrategyCandidateInspection(1,
            UUID.randomUUID().toString().replace("-", ""), input.path("implementationCode").asText(),
            input.path("version").asText(), input.path("sourceBase64").asText(),
            input.path("expectedDigest").asText(), input.path("values"));
        ObjectNode summary;
        String operation = operations.begin(java.util.List.of(request.expectedDigest()));
        try {
            JsonNode response = python.inspectStrategyCandidate(capability, request);
            operations.completed(operation);
            verify(response, request);
            summary = json.createObjectNode();
            for (String field : java.util.List.of("schemaVersion", "checkerVersion", "checkId", "implementationCode",
                    "version", "digest", "status", "declaration", "environment", "diagnostics", "usage")) {
                if (response.has(field)) {
                    summary.set(field, response.get(field));
                }
            }
            // State, sample output and parameter values are transient. Keep declaration and bounded metadata only.
            summary.remove(java.util.List.of("sampleResult", "effectiveParameters"));
        } catch (Exception failure) {
            summary = json.createObjectNode();
            summary.put("schemaVersion", 1);
            summary.put("checkerVersion", "strategy-candidate-check-v1");
            summary.put("checkId", request.checkId());
            summary.put("implementationCode", request.implementationCode());
            summary.put("version", request.version());
            summary.put("digest", request.expectedDigest());
            summary.put("status", "FAILED");
            summary.putArray("diagnostics").addObject().put("code", "CHECK_RESPONSE_UNAVAILABLE")
                .put("path", "inspection").put("message", "受限检查不可用或响应复核失败");
        }
        summary.put("checkScope", "CANDIDATE");
        summary.put("checkedAt", LocalDateTime.now(clock.withZone(ZoneId.of("Asia/Shanghai"))).toString());
        mapper.record(request.checkId(), request.implementationCode(), request.version(), request.expectedDigest(),
            summary.toString(), LocalDateTime.now(clock.withZone(ZoneId.of("Asia/Shanghai"))));
        return summary;
    }

    /** Identity, fixed policy and declaration/effective parameters are checked independently of Python success. */
    private void verify(JsonNode result, StrategyCandidateInspection request) {
        if (result == null || !result.isObject() || result.toString().length() > 65536
                || !result.path("schemaVersion").isIntegralNumber() || result.path("schemaVersion").asInt() != 1
                || !"strategy-candidate-check-v1".equals(result.path("checkerVersion").asText())
                || !request.checkId().equals(result.path("checkId").asText())
                || !request.implementationCode().equals(result.path("implementationCode").asText())
                || !request.version().equals(result.path("version").asText())
                || !request.expectedDigest().equals(result.path("digest").asText())
                || !Set.of("PASSED", "FAILED").contains(result.path("status").asText())
                || !result.path("diagnostics").isArray() || result.path("diagnostics").size() > 4
                || !"bwrap-check-v1".equals(result.path("environment").path("profile").asText())
                || !result.path("environment").path("runtimeDigest").asText().matches("[a-f0-9]{64}")
                || !"3.11.15".equals(result.path("environment").path("pythonVersion").asText())
                || !"1.0.0".equals(result.path("environment").path("sdkVersion").asText())) {
            throw new IllegalArgumentException("候选响应身份或环境不匹配");
        }
        JsonNode limits = result.path("environment").path("limits");
        java.util.Map<String, Integer> expectedLimits = java.util.Map.ofEntries(
            java.util.Map.entry("sourceBytes", 131072), java.util.Map.entry("inputBytes", 196608),
            java.util.Map.entry("outputBytes", 65536), java.util.Map.entry("cpuSeconds", 2),
            java.util.Map.entry("addressSpaceBytes", 268435456), java.util.Map.entry("wallSeconds", 5),
            java.util.Map.entry("openFiles", 32), java.util.Map.entry("processes", 1),
            java.util.Map.entry("temporaryWriteBytes", 0), java.util.Map.entry("concurrency", 1));
        if (!limits.isObject() || !StrategyDeclarationRules.keys(limits).equals(expectedLimits.keySet())) {
            throw new IllegalArgumentException("隔离限额缺失");
        }
        for (java.util.Map.Entry<String, Integer> entry : expectedLimits.entrySet()) {
            if (!limits.path(entry.getKey()).isIntegralNumber() || limits.path(entry.getKey()).asInt() != entry.getValue()) {
                throw new IllegalArgumentException("隔离限额不匹配");
            }
        }
        for (JsonNode diagnostic : result.path("diagnostics")) {
            if (!diagnostic.isObject() || !StrategyDeclarationRules.keys(diagnostic).equals(Set.of("code", "path", "message"))
                    || !diagnostic.path("code").asText().matches("[A-Z_]{1,64}")
                    || !(Set.of("contract", "isolation", "trial").contains(diagnostic.path("path").asText())
                        || diagnostic.path("path").asText().matches("source\\.line\\.[0-9]{1,6}"))
                    || !diagnostic.path("message").isTextual() || diagnostic.path("message").asText().length() > 100) {
                throw new IllegalArgumentException("诊断协议非法");
            }
        }
        if ("PASSED".equals(result.path("status").asText())) {
            StrategyDeclarationRules.validateCandidate(result.path("declaration"), request.implementationCode(), request.version());
            if (!result.path("diagnostics").isEmpty() || !StrategyDraftRules.complete(request.values(),
                    result.path("declaration").path("parameters"), "isolated-python-v1").equals(result.path("effectiveParameters"))
                    || !result.path("sampleResult").isObject() || !result.path("sampleResult").path("state").isObject()) {
                throw new IllegalArgumentException("候选结果未通过独立复核");
            }
            verifySample(result.path("sampleResult"), result.path("declaration"));
        } else if (result.path("diagnostics").isEmpty()) {
            throw new IllegalArgumentException("失败缺少诊断");
        }
    }

    /** Base output checks run outside the candidate OS process and are repeated at the Java boundary. */
    private void verifySample(JsonNode sample, JsonNode declaration) {
        boundedJson(sample, 0);
        if (!StrategyDeclarationRules.keys(sample).equals(Set.of("output", "state", "evidence"))) {
            throw new IllegalArgumentException("样例结果字段非法");
        }
        JsonNode output = sample.path("output");
        String stage = declaration.path("stage").asText("COMPLETE");
        if (!output.isObject()) {
            throw new IllegalArgumentException("样例输出不是对象");
        }
        if (stage.equals("SELECTION") || stage.equals("EXIT_RISK")) {
            String list = stage.equals("SELECTION") ? "candidates" : "exitAssets";
            Set<String> fields = stage.equals("SELECTION") ? Set.of(list) : Set.of(list, "buyAllowed");
            if (!StrategyDeclarationRules.keys(output).equals(fields) || !output.path(list).isArray()
                    || stage.equals("EXIT_RISK") && !output.path("buyAllowed").isBoolean()) {
                throw new IllegalArgumentException("标的/退出输出协议非法");
            }
            Set<String> seen = new java.util.HashSet<>();
            for (JsonNode asset : output.path(list)) {
                if (!asset.isTextual() || !Set.of("000001.SZ", "600000.SH").contains(asset.asText()) || !seen.add(asset.asText())) {
                    throw new IllegalArgumentException("输出标的越界");
                }
            }
        } else if (stage.equals("TIMING")) {
            if (!StrategyDeclarationRules.keys(output).equals(Set.of("entryAllowed")) || !output.path("entryAllowed").isBoolean()) {
                throw new IllegalArgumentException("择时输出协议非法");
            }
        } else {
            if (!StrategyDeclarationRules.keys(output).equals(stage.equals("COMPLETE") ? Set.of("weights", "cashWeight") : Set.of("weights"))
                    || !output.path("weights").isObject()) {
                throw new IllegalArgumentException("权重输出协议非法");
            }
            java.math.BigDecimal total = java.math.BigDecimal.ZERO;
            java.util.Iterator<java.util.Map.Entry<String, JsonNode>> weights = output.path("weights").fields();
            while (weights.hasNext()) {
                java.util.Map.Entry<String, JsonNode> entry = weights.next();
                if (!Set.of("000001.SZ", "600000.SH").contains(entry.getKey())) {
                    throw new IllegalArgumentException("权重标的越界");
                }
                total = total.add(weight(entry.getValue()));
            }
            if (total.compareTo(java.math.BigDecimal.ONE) > 0 || stage.equals("COMPLETE")
                    && total.add(weight(output.path("cashWeight"))).compareTo(java.math.BigDecimal.ONE) != 0) {
                throw new IllegalArgumentException("权重合计非法");
            }
        }
    }

    /** Exact finite nonnegative weight text never passes through binary floating point. */
    private java.math.BigDecimal weight(JsonNode value) {
        if (!value.isTextual() || value.asText().length() > 128
                || !value.asText().matches("-?(?:0|[1-9][0-9]*)(?:\\.[0-9]{1,18})?")) {
            throw new IllegalArgumentException("权重必须为精确文本");
        }
        java.math.BigDecimal result = new java.math.BigDecimal(value.asText());
        if (result.signum() < 0 || result.compareTo(java.math.BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException("权重超过1");
        }
        return result;
    }

    /** Evidence and state are bounded JSON only, without arbitrary objects, floats or executable bytes. */
    private void boundedJson(JsonNode value, int depth) {
        if (depth > 8 || value.isObject() && value.size() > 64 || value.isArray() && value.size() > 1000
                || value.isFloatingPointNumber() || value.isTextual() && value.asText().length() > 2000
                || value.isIntegralNumber() && value.bigIntegerValue().abs().compareTo(java.math.BigInteger.valueOf(9007199254740991L)) > 0) {
            throw new IllegalArgumentException("JSON结构或值超限");
        }
        if (value.isObject() || value.isArray()) {
            for (JsonNode child : value) {
                boundedJson(child, depth + 1);
            }
        }
    }

    /** Reading an original observation never invokes Python or rechecks the source. */
    public JsonNode original(String id) {
        if (!id.matches("[a-f0-9]{32}")) {
            throw new BusinessException(40001, "检查身份非法");
        }
        String stored = mapper.original(id);
        if (stored == null) {
            throw new BusinessException(40401, "检查记录不存在");
        }
        try {
            return json.readTree(stored);
        } catch (Exception invalid) {
            throw new BusinessException(50001, "检查记录不可读取");
        }
    }

    /** Fixed resource names only; Python also verifies the same scoped capability. */
    public byte[] developmentResource(String kind) {
        if (!Set.of("SELECTION", "TIMING", "POSITION", "EXIT_RISK", "COMPLETE").contains(kind)) {
            throw new BusinessException(40001, "未知开发骨架");
        }
        try {
            byte[] content = python.getStrategyDevelopmentResource(capability, kind);
            if (content == null || content.length == 0 || content.length > 65536) {
                throw new IllegalArgumentException();
            }
            return content;
        } catch (Exception unavailable) {
            throw new BusinessException(50201, "开发资源暂不可用");
        }
    }
}
