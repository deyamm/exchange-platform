package com.exchange.platform.analytics.service;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.net.ServerSocket;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Comparator;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import com.exchange.platform.analytics.api.enums.ResultType;
import com.exchange.platform.analytics.api.request.*;
import com.exchange.platform.analytics.api.response.RankingResultRowView;
import com.exchange.platform.analytics.service.support.AnalysisResultCache;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;

/** 使用独立、临时的本地 Redis。运行时加 -Danalytics.redis.integration=true，需要 redis-server。 */
@EnabledIfSystemProperty(named = "analytics.redis.integration", matches = "true")
class AnalysisResultCacheIntegrationTest {
    @TempDir
    static Path directory;
    private static Process redisProcess;
    private static LettuceConnectionFactory connectionFactory;
    private static StringRedisTemplate redis;
    private static AnalysisResultCache cache;

    @BeforeAll
    static void startRedis() throws Exception {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        redisProcess = new ProcessBuilder("redis-server", "--bind", "127.0.0.1", "--port", String.valueOf(port),
                "--save", "", "--appendonly", "no", "--dir", directory.toString()).redirectErrorStream(true)
                .redirectOutput(directory.resolve("redis.log").toFile()).start();
        connectionFactory = new LettuceConnectionFactory("127.0.0.1", port);
        connectionFactory.afterPropertiesSet();
        redis = new StringRedisTemplate(connectionFactory);
        redis.afterPropertiesSet();
        cache = new AnalysisResultCache(redis, new ObjectMapper().findAndRegisterModules(), 1800);
        assertEquals("PONG", redis
                .execute((org.springframework.data.redis.core.RedisCallback<String>) connection -> connection.ping()));
    }

    @AfterAll
    static void stopRedis() throws Exception {
        if (connectionFactory != null)
            connectionFactory.destroy();
        if (redisProcess != null) {
            redisProcess.destroy();
            if (!redisProcess.waitFor(5, TimeUnit.SECONDS))
                redisProcess.destroyForcibly();
        }
    }

    @Test
    void realRedisSupportsSharedPagingTtlExactDecimalValuesAndFullReplay() {
        RankingQueryRequest request = new RankingQueryRequest(MarketAssetType.STOCK,
                new TargetScopeRequest(MarketAssetType.STOCK, "ALL", List.of(), null, null), null,
                List.of(new RankingRuleRequest(TemporalTestSupport.raw("M"), "DESC", 0)), 45, List.of(), "AND", 2);
        BigDecimal precise = new BigDecimal("123456789.123456789123456789");
        List<RankingResultRowView> rows = IntStream.range(0, 45).mapToObj(i -> {
            RankingResultRowView row = new RankingResultRowView();
            row.setRank(i + 1L);
            row.setTargetCode("code-" + i);
            row.setExpressionValues(Map.of("M", precise));
            return row;
        }).toList();
        String id = cache.store(ResultType.RANKING, request, rows);
        assertTrue(redis.getExpire("analytics:results:RANKING:" + id) > 0);
        assertTrue(redis.getExpire("analytics:results:RANKING:" + id) <= 1800);
        AnalysisResultCache otherInstance = new AnalysisResultCache(redis, new ObjectMapper().findAndRegisterModules(), 1800);
        AnalysisResultCache.CachedResult<RankingQueryRequest, RankingResultRowView> second = otherInstance.page(ResultType.RANKING, id, 2, 20, RankingQueryRequest.class,
                RankingResultRowView.class);
        assertEquals(45, second.total());
        assertEquals(20, second.rows().size());
        assertEquals(21, second.rows().get(0).getRank());
        assertEquals(precise, second.rows().get(0).getExpressionValues().get("M"));
        assertEquals(request, second.request());
        assertEquals(5, cache.page(ResultType.RANKING, id, 3, 20, RankingQueryRequest.class, RankingResultRowView.class)
                .rows().size());
        assertEquals(45,
                cache.all(ResultType.RANKING, id, RankingQueryRequest.class, RankingResultRowView.class).rows().size());
        redis.expire("analytics:results:RANKING:" + id, Duration.ZERO);
        assertEquals(41001, assertThrows(BusinessException.class,
                () -> cache.page(ResultType.RANKING, id, 1, 20, RankingQueryRequest.class, RankingResultRowView.class))
                .getCode());
    }

