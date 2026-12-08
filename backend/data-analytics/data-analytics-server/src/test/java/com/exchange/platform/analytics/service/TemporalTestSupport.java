package com.exchange.platform.analytics.service;

import java.nio.file.*;
import java.util.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.exchange.platform.analytics.api.request.*;
import com.exchange.platform.analytics.service.support.MetricAnalysisService;
import com.exchange.platform.analytics.api.response.MetricValueView;
import com.exchange.platform.common.core.enums.MarketAssetType;
import java.io.OutputStream;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Test-only fixtures. Business tests use the real Python evaluator, never a
 * Java formula copy.
 */
final class TemporalTestSupport {
    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules();

    static MetricExpressionRequest raw(String code) {
        return MetricAnalysisService.raw(code, code);
    }

    static MetricConditionRequest condition(String code, String op, Object value, String next) {
        return new MetricConditionRequest(
                "c" + MetricAnalysisService.hash(Arrays.asList(code, op, value, next)).substring(0, 12), raw(code), op,
                Set.of("IS_NULL", "IS_NOT_NULL").contains(Objects.toString(op, "")) ? null
                        : value == null ? null : Map.of("kind", "CONSTANT", "value", value),
                null, next);
    }

    static List<ComparisonRowRequest> rows(List<String> codes) {
        return codes.stream().map(c -> new ComparisonRowRequest(c, raw(c))).toList();
    }

    static void bridge(MetricValueQueryService service) {
        when(service.evaluate(any(), anyList(), any(), anyString(), any(), any(), any()))
                .thenAnswer(call -> {
                    MarketAssetType type = (com.exchange.platform.common.core.enums.MarketAssetType) call.getArgument(0);
                    List<String> targets = call.getArgument(1);
                    MetricAnalysisService.Definition definition = call.getArgument(2);
                    List<MetricExpressionRequest> expressions = definition.requestedExpressions();
                    List<MetricConditionGroupRequest> groups = definition.groups();
                    List<String> codes = MetricAnalysisService.dependencies(expressions, groups);
                    List<MetricValueView> raw = service
                            .queryMetricValues(new MetricQueryRequest(type, targets, codes, call.getArgument(4)));
                    LinkedHashMap<String, Object> sources = new LinkedHashMap<String, Object>();
                    for (String target : targets) {
                        LinkedHashMap<String, Object> data = new LinkedHashMap<String, Object>();
                        for (String code : codes) {
                            ArrayList<Map<String, Object>> points = new ArrayList<Map<String, Object>>();
                            for (MetricValueView row : raw)
                                if (target.equals(row.getTargetCode()) && code.equals(row.getMetricCode())) {
                                    points.add(Map.of("periodKey",
                                            row.getDataTime() == null ? "2026-01-01"
                                                    : row.getDataTime().substring(0, 10),
                                            "value", row.getValue().toString()));
                                }
                            data.put(code,
                                    Map.of("rows", points, "outputUnit", "NUMBER", "capabilities",
                                            Map.of("dataType", "NUMBER", "semanticType", "NUMBER", "methods",
                                                    List.of("NONE"), "geometricModes", List.of("VALUE"), "periods",
                                                    List.of())));
                        }
                        sources.put(target, data);
                    }
                    return evaluation(evaluate(Map.of("sources", sources, "expressions",
                            expressions.stream().map(MetricAnalysisService::map).toList(), "groups",
                            groups.stream().map(MetricAnalysisService::map).toList(), "groupOperator",
                            call.getArgument(3), "targetType", type.getValue())));
                });
    }

    static MetricAnalysisService.Evaluation evaluation(Map<String, Map<String, Object>> rows) {
        Map<String, Map<String, Object>> targets = new LinkedHashMap<>();
        Map<String, Object> metadata = new LinkedHashMap<>();
        Map<String, Object> series = new LinkedHashMap<>();
        for (Map.Entry<String, Map<String, Object>> entry : rows.entrySet()) {
            Map<String, Object> row = new LinkedHashMap<>(entry.getValue());
            targets.put(entry.getKey(), row);
            Map<String, Object> current = MetricAnalysisService.map(row.remove("metadata"));
            if (metadata.isEmpty()) metadata.putAll(current);
            series.putAll(MetricAnalysisService.map(current.get("series")));
        }
        metadata.put("series", series);
        return new MetricAnalysisService.Evaluation(targets,
                Map.of("metrics", MetricAnalysisService.map(metadata.get("metrics")), "metadata", metadata),
                UUID.randomUUID().toString());
    }

    static Map<String, Map<String, Object>> evaluate(Map<String, Object> input) throws Exception {
        Path root = Path.of("").toAbsolutePath();
        while (!Files.isDirectory(root.resolve("data-server")))
            root = root.getParent();
        String script = "import json,sys\nfrom app.service.analytics.expression_evaluator import Evaluator,VERSION,digest\nq=json.load(sys.stdin)\nif 'plan' in q:\n p=q['plan']; assert p['planHash']==digest({k:v for k,v in p.items() if k not in {'planHash','targetCodes'}})\nr={}\nfor code,sources in q['sources'].items():\n x=Evaluator(sources,'2030-01-01').evaluate(q['expressions'],q['groups'],q['groupOperator'])\n x.update(targetCode=code,targetType=q['targetType'],calculationVersion=VERSION)\n r[code]=x\njson.dump(r,sys.stdout)\n";
        Process process = new ProcessBuilder(System.getProperty("analytics.python", "python3"), "-c", script)
                .directory(root.resolve("data-server").toFile()).redirectError(ProcessBuilder.Redirect.INHERIT).start();
        try (OutputStream out = process.getOutputStream()) {
            JSON.writeValue(out, input);
        }
        Map<String, Map<String, Object>> result = JSON.readValue(process.getInputStream(), new TypeReference<Map<String, Map<String, Object>>>() {
        });
        if (process.waitFor() != 0)
            throw new AssertionError("Python fixture evaluation failed");
        return result;
    }
}
