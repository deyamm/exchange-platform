package com.exchange.platform.analytics.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.util.*;
import org.junit.jupiter.api.*;
import com.exchange.platform.analytics.api.enums.CommonStatus;
import com.exchange.platform.analytics.api.request.*;
import com.exchange.platform.analytics.client.CollectionDatasetMetadataClient;
import com.exchange.platform.analytics.entity.AppMetric;
import com.exchange.platform.analytics.mapper.MetricMapper;
import com.exchange.platform.analytics.service.support.*;
import com.exchange.platform.collection.api.enums.DatasetStatus;
import com.exchange.platform.collection.api.response.execution.MetricDatasetExecutionView;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.data.client.DataServiceClient;
import com.exchange.platform.collection.api.response.execution.DatasetTemporalMetadataView;

class MetricAnalysisServiceTest {
    final MetricMapper metrics = mock(MetricMapper.class);
    final CollectionDatasetMetadataClient datasets = mock(CollectionDatasetMetadataClient.class);
    final DataServiceClient client = mock(DataServiceClient.class);
    final MetricAnalysisService planner = new MetricAnalysisService(metrics, datasets, client,
            mock(MasterDataService.class));
    final List<Map<String, Object>> captured = new ArrayList<>();
    java.util.function.Consumer<Map<String, Object>> responseChange = response -> {};

    @BeforeEach
    void fixture() {
        when(metrics.selectList(any())).thenReturn(List.of(new AppMetric().setMetricCode("CLOSE").setMetricName("收盘价")
                .setDatasetCode("D").setFieldCode("C").setSemanticType("PRICE").setTargetType("STOCK")
                .setStatus(CommonStatus.ENABLED).setUnit("CNY")));
        MetricDatasetExecutionView b = new MetricDatasetExecutionView();
        b.setDatasetCode("D");
        b.setDatasetStatus(DatasetStatus.ENABLED);
        b.setAssetType(MarketAssetType.STOCK);
        b.setStorageType("MYSQL");
        b.setDataSourceCode("exchange");
        b.setSchemaName("type_exchange_data");
        b.setTableName("daily");
        b.setTargetCodeColumn("symbol");
        b.setDataTimeColumn("trade_date");
        b.setFields(Map.of("C", "close", "time", "trade_date"));
        b.setFieldTypes(Map.of("C", "DECIMAL", "time", "DATE"));
        DatasetTemporalMetadataView temporal = new com.exchange.platform.collection.api.response.execution.DatasetTemporalMetadataView();
        temporal.setCategory("GENERAL");
        temporal.setUnit("DAY");
        temporal.setInterval(1);
        temporal.setTimeField("time");
        b.setTemporalMetadata(temporal);
        when(datasets.getDatasetsForMetricExecution(any())).thenReturn(Map.of("D", b));
        when(client.evaluateMetricAnalysis(any())).thenAnswer(call -> {
            Map<String, Object> plan = call.getArgument(0);
            captured.add(new LinkedHashMap<>(plan));
            LinkedHashMap<String, Object> sources = new LinkedHashMap<String, Object>();
            for (Object code : (List<?>) plan.get("targetCodes"))
                sources.put(code.toString(), Map.of("CLOSE",
                        Map.of("rows", List.of(Map.of("periodKey", "2026-12-01", "value", "123.123456789012345678")),
                                "capabilities",
                                Map.of("dataType", "NUMBER", "semanticType", "PRICE", "methods", List.of("NONE"),
                                        "geometricModes", List.of("VALUE"), "periods", List.of()),
                                "outputUnit", "PRICE")));
            Map<String, Map<String, Object>> result = TemporalTestSupport.evaluate(Map.of("sources", sources, "expressions", plan.get("expressions"),
                    "groups", plan.get("conditionGroups"), "groupOperator", plan.get("groupOperator"), "targetType",
                    "STOCK", "plan", plan));
            Map<String, Object> metadata = MetricAnalysisService.map(result.values().iterator().next().get("metadata"));
            result.values().forEach(row -> { row.remove("metadata"); row.remove("effectiveAsOfTime"); row.remove("targetType"); });
            Map<String, Object> response = new LinkedHashMap<>(Map.of("schemaVersion", 2, "executionId", plan.get("executionId"), "planHash",
                    plan.get("planHash"), "calculationVersion", MetricAnalysisService.VERSION, "complete", true,
                    "truncated", false, "targets", new ArrayList<>(result.values())));
            response.put("metadata", metadata);
            response.put("targetType", "STOCK");
            response.put("effectiveAsOfTime", plan.get("effectiveAsOfTime"));
            responseChange.accept(response);
            return response;
        });
    }

