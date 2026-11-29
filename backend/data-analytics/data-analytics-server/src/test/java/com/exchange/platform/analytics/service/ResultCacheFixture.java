package com.exchange.platform.analytics.service;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.redis.core.HashOperations;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import com.exchange.platform.analytics.service.support.AnalysisResultCache;
import com.fasterxml.jackson.databind.ObjectMapper;

/** 服务测试只替换 Redis I/O，实际执行缓存的序列化、分页和请求回放。 */
final class ResultCacheFixture {
    final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    final HashOperations<String, String, String> hashes;
    final Map<String, Map<String, String>> data = new HashMap<>();
    final AnalysisResultCache cache;
    final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    @SuppressWarnings("unchecked")
    ResultCacheFixture() {
        hashes = mock(HashOperations.class);
        when(redis.<String, String>opsForHash()).thenReturn(hashes);
        doAnswer(call -> {
            data.computeIfAbsent(call.getArgument(0), ignored -> new HashMap<>()).putAll(call.getArgument(1));
            return null;
        }).when(hashes).putAll(anyString(), anyMap());
        when(hashes.get(anyString(), anyString())).thenAnswer(call ->
                data.getOrDefault(call.getArgument(0), Map.of()).get(call.getArgument(1)));
        when(hashes.multiGet(anyString(), anyList())).thenAnswer(call -> {
            Map<String, String> fields = data.getOrDefault(call.getArgument(0), Map.of());
            List<String> keys = call.getArgument(1);
            return keys.stream().map(fields::get).toList();
        });
        when(redis.execute(any(SessionCallback.class))).thenAnswer(call ->
                ((SessionCallback<?>) call.getArgument(0)).execute(redis));
        when(redis.execute(any(RedisScript.class), anyList(), any(), any())).thenAnswer(call -> {
            List<String> keys = call.getArgument(1);
            Map<String, String> fields = data.get(keys.get(0));
            if (fields == null || !fields.containsKey("meta")) return null;
            String field = call.getArgument(2);
            fields.putIfAbsent(field, call.getArgument(3));
            return fields.get(field);
        });
        cache = new AnalysisResultCache(redis, objectMapper, 1800);
    }
}
