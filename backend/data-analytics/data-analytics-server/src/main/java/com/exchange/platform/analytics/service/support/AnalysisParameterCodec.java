package com.exchange.platform.analytics.service.support;

import java.util.Map;
import org.springframework.stereotype.Component;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.DecimalNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.module.SimpleModule;
import java.util.ArrayList;

/** Snapshot JSON codec, including exact decimal values stored in MySQL JSON. */
@Component
public class AnalysisParameterCodec {

    private final ObjectMapper json;
    private final ObjectMapper storage;

    public AnalysisParameterCodec(ObjectMapper json) {
        this.json = json.copy().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
                .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        // MySQL binary JSON stores fractional numbers as doubles. Tagged decimal strings preserve exact source values.
        SimpleModule decimals = new com.fasterxml.jackson.databind.module.SimpleModule();
        decimals.addSerializer(java.math.BigDecimal.class, new com.fasterxml.jackson.databind.JsonSerializer<java.math.BigDecimal>() {
            @Override public void serialize(java.math.BigDecimal value, com.fasterxml.jackson.core.JsonGenerator out,
                    com.fasterxml.jackson.databind.SerializerProvider provider) throws java.io.IOException {
                out.writeStartObject(); out.writeStringField("__analysis_decimal_v2__", value.toPlainString()); out.writeEndObject();
            }
        });
        this.storage = this.json.copy().registerModule(decimals);
    }

    public Map<String, Object> map(Object value) { 
        return json.convertValue(value, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {}); 
    }

    public Map<String, Object> readMap(String value) { 
        return read(value, Map.class); 
    }

    public String write(Object value) {
        try { 
            return storage.writeValueAsString(value); 
        }
        catch (JsonProcessingException e) { 
            throw new IllegalStateException("分析执行序列化失败", e); 
        }
    }

    public <T> T read(String value, Class<T> type) {
        try { 
            return json.readValue(restoreDecimals(value), type); 
        }
        catch (JsonProcessingException e) { 
            throw new IllegalStateException("分析执行读取失败", e); 
        }
    }

    private String restoreDecimals(String value) throws JsonProcessingException {
        return restoreNode(json.readTree(value)).toString();
    }

    private JsonNode restoreNode(JsonNode node) {
        if (node.isObject()) {
            if (node.size() == 1 && node.has("__analysis_decimal_v2__")) {
                return new DecimalNode(new java.math.BigDecimal(node.get("__analysis_decimal_v2__").asText()));
            }
            ObjectNode object = (ObjectNode) node;
            ArrayList<String> names = new java.util.ArrayList<String>();
            object.fieldNames().forEachRemaining(names::add);
            for (String name : names) 
                object.set(name, restoreNode(object.get(name)));
        } else if (node.isArray()) {
            ArrayNode array = (ArrayNode) node;
            for (int i = 0; i < array.size(); i++) 
                array.set(i, restoreNode(array.get(i)));
        }
        return node;
    }
}