    @Test
    void cacheProjectionPreservesDurableExecutionIdAndTimestamp() {
        String id = "0123456789abcdef0123456789abcdef";
        LocalDateTime time = java.time.LocalDateTime.of(2026, 11, 30, 10, 11, 12, 123000000);
        cache.store(ResultType.RANKING, id, time, Map.of("topN", 0), List.of());
        AnalysisResultCache.CachedResult<Map, RankingResultRowView> page = cache.page(ResultType.RANKING, id, 1, 20, Map.class, RankingResultRowView.class);
        assertEquals(time, page.executedAt());
        assertEquals(0, page.request().get("topN"));
        assertTrue(page.rows().isEmpty());
    }

    @Test
    void emptyResultsAreCachedAndSeparatedByBusinessType() {
        String id = cache.store(ResultType.RANKING, Map.of(), List.of());
        assertTrue(cache.page(ResultType.RANKING, id, 1, 20, Map.class, RankingResultRowView.class).rows().isEmpty());
        assertEquals(41001,
                assertThrows(BusinessException.class,
                        () -> cache.page(ResultType.FILTERING, id, 1, 20, Map.class, RankingResultRowView.class))
                        .getCode());
    }

    @Test
    void sortedIndicesShareTheOriginalHashAndTtlAndWorkAcrossServiceInstances() {
        List<RankingResultRowView> rows = IntStream.range(0, 45).mapToObj(i -> {
            RankingResultRowView row = new RankingResultRowView();
            row.setRank(i + 1L);
            row.setTargetCode("code-" + i);
            return row;
        }).toList();
        String id = cache.store(ResultType.FILTERING, Map.of(), rows);
        String key = "analytics:results:FILTERING:" + id;
        redis.expire(key, Duration.ofSeconds(300));
        AnalysisResultCache.RowOrder<RankingResultRowView> order = new AnalysisResultCache.RowOrder<RankingResultRowView>("rank:DESC",
                Comparator.comparing(RankingResultRowView::getRank).reversed());
        AnalysisResultCache.CachedResult<Map, RankingResultRowView> first = cache.orderedPage(ResultType.FILTERING, id, 1, 20, Map.class, RankingResultRowView.class,
                request -> order);
        assertEquals(45, first.rows().get(0).getRank());
        assertTrue(redis.getExpire(key) > 0 && redis.getExpire(key) <= 300);
        assertNotNull(redis.opsForHash().get(key, "order:rank:DESC"));
        AnalysisResultCache other = new AnalysisResultCache(redis, new ObjectMapper().findAndRegisterModules(), 1800);
        AnalysisResultCache.CachedResult<Map, RankingResultRowView> second = other.orderedPage(ResultType.FILTERING, id, 2, 20, Map.class, RankingResultRowView.class,
                request -> order);
        assertEquals(25, second.rows().get(0).getRank());
        assertEquals(1, cache.page(ResultType.FILTERING, id, 1, 20, Map.class, RankingResultRowView.class).rows().get(0)
                .getRank());
        // 模拟完整行已读出、索引尚未写入时原缓存过期，Lua 必须拒绝重建无 TTL 的 Hash。
        AnalysisResultCache.RowOrder<RankingResultRowView> expireWhileSorting = new AnalysisResultCache.RowOrder<RankingResultRowView>("expire", (left, right) -> {
            redis.delete(key);
            return Long.compare(left.getRank(), right.getRank());
        });
        assertEquals(41001, assertThrows(BusinessException.class, () -> cache.orderedPage(ResultType.FILTERING, id, 1,
                20, Map.class, RankingResultRowView.class, request -> expireWhileSorting)).getCode());
        assertFalse(redis.hasKey(key));
    }
}
