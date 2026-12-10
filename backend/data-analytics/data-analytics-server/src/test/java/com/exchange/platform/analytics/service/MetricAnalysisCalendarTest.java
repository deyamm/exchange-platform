package com.exchange.platform.analytics.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.exchange.platform.analytics.api.enums.CommonStatus;
import com.exchange.platform.analytics.api.enums.MasterDataType;
import com.exchange.platform.analytics.api.request.*;
import com.exchange.platform.analytics.client.CollectionDatasetMetadataClient;
import com.exchange.platform.analytics.entity.AppMetric;
import com.exchange.platform.analytics.mapper.MetricMapper;
import com.exchange.platform.analytics.service.support.MetricAnalysisService;
import com.exchange.platform.collection.api.enums.DatasetStatus;
import com.exchange.platform.collection.api.response.execution.DatasetTemporalMetadataView;
import com.exchange.platform.collection.api.response.execution.MetricDatasetExecutionView;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.data.client.DataServiceClient;

/** 对比完整日历与按需日历的真实 Python 计算结果，并检查主数据查询范围。 */
class MetricAnalysisCalendarTest {
    private final MetricMapper metrics = mock(MetricMapper.class);
    private final CollectionDatasetMetadataClient datasets = mock(CollectionDatasetMetadataClient.class);
    private final DataServiceClient client = mock(DataServiceClient.class);
    private final MasterDataService masterData = mock(MasterDataService.class);
    private final MetricAnalysisService planner = new MetricAnalysisService(metrics, datasets, client, masterData);
    private final Map<String, MetricDatasetExecutionView> bindings = new LinkedHashMap<>();
    private final List<AppMetric> definitions = new ArrayList<>();
    private final NavigableMap<String, Map<String, Object>> fullCalendar = new TreeMap<>();
    private final List<String> queried = new ArrayList<>();
    private final Set<String> missingPrices = new HashSet<>();
    private Map<String, Object> captured;

    @BeforeEach
    void fixture() throws Exception {
        // 仅测试夹具按星期造日历，并显式安排长假和周内休市；生产代码必须服从主数据。
        LocalDate previous = LocalDate.of(2019, 12, 31);
        for (LocalDate day = LocalDate.of(2020, 1, 1); day.isBefore(LocalDate.of(2028, 1, 1)); day = day.plusDays(1)) {
            boolean holiday = day.getMonthValue() == 10 && day.getDayOfMonth() <= 7
                    || day.equals(LocalDate.of(2026, 5, 29));
            boolean open = day.getDayOfWeek().getValue() <= 5 && !holiday;
            fullCalendar.put(day.toString(), Map.of("cal_date", day.toString(), "is_open", open ? 1 : 0,
                    "pretrade_date", previous.toString()));
            if (open)
                previous = day;
        }
        addMetric("CLOSE", "MARKET", "DAY", "PRICE");
        when(metrics.selectList(any())).thenReturn(definitions);
        when(datasets.getDatasetsForMetricExecution(any())).thenReturn(bindings);
        when(masterData.queryPublished(any())).thenAnswer(call -> {
            PublishedMasterDataQueryRequest query = call.getArgument(0);
            assertEquals(MasterDataType.MARKET_TRADE_CAL, query.typeCode());
            assertEquals(Map.of(), query.equalsFilters());
            assertEquals(Set.of("cal_date"), query.inFilters().keySet());
            assertEquals("cal_date", query.orderBy());
            assertEquals(1, query.pageNo());
            List<Object> dates = query.inFilters().get("cal_date");
            assertTrue(dates.size() <= 200);
            assertEquals(dates.size(), query.pageSize());
            List<Map<String, Object>> rows = new ArrayList<>();
            for (Object date : dates) {
                queried.add(date.toString());
                if (fullCalendar.containsKey(date.toString()))
                    rows.add(fullCalendar.get(date.toString()));
            }
            return new PageResult<>(1, query.pageSize(), rows.size(), rows);
        });
        when(client.evaluateMetricAnalysis(any())).thenAnswer(call -> {
            captured = new LinkedHashMap<>(call.getArgument(0));
            return python(captured);
        });
    }

