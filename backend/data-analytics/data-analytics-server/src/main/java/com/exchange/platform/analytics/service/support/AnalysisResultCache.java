package com.exchange.platform.analytics.service.support;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.IntStream;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisOperations;
import org.springframework.data.redis.core.SessionCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import com.exchange.platform.analytics.api.enums.ResultType;
import com.exchange.platform.analytics.api.response.AnalysisExecutionContextView;
import com.exchange.platform.common.core.exception.BusinessException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.DeserializationFeature;

/** 一次执行对应一个不可变结果集；排序仅缓存行号索引，翻页按索引读取当前页的行。 */
@Component
public class AnalysisResultCache {
    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 200;
    private static final String META = "meta";
    // 原缓存可能在排序期间过期：原子检查后写入索引，不重建已过期的 Hash，也不延长 TTL。
    private static final DefaultRedisScript<String> STORE_ORDER = new DefaultRedisScript<>(
            "if redis.call('HEXISTS', KEYS[1], 'meta') == 0 then return nil end "
            + "redis.call('HSETNX', KEYS[1], ARGV[1], ARGV[2]) "
            + "return redis.call('HGET', KEYS[1], ARGV[1])", String.class);

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;
    private final Duration ttl;

    public AnalysisResultCache(StringRedisTemplate redis, ObjectMapper objectMapper,
            @Value("${analytics.result-cache.ttl-seconds:1800}") long ttlSeconds) {
        if (ttlSeconds <= 0) 
            throw new IllegalArgumentException("结果缓存过期时间必须为正数");
        this.redis = redis;
        this.objectMapper = objectMapper.copy().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
                .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        this.ttl = Duration.ofSeconds(ttlSeconds);
    }

    public String store(ResultType type, Object request, List<?> rows) {
        String queryId = UUID.randomUUID().toString().replace("-", "");
        store(type, queryId, LocalDateTime.now(), request, rows);
        return queryId;
    }

    /** Store the executed request and its frozen metadata with the temporary result. */
    public void store(ResultType type, String queryId, LocalDateTime executedAt, Object request, List<?> rows) {
        store(type, queryId, executedAt, request, rows, null);
    }

    public void store(ResultType type, String queryId, LocalDateTime executedAt, Object request, List<?> rows,
            AnalysisExecutionContextView execution) {
        String key = key(type, queryId);
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put(META, encode(new Metadata(encode(request), executedAt, rows.size(), execution)));
        for (int i = 0; i < rows.size(); i++) fields.put("row:" + i, encode(rows.get(i)));
        // 同一事务写入数据和 TTL；空结果也有元信息，不会被当成缓存失效。
        redis.execute(new SessionCallback<List<Object>>() {
            @Override
            @SuppressWarnings("unchecked")
            public <K, V> List<Object> execute(RedisOperations<K, V> operations) {
                RedisOperations<String, String> strings = (RedisOperations<String, String>) operations;
                strings.multi();
                strings.opsForHash().putAll(key, fields);
                strings.expire(key, ttl);
                return strings.exec();
            }
        });
    }

    public <Q, R> CachedResult<Q, R> page(ResultType type, String queryId, int pageNo, int pageSize,
            Class<Q> requestType, Class<R> rowType) {
        validatePage(pageNo, pageSize);
        Metadata meta = metadata(type, queryId);
        long start = (pageNo - 1L) * pageSize;
        return read(type, queryId, meta, Math.min(start, meta.total()),
                Math.min(start + pageSize, meta.total()), requestType, rowType);
    }

    public <Q, R> CachedResult<Q, R> all(ResultType type, String queryId, Class<Q> requestType, Class<R> rowType) {
        Metadata meta = metadata(type, queryId);
        return read(type, queryId, meta, 0, meta.total(), requestType, rowType);
    }

