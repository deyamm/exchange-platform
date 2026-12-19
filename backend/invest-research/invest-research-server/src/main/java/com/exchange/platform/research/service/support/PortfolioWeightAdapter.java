package com.exchange.platform.research.service.support;

import java.math.BigDecimal;
import java.util.*;
import org.springframework.stereotype.Component;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.exchange.platform.analytics.api.response.InvestmentScopeView;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.data.client.DataServiceClient;
import com.exchange.platform.research.api.request.AssetAllocationRequest;
import com.exchange.platform.research.api.request.PortfolioBuildRequest;

/** 唯一跨语言适配：显式十进制字符串，不复制权重分配和约束算法。 */
@Component
public class PortfolioWeightAdapter {
    private static final String PROTOCOL = "portfolio-weights-v1";
    private final DataServiceClient client;
    private final ObjectMapper json;

    /** 复用已有Python客户端及JSON配置。 */
    public PortfolioWeightAdapter(DataServiceClient client, ObjectMapper json) {
        this.client = client;
        this.json = json;
    }

    /** 使用完整受信范围及已保存约束；行业只能由Python实际来源补齐。 */
    public JsonNode calculate(PortfolioBuildRequest build, AssetAllocationRequest config,
            InvestmentScopeView scope) {
        Map<String, Object> input = new LinkedHashMap<>();
        input.put("protocolVersion", PROTOCOL);
        input.put("mode", build.mode());
        input.put("exposure", build.exposure().toPlainString());
        input.put("allowedScope", scope.members().stream()
                .sorted(Comparator.comparing(InvestmentScopeView.Member::targetCode))
                .map(member -> Map.of("targetType", member.targetType(), "code", member.targetCode())).toList());
        List<Map<String, Object>> selected = new ArrayList<>();
        for (PortfolioBuildRequest.Selection item : build.selected().stream()
                .sorted(Comparator.comparing(PortfolioBuildRequest.Selection::code)).toList()) {
            Map<String, Object> value = new LinkedHashMap<>();
            value.put("targetType", item.targetType());
            value.put("code", item.code());
            value.put("basis", item.basis() == null ? null : item.basis().toPlainString());
            selected.add(value);
        }
        input.put("selected", selected);
        Map<String, Object> constraints = new LinkedHashMap<>();
        constraints.put("assetTypes", config.assetTypes());
        constraints.put("stock", band(config.stock()));
        constraints.put("cash", band(config.cash()));
        constraints.put("maxSingleWeight", config.maxSingleWeight().toPlainString());
        constraints.put("maxIndustryWeight", config.maxIndustryWeight().toPlainString());
        constraints.put("minHoldings", config.minHoldings());
        constraints.put("maxHoldings", config.maxHoldings());
        constraints.put("minCashWeight", config.minCashWeight().toPlainString());
        input.put("constraints", constraints);
        JsonNode expected = json.valueToTree(input);

        try {
            Map<String, Object> response = client.calculateManualPortfolio(input);
            JsonNode result = json.valueToTree(response);
            verify(result, expected);
            return result;
        } catch (BusinessException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            throw new BusinessException(44603, "组合计算或行业来源不可用，请检查计算服务后重新预览");
        }
    }

    /** 比例显式从BigDecimal转字符串，不经通用Map的浮点反序列化。 */
    private Map<String, String> band(AssetAllocationRequest.Band value) {
        return Map.of("target", value.target().toPlainString(), "min", value.min().toPlainString(),
                "max", value.max().toPlainString());
    }

    /** 核验协议、输入配对和完整成功凭据，防止错误响应被确认。 */
    private void verify(JsonNode response, JsonNode expected) {
        JsonNode result = response.path("result");
        String status = result.path("status").asText();
        if (!PROTOCOL.equals(result.path("algorithmVersion").asText())
                || !Set.of("SUCCESS", "INVALID_INPUT", "CONSTRAINT_FAILED", "PRECISION_FAILED").contains(status)
                || !result.path("checks").isArray() || result.path("checks").isEmpty()
                || !response.path("industryEvidence").path("resolvedAt").isTextual()
                || !response.path("industryEvidence").path("members").isArray()) {
            throw invalidResponse();
        }
        // INVALID_INPUT可能没有规范化input；非成功只能展示，永远不能确认。
        if (!"INVALID_INPUT".equals(status)) {
            JsonNode actual = result.path("input").deepCopy();
            if (actual.path("selected").isArray()) {
                actual.path("selected").forEach(item -> ((com.fasterxml.jackson.databind.node.ObjectNode) item)
                        .remove("industry"));
            }
            if (!equivalent(actual, expected)) {
                throw invalidResponse();
            }
        }
        if ("SUCCESS".equals(status)) {
            if (!result.path("targets").isArray()
                    || result.path("targets").size() != expected.path("selected").size()
                    || !result.path("cashWeight").isTextual() || !result.path("stockWeight").isTextual()) {
                throw invalidResponse();
            }
            for (JsonNode check : result.path("checks")) {
                if (!check.path("passed").isBoolean() || !check.path("passed").asBoolean()) {
                    throw invalidResponse();
                }
            }
            for (int index = 0; index < result.path("targets").size(); index++) {
                JsonNode target = result.path("targets").get(index);
                JsonNode selected = result.path("input").path("selected").get(index);
                if (!"STOCK".equals(target.path("targetType").asText())
                        || !target.path("code").equals(selected.path("code"))
                        || !target.path("weight").isTextual()
                        || !target.path("exactNumerator").isTextual()
                        || !target.path("exactDenominator").isTextual()
                        || !target.path("industry").equals(selected.path("industry"))) {
                    throw invalidResponse();
                }
            }
        }
    }

    /** 仅比较序列化等价性，允许Decimal科学计数法，不执行分配计算。 */
    private boolean equivalent(JsonNode actual, JsonNode expected) {
        if (actual.isObject() && expected.isObject()) {
            if (actual.size() != expected.size()) {
                return false;
            }
            Iterator<String> names = expected.fieldNames();
            while (names.hasNext()) {
                String name = names.next();
                if (!actual.has(name) || !equivalent(actual.get(name), expected.get(name))) {
                    return false;
                }
            }
            return true;
        }
        if (actual.isArray() && expected.isArray()) {
            if (actual.size() != expected.size()) {
                return false;
            }
            for (int index = 0; index < actual.size(); index++) {
                if (!equivalent(actual.get(index), expected.get(index))) {
                    return false;
                }
            }
            return true;
        }
        if (actual.isTextual() && expected.isTextual()) {
            try {
                return new BigDecimal(actual.asText()).compareTo(new BigDecimal(expected.asText())) == 0;
            } catch (NumberFormatException ignored) {
                return actual.equals(expected);
            }
        }
        return actual.equals(expected);
    }

    /** 下游协议失配不得写成业务成功。 */
    private BusinessException invalidResponse() {
        return new BusinessException(44604, "组合计算响应协议或输入证据不匹配");
    }
}