    private void addMetric(String code, String category, String unit, String semantic) {
        definitions.add(new AppMetric().setMetricCode(code).setMetricName(code).setDatasetCode(code).setFieldCode("V")
                .setSemanticType(semantic).setTargetType("STOCK").setStatus(CommonStatus.ENABLED).setUnit("CNY"));
        MetricDatasetExecutionView binding = new MetricDatasetExecutionView();
        binding.setDatasetCode(code);
        binding.setDatasetStatus(DatasetStatus.ENABLED);
        binding.setAssetType(MarketAssetType.STOCK);
        binding.setStorageType("MYSQL");
        binding.setDataSourceCode("exchange");
        binding.setSchemaName("type_exchange_data");
        binding.setTableName(code.toLowerCase(Locale.ROOT));
        binding.setTargetCodeColumn("symbol");
        binding.setDataTimeColumn("period");
        binding.setFields(Map.of("V", "value", "time", "period", "available", "available"));
        binding.setFieldTypes(Map.of("V", "DECIMAL", "time", "DATE", "available", "DATE"));
        DatasetTemporalMetadataView temporal = new DatasetTemporalMetadataView();
        temporal.setCategory(category);
        temporal.setUnit(unit);
        temporal.setInterval(1);
        temporal.setTimeField("time");
        temporal.setAvailableTimeField("available");
        binding.setTemporalMetadata(temporal);
        bindings.put(code, binding);
    }

    private MetricExpressionRequest expression(String code, String method, int length, String unit, String basis,
            int displayLength) {
        Map<String, Object> aggregation = new LinkedHashMap<>();
        aggregation.put("method", method);
        if (!"NONE".equals(method))
            aggregation.put("window", Map.of("length", length, "unit", unit, "basis", basis));
        if ("CGR".equals(method))
            aggregation.put("rateBasis", "PER_PERIOD");
        return new MetricExpressionRequest(null, code, "NONE".equals(method) ? Map.of("unit", unit, "basis", basis) : null,
                aggregation, null, displayLength);
    }

    private MetricConditionGroupRequest observation(MetricExpressionRequest left, MetricExpressionRequest right,
            int count, String unit, String basis) {
        return new MetricConditionGroupRequest(List.of(new MetricConditionRequest("observed", left, "GT",
                right == null ? Map.of("kind", "CONSTANT", "value", "0")
                        : Map.of("kind", "METRIC", "expression", MetricAnalysisService.map(right)),
                Map.of("mode", "ALL", "window", Map.of("length", count, "unit", unit, "basis", basis)), null)));
    }

    private void evaluate(String asOf, List<MetricExpressionRequest> expressions, List<MetricConditionGroupRequest> groups) {
        planner.evaluate(MarketAssetType.STOCK, List.of("T"), expressions, groups, "AND", LocalDateTime.parse(asOf), 2, "FULL");
    }

    private void assertRange(String start, String end) {
        List<Map<String, Object>> rows = MetricAnalysisService.list(MetricAnalysisService.map(captured.get("calendar")).get("rows"));
        assertEquals(start, rows.get(0).get("cal_date"));
        assertEquals(end, rows.get(rows.size() - 1).get("cal_date"));
        assertEquals(java.time.temporal.ChronoUnit.DAYS.between(LocalDate.parse(start), LocalDate.parse(end)) + 1, rows.size());
        assertEquals(rows.size(), queried.size(), "读取的每个日期都应被使用，且请求内不应重复读取");
        assertEquals(new HashSet<>(queried).size(), queried.size());
    }