    Map<String, Map<String, Object>> run(List<String> targets) {
        return planner.evaluate(MarketAssetType.STOCK, targets, List.of(MetricAnalysisService.raw("price", "CLOSE")),
                List.of(), "AND", null, 2, "AUTO").targets();
    }

    @Test
    void batchesShareOneCutoffAndIdentityAndPythonVerifiesExpressionSemanticKey() {
        responseChange = response -> {
            Map<String, Object> metadata = MetricAnalysisService.map(response.get("metadata"));
            Map<String, Object> series = MetricAnalysisService.map(metadata.get("series"));
            series.put("batch-" + captured.size(), Map.of("metricCode", "CLOSE"));
            metadata.put("series", series);
            response.put("metadata", metadata);
        };
        MetricAnalysisService.Evaluation evaluation = planner.evaluate(MarketAssetType.STOCK,
                java.util.stream.IntStream.range(0, 201).mapToObj(i -> "T" + i).toList(),
                List.of(MetricAnalysisService.raw("price", "CLOSE")), List.of(), "AND", null, 2, "AUTO");
        Map<String, Map<String, Object>> result = evaluation.targets();
        assertEquals(201, result.size());
        assertEquals(2, captured.size());
        assertEquals(captured.get(0).get("effectiveAsOfTime"), captured.get(1).get("effectiveAsOfTime"));
        assertEquals(captured.get(0).get("planHash"), captured.get(1).get("planHash"));
        assertEquals("123.123456789012345678", MetricAnalysisService.values(result.get("T0")).get("price"));
        assertTrue(MetricAnalysisService.list(captured.get(0).get("expressions")).get(0).containsKey("expressionKey"));
        assertTrue(result.values().stream().noneMatch(row -> row.containsKey("metadata")));
        assertTrue(MetricAnalysisService.map(MetricAnalysisService.map(
                evaluation.displayMetadata().get("metadata")).get("series")).keySet().containsAll(List.of("batch-1", "batch-2")));
        assertEquals("NUMBER", MetricAnalysisService.map(MetricAnalysisService.map(
                MetricAnalysisService.map(evaluation.displayMetadata().get("metadata")).get("expressions")).get("price")).get("dataType"));
        verify(metrics, times(1)).selectList(any());
        verify(datasets, times(1)).getDatasetsForMetricExecution(any());
        verify(datasets, never()).getDatasetsForMetricConfiguration(any());
    }

    @Test
    void emptyScopeRetainsCompiledDisplayDefinitionsWithoutPythonOrMetadataRequery() {
        MetricAnalysisService.Evaluation evaluation = planner.evaluate(MarketAssetType.STOCK, List.of(),
                List.of(MetricAnalysisService.raw("price", "CLOSE")), List.of(), "AND", null, 2, "AUTO");
        assertTrue(evaluation.targets().isEmpty());
        AnalysisExecutionContextFactory factory = new AnalysisExecutionContextFactory(
                new AnalysisParameterCodec(new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules()),
                mock(MarketTargetService.class));
        var context = factory.create(Map.of("targetType", "STOCK"), List.of(), evaluation);
        assertEquals(evaluation.executionId(), context.getExecutionId());
        Map<String, Object> definition = MetricAnalysisService.map(
                MetricAnalysisService.map(context.getDisplayMetadata().get("metrics")).get("CLOSE"));
        assertEquals("收盘价", definition.get("metricName"));
        assertEquals("DECIMAL", definition.get("valueType"));
        verify(metrics, times(1)).selectList(any());
        verify(datasets, times(1)).getDatasetsForMetricExecution(any());
        verify(datasets, never()).getDatasetsForMetricConfiguration(any());
        verifyNoInteractions(client);
    }

