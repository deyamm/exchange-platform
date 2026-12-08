package com.exchange.platform.analytics.service.impl;

import com.exchange.platform.analytics.service.support.MetricAnalysisService;
import com.exchange.platform.analytics.api.request.*;

import com.exchange.platform.analytics.service.support.AnalysisExecutionContextFactory;
import com.exchange.platform.analytics.service.support.AnalysisSnapshotStore;
import com.exchange.platform.analytics.service.support.AnalysisResultCache;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import com.exchange.platform.analytics.api.enums.ResultType;
import com.exchange.platform.analytics.api.request.ComparisonQueryRequest;
import com.exchange.platform.analytics.api.request.ComparisonResultSaveRequest;
import com.exchange.platform.analytics.api.response.ComparisonMetricRowView;
import com.exchange.platform.analytics.api.response.ComparisonResultView;
import com.exchange.platform.analytics.api.response.ComparisonSnapshotView;
import com.exchange.platform.analytics.api.response.ComparisonTargetView;
import com.exchange.platform.analytics.service.ComparisonService;
import com.exchange.platform.analytics.service.MetricValueQueryService;
import com.exchange.platform.analytics.service.support.MarketTargetService;
import com.exchange.platform.analytics.service.support.MarketTargetService.TargetRef;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.analytics.api.response.AnalysisExecutionContextView;
import java.util.HashSet;
import java.util.TreeSet;

/** 明确标的集合的横向矩阵；指标为行、标的为列，不计算优劣或综合评分。 */
@Service
public class ComparisonServiceImpl implements ComparisonService {

    private static final Logger log = LoggerFactory.getLogger(ComparisonServiceImpl.class);
    private final MetricValueQueryService metricValueQueryService;
    private final MarketTargetService marketTargetService;
    private final AnalysisExecutionContextFactory executions;
    private final AnalysisSnapshotStore snapshots;
    private final AnalysisResultCache resultCache;

    public ComparisonServiceImpl(MetricValueQueryService metricValueQueryService,
            MarketTargetService marketTargetService, AnalysisExecutionContextFactory executions,
            AnalysisSnapshotStore snapshots, AnalysisResultCache resultCache) {
        this.metricValueQueryService = metricValueQueryService;
        this.marketTargetService = marketTargetService;
        this.executions = executions;
        this.snapshots = snapshots;
        this.resultCache = resultCache;
    }

    @Override
    public ComparisonResultView execute(ComparisonQueryRequest request) {
        log.info("[Service] execute request={}", request);
        validate(request);
        List<String> targets = normalize(request.targetCodes());
        List<MetricExpressionRequest> expressions = request.rows().stream().map(ComparisonRowRequest::expression).toList();
        List<MetricConditionGroupRequest> groups = List.<MetricConditionGroupRequest>of();
        MetricAnalysisService.Evaluation evaluation = metricValueQueryService.evaluate(request.targetType(), targets, MetricAnalysisService.compileDefinition(expressions, groups), "AND",
                request.asOfTime(), request.schemaVersion(), "AUTO");
        Map<String, Map<String, Object>> evaluated = evaluation.targets();
        ComparisonResultView result = new ComparisonResultView();
        result.setTargetType(request.targetType());
        Map<String, String> targetNames = marketTargetService.findByCodes(request.targetType(), targets).stream()
                .collect(Collectors.toMap(TargetRef::targetCode, TargetRef::targetName, (left, right) -> left));
        result.setTargets(targets.stream()
                .map(code -> new ComparisonTargetView(code, targetNames.getOrDefault(code, code))).toList());
        AnalysisExecutionContextView execution = executions.create(request, targets, evaluation);
        result.setQueryId(execution.getExecutionId());
        result.setExecution(execution);
        Map<String, Object> catalog = MetricAnalysisService.map(execution.getDisplayMetadata().get("metrics"));
        Map<String, Object> metadata = MetricAnalysisService.map(evaluation.displayMetadata().get("metadata"));
        ArrayList<ComparisonMetricRowView> output = new ArrayList<ComparisonMetricRowView>();
        // 项目按请求顺序排列，每个项目再按观察期从新到旧展开。
        for (ComparisonRowRequest definition : request.rows()) {
            TreeSet<String> periods = new java.util.TreeSet<String>();
            evaluated.values().forEach(analysis -> displayPoints(analysis, definition.expression().id())
                    .forEach(point -> periods.add(Objects.toString(point.get("periodKey"), ""))));
            for (String period : periods.descendingSet()) {
                output.add(matrixRow(definition, period, targets, evaluated, catalog, metadata));
            }
        }
        result.setRows(output);
        resultCache.store(ResultType.COMPARISON, execution.getExecutionId(), execution.getExecutedAt(), request,
                List.of(result), execution);
        return result;
    }

    /** 一个项目只读取统一计算返回的多期结果，不把输入窗口冒充多期结果。 */
    private List<Map<String, Object>> displayPoints(Map<String, Object> analysis, String expressionId) {
        Map<String, Object> value = MetricAnalysisService
                .map(MetricAnalysisService.map(analysis.get("expressionValues")).get(expressionId));
        List<Map<String, Object>> points = MetricAnalysisService.list(value.get("displayPoints"));
        return points.isEmpty() ? List.of(value) : points;
    }

