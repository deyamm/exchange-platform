package com.exchange.platform.analytics.service.support;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import com.exchange.platform.analytics.entity.AnalysisExecution;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.JsonProcessingException;

/** Semantic parameter partitions. Array order, nulls and condition operators survive the round trip. */
@Component
public class AnalysisParameterCodec {
    private final ObjectMapper json;
    private final ObjectMapper storage;
    public AnalysisParameterCodec(ObjectMapper json) {
        this.json = json.copy().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
        // MySQL binary JSON stores fractional numbers as doubles. Tagged decimal strings preserve exact source values.
        var decimals = new com.fasterxml.jackson.databind.module.SimpleModule();
        decimals.addSerializer(java.math.BigDecimal.class, new com.fasterxml.jackson.databind.JsonSerializer<java.math.BigDecimal>() {
            @Override public void serialize(java.math.BigDecimal value, com.fasterxml.jackson.core.JsonGenerator out,
                    com.fasterxml.jackson.databind.SerializerProvider provider) throws java.io.IOException {
                out.writeStartObject(); out.writeStringField("__analysis_decimal_v2__", value.toPlainString()); out.writeEndObject();
            }
        });
        this.storage = this.json.copy().registerModule(decimals);
    }
    public void encodeRequest(AnalysisExecution execution, Object request) {
        Map<String, Object> source = map(request);
        execution.setScopeParamsJson(write(select(source, Set.of("targetType", "targetScope", "targetCodes"))));
        execution.setMetricParamsJson(write(select(source, Set.of("metricCodes", "rankingRules", "conditionGroups", "groupOperator"))));
        execution.setExecutionParamsJson(write(select(source, Set.of("asOfTime", "topN", "sortMetricCode", "sortDirection"))));
    }
    public <T> T request(AnalysisExecution execution, Class<T> type) {
        Map<String, Object> params = readMap(execution.getScopeParamsJson());
        params.putAll(readMap(execution.getMetricParamsJson()));
        params.putAll(readMap(execution.getExecutionParamsJson()));
        return json.convertValue(params, type);
    }
    public Map<String, Object> map(Object value) { return json.convertValue(value, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {}); }
    public Map<String, Object> readMap(String value) { return read(value, Map.class); }
    public String write(Object value) {
        try { return storage.writeValueAsString(value); }
        catch (JsonProcessingException e) { throw new IllegalStateException("分析执行序列化失败", e); }
    }
    public <T> T read(String value, Class<T> type) {
        try { return json.readValue(restoreDecimals(value), type); }
        catch (JsonProcessingException e) { throw new IllegalStateException("分析执行读取失败", e); }
    }
    public <T> java.util.List<T> rows(AnalysisExecution execution, Class<T> type) {
        try { return json.readValue(restoreDecimals(execution.getResultPayloadJson()), json.getTypeFactory().constructCollectionType(java.util.List.class, type)); }
        catch (JsonProcessingException e) { throw new IllegalStateException("分析执行行读取失败", e); }
    }
    private String restoreDecimals(String value) throws JsonProcessingException {
        return restoreNode(json.readTree(value)).toString();
    }
    private com.fasterxml.jackson.databind.JsonNode restoreNode(com.fasterxml.jackson.databind.JsonNode node) {
        if (node.isObject()) {
            if (node.size() == 1 && node.has("__analysis_decimal_v2__")) {
                return new com.fasterxml.jackson.databind.node.DecimalNode(new java.math.BigDecimal(node.get("__analysis_decimal_v2__").asText()));
            }
            var object = (com.fasterxml.jackson.databind.node.ObjectNode) node;
            var names = new java.util.ArrayList<String>(); object.fieldNames().forEachRemaining(names::add);
            for (String name : names) object.set(name, restoreNode(object.get(name)));
        } else if (node.isArray()) {
            var array = (com.fasterxml.jackson.databind.node.ArrayNode) node;
            for (int i = 0; i < array.size(); i++) array.set(i, restoreNode(array.get(i)));
        }
        return node;
    }
    private Map<String, Object> select(Map<String, Object> source, Set<String> keys) {
        Map<String, Object> result = new LinkedHashMap<>();
        source.forEach((key, value) -> { if (keys.contains(key)) result.put(key, value); });
        return result;
    }
}
