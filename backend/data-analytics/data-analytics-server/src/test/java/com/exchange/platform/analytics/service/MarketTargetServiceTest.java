package com.exchange.platform.analytics.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.exchange.platform.analytics.api.enums.MasterDataType;
import com.exchange.platform.analytics.api.request.*;
import com.exchange.platform.analytics.api.response.MetricValueView;
import com.exchange.platform.analytics.entity.AppMetric;
import com.exchange.platform.analytics.entity.WatchTarget;
import com.exchange.platform.analytics.mapper.AppResultMapper;
import com.exchange.platform.analytics.mapper.MetricMapper;
import com.exchange.platform.analytics.mapper.TargetGroupMapper;
import com.exchange.platform.analytics.mapper.WatchTargetMapper;
import com.exchange.platform.analytics.mapper.masterdata.MdSyncBatchMapper;
import com.exchange.platform.analytics.service.impl.ComparisonServiceImpl;
import com.exchange.platform.analytics.service.impl.MasterDataServiceImpl;
import com.exchange.platform.analytics.service.impl.RankingServiceImpl;
import com.exchange.platform.analytics.service.impl.ScreeningServiceImpl;
import com.exchange.platform.analytics.service.masterdata.MasterDataTypeRegistry;
import com.exchange.platform.analytics.service.support.MarketTargetService;
import com.exchange.platform.analytics.utils.masterdata.MasterDataStore;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.fasterxml.jackson.databind.ObjectMapper;

class MarketTargetServiceTest {
    private final MasterDataService masterData = mock(MasterDataService.class);
    private final TargetGroupMapper groups = mock(TargetGroupMapper.class);
    private final WatchTargetMapper watches = mock(WatchTargetMapper.class);
    private final MarketTargetService market = new MarketTargetService(masterData, groups, watches);
    private final List<PublishedMasterDataQueryRequest> queries = new ArrayList<>();

    @BeforeEach
    void publishedRows() {
        when(masterData.queryPublished(any())).thenAnswer(call -> {
            PublishedMasterDataQueryRequest request = call.getArgument(0);
            queries.add(request);
            assertTrue(request.pageSize() <= 200);
            assertEquals("assetCode", request.orderBy());
            assertEquals(Boolean.TRUE, request.ascending());
            List<Map<String, Object>> rows;
            if (request.inFilters().containsKey("assetCode")) {
                rows = request.inFilters().get("assetCode").stream().map(code -> asset(code.toString())).toList();
            } else {
                rows = IntStream.range(0, 2105).mapToObj(i -> asset(String.format("%04d", i))).toList();
            }
            int start = Math.min((request.pageNo() - 1) * request.pageSize(), rows.size());
            int end = Math.min(start + request.pageSize(), rows.size());
            return new PageResult<>(request.pageNo(), request.pageSize(), rows.size(), rows.subList(start, end));
        });
    }

    @Test
    void allReadsBeyondTwoThousandAndAdaptsBusinessFields() {
        var targets = market.resolveScope(MarketAssetType.STOCK, all(MarketAssetType.STOCK));
        assertEquals(2105, targets.size());
        assertEquals(new MarketTargetService.TargetRef(MarketAssetType.STOCK, "2104", "名称2104"), targets.get(2104));
        assertEquals(11, queries.size());
        assertTrue(queries.stream().allMatch(q -> q.typeCode() == MasterDataType.MARKET_ASSET_STOCK));
    }

    @Test
    void findByCodesBatchesAndNeverDefaultsUnsupportedAssetsToStock() {
        var codes = IntStream.range(0, 2105).mapToObj(Integer::toString).toList();
        assertEquals(2105, market.findByCodes(MarketAssetType.INDEX, codes).size());
        assertEquals(11, queries.size());
        assertTrue(queries.stream().allMatch(q -> q.inFilters().get("assetCode").size() <= 200
                && q.typeCode() == MasterDataType.MARKET_ASSET_INDEX));
        assertThrows(BusinessException.class, () -> market.findByCodes(MarketAssetType.FUND, codes));
        assertThrows(BusinessException.class, () -> market.findByCodes(null, List.of()));
        assertTrue(market.findByCodes(MarketAssetType.STOCK, List.of()).isEmpty());
    }

    @Test
    void boardOptionsReadEveryPublishedSwIndexAndExposePublisher() throws Exception {
        var options = market.getScopeOptions(MarketAssetType.STOCK);
        assertEquals(2105, options.getBoard().size());
        assertTrue(options.getBoard().stream().allMatch(o -> "SW".equals(o.getPublisherCode()) && o.getLevel() == 1));
        assertTrue(queries.stream().allMatch(q -> q.typeCode() == MasterDataType.MARKET_ASSET_INDEX
                && q.equalsFilters().equals(Map.of("publisherCode", "SW"))));
        assertTrue(options.getPublisher().isEmpty());
        var indexOptions = market.getScopeOptions(MarketAssetType.INDEX);
        assertFalse(indexOptions.getPublisher().isEmpty());
        var json = new ObjectMapper().valueToTree(indexOptions);
        assertTrue(json.has("publisher"));
        assertFalse(json.has("market"));
    }