    @Test
    void rawMarketUsesTradeDayMarginAndFinancialObservationKeepsOwnRange() {
        addMetric("FIN", "FINANCIAL", "YEAR", "AMOUNT");
        MetricExpressionRequest raw = MetricAnalysisService.raw("raw", "CLOSE");
        MetricExpressionRequest financial = MetricAnalysisService.raw("fin", "FIN");
        evaluate("2026-10-08T18:00:00", List.of(raw), List.of(observation(financial, null, 2, "YEAR", "REPORT_PERIOD")));
        assertTrue(captured.containsKey("calendar"));
        Map<String, Object> marketRange = readRange("CLOSE");
        long openDays = fullCalendar.subMap(marketRange.get("startInclusive").toString(), true,
                marketRange.get("endExclusive").toString(), false).values().stream()
                .filter(row -> Integer.valueOf(1).equals(row.get("is_open"))).count();
        assertEquals(21, openDays, "最新原值首轮保留 1 + 20 个交易日");
        assertEquals("2023-12-31", readRange("FIN").get("startInclusive"));
        assertEquals("2026-10-08", readRange("FIN").get("availableBefore"));
    }

    @Test
    void longHolidayObservationIncludesAggregationWarmupAndRightOperand() {
        MetricExpressionRequest left = expression("CLOSE", "AVG", 3, "TRADE_DAY", "CALENDAR", 1);
        MetricExpressionRequest right = expression("CLOSE", "AVG", 5, "TRADE_DAY", "CALENDAR", 1);
        missingPrices.add("2026-09-29");
        evaluate("2026-10-08T17:29:59", List.of(), List.of(observation(left, right, 3, "TRADE_DAY", "CALENDAR")));
        assertRange("2026-08-25", "2026-10-08"); // 7 个依赖开市日加 20 日冗余，窗口内缺行情仍不跳过。
    }

    @Test
    void tradeBarInitialReadIncludesDisplayWarmupAndTwentyTradeDays() {
        missingPrices.addAll(List.of("2026-09-28", "2026-09-29"));
        evaluate("2026-10-08T18:00:00", List.of(expression("CLOSE", "AVG", 100, "TRADE_DAY", "TRADE_BAR", 3)), List.of());
        assertRange("2026-04-14", "2026-10-08");
    }

    @Test
    void cgrUsesOneExtraInputAndAnnualizationUsesPreviousFullYearOnlyWhenRequested() {
        MetricExpressionRequest cgr = expression("CLOSE", "CGR", 2, "TRADE_DAY", "CALENDAR", 1);
        evaluate("2026-10-08T18:00:00", List.of(cgr), List.of());
        assertRange("2026-09-01", "2026-10-08");
        queried.clear();
        Map<String, Object> annual = new LinkedHashMap<>(cgr.aggregation());
        annual.put("rateBasis", "ANNUALIZED");
        evaluate("2026-10-08T18:00:00", List.of(new MetricExpressionRequest("annual", "CLOSE", null, annual)), List.of());
        assertRange("2025-01-01", "2026-10-08");
    }

    @Test
    void monthlyObservationWithRawOperandsReadsPreviousPeriodAndCurrentPeriodEnd() {
        evaluate("2026-05-06T18:00:00", List.of(), List.of(observation(MetricAnalysisService.raw("r", "CLOSE"), null,
                3, "MONTH", "CALENDAR")));
        assertRange("2026-02-01", "2026-05-31");
    }

    @Test
    void priceObservationAndStandaloneDisplayRetainTheirDifferentPartialPeriodRules() {
        MetricExpressionRequest avg = expression("CLOSE", "AVG", 3, "MONTH", "CALENDAR", 1);
        evaluate("2026-05-06T18:00:00", List.of(), List.of(observation(avg, null, 3, "MONTH", "CALENDAR")));
        assertRange("2026-01-01", "2026-05-31");
    }

    @Test
    void missingCurrentPriceStillHasPriorCompletedPeriodWarmup() {
        missingPrices.addAll(fullCalendar.subMap("2026-05-01", true, "2026-05-31", true).keySet());
        evaluate("2026-05-06T18:00:00", List.of(expression("CLOSE", "AVG", 3, "MONTH", "CALENDAR", 1)), List.of());
        assertRange("2026-02-01", "2026-05-31");
    }

