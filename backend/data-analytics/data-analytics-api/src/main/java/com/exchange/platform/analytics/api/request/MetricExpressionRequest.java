package com.exchange.platform.analytics.api.request;

import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.nio.charset.StandardCharsets;
import javax.validation.constraints.NotBlank;

/**
 * 单一基础指标及至多一层有限窗口聚合；samplePeriod 用于显式指定原值采样周期。 缺少 ID 时根据规范化定义生成稳定
 * ID，使反序列化后的表达式可被一致引用。
 */
public record MetricExpressionRequest(@NotBlank String id, @NotBlank String metricCode,
        Map<String, String> samplePeriod, Map<String, Object> aggregation, Map<String, String> financial,
        Integer displayLength) {
    public MetricExpressionRequest(String id, String metricCode, Map<String, String> samplePeriod,
            Map<String, Object> aggregation) {
        this(id, metricCode, samplePeriod, aggregation, null, null);
    }

    public MetricExpressionRequest {
        if (id == null || id.isBlank())
            id = "expr-"
                    + UUID.nameUUIDFromBytes((metricCode + "|" + canonical(samplePeriod) + "|" + canonical(aggregation)
                            + "|" + canonical(financial) + "|" + displayLength).getBytes(StandardCharsets.UTF_8));
    }

    /** 递归排序映射键，防止 JSON 字段顺序影响自动生成的表达式身份。 */
    private static Object canonical(Object value) {
        if (value instanceof Map<?, ?> map) {
            TreeMap<String, Object> sorted = new TreeMap<String, Object>();
            map.forEach((k, v) -> sorted.put(k.toString(), canonical(v)));
            return sorted;
        }
        return value;
    }
}
