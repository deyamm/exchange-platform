package com.exchange.platform.research.service.support;

import java.io.IOException;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import com.exchange.platform.common.core.exception.BusinessException;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** 只有工程内受控目录可提交模板定义；客户端仅选择精确身份。 */
@Component
public class StrategyTemplateCatalog {
    private final JsonNode definitions;

    /** 启动读取固定工程资源，拒绝重复身份和非法声明结构。 */
    public StrategyTemplateCatalog(ObjectMapper json) throws IOException {
        try (java.io.InputStream stream = new ClassPathResource("strategy_templates/builtin-v1.json").getInputStream()) {
            definitions = json.copy().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION).readTree(stream);
        }
        if (!definitions.isArray() || definitions.isEmpty() || definitions.size() > 1000) {
            throw new IllegalStateException("内置模板目录格式非法");
        }
        java.util.Set<String> identities = new java.util.HashSet<>();
        for (JsonNode item : definitions) {
            validate(item);
            if (!identities.add(item.path("templateCode").asText() + "@" + item.path("version").asText())) {
                throw new IllegalStateException("内置模板目录身份重复");
            }
        }
    }

    /** 受信部署文件仍须满足严格局部协议，不能由缺省asText静默补齐。 */
    public static void validate(JsonNode item) {
        java.util.Set<String> fields = java.util.Set.of("templateCode", "version", "name", "description", "kind", "stage",
            "source", "parameters", "capabilities", "implementationCode", "implementationVersion", "implementationDigest");
        if (!item.isObject() || !StrategyDeclarationRules.keys(item).equals(fields)) {
            throw new BusinessException(40001, "模板定义字段缺失或未知");
        }
        identity(item.path("templateCode").asText(), item.path("version").asText());
        identity(item.path("implementationCode").asText(), item.path("implementationVersion").asText());
        for (String key : fields) {
            if (!java.util.Set.of("parameters", "capabilities", "stage").contains(key) && !item.path(key).isTextual()) {
                throw new BusinessException(40001, "模板定义字段类型非法");
            }
        }
        boolean stage = "STAGE".equals(item.path("kind").asText()) && item.path("stage").isTextual()
            && java.util.Set.of("SELECTION", "TIMING", "POSITION", "EXIT_RISK").contains(item.path("stage").asText());
        boolean complete = "COMPLETE".equals(item.path("kind").asText()) && item.path("stage").isNull();
        if (!"BUILTIN".equals(item.path("source").asText()) || !(stage || complete)
                || item.path("name").asText().isBlank() || item.path("name").asText().length() > 100
                || item.path("description").asText().length() > 1000
                || !item.path("implementationDigest").asText().matches("[a-f0-9]{64}")
                || !item.path("parameters").isArray() || !item.path("capabilities").isObject()
                || !StrategyDeclarationRules.keys(item.path("capabilities")).equals(java.util.Set.of("environments", "events", "assetTypes",
                    "dataDependencies", "runtimeDependencies", "protocolVersion", "inputContract", "outputContract", "validator"))) {
            throw new BusinessException(40001, "模板类型阶段、能力或元数据定义非法");
        }
    }

    /** 返回副本以保护固定目录不被消费者修改。 */
    public JsonNode entries() {
        return definitions.deepCopy();
    }

    /** 仅按受控固定身份选择，客户端标识不构造路径。 */
    public JsonNode require(String code, String version) {
        identity(code, version);
        for (JsonNode item : definitions) {
            if (code.equals(item.path("templateCode").asText()) && version.equals(item.path("version").asText())) {
                return item.deepCopy();
            }
        }
        throw new BusinessException(40401, "受信模板目录中不存在此固定版本");
    }

    /** 验证稳定编码及三段固定版本，拒绝浮动latest。 */
    public static void identity(String code, String version) {
        if (code == null || !code.matches("[a-z][a-z0-9-]{0,63}") || version == null
                || !version.matches("[0-9]{1,4}\\.[0-9]{1,4}\\.[0-9]{1,4}")) {
            throw new BusinessException(40001, "模板编码或固定版本非法");
        }
    }
}
