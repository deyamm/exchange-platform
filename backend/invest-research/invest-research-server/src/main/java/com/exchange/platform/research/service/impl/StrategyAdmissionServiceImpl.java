package com.exchange.platform.research.service.impl;

import java.util.Base64;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.research.api.response.StrategyImplementationView;
import com.exchange.platform.research.api.response.StrategyTemplateView;
import com.exchange.platform.research.service.StrategyAdmissionService;
import com.exchange.platform.research.service.StrategyCandidateService;
import com.exchange.platform.research.service.StrategyImplementationService;
import com.exchange.platform.research.service.StrategyTemplateService;
import com.exchange.platform.research.service.support.StrategyDeclarationRules;
import com.exchange.platform.research.service.support.StrategyTemplateCatalog;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/** S-04/S-02 admission coordinator: inspect outside locks, retain both facts in one local transaction. */
@Service
public class StrategyAdmissionServiceImpl implements StrategyAdmissionService {
    private final StrategyCandidateService candidates;
    private final StrategyImplementationService implementations;
    private final StrategyTemplateService templates;
    private final ObjectMapper json;
    private final TransactionTemplate transaction;
    private final StrategyTemplateCatalog catalog;

    /** Reuses the existing checker, owners and research transaction manager. */
    public StrategyAdmissionServiceImpl(StrategyCandidateService candidates, StrategyImplementationService implementations,
            StrategyTemplateService templates, ObjectMapper json, PlatformTransactionManager manager, StrategyTemplateCatalog catalog) {
        this.catalog = catalog;
        this.candidates = candidates;
        this.implementations = implementations;
        this.templates = templates;
        this.json = json.copy().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
        this.transaction = new TransactionTemplate(manager);
    }

    /** Raw bytes stay unchanged; metadata cannot introduce a path, executable entry or dependency installer. */
    @Override
    public JsonNode register(byte[] body, String source) {
        JsonNode input = parse(body);
        if (!Set.of("UPLOAD", "DEVELOPMENT").contains(source) || !input.isObject()
                || !StrategyDeclarationRules.keys(input).equals(Set.of("implementationCode", "version", "sourceBase64",
                    "expectedDigest", "values", "templateCode", "templateVersion", "description", "fileName"))) {
            throw new BusinessException(40001, "单文件登记字段非法");
        }
        for (String field : Set.of("implementationCode", "version", "sourceBase64", "expectedDigest",
                "templateCode", "templateVersion", "description", "fileName")) {
            if (!input.path(field).isTextual()) {
                throw new BusinessException(40001, "登记元数据须为文本");
            }
        }
        if (!input.path("fileName").asText().matches("[a-zA-Z0-9_-]{1,100}\\.py")
                || input.path("description").asText().length() > 1000) {
            throw new BusinessException(40001, "只接受单个Python文件名及有界说明");
        }
        if (input.path("implementationCode").asText().startsWith("builtin-")
                || input.path("templateCode").asText().startsWith("template-builtin-")) {
            throw new BusinessException(40001, "自定义接入不能使用系统保留身份");
        }
        for (JsonNode builtin : catalog.entries()) {
            if (builtin.path("templateCode").equals(input.path("templateCode"))) {
                throw new BusinessException(40001, "自定义模板不能占用系统内置身份");
            }
        }
        StrategyTemplateCatalog.identity(input.path("templateCode").asText(), input.path("templateVersion").asText());
        ObjectNode inspection = input.deepCopy();
        inspection.remove(java.util.List.of("templateCode", "templateVersion", "description", "fileName"));
        JsonNode checked;
        try {
            checked = candidates.inspect(json.writeValueAsBytes(inspection));
        } catch (java.io.IOException invalid) {
            throw new BusinessException(40001, "检查请求不可编码");
        }
        if (!"PASSED".equals(checked.path("status").asText())) {
            throw new BusinessException(40001, "受限接入检查未通过；检查记录：" + checked.path("checkId").asText());
        }
        byte[] bytes = Base64.getDecoder().decode(input.path("sourceBase64").asText());
        return transaction.execute(status -> {
            StrategyImplementationView implementation = implementations.retainCandidate(input.path("implementationCode").asText(),
                input.path("version").asText(), bytes, checked, input.path("values"), source);
            StrategyTemplateView template = templates.retainCandidate(input.path("templateCode").asText(),
                input.path("templateVersion").asText(), input.path("description").asText(), implementation);
            ObjectNode result = json.createObjectNode();
            result.set("implementation", json.valueToTree(implementation));
            result.set("template", json.valueToTree(template));
            return result;
        });
    }

    /** Strict parsing precedes all execution; oversized bodies are also refused by the HTTP boundary. */
    private JsonNode parse(byte[] body) {
        if (body == null || body.length == 0 || body.length > 196608) {
            throw new BusinessException(40001, "单文件登记请求超限");
        }
        try {
            // Streaming bounds apply before constructing a tree, including adversarial nesting.
            try (JsonParser parser = json.getFactory().createParser(body)) {
                int depth = 0;
                int tokens = 0;
                com.fasterxml.jackson.core.JsonToken token;
                while ((token = parser.nextToken()) != null) {
                    tokens++;
                    if (token.isStructStart()) {
                        depth++;
                    } else if (token.isStructEnd()) {
                        depth--;
                    }
                    if (depth > 32 || tokens > 10000) {
                        throw new IllegalArgumentException();
                    }
                }
            }
            JsonNode parsed = json.readTree(body);
            if (parsed == null) {
                throw new IllegalArgumentException();
            }
            return parsed;
        } catch (Exception invalid) {
            throw new BusinessException(40001, "单文件登记JSON非法");
        }
    }
}