    @Test
    void rejectsMissingMetadataAndDanglingObservationReferences() {
        MetricConditionRequest condition = new MetricConditionRequest("c", MetricAnalysisService.raw("price", "CLOSE"),
                "LT", Map.of("kind", "CONSTANT", "value", "130"), null, null);
        for (String defect : List.of("index", "valueRef", "metadata", "targetType")) {
            responseChange = response -> {
                Map<String, Object> row = MetricAnalysisService.list(response.get("targets")).get(0);
                switch (defect) {
                case "index" -> {
                    Map<String, Object> proof = MetricAnalysisService.map(MetricAnalysisService.map(row.get("conditionResults")).get("c"));
                    proof.put("lastPointIndex", 99);
                    row.put("conditionResults", Map.of("c", proof));
                }
                case "valueRef" -> {
                    Map<String, Object> observations = MetricAnalysisService.map(row.get("observationPoints"));
                    MetricAnalysisService.list(observations.get("c")).get(0).put("leftValueRef", "missing");
                    row.put("observationPoints", observations);
                }
                case "metadata" -> response.put("metadata", Map.of("expressions", Map.of()));
                case "targetType" -> response.put("targetType", "INDEX");
                }
            };
            assertThrows(BusinessException.class, () -> planner.evaluate(MarketAssetType.STOCK, List.of("T0"),
                    List.of(), List.of(new MetricConditionGroupRequest(List.of(condition))), "AND", null, 2, "SUMMARY"), defect);
        }
    }

    @Test
    void rejectsWrongPlanMissingTargetsAndMissingExpressions() {
        for (String defect : List.of("planHash", "targets", "expression")) {
            doAnswer(call -> {
                Map<String, Object> plan = call.getArgument(0);
                return Map.of("schemaVersion", 2, "executionId", plan.get("executionId"), "planHash",
                        defect.equals("planHash") ? "wrong" : plan.get("planHash"), "calculationVersion",
                        MetricAnalysisService.VERSION, "complete", true, "truncated", false, "targets",
                        defect.equals("targets") ? List.of()
                                : List.of(Map.of("targetCode", "T0", "targetType", "STOCK", "groupTruth", "TRUE",
                                        "expressionValues", Map.of(), "conditionResults", Map.of(), "inputFingerprint",
                                        "proof")));
            }).when(client).evaluateMetricAnalysis(any());
            assertThrows(BusinessException.class, () -> run(List.of("T0")));
        }
    }

    @Test
    void coarsePolicyAndRightDependenciesAreCollected() {
        List<String> policy = com.exchange.platform.analytics.api.support.MetricAggregationPolicy.methods("NUMBER", "AMOUNT");
        assertTrue(policy.containsAll(List.of("SUM", "AVG", "CGR")));
        assertFalse(com.exchange.platform.analytics.api.support.MetricAggregationPolicy.methods("NUMBER", "PERCENT")
                .contains("CGR"));
        assertEquals(List.of("NONE"),
                com.exchange.platform.analytics.api.support.MetricAggregationPolicy.methods("TEXT", null));
        MetricConditionRequest c = new MetricConditionRequest("compare", TemporalTestSupport.raw("CLOSE"), "GT",
                Map.of("kind", "METRIC", "expression", TemporalTestSupport.raw("OTHER")), null, null);
        assertEquals(List.of("CLOSE", "OTHER"),
                MetricAnalysisService.dependencies(List.of(), List.of(new MetricConditionGroupRequest(List.of(c)))));
    }

    @Test
    void conditionJsonRetainsFullRecordAndNumericConstantIdentity() {
        MetricConditionRequest c = TemporalTestSupport.condition("CLOSE", "GT", new java.math.BigDecimal("10.00"), null);
        MetricConditionRequest roundTrip = MetricAnalysisService
                .readCondition(MetricAnalysisService.json(MetricAnalysisService.conditionDefinition(c)));
        assertEquals(MetricAnalysisService.conditionDefinition(c),
                MetricAnalysisService.conditionDefinition(roundTrip));
        assertEquals("10", roundTrip.right().get("value"));
    }

    @Test
    void omittedExpressionIdsAreStableAndTemporalCapabilitiesFailClosed() {
        MetricExpressionRequest a = new MetricExpressionRequest(null, "CLOSE", null, Map.of("method", "NONE"));
        assertEquals(a.id(), new MetricExpressionRequest(null, "CLOSE", null, Map.of("method", "NONE")).id());
        MetricExpressionRequest avg = new MetricExpressionRequest(null, "CLOSE", null,
                Map.of("method", "AVG", "window", Map.of("length", 3, "unit", "YEAR", "basis", "REPORT_PERIOD")));
        assertNotEquals(a.id(), avg.id());
        assertThrows(BusinessException.class,
                () -> MetricAnalysisService.assertCapabilities(MetricAnalysisService.map(avg), Map.of()));
        assertThrows(BusinessException.class,
                () -> MetricAnalysisService.assertObservation(MetricAnalysisService.map(a),
                        Map.of("mode", "ALL", "window", Map.of("length", 3, "unit", "TRADE_DAY", "basis", "CALENDAR")),
                        Map.of()));
    }
}
