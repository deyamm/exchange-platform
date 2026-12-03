package com.exchange.platform.analytics.api.request;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.nio.charset.StandardCharsets;
import javax.validation.constraints.NotBlank;
/** One base metric and at most one finite aggregation. Missing IDs are assigned once at decoding. */
public record MetricExpressionRequest(@NotBlank String id, @NotBlank String metricCode,
        Map<String, String> samplePeriod, Map<String, Object> aggregation) {
    public MetricExpressionRequest {
        if (id == null || id.isBlank()) id = "expr-" + UUID.nameUUIDFromBytes(
            (metricCode + "|" + canonical(samplePeriod) + "|" + canonical(aggregation)).getBytes(StandardCharsets.UTF_8));
    }
    private static Object canonical(Object value) {
        if (value instanceof Map<?,?> map) {
            var sorted = new TreeMap<String,Object>(); map.forEach((k,v) -> sorted.put(k.toString(), canonical(v))); return sorted;
        }
        return value;
    }
}
