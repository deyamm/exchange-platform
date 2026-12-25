package com.exchange.platform.research.service.support;

import java.security.MessageDigest;
import java.util.Base64;
import java.util.HexFormat;
import org.springframework.stereotype.Component;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.research.service.StrategyCandidateService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** Reuses the G1 boundary for retained-source inspection and actual publication parameters. */
@Component
public class StrategyCustomChecks {
    private final StrategyCandidateService candidates;
    private final ObjectMapper json;
    private final com.exchange.platform.research.mapper.StrategyImplementationMapper artifacts;

    /** Reuses retained fixed facts; the operation capability is read only from the current request. */
    public StrategyCustomChecks(StrategyCandidateService candidates, ObjectMapper json,
            com.exchange.platform.research.mapper.StrategyImplementationMapper artifacts) {
        this.artifacts = artifacts;
        this.candidates = candidates;
        this.json = json;
    }

    /** A fresh server-issued observation binds these exact bytes, identity and supplied values. */
    public JsonNode inspect(String code, String version, byte[] bytes, String digest, JsonNode values) {
        org.springframework.web.context.request.RequestAttributes attributes =
            org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
        String supplied = attributes instanceof org.springframework.web.context.request.ServletRequestAttributes servlet
            ? servlet.getRequest().getHeader("X-Strategy-Check-Key") : null;
        candidates.authorize(supplied);
        ObjectNode request = json.createObjectNode();
        request.put("implementationCode", code).put("version", version).put("expectedDigest", digest)
            .put("sourceBase64", Base64.getEncoder().encodeToString(bytes));
        request.set("values", values);
        try {
            return candidates.inspect(json.writeValueAsBytes(request));
        } catch (java.io.IOException invalid) {
            throw new BusinessException(40001, "受限检查请求不可编码");
        }
    }

    /** Only exact retained successful observations can become registration evidence. */
    public void verify(String code, String version, byte[] bytes, JsonNode check) {
        if (bytes == null || bytes.length == 0 || bytes.length > 131072 || check == null
                || !"PASSED".equals(check.path("status").asText())
                || !code.equals(check.path("implementationCode").asText())
                || !version.equals(check.path("version").asText())
                || !digest(bytes).equals(check.path("digest").asText())
                || !"CANDIDATE".equals(check.path("checkScope").asText())
                || !check.equals(candidates.original(check.path("checkId").asText()))) {
            throw new BusinessException(40001, "原字节或当前受限检查绑定不符");
        }
        StrategyDeclarationRules.validateCandidate(check.path("declaration"), code, version);
    }

    /** Complete draft parameters use the same isolated custom rules as publication; incomplete drafts stay editable. */
    public void validateParameters(com.exchange.platform.research.api.response.StrategyTemplateView template, JsonNode values) {
        com.exchange.platform.research.entity.StrategyArtifact artifact = artifacts.content(template.implementationDigest());
        if (artifact == null) {
            throw new BusinessException(40001, "固定源码缺失");
        }
        JsonNode checked = inspect(template.implementationCode(), template.implementationVersion(), artifact.getContent(),
            template.implementationDigest(), values);
        verify(template.implementationCode(), template.implementationVersion(), artifact.getContent(), checked);
        requireFixedDeclaration(template, checked.path("declaration"));
    }

    /** Each fresh load must preserve the entire registered declaration, including all capabilities. */
    public void requireFixedDeclaration(com.exchange.platform.research.api.response.StrategyTemplateView template,
            JsonNode declaration) {
        com.exchange.platform.research.entity.StrategyImplementationVersion fixed = artifacts.selectOne(
            new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<com.exchange.platform.research.entity.StrategyImplementationVersion>()
                .eq("implementation_code", template.implementationCode()).eq("version", template.implementationVersion()));
        try {
            if (fixed == null || !template.implementationDigest().equals(fixed.getDigest())
                    || !json.readTree(fixed.getDeclarationJson()).equals(declaration)) {
                throw new BusinessException(40001, "当前检查声明与固定原实现不一致");
            }
        } catch (java.io.IOException invalid) {
            throw new BusinessException(40001, "固定原实现声明不可读取");
        }
    }

    /** Source identity uses the same standard SHA-256 byte identity as old retained bundles. */
    public static String digest(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (java.security.NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException("缺少标准SHA-256提供者", unavailable);
        }
    }

    /** Shared availability vocabulary keeps all existing fixed-template consumers compatible. */
    public JsonNode observation(JsonNode candidate) {
        ObjectNode result = candidate.deepCopy();
        boolean passed = "PASSED".equals(candidate.path("status").asText());
        result.remove("declaration");
        result.put("artifactFormat", "PYTHON_SOURCE_V1").put("checkScope", "IMPLEMENTATION")
            .put("declarationStatus", passed ? "PASSED" : "FAILED")
            .put("artifactStatus", "PRESENT").put("dependencyStatus", passed ? "SATISFIED" : "NOT_CHECKED")
            .put("executionStatus", "NOT_INTEGRATED");
        return result;
    }
}
