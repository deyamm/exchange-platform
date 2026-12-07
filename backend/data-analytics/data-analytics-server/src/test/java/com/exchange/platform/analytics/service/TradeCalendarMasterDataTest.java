package com.exchange.platform.analytics.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.exchange.platform.analytics.api.enums.MasterDataType;
import com.exchange.platform.analytics.entity.masterdata.MdSyncBatch;
import com.exchange.platform.analytics.mapper.masterdata.MdSyncBatchMapper;
import com.exchange.platform.analytics.service.masterdata.DatasetRowReader;
import com.exchange.platform.analytics.service.masterdata.MasterDataPublishExecutor;
import com.exchange.platform.analytics.service.masterdata.MasterDataTypeRegistry;
import com.exchange.platform.analytics.service.masterdata.PublishPlan;
import com.exchange.platform.analytics.service.support.MasterDataCalendarReader;
import com.exchange.platform.analytics.utils.masterdata.MasterDataStore;
import com.exchange.platform.analytics.utils.masterdata.MasterDataValidator;
import com.exchange.platform.analytics.utils.masterdata.MasterDataValueConverter;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.analytics.api.registry.MasterDataTypeDefinition;
import com.exchange.platform.analytics.api.request.PublishedMasterDataQueryRequest;
import com.exchange.platform.analytics.service.impl.MasterDataServiceImpl;

/** 验证注册、三所合并发布和统一查询快照，不创建任何采集配置。 */
class TradeCalendarMasterDataTest {
    private final MasterDataTypeRegistry registry = new MasterDataTypeRegistry();

    /** 源日期支持 Tushare 紧凑格式，注册表仅含三个业务字段。 */
    @Test
    void calendarHasExactlyThreeFieldsAndDateBusinessKey() {
        MasterDataTypeDefinition definition = registry.require(MasterDataType.MARKET_TRADE_CAL);
        assertEquals(List.of("cal_date", "is_open", "pretrade_date"),
                definition.fields().stream().map(field -> field.fieldCode()).toList());
        assertEquals(List.of("cal_date"), definition.businessKeyFields());
        assertEquals(LocalDate.of(2026, 10, 1), MasterDataValueConverter.convert(definition.fields().get(0), "20261001"));
        assertThrows(IllegalArgumentException.class,
                () -> MasterDataValueConverter.convert(definition.fields().get(1), "0.5"));
    }

    /** 相同日期重复三次合并，不同开市状态拒绝整个发布。 */
    @Test
    void publicationMergesIdenticalRowsAndRejectsConflicts() {
        DatasetRowReader reader = mock(DatasetRowReader.class);
        MasterDataStore store = mock(MasterDataStore.class);
        MasterDataPublishExecutor executor = new MasterDataPublishExecutor(mock(MdSyncBatchMapper.class), reader, registry, store);
        PublishPlan plan = new PublishPlan(null, null, MasterDataType.MARKET_TRADE_CAL, "D",
                List.of("cal_date", "is_open", "pretrade_date"), List.of());
        MdSyncBatch batch = new MdSyncBatch().setMasterDataType(MasterDataType.MARKET_TRADE_CAL).setDatasetCode("D");
        Map<String, Object> source = Map.<String, Object>of("cal_date", "20261001", "is_open", "0", "pretrade_date", "20260930");
        when(reader.readAll(any())).thenReturn(List.of(source, source, source));
        executor.execute(batch, plan);
        verify(store, times(1)).upsert(any(), any());
        when(reader.readAll(any())).thenReturn(List.of(source,
                Map.of("cal_date", "20261001", "is_open", "1", "pretrade_date", "20260930")));
        assertThrows(IllegalArgumentException.class, () -> executor.execute(batch, plan));
    }