    @Test
    void periodCompletionUsesLastPlannedOpenDayAndExactReadinessBoundary() {
        MetricExpressionRequest month = expression("CLOSE", "NONE", 1, "MONTH", "CALENDAR", 1);
        evaluate("2026-05-28T17:29:59", List.of(month), List.of());
        assertRange("2026-04-01", "2026-05-31");
        queried.clear();
        evaluate("2026-05-28T17:30:00", List.of(month), List.of());
        assertRange("2026-05-01", "2026-05-31");
    }

    @Test
    void allCoarsePeriodUnitsIncludeDisplayAndGrowthWarmupAcrossYearBoundary() {
        Map<String, List<String>> cases = Map.of(
                "WEEK", List.of("2025-12-01", "2026-01-11"),
                "MONTH", List.of("2025-08-01", "2026-01-31"),
                "QUARTER", List.of("2024-10-01", "2026-03-31"),
                "HALF_YEAR", List.of("2023-07-01", "2026-06-30"),
                "YEAR", List.of("2021-01-01", "2026-12-31"));
        for (Map.Entry<String, List<String>> entry : cases.entrySet()) {
            queried.clear();
            evaluate("2026-01-06T18:00:00", List.of(expression("CLOSE", "CGR", 2, entry.getKey(), "CALENDAR", 3)), List.of());
            assertRange(entry.getValue().get(0), entry.getValue().get(1));
        }
    }

    @Test
    void missingFutureDateFailsBeforeCallingPython() {
        fullCalendar.remove("2026-05-30");
        assertThrows(BusinessException.class, () -> evaluate("2026-05-06T18:00:00",
                List.of(expression("CLOSE", "NONE", 1, "MONTH", "CALENDAR", 1)), List.of()));
        verifyNoInteractions(client);
    }

    @Test
    void badPreviousTradeChainIsRejected() {
        fullCalendar.put("2026-10-08", Map.of("cal_date", "2026-10-08", "is_open", 1, "pretrade_date", "2026-09-29"));
        assertThrows(BusinessException.class, () -> evaluate("2026-10-08T18:00:00",
                List.of(expression("CLOSE", "AVG", 3, "TRADE_DAY", "CALENDAR", 1)), List.of()));
        verifyNoInteractions(client);
    }

    /** 从已捕获的执行计划检查单个 Dataset 的 SQL 边界。 */
    private Map<String, Object> readRange(String dataset) {
        return MetricAnalysisService.list(captured.get("bindings")).stream()
                .filter(binding -> dataset.equals(binding.get("datasetCode")))
                .map(binding -> MetricAnalysisService.map(binding.get("readRange")))
                .findFirst().orElseThrow();
    }

    @Test
    void dailyAverageRangeIncludesObservationWarmupAndExactReadinessBoundary() {
        MetricExpressionRequest avg = expression("CLOSE", "AVG", 30, "TRADE_DAY", "TRADE_BAR", 1);
        evaluate("2026-10-08T17:29:59", List.of(), List.of(observation(avg, null, 10, "TRADE_DAY", "CALENDAR")));
        Map<String, Object> range = readRange("CLOSE");
        assertEquals("2026-10-08", range.get("endExclusive"));
        long days = fullCalendar.subMap(range.get("startInclusive").toString(), true,
                range.get("endExclusive").toString(), false).values().stream()
                .filter(row -> Integer.valueOf(1).equals(row.get("is_open"))).count();
        assertEquals(59, days, "30 + 10 - 1 个输入加 20 个交易日冗余");
        queried.clear();
        evaluate("2026-10-08T17:30:00", List.of(avg), List.of());
        assertEquals("2026-10-09", readRange("CLOSE").get("endExclusive"));
    }