    /** 首次使用一种排序时读取完整缓存生成索引；之后只反序列化当前页的行。 */
    public <Q, R> CachedResult<Q, R> orderedPage(ResultType type, String queryId, int pageNo, int pageSize,
            Class<Q> requestType, Class<R> rowType, Function<Q, RowOrder<R>> resolveOrder) {
        validatePage(pageNo, pageSize);
        Metadata meta = metadata(type, queryId);
        Q request = decode(meta.requestJson(), requestType);
        RowOrder<R> order = resolveOrder.apply(request);
        long start = Math.min((pageNo - 1L) * pageSize, meta.total());
        long end = Math.min(start + pageSize, meta.total());
        if (order == null || start == end) return read(type, queryId, meta, start, end, requestType, rowType);

        String key = key(type, queryId);
        String field = "order:" + order.key();
        String json = redis.<String, String>opsForHash().get(key, field);
        if (json == null) {
            List<R> rows = read(type, queryId, meta, 0, meta.total(), requestType, rowType).rows();
            int[] indices = IntStream.range(0, rows.size()).boxed()
                    .sorted((left, right) -> order.comparator().compare(rows.get(left), rows.get(right)))
                    .mapToInt(Integer::intValue).toArray();
            json = redis.execute(STORE_ORDER, List.of(key), field, encode(indices));
            if (json == null) throw expired();
        }
        int[] indices = decode(json, int[].class);
        List<String> fields = IntStream.range(Math.toIntExact(start), Math.toIntExact(end))
                .mapToObj(i -> "row:" + indices[i]).toList();
        return new CachedResult<>(request, meta.executedAt(), meta.total(), readRows(key, fields, rowType), meta.execution());
    }

    private Metadata metadata(ResultType type, String queryId) {
        String json = redis.<String, String>opsForHash().get(key(type, queryId), META);
        if (json == null) throw expired();
        return decode(json, Metadata.class);
    }

    private <Q, R> CachedResult<Q, R> read(ResultType type, String queryId, Metadata meta, long start, long end,
            Class<Q> requestType, Class<R> rowType) {
        List<R> rows = new ArrayList<>();
        if (start < end) {
            List<String> fields = IntStream.range(Math.toIntExact(start), Math.toIntExact(end))
                    .mapToObj(i -> "row:" + i).toList();
            rows = readRows(key(type, queryId), fields, rowType);
        }
        return new CachedResult<>(decode(meta.requestJson(), requestType), meta.executedAt(), meta.total(), rows, meta.execution());
    }

    private <R> List<R> readRows(String key, List<String> fields, Class<R> rowType) {
        List<String> values = redis.<String, String>opsForHash().multiGet(key, fields);
        if (values == null || values.size() != fields.size() || values.contains(null)) throw expired();
        return values.stream().map(value -> decode(value, rowType)).toList();
    }

    public static void validatePage(int pageNo, int pageSize) {
        if (pageNo < 1 || pageSize < 1 || pageSize > MAX_PAGE_SIZE)
            throw new BusinessException(40001, "页码必须大于 0，每页条数必须在 1 到 " + MAX_PAGE_SIZE + " 之间");
    }

    public static <R> List<R> slice(List<R> rows, int pageNo, int pageSize) {
        validatePage(pageNo, pageSize);
        int start = (int) Math.min((pageNo - 1L) * pageSize, rows.size());
        return new ArrayList<>(rows.subList(start, Math.min(start + pageSize, rows.size())));
    }

    private String key(ResultType type, String queryId) {
        if (queryId == null || !queryId.matches("[a-f0-9]{32}"))
            throw new BusinessException(40001, "查询结果标识无效，请重新执行");
        return "analytics:results:" + type.name() + ":" + queryId;
    }

    private BusinessException expired() {
        return new BusinessException(41001, "查询结果已过期或不存在，请重新执行");
    }

    private String encode(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("结果缓存序列化失败", e);
        }
    }

    private <T> T decode(String json, Class<T> type) {
        try {
            return objectMapper.readValue(json, type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("结果缓存反序列化失败", e);
        }
    }

    public record Metadata(String requestJson, LocalDateTime executedAt, long total, AnalysisExecutionContextView execution) {}
    public record CachedResult<Q, R>(Q request, LocalDateTime executedAt, long total, List<R> rows, AnalysisExecutionContextView execution) {}
    public record RowOrder<R>(String key, Comparator<R> comparator) {}
}