    @Test
    void boardResolutionIsDeferredAndOnlySwLevelOneIsAccepted() {
        var scope = new TargetScopeRequest(MarketAssetType.STOCK, "BOARD", List.of("801010.SI"), "SW", 1);
        assertTrue(market.resolveScope(MarketAssetType.STOCK, scope).isEmpty());
        verify(masterData, never()).queryPublished(any());
        for (var invalid : List.of(new TargetScopeRequest(MarketAssetType.STOCK, "BOARD", List.of("A"), "SW", 2),
                new TargetScopeRequest(MarketAssetType.STOCK, "BOARD", List.of("A"), "EM", 1))) {
            assertThrows(BusinessException.class, () -> market.validateScope(MarketAssetType.STOCK, invalid));
        }
    }

    @Test
    void publisherAliasAndIndexCategoryUseLogicalMasterDataFields() {
        for (String kind : List.of("PUBLISHER", "MARKET", "INDEX_TYPE")) {
            String value = kind.equals("INDEX_TYPE") ? "INDUSTRY" : "SW";
            market.resolveScope(MarketAssetType.INDEX,
                    new TargetScopeRequest(MarketAssetType.INDEX, kind, List.of(value), null, null));
            assertEquals(Map.of(kind.equals("INDEX_TYPE") ? "indexCategory" : "publisherCode", List.of(value)),
                    queries.get(queries.size() - 1).inFilters());
        }
    }

    @Test
    void watchGroupsUseTheSameTargetContractWithoutReadingMasterData() {
        WatchTarget watch = new WatchTarget();
        watch.setTargetCode("000001.SZ");
        watch.setTargetName("平安银行");
        when(watches.selectList(any())).thenReturn(List.of(watch, watch));
        assertEquals(List.of(new MarketTargetService.TargetRef(MarketAssetType.STOCK, "000001.SZ", "平安银行")),
                market.resolveScope(MarketAssetType.STOCK,
                        new TargetScopeRequest(MarketAssetType.STOCK, "WATCH_GROUP", List.of("G"), null, null)));
        verify(masterData, never()).queryPublished(any());
    }

    @Test
    void allThreeBusinessServicesUseCompleteTargetsAndConsistentNames() {
        MetricValueQueryService metrics = mock(MetricValueQueryService.class);
        TemporalTestSupport.bridge(metrics);
        when(metrics.queryMetricValues(any())).thenAnswer(call -> {
            MetricQueryRequest request = call.getArgument(0);
            return request.targetCodes().stream().map(code -> {
                MetricValueView value = new MetricValueView();
                value.setTargetCode(code);
                value.setMetricCode("M");
                value.setValue(Integer.parseInt(code));
                return value;
            }).toList();
        });
        var results = mock(AppResultMapper.class);
        var fixture = new ResultCacheFixture();
        var stores = new AnalysisStoreFixture(fixture.objectMapper, results);
        var ranking = new RankingServiceImpl(metrics, market, fixture.cache, stores.executions, stores.snapshots)
                .execute(new RankingQueryRequest(MarketAssetType.STOCK, all(MarketAssetType.STOCK), null,
                        List.of(new RankingRuleRequest(TemporalTestSupport.raw("M"), "DESC", 1)), 1, List.of(), "AND",
                        2));
        assertEquals(1, ranking.getTotal());
        assertEquals("2104", ranking.getRows().get(0).getTargetCode());
        assertEquals("名称2104", ranking.getRows().get(0).getTargetName());
        var screening = new ScreeningServiceImpl(metrics, market, fixture.cache, stores.executions, stores.snapshots)
                .execute(new ScreeningQueryRequest(MarketAssetType.STOCK, all(MarketAssetType.STOCK), null,
                        List.of(new MetricConditionGroupRequest(
                                List.of(TemporalTestSupport.condition("M", "GTE", 2104, null)))),
                        "AND", null, null, 2));
        assertEquals(1, screening.getTotal());
        assertEquals("名称2104", screening.getRows().get(0).getTargetName());
        MetricMapper catalog = mock(MetricMapper.class);
        AppMetric metric = new AppMetric();
        metric.setMetricCode("M");
        when(catalog.selectList(any())).thenReturn(List.of(metric));
        var comparison = new ComparisonServiceImpl(metrics, market, stores.executions, stores.snapshots, fixture.cache)
                .execute(new ComparisonQueryRequest(MarketAssetType.STOCK, List.of("2104", "0000"),
                        TemporalTestSupport.rows(List.of("M")), null, 2));
        assertEquals("名称2104", comparison.getTargets().get(0).getTargetName());
        assertEquals("名称0000", comparison.getTargets().get(1).getTargetName());
    }

    @Test
    void unpublishedMasterDataFailsThroughTheGenericQueryGate() {
        var batches = mock(MdSyncBatchMapper.class);
        when(batches.selectList(any())).thenReturn(List.of());
        var store = mock(MasterDataStore.class);
        var generic = new MasterDataServiceImpl(batches, null, new MasterDataTypeRegistry(), store, null);
        var service = new MarketTargetService(generic, groups, watches);
        assertThrows(BusinessException.class,
                () -> service.resolveScope(MarketAssetType.STOCK, all(MarketAssetType.STOCK)));
        assertThrows(BusinessException.class, () -> service.findByCodes(MarketAssetType.INDEX, List.of("A")));
        assertThrows(BusinessException.class, () -> service.getScopeOptions(MarketAssetType.STOCK));
        verifyNoInteractions(store);
    }

    private static TargetScopeRequest all(MarketAssetType type) {
        return new TargetScopeRequest(type, "ALL", List.of(), null, null);
    }

    private static Map<String, Object> asset(String code) {
        return Map.of("assetCode", code, "assetName", "名称" + code);
    }
}