    @Test
    void coarsePeriodsHaveSpecificMarginsAndFreezeFallbackDates() {
        Map<String, String> expected = Map.of(
                "WEEK", "2026-03-16", "MONTH", "2025-12-01", "QUARTER", "2025-04-01",
                "HALF_YEAR", "2024-01-01", "YEAR", "2022-01-01");
        for (Map.Entry<String, String> entry : expected.entrySet()) {
            queried.clear();
            evaluate("2026-05-06T18:00:00", List.of(expression("CLOSE", "AVG", 3, entry.getKey(), "CALENDAR", 1)), List.of());
            Map<String, Object> range = readRange("CLOSE");
            assertEquals(entry.getValue(), range.get("startInclusive"), entry.getKey());
            assertEquals("2026-05-07", range.get("endExclusive"));
            LocalDate initial = LocalDate.parse(entry.getValue());
            List<Map<String, Object>> fallbacks = MetricAnalysisService.list(range.get("fallbackRanges"));
            assertEquals(List.of(initial.minusYears(1).toString(), initial.minusYears(5).toString(),
                    initial.minusYears(20).toString()),
                    fallbacks.stream().map(bounds -> bounds.get("startInclusive")).toList());
            assertTrue(fallbacks.stream().allMatch(bounds -> range.get("endExclusive").equals(bounds.get("endExclusive"))));
        }
    }

    @Test
    void financialRangeUsesDisclosureYearAndIncludesQuarterDifference() {
        definitions.clear();
        bindings.clear();
        addMetric("FIN", "FINANCIAL", "QUARTER", "AMOUNT");
        MetricExpressionRequest financial = new MetricExpressionRequest("fin", "FIN", null,
                Map.of("method", "AVG", "window", Map.of("length", 3, "unit", "YEAR", "basis", "REPORT_PERIOD")),
                Map.of("reportType", "H1", "valueMode", "QUARTER"), 1);
        evaluate("2026-08-31T23:59:59", List.of(financial), List.of());
        assertEquals("2022-03-31", readRange("FIN").get("startInclusive"));
        assertEquals("2026-08-31", readRange("FIN").get("availableBefore"));
        verifyNoInteractions(masterData);
        evaluate("2026-09-01T00:00:00", List.of(financial), List.of());
        assertEquals("2023-03-31", readRange("FIN").get("startInclusive"));
        assertEquals("2026-09-02", readRange("FIN").get("endExclusive"));
    }

    @Test
    void nativeCalendarSourcesPlanDayWeekMonthAndLargerUnitsWithoutTradeCalendar() {
        Map<String, String> expected = Map.of("DAY", "2026-04-03", "WEEK", "2026-03-30",
                "MONTH", "2025-12-01", "QUARTER", "2025-04-01", "HALF_YEAR", "2024-01-01",
                "YEAR", "2022-01-01");
        for (Map.Entry<String, String> entry : expected.entrySet()) {
            definitions.clear();
            bindings.clear();
            addMetric("SOURCE", "GENERAL", entry.getKey(), "AMOUNT");
            MetricExpressionRequest value = "WEEK".equals(entry.getKey())
                    ? MetricAnalysisService.raw("native", "SOURCE")
                    : expression("SOURCE", "AVG", 3, entry.getKey(), "CALENDAR", 1);
            evaluate("2026-05-06T18:00:00", List.of(value), List.of());
            assertEquals(entry.getValue(), readRange("SOURCE").get("startInclusive"), entry.getKey());
            assertEquals("2026-05-07", readRange("SOURCE").get("endExclusive"));
            assertEquals("2026-05-06", readRange("SOURCE").get("availableBefore"));
            assertFalse(captured.containsKey("calendar"));
        }
        verifyNoInteractions(masterData);
    }

