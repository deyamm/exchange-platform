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
    void rawMarketAndUnrelatedFinancialObservationDoNotReadCalendar() {
        addMetric("FIN", "FINANCIAL", "YEAR", "AMOUNT");
        MetricExpressionRequest raw = MetricAnalysisService.raw("raw", "CLOSE");
        MetricExpressionRequest financial = MetricAnalysisService.raw("fin", "FIN");
        evaluate("2026-10-08T18:00:00", List.of(raw), List.of(observation(financial, null, 2, "YEAR", "REPORT_PERIOD")));
        assertFalse(captured.containsKey("calendar"));
        verifyNoInteractions(masterData);
    }

    @Test
    void longHolidayObservationIncludesAggregationWarmupAndRightOperand() {
        MetricExpressionRequest left = expression("CLOSE", "AVG", 3, "TRADE_DAY", "CALENDAR", 1);
        MetricExpressionRequest right = expression("CLOSE", "AVG", 5, "TRADE_DAY", "CALENDAR", 1);
        missingPrices.add("2026-09-29");
        evaluate("2026-10-08T17:29:59", List.of(), List.of(observation(left, right, 3, "TRADE_DAY", "CALENDAR")));
        assertRange("2026-09-22", "2026-10-08"); // 7 个开市日，不能跳过缺行情的 9 月 29 日。
    }

    @Test
    void tradeBarWarmupDoesNotExpandCalendarButDisplayAnchorsDo() {
        missingPrices.addAll(List.of("2026-09-28", "2026-09-29"));
        evaluate("2026-10-08T18:00:00", List.of(expression("CLOSE", "AVG", 100, "TRADE_DAY", "TRADE_BAR", 3)), List.of());
        assertRange("2026-09-29", "2026-10-08");
    }

    @Test
    void cgrUsesOneExtraInputAndAnnualizationUsesPreviousFullYearOnlyWhenRequested() {
        MetricExpressionRequest cgr = expression("CLOSE", "CGR", 2, "TRADE_DAY", "CALENDAR", 1);
        evaluate("2026-10-08T18:00:00", List.of(cgr), List.of());
        assertRange("2026-09-29", "2026-10-08");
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

    private Map<String, Object> python(Map<String, Object> plan) throws Exception {
        Path root = Path.of("").toAbsolutePath();
        while (!Files.isDirectory(root.resolve("data-server")))
            root = root.getParent();
        String script = """
                import json,sys
                from datetime import date
                from app.service.analytics.expression_evaluator import Evaluator,digest,VERSION
                q=json.load(sys.stdin); p=q['plan']; full=q['full']; sources={}
                assert p['planHash']==digest({k:v for k,v in p.items() if k not in {'planHash','targetCodes'}})
                for b in p['bindings']:
                    for m in b['metrics']:
                        caps=dict(b['temporal'],**m['capabilities'])
                        rows=[dict(periodKey=r['cal_date'],sourceTime=r['cal_date'],value=str(100+i))
                              for i,r in enumerate(full) if r['is_open'] and r['cal_date'] not in q['missing']]
                        if caps.get('financial'):
                            rows=[dict(periodKey=f'{y}-12-31',sourceTime=f'{y+1}-04-30',value=str(y)) for y in range(2020,2027)]
                        sources[m['metricCode']]=dict(rows=rows,capabilities=caps,outputUnit=m['outputUnit'])
                selected=p.get('calendar',{}).get('rows',[])
                def calculate(calendar):
                    opens=[date.fromisoformat(r['cal_date']) for r in calendar if r['is_open']]
                    evaluator=Evaluator(sources,p['effectiveAsOfTime'],opens,
                                     selected[0]['cal_date'] if selected else None,
                                     calendar[-1]['cal_date'] if calendar else None)
                    return evaluator,evaluator.evaluate(
                                         p['expressions'],p['conditionGroups'],p['groupOperator'],'FULL')
                evaluator,result=calculate(selected)
                _,expected=calculate(full)
                assert result==expected, 'bounded calendar changed Python values or evidence'
                metadata=result.pop('metadata'); result.pop('effectiveAsOfTime',None)
                result['targetCode']='T'
                json.dump(dict(schemaVersion=2,executionId=p['executionId'],planHash=p['planHash'],
                          calculationVersion=VERSION,targetType=p['targetType'],effectiveAsOfTime=p['effectiveAsOfTime'],
                          complete=True,truncated=False,metadata=metadata,targets=[result]),sys.stdout)
                """;
        Process process = new ProcessBuilder(System.getProperty("analytics.python", "python3"), "-c", script)
                .directory(root.resolve("data-server").toFile()).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        try (var out = process.getOutputStream()) {
            out.write(MetricAnalysisService.json(Map.of("plan", plan, "full", fullCalendar.values(), "missing", missingPrices))
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        String response = new String(process.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor(), "真实 Python 求值器应返回一致的计算结果");
        return MetricAnalysisService.map(new com.fasterxml.jackson.databind.ObjectMapper().readValue(response, Map.class));
    }
}