    /** 固定单元格的值、数据日期和明细，使展开与保存沿用同次执行。 */
    private ComparisonMetricRowView matrixRow(ComparisonRowRequest definition, String period, List<String> targets,
            Map<String, Map<String, Object>> evaluated, Map<String, Object> catalog, Map<String, Object> metadata) {
        MetricExpressionRequest expression = definition.expression();
        ComparisonMetricRowView row = new ComparisonMetricRowView();
        row.setRowId(definition.rowId() + ":" + period);
        row.setMetricCode(expression.metricCode());
        row.setMetricName(projectName(expression, catalog));
        row.setPeriodKey(period);
        LinkedHashMap<String, Object> values = new LinkedHashMap<String, Object>();
        LinkedHashMap<String, Object> evidence = new LinkedHashMap<String, Object>();
        LinkedHashMap<String, Object> details = new LinkedHashMap<String, Object>();
        LinkedHashMap<String, String> times = new LinkedHashMap<String, String>();
        for (String target : targets) {
            Map<String, Object> analysis = evaluated.get(target);
            Map<String, Object> point = displayPoints(analysis, expression.id()).stream()
                    .filter(value -> period.equals(Objects.toString(value.get("periodKey"), ""))).findFirst()
                    .orElse(Map.of());
            Map<String, Object> detail = new LinkedHashMap<>(MetricAnalysisService
                    .map(MetricAnalysisService.map(metadata.get("expressions")).get(expression.id())));
            detail.putAll(point);
            values.put(target, point.get("value"));
            details.put(target, detail);
            times.put(target, Objects.toString(point.get("actualDataTime"), ""));
            row.setUnit(Objects.toString(detail.get("outputUnit"), ""));
            LinkedHashMap<String, Object> cellEvidence = new LinkedHashMap<>(analysis);
            cellEvidence.put("expressionValues", Map.of(expression.id(), point));
            cellEvidence.put("conditionResults", Map.of());
            evidence.put(target, cellEvidence);
        }
        row.setValues(values);
        row.setAnalysis(evidence);
        row.setDetails(details);
        row.setDataTimes(times);
        return row;
    }

    /** 名称同时说明报告、口径和算法，避免相同指标的不同项目难以区分。 */
    private String projectName(MetricExpressionRequest expression, Map<String, Object> catalog) {
        String name = Objects.toString(
                MetricAnalysisService.map(catalog.get(expression.metricCode())).get("metricName"),
                expression.metricCode());
        Map<String, String> financial = expression.financial();
        if (financial != null) {
            String report = switch (financial.get("reportType")) {
            case "Q1" -> "一季报";
            case "H1" -> "半年报";
            case "Q3" -> "三季报";
            default -> "年报";
            };
            name += "｜" + report + "｜" + ("QUARTER".equals(financial.get("valueMode")) ? "当季值" : "报告值");
        }
        String method = Objects.toString(expression.aggregation().get("method"));
        String label = Map.of("NONE", "直接取值", "AVG", "平均", "SUM", "合计", "MIN", "最小", "MAX", "最大", "CGR",
                financial == null ? "复合增长" : "年均复合增长", "GEO_AVG", "几何均值").get(method);
        Map<String, Object> window = MetricAnalysisService.map(expression.aggregation().get("window"));
        Map<String, String> units = Map.of("DAY", "日", "TRADE_DAY", "交易日", "WEEK", "周", "MONTH", "月", "QUARTER", "季度", "HALF_YEAR",
                "半年", "YEAR", "年");
        return name + "｜" + label
                + (window.isEmpty() ? "" : "（" + window.get("length") + units.get(window.get("unit")) + "）");
    }

    /** 保存的是缓存中的完整矩阵与执行元数据。 */
    @Override
    public ComparisonSnapshotView saveResult(ComparisonResultSaveRequest save) {
        AnalysisResultCache.CachedResult<ComparisonQueryRequest, ComparisonResultView> cached = resultCache.all(ResultType.COMPARISON, save.queryId(), ComparisonQueryRequest.class,
                ComparisonResultView.class);
        ComparisonResultView result = cached.rows().get(0);
        String id = snapshots.save(ResultType.COMPARISON, save.queryId(), cached.request(), result, cached.execution(),
                Map.of(), cached.request().asOfTime());
        return getSavedResult(id);
    }

    @Override
    public ComparisonSnapshotView getSavedResult(String resultId) {
        return snapshots.read(ResultType.COMPARISON, resultId, ComparisonSnapshotView.class);
    }

    /** 执行前检查项目身份与标的集合，不接受旧的判断项目。 */
    private void validate(ComparisonQueryRequest request) {
        if (request == null || request.targetType() == null || request.targetCodes() == null || request.rows() == null)
            throw new BusinessException(40001, "对比请求不完整");
        if (request.targetType() != MarketAssetType.STOCK && request.targetType() != MarketAssetType.INDEX)
            throw new BusinessException(40001, "当前仅支持股票和指数对比");
        if (normalize(request.targetCodes()).size() < 2 || request.rows().isEmpty()) {
            throw new BusinessException(40001, "至少需要两个对比标的和一个指标项目");
        }
        HashSet<String> rowIds = new java.util.HashSet<String>();
        for (ComparisonRowRequest row : request.rows()) {
            if (row == null || !StringUtils.hasText(row.rowId()) || !rowIds.add(row.rowId())) {
                throw new BusinessException(40001, "对比项目ID必须非空且唯一");
            }
            if (row.expression() == null) {
                throw new BusinessException(40001, "对比只支持指标取值项目");
            }
        }
    }

    /** 标的去空、去重并保持用户选择顺序。 */
    private List<String> normalize(List<String> raw) {
        if (raw == null)
            return List.of();
        Set<String> set = new LinkedHashSet<>();
        raw.stream().filter(StringUtils::hasText).map(String::trim).forEach(set::add);
        return new ArrayList<>(set);
    }
}