    /** 日历缺口和前一交易日链必须在发布及消费两端均被拒绝。 */
    @Test
    void unifiedQuerySnapshotRequiresCompleteCalendar() {
        MasterDataService service = mock(MasterDataService.class);
        List<Map<String, Object>> rows = List.of(row("2026-09-30", 1, "2026-09-29"), row("2026-10-01", 0, "2026-09-30"));
        when(service.queryPublished(any())).thenAnswer(call -> {
            PublishedMasterDataQueryRequest query = (com.exchange.platform.analytics.api.request.PublishedMasterDataQueryRequest) call.getArgument(0);
            assertEquals(MasterDataType.MARKET_TRADE_CAL, query.typeCode());
            assertEquals("cal_date", query.orderBy());
            return new PageResult<>(1, 200, 2, rows);
        });
        Map<String, Object> snapshot = MasterDataCalendarReader.read(service, LocalDate.of(2026, 10, 1));
        assertEquals("MARKET_TRADE_CAL", snapshot.get("typeCode"));
        assertEquals(2, ((List<?>) snapshot.get("rows")).size());
        doReturn(new PageResult<>(1, 200, 0, List.of())).when(service).queryPublished(any());
        assertThrows(BusinessException.class, () -> MasterDataCalendarReader.read(service, LocalDate.of(2026, 10, 1)));
        assertThrows(IllegalArgumentException.class, () -> MasterDataValidator.validateCalendar(List.of(
                row("2026-09-30", 1, "2026-09-29"), row("2026-10-02", 0, "2026-09-30"))));
        assertThrows(IllegalArgumentException.class, () -> MasterDataValidator.validateCalendar(List.of(
                row("2026-09-30", 1, "2026-09-29"), row("2026-10-01", 0, "2026-09-29"))));
    }

    /** 在隔离数据库上验证发布写入和统一查询，不使用日历专用 SQL 接口。 */
    @Test
    @org.junit.jupiter.api.condition.EnabledIfSystemProperty(named = "analytics.alert.mysql.integration", matches = "true")
    void publishedCalendarRoundTripsThroughUnifiedStoreAndQuery() throws Exception {
        try (AlertRuleMySqlFixture database = new AlertRuleMySqlFixture()) {
            MasterDataStore store = new MasterDataStore(database.jdbc);
            DatasetRowReader reader = mock(DatasetRowReader.class);
            MdSyncBatchMapper batches = mock(MdSyncBatchMapper.class);
            MdSyncBatch batch = new MdSyncBatch().setMasterDataType(MasterDataType.MARKET_TRADE_CAL).setDatasetCode("CAL");
            PublishPlan plan = new PublishPlan(null, null, MasterDataType.MARKET_TRADE_CAL, "CAL",
                    List.of("cal_date", "is_open", "pretrade_date"), List.of());
            Map<String, Object> holiday = row("2026-10-01", 0, "2026-09-30");
            when(reader.readAll(any())).thenReturn(List.of(row("2026-09-30", 1, "2026-09-29"), holiday, holiday, holiday));
            new MasterDataPublishExecutor(batches, reader, registry, store).execute(batch, plan);
            when(batches.selectList(any())).thenReturn(List.of(batch));
            MasterDataServiceImpl service = new com.exchange.platform.analytics.service.impl.MasterDataServiceImpl(batches, null,
                    registry, store, null);
            PageResult<Map<String, Object>> result = service.queryPublished(new com.exchange.platform.analytics.api.request.PublishedMasterDataQueryRequest(
                    MasterDataType.MARKET_TRADE_CAL, null, Map.of("cal_date", "2026-10-01"), Map.of(),
                    List.of(), "cal_date", true, 1, 200));
            assertEquals(1, result.total());
            assertEquals(3, result.records().get(0).size());
            assertEquals("2026-09-30", result.records().get(0).get("pretrade_date").toString());
            assertEquals(0, ((Number) result.records().get(0).get("is_open")).intValue());
            assertEquals(2, ((List<?>) MasterDataCalendarReader.read(service, LocalDate.of(2026, 10, 1)).get("rows")).size());
        }
    }

    /** 创建规范主数据记录，便于验证日期链。 */
    private Map<String, Object> row(String date, int open, String previous) {
        return Map.of("cal_date", LocalDate.parse(date), "is_open", open, "pretrade_date", LocalDate.parse(previous));
    }
}
