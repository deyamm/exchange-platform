package com.exchange.platform.analytics.service.impl;

import java.math.BigDecimal;
import com.exchange.platform.analytics.service.support.MetricAnalysisService;
import com.exchange.platform.analytics.service.support.AnalysisExecutionContextFactory;
import com.exchange.platform.analytics.service.support.AnalysisSnapshotStore;
import java.util.ArrayList;
import java.util.Comparator;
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

import com.exchange.platform.analytics.api.enums.ResultType;
import com.exchange.platform.analytics.api.request.RankingQueryRequest;
import com.exchange.platform.analytics.api.request.RankingResultSaveRequest;
import com.exchange.platform.analytics.api.request.RankingRuleRequest;
import com.exchange.platform.analytics.api.response.RankingResultRowView;
import com.exchange.platform.analytics.api.response.RankingResultView;
import com.exchange.platform.analytics.api.response.RankingSnapshotView;
import com.exchange.platform.analytics.service.MetricValueQueryService;
import com.exchange.platform.analytics.service.RankingService;
import com.exchange.platform.analytics.service.support.MarketTargetService;
import com.exchange.platform.analytics.service.support.AnalysisResultCache;
import com.exchange.platform.analytics.service.support.MarketTargetService.TargetRef;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.analytics.api.request.MetricConditionGroupRequest;
import com.exchange.platform.analytics.api.request.MetricExpressionRequest;
import com.exchange.platform.analytics.api.response.AnalysisExecutionContextView;

/** 多字段排序：缺失值始终最后，最后以 targetCode ASC 稳定兜底。 */
@Service
public class RankingServiceImpl implements RankingService {

    private static final Logger log = LoggerFactory.getLogger(RankingServiceImpl.class);
    private final MetricValueQueryService metricValueQueryService;
    private final MarketTargetService marketTargetService;
    private final AnalysisExecutionContextFactory executions;
    private final AnalysisSnapshotStore snapshots;
    private final AnalysisResultCache resultCache;

    public RankingServiceImpl(MetricValueQueryService metricValueQueryService, MarketTargetService marketTargetService,
            AnalysisResultCache resultCache, AnalysisExecutionContextFactory executions,
            AnalysisSnapshotStore snapshots) {
        this.metricValueQueryService = metricValueQueryService;
        this.marketTargetService = marketTargetService;
        this.executions = executions;
        this.snapshots = snapshots;
        this.resultCache = resultCache;
    }

    @Override
    public RankingResultView execute(RankingQueryRequest request, int pageNo, int pageSize) {
        log.info("[Service] execute request={}", request);
        validate(request);
        AnalysisResultCache.validatePage(pageNo, pageSize);
        Map<String, TargetRef> targets = marketTargetService.resolveScope(request.targetType(), request.targetScope())
                .stream().collect(Collectors.toMap(TargetRef::targetCode, target -> target, (first, ignored) -> first,
                        LinkedHashMap::new));
        List<RankingRuleRequest> rules = orderedRules(request.rankingRules());
        List<MetricExpressionRequest> expressions = rules.stream().map(r -> r.expression()).toList();
        List<MetricConditionGroupRequest> groups = request.conditionGroups() == null
                ? List.<com.exchange.platform.analytics.api.request.MetricConditionGroupRequest>of()
                : request.conditionGroups();
        List<String> metrics = MetricAnalysisService.dependencies(expressions, groups);
        // 前置条件和排序表达式在同一执行计划中求值，保证窗口与数据版本一致。
        Map<String, Map<String, Object>> analysis = targets.isEmpty() ? Map.<String, Map<String, Object>>of()
                : metricValueQueryService.evaluate(request.targetType(), new ArrayList<>(targets.keySet()), expressions,
                        groups, request.groupOperator(), request.asOfTime(), request.schemaVersion(), "AUTO");
        List<RankingResultRowView> rows = new ArrayList<>();
        for (Map.Entry<String, MarketTargetService.TargetRef> entry : targets.entrySet()) {
            String code = entry.getKey();
            MarketTargetService.TargetRef target = entry.getValue();
            Map<String, Object> result = analysis.get(code);
            // 只有条件被确定证明为 TRUE 的标的进入排序，UNKNOWN 不视为命中。
            if (result != null && "TRUE".equals(result.get("groupTruth"))) {
                RankingResultRowView row = new RankingResultRowView();
                row.setTargetCode(code);
                row.setTargetName(target.targetName());
                row.setExpressionValues(MetricAnalysisService.values(result));
                row.setAnalysis(result);
                rows.add(row);
            }
        }
        Comparator<RankingResultRowView> comparator = Comparator.comparing(RankingResultRowView::getTargetCode);
        // 从末键向前组合比较器，保留列表优先级；标的编码作为稳定的最终并列键。
        for (int i = rules.size() - 1; i >= 0; i--) {
            RankingRuleRequest rule = rules.get(i);
            Comparator<RankingResultRowView> key = (left, right) -> compareNullable(
                    left.getExpressionValues().get(rule.expression().id().trim()),
                    right.getExpressionValues().get(rule.expression().id().trim()),
                    "DESC".equals(normalizeDirection(rule.sortDirection())));
            comparator = key.thenComparing(comparator);
        }
        rows.sort(comparator);
        int topN = request.topN() == null ? 50 : request.topN();
        if (topN > 0 && rows.size() > topN)
            rows = new ArrayList<>(rows.subList(0, topN));
        for (int i = 0; i < rows.size(); i++)
            rows.get(i).setRank(i + 1L);
        AnalysisExecutionContextView execution = executions.create(request, new ArrayList<>(targets.keySet()), metrics);
        AnalysisExecutionContextFactory.attachEvaluation(execution, analysis);
        String queryId = execution.getExecutionId();
        resultCache.store(ResultType.RANKING, queryId, execution.getExecutedAt(), request, rows, execution);
        return getResultPage(queryId, pageNo, pageSize);
    }