    private Map<String, Object> python(Map<String, Object> plan) throws Exception {
        Path root = Path.of("").toAbsolutePath();
        while (!Files.isDirectory(root.resolve("data-server")))
            root = root.getParent();
        String script = """
                import asyncio,json,sys
                from datetime import date
                from unittest.mock import patch
                from app.schemas.analytics.metric_analysis import MetricAnalysisQuery
                from app.service.analytics.metric_analysis_service import MetricAnalysisService
                from app.service.analytics.expression_evaluator import Evaluator,digest,VERSION
                q=json.load(sys.stdin); p=q['plan']; full=q['full']; sources={}
                assert p['planHash']==digest({k:v for k,v in p.items() if k not in {'planHash','targetCodes'}})
                for b in p['bindings']:
                    for m in b['metrics']:
                        caps=dict(b['temporal'],**m['capabilities'])
                        rows=[dict(periodKey=r['cal_date'],sourceTime=r['cal_date'],sourceVersion='',value=str(100+i))
                              for i,r in enumerate(full) if r['is_open'] and r['cal_date'] not in q['missing']]
                        if caps.get('financial'):
                            reports={'Q1':('03-31','04-20'),'H1':('06-30','08-20'),
                                     'Q3':('09-30','10-20'),'ANNUAL':('12-31','04-20')}
                            rows=[dict(periodKey=f'{y}-{period}',
                                       sourceTime=f'{y+(report=="ANNUAL")}-{published}',sourceVersion='',
                                       value=str(y*100+int(period[:2])*10))
                                  for y in range(2020,2027) for report,(period,published) in reports.items()
                                  if report in caps['reportTypes']]
                        sources[m['metricCode']]=dict(rows=rows,capabilities=caps,outputUnit=m['outputUnit'])
                selected=p.get('calendar',{}).get('rows',[])
                opens=[date.fromisoformat(r['cal_date']) for r in full if r['is_open']]
                expected=Evaluator(sources,p['effectiveAsOfTime'],opens,
                                   selected[0]['cal_date'] if selected else None,full[-1]['cal_date']).evaluate(
                                   p['expressions'],p['conditionGroups'],p['groupOperator'],'FULL')
                class Rows:
                    def __init__(self,rows): self.rows=rows
                    def mappings(self): return self
                    def all(self): return self.rows
                class Engine:
                    def connect(self): return self
                    async def __aenter__(self): return self
                    async def __aexit__(self,*args): pass
                    async def execute(self,sql,params):
                        binding=next(b for b in p['bindings'] if ('`'+b['tableName']+'`') in str(sql))
                        metrics=binding['metrics']; result=[]
                        assert 'DENSE_RANK' not in str(sql)
                        assert '>= :start_inclusive' in str(sql) and '< :end_exclusive' in str(sql)
                        for i,row in enumerate(sources[metrics[0]['metricCode']]['rows']):
                            period=date.fromisoformat(row['periodKey'])
                            available=row['sourceTime']
                            if not params['start_inclusive'] <= period < params['end_exclusive']: continue
                            if 'available_before' in params:
                                if available >= str(params['available_before']): continue
                            elif available > str(params['as_of']): continue
                            point=dict(target_code='T',period_key=row['periodKey'],source_time=available,source_version='')
                            for n,m in enumerate(metrics): point[f'metric_{n}']=sources[m['metricCode']]['rows'][i]['value']
                            result.append(point)
                        return Rows(result)
                with patch('app.service.analytics.metric_analysis_service.get_engine_by_schema',return_value=Engine()):
                    actual=asyncio.run(MetricAnalysisService().evaluate(MetricAnalysisQuery(**p)))
                metadata=expected.pop('metadata'); expected.pop('effectiveAsOfTime',None)
                expected['targetCode']='T'
                assert actual['targets']==[expected], 'bounded SQL range changed values or evidence'
                assert actual['metadata']==metadata, 'bounded SQL range changed metadata'
                json.dump(actual,sys.stdout)
                """;
        Process process = new ProcessBuilder(System.getProperty("analytics.python", "python3"), "-c", script)
                .directory(root.resolve("data-server").toFile()).start();
        try (var out = process.getOutputStream()) {
            out.write(MetricAnalysisService.json(Map.of("plan", plan, "full", fullCalendar.values(), "missing", missingPrices))
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        String response = new String(process.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        String errors = new String(process.getErrorStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor(), "真实 Python 求值器应返回一致的计算结果：" + errors);
        return MetricAnalysisService.map(new com.fasterxml.jackson.databind.ObjectMapper().readValue(response, Map.class));
    }
}
