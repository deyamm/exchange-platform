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
import java.util.Set;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.exchange.platform.analytics.api.enums.ResultType;
import com.exchange.platform.analytics.api.request.ComparisonQueryRequest;
import com.exchange.platform.analytics.api.request.ComparisonResultSaveRequest;
import com.exchange.platform.analytics.api.request.MetricQueryRequest;
import com.exchange.platform.analytics.api.response.ComparisonMetricRowView;
import com.exchange.platform.analytics.api.response.ComparisonResultView;
import com.exchange.platform.analytics.api.response.ComparisonSnapshotView;
import com.exchange.platform.analytics.api.response.ComparisonTargetView;
import com.exchange.platform.analytics.api.response.MetricValueView;
import com.exchange.platform.analytics.entity.AppMetric;
import com.exchange.platform.analytics.mapper.MetricMapper;
import com.exchange.platform.analytics.service.ComparisonService;
import com.exchange.platform.analytics.service.MetricValueQueryService;
import com.exchange.platform.analytics.service.support.MarketTargetService;
import com.exchange.platform.analytics.service.support.MarketTargetService.TargetRef;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.exception.BusinessException;

/** 明确标的集合的横向矩阵；指标为行、标的为列，不计算优劣或综合评分。 */
@Service
public class ComparisonServiceImpl implements ComparisonService {

    private static final Logger log = LoggerFactory.getLogger(ComparisonServiceImpl.class);
    private final MetricValueQueryService metricValueQueryService;
    private final MetricMapper metricMapper;
    private final MarketTargetService marketTargetService;
    private final AnalysisExecutionContextFactory executions;
    private final AnalysisSnapshotStore snapshots;
    private final AnalysisResultCache resultCache;

    public ComparisonServiceImpl(MetricValueQueryService metricValueQueryService, MetricMapper metricMapper,
            MarketTargetService marketTargetService, AnalysisExecutionContextFactory executions, AnalysisSnapshotStore snapshots, AnalysisResultCache resultCache) {
        this.metricValueQueryService = metricValueQueryService;
        this.metricMapper = metricMapper;
        this.marketTargetService = marketTargetService;
        this.executions = executions; this.snapshots = snapshots; this.resultCache = resultCache;
    }

    @Override
    public ComparisonResultView execute(ComparisonQueryRequest request) {
        log.info("[Service] execute request={}", request);
        validate(request);
        List<String> targets = normalize(request.targetCodes());
        var expressions = new ArrayList<MetricExpressionRequest>();
        var groups = new ArrayList<MetricConditionGroupRequest>();
        var rowIds = new java.util.HashSet<String>();
        for (var row : request.rows()) {
            if (row.rowId()==null || !rowIds.add(row.rowId())) throw new BusinessException(40001,"对比行ID必须唯一");
            if ("VALUE".equals(row.rowType()) && row.expression()!=null && row.condition()==null) expressions.add(row.expression());
            else if ("CONDITION".equals(row.rowType()) && row.condition()!=null && row.expression()==null) groups.add(new MetricConditionGroupRequest(List.of(row.condition())));
            else throw new BusinessException(40001,"对比行类型无效");
        }
        var metrics = MetricAnalysisService.dependencies(expressions, groups);
        var evaluated = metricValueQueryService.evaluate(request.targetType(), targets, expressions, groups, "AND",
                request.asOfTime(), request.schemaVersion(), request.detailLevel(), request.endPeriod());
        ComparisonResultView result = new ComparisonResultView(); result.setTargetType(request.targetType());
        Map<String, String> targetNames = marketTargetService.findByCodes(request.targetType(), targets)
                .stream().collect(Collectors.toMap(TargetRef::targetCode, TargetRef::targetName, (left, right) -> left));
        result.setTargets(targets.stream().map(code -> new ComparisonTargetView(code, targetNames.getOrDefault(code, code))).toList());
        result.setRows(request.rows().stream().map(definition -> {
            var row = new ComparisonMetricRowView(); row.setRowId(definition.rowId()); row.setRowType(definition.rowType());
            var expression = definition.expression()!=null ? definition.expression() : definition.condition().left();
            row.setMetricCode(expression.metricCode()); row.setMetricName(expression.metricCode());
            var values = new LinkedHashMap<String,Object>(); var evidence = new LinkedHashMap<String,Object>();
            for (String target : targets) {
                var analysis = evaluated.get(target); evidence.put(target,analysis);
                if ("VALUE".equals(definition.rowType())) {
                    var value=MetricAnalysisService.map(MetricAnalysisService.map(analysis.get("expressionValues")).get(expression.id()));
                    values.put(target,value.get("value")); row.setUnit((String)value.get("outputUnit"));
                } else {
                    var condition=MetricAnalysisService.map(MetricAnalysisService.map(analysis.get("conditionResults")).get(definition.condition().id()));
                    values.put(target,condition.get("truth"));
                }
            }
            row.setValues(values); row.setAnalysis(evidence); return row;
        }).toList());
        var execution = executions.create(request, targets, metrics);
        AnalysisExecutionContextFactory.attachEvaluation(execution, evaluated);
        result.setQueryId(execution.getExecutionId()); result.setExecution(execution);
        resultCache.store(ResultType.COMPARISON, execution.getExecutionId(), execution.getExecutedAt(), request, List.of(result), execution);
        return result;
    }

    @Override
    public ComparisonSnapshotView saveResult(ComparisonResultSaveRequest save) {
        var cached = resultCache.all(ResultType.COMPARISON, save.queryId(), ComparisonQueryRequest.class, ComparisonResultView.class);
        var result = cached.rows().get(0);
        var id = snapshots.save(ResultType.COMPARISON, save.queryId(), cached.request(), result, cached.execution(), Map.of(),
                cached.request().asOfTime());
        return getSavedResult(id);
    }

    @Override
    public ComparisonSnapshotView getSavedResult(String resultId) {
        return snapshots.read(ResultType.COMPARISON, resultId, ComparisonSnapshotView.class);
    }

    private void validate(ComparisonQueryRequest request) {
        if (request == null || request.targetType() == null || request.targetCodes() == null
                || request.rows() == null)
            throw new BusinessException(40001, "对比请求不完整");
        if (request.targetType() != MarketAssetType.STOCK && request.targetType() != MarketAssetType.INDEX)
            throw new BusinessException(40001, "当前仅支持股票和指数对比");
        if (normalize(request.targetCodes()).isEmpty() || request.rows().isEmpty())
            throw new BusinessException(40001, "对比标的和指标不能为空");
    }

    private List<String> normalize(List<String> raw) {
        if (raw == null)
            return List.of();
        Set<String> set = new LinkedHashSet<>();
        raw.stream().filter(StringUtils::hasText).map(String::trim).forEach(set::add);
        return new ArrayList<>(set);
    }
}