    @Override
    public RankingResultView getResultPage(String queryId, int pageNo, int pageSize) {
        AnalysisResultCache.validatePage(pageNo, pageSize);
        AnalysisResultCache.CachedResult<RankingQueryRequest, RankingResultRowView> cached = resultCache.page(ResultType.RANKING, queryId, pageNo, pageSize, RankingQueryRequest.class,
                RankingResultRowView.class);
        RankingResultView result = new RankingResultView();
        result.setQueryId(queryId);
        result.setExecution(cached.execution());
        result.setPageNo(pageNo);
        result.setPageSize(pageSize);
        result.setTotal(cached.total());
        result.setRows(cached.rows());
        return result;
    }

    @Override
    public RankingSnapshotView saveResult(RankingResultSaveRequest save) {
        AnalysisResultCache.CachedResult<RankingQueryRequest, RankingResultRowView> cached = resultCache.all(ResultType.RANKING, save.queryId(), RankingQueryRequest.class,
                RankingResultRowView.class);
        Map<String, Object> view = snapshots.normalizeView(save.viewState());
        List<RankingResultRowView> rows = cached.rows();
        RankingResultView result = new RankingResultView();
        result.setRows(rows);
        result.setTotal(rows.size());
        String id = snapshots.save(ResultType.RANKING, save.queryId(), cached.request(), result, cached.execution(), view,
                cached.request().asOfTime());
        return getSavedResult(id, 1, (Integer) view.get("pageSize"));
    }

    @Override
    public RankingSnapshotView getSavedResult(String resultId) {
        return snapshots.read(ResultType.RANKING, resultId, RankingSnapshotView.class);
    }

    @Override
    public RankingSnapshotView getSavedResult(String resultId, int pageNo, int pageSize) {
        AnalysisResultCache.validatePage(pageNo, pageSize);
        RankingSnapshotView snapshot = getSavedResult(resultId);
        snapshot.getResult().setTotal(snapshot.getResult().getRows().size());
        snapshot.getResult().setRows(AnalysisResultCache.slice(snapshot.getResult().getRows(), pageNo, pageSize));
        snapshot.getResult().setPageNo(pageNo);
        snapshot.getResult().setPageSize(pageSize);
        return snapshot;
    }

    private void validate(RankingQueryRequest request) {
        if (request == null || request.targetType() == null || request.targetScope() == null
                || request.rankingRules() == null || request.rankingRules().isEmpty())
            throw new BusinessException(40001, "排行请求不完整");
        if (request.targetType() != MarketAssetType.STOCK && request.targetType() != MarketAssetType.INDEX)
            throw new BusinessException(40001, "当前仅支持股票和指数排行");
        if (request.targetScope().targetType() != request.targetType())
            throw new BusinessException(40001, "请求标的类型与范围标的类型不一致");
        marketTargetService.validateScope(request.targetType(), request.targetScope());
        Set<String> codes = new LinkedHashSet<>();
        for (RankingRuleRequest rule : request.rankingRules()) {
            if (rule == null || rule.expression() == null || !StringUtils.hasText(rule.expression().id()))
                throw new BusinessException(40001, "排行指标不能为空");
            MetricAnalysisService.validateExpression(rule.expression());
            if (!codes.add(rule.expression().id().trim()))
                throw new BusinessException(40001, "排行指标不能重复：" + rule.expression().id());
            if (!Set.of("ASC", "DESC").contains(normalizeDirection(rule.sortDirection())))
                throw new BusinessException(40001, "排行方向只支持 ASC 或 DESC");
        }
        if (request.topN() != null && (request.topN() < 1 || request.topN() > 10000))
            throw new BusinessException(40001, "Top N 必须在 1 到 10000 之间");
    }

    private List<RankingRuleRequest> orderedRules(List<RankingRuleRequest> rules) {
        // 请求列表顺序就是优先级；priority 仅作为持久化/展示字段，不能反过来改变语义。
        return List.copyOf(rules);
    }

    private int compareNullable(Object left, Object right, boolean descending) {
        if (left == null && right == null)
            return 0;
        if (left == null)
            return 1;
        if (right == null)
            return -1;
        int compared;
        try {
            compared = new BigDecimal(String.valueOf(left)).compareTo(new BigDecimal(String.valueOf(right)));
        } catch (RuntimeException e) {
            compared = String.valueOf(left).compareTo(String.valueOf(right));
        }
        return descending ? -compared : compared;
    }

    private String normalizeDirection(String value) {
        return StringUtils.hasText(value) ? value.trim().toUpperCase() : "DESC";
    }
}
