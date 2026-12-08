package com.exchange.platform.analytics.service.impl;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.exchange.platform.analytics.service.support.MetricAnalysisService;
import com.exchange.platform.analytics.service.support.AnalysisExecutionContextFactory;
import com.exchange.platform.analytics.service.support.AnalysisSnapshotStore;

import com.exchange.platform.analytics.api.request.MetricConditionGroupRequest;
import com.exchange.platform.analytics.api.request.MetricConditionRequest;
import com.exchange.platform.analytics.api.request.ScreeningQueryRequest;
import com.exchange.platform.analytics.api.request.ScreeningResultSaveRequest;
import com.exchange.platform.analytics.api.response.ScreeningResultRowView;
import com.exchange.platform.analytics.api.response.ScreeningResultView;
import com.exchange.platform.analytics.api.response.ScreeningSnapshotView;
import com.exchange.platform.analytics.api.response.TargetScopeOptionsView;
import com.exchange.platform.analytics.api.enums.ResultType;
import com.exchange.platform.analytics.service.MetricValueQueryService;
import com.exchange.platform.analytics.service.ScreeningService;
import com.exchange.platform.analytics.service.support.MarketTargetService;
import com.exchange.platform.analytics.service.support.AnalysisResultCache;
import com.exchange.platform.analytics.service.support.MarketTargetService.TargetRef;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.analytics.api.response.AnalysisExecutionContextView;

/**
 * 条件筛选计算层。
 *
 * <p>
 * 本类负责二维指标矩阵和条件表达式，范围解析由 MarketTargetService 统一处理。指标实际读取必须经由
 * {@link MetricValueQueryService}，因此不会让前端携带 Dataset/字段/SQL，也不会在这里 直接访问物理指标表或执行跨
 * Dataset JOIN。
 * </p>
 */
@Service
public class ScreeningServiceImpl implements ScreeningService {

    private static final Logger log = LoggerFactory.getLogger(ScreeningServiceImpl.class);

    private final MetricValueQueryService metricValueQueryService;
    private final MarketTargetService marketTargetService;
    private final AnalysisExecutionContextFactory executions;
    private final AnalysisSnapshotStore snapshots;
    private final AnalysisResultCache resultCache;

    public ScreeningServiceImpl(MetricValueQueryService metricValueQueryService,
            MarketTargetService marketTargetService, AnalysisResultCache resultCache,
            AnalysisExecutionContextFactory executions, AnalysisSnapshotStore snapshots) {
        this.metricValueQueryService = metricValueQueryService;
        this.marketTargetService = marketTargetService;
        this.executions = executions;
        this.snapshots = snapshots;
        this.resultCache = resultCache;
    }

    @Override
    public ScreeningResultView execute(ScreeningQueryRequest request, int pageNo, int pageSize) {
        log.info("[Service] execute request={}", request);
        validateRequest(request);
        AnalysisResultCache.validatePage(pageNo, pageSize);

        // 解析标的范围
        Map<String, TargetRef> targets = marketTargetService.resolveScope(request.targetType(), request.targetScope())
                .stream().collect(Collectors.toMap(TargetRef::targetCode, target -> target, (first, ignored) -> first,
                        LinkedHashMap::new));
        List<String> metricCodes = collectMetricCodes(request.conditionGroups());

        // 筛选只消费统一分析返回的三态结论，并把同次计算证据保存在结果中。
        Map<String, Map<String, Object>> analysis = metricValueQueryService.evaluate(request.targetType(), new ArrayList<>(targets.keySet()),
                List.of(), request.conditionGroups(), request.groupOperator(), request.asOfTime(),
                request.schemaVersion(), "AUTO");
        List<ScreeningResultRowView> rows = new ArrayList<>();
        for (Map.Entry<String, MarketTargetService.TargetRef> entry : targets.entrySet()) {
            Map<String, Object> evaluated = analysis.get(entry.getKey());
            System.out.println("=======================");
            System.out.println(evaluated);
            // 数据不足或计算无效产生 UNKNOWN，不作为筛选命中。
            if (evaluated != null && "TRUE".equals(evaluated.get("groupTruth"))) {
                ScreeningResultRowView row = new ScreeningResultRowView();
                row.setTargetCode(entry.getKey());
                row.setTargetName(entry.getValue().targetName());
                row.setExpressionValues(MetricAnalysisService.values(evaluated));
                row.setAnalysis(evaluated);
                rows.add(row);
            }
        }
        // 保留原始命中顺序，所有排序视图都引用同一份指标值，取消排序时可恢复。
        AnalysisExecutionContextView execution = executions.create(request, new ArrayList<>(targets.keySet()), metricCodes);
        AnalysisExecutionContextFactory.attachEvaluation(execution, analysis);
        String queryId = execution.getExecutionId();
        resultCache.store(ResultType.FILTERING, queryId, execution.getExecutedAt(), request, rows, execution);
        return getResultPage(queryId, pageNo, pageSize);
    }

    @Override
    public ScreeningResultView getResultPage(String queryId, int pageNo, int pageSize) {
        return getResultPage(queryId, pageNo, pageSize, null, null);
    }

    @Override
    public ScreeningResultView getResultPage(String queryId, int pageNo, int pageSize, String sortMetricCode,
            String sortDirection) {
        AnalysisResultCache.validatePage(pageNo, pageSize);
        AnalysisResultCache.CachedResult<ScreeningQueryRequest, ScreeningResultRowView> cached = resultCache.orderedPage(ResultType.FILTERING, queryId, pageNo, pageSize,
                ScreeningQueryRequest.class, ScreeningResultRowView.class,
                request -> rowOrder(resolveSort(request, sortMetricCode, sortDirection)));
        ScreeningResultView result = new ScreeningResultView();
        result.setQueryId(queryId);
        result.setExecution(cached.execution());
        result.setPageNo(pageNo);
        result.setPageSize(pageSize);
        result.setTotal(cached.total());
        result.setRows(cached.rows());
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public TargetScopeOptionsView getScopeOptions(MarketAssetType targetType) {
        log.info("[Service] getScopeOptions targetType={}", targetType);

        return marketTargetService.getScopeOptions(targetType);
    }

    @Override
    public ScreeningSnapshotView saveResult(ScreeningResultSaveRequest save) {
        AnalysisResultCache.CachedResult<ScreeningQueryRequest, ScreeningResultRowView> cached = resultCache.all(ResultType.FILTERING, save.queryId(), ScreeningQueryRequest.class,
                ScreeningResultRowView.class);
        Map<String, Object> view = snapshots.normalizeView(save.viewState());
        String metric = save.sortMetricCode() != null ? save.sortMetricCode() : (String) view.get("sortMetricCode");
        String direction = save.sortDirection() != null ? save.sortDirection() : (String) view.get("sortDirection");
        ScreeningQueryRequest effective = resolveSort(cached.request(), metric, direction);
        AnalysisResultCache.RowOrder<ScreeningResultRowView> order = rowOrder(effective);
        view.remove("sortMetricCode");
        view.remove("sortDirection");
        if (StringUtils.hasText(effective.sortMetricCode())) {
            view.put("sortMetricCode", effective.sortMetricCode());
            view.put("sortDirection",
                    StringUtils.hasText(effective.sortDirection()) ? effective.sortDirection() : "ASC");
        }
        ArrayList<ScreeningResultRowView> rows = new ArrayList<>(cached.rows());
        if (order != null)
            rows.sort(order.comparator());
        ScreeningResultView result = new ScreeningResultView();
        result.setRows(rows);
        result.setTotal(rows.size());
        String id = snapshots.save(ResultType.FILTERING, save.queryId(), cached.request(), result, cached.execution(),
                view, cached.request().asOfTime());
        return getSavedResult(id, 1, (Integer) view.get("pageSize"));
    }

    @Override
    public ScreeningSnapshotView getSavedResult(String resultId) {
        ScreeningSnapshotView snapshot = snapshots.read(ResultType.FILTERING, resultId, ScreeningSnapshotView.class);
        Map<String, Object> view = snapshot.getViewState();
        ScreeningQueryRequest effective = resolveSort(snapshot.getRequest(),
                view == null ? null : (String) view.getOrDefault("sortMetricCode", ""),
                view == null ? null : (String) view.getOrDefault("sortDirection", ""));
        AnalysisResultCache.RowOrder<ScreeningResultRowView> order = rowOrder(effective);
        if (order != null)
            snapshot.getResult().getRows().sort(order.comparator());
        return snapshot;
    }

    @Override
    public ScreeningSnapshotView getSavedResult(String resultId, int pageNo, int pageSize) {
        AnalysisResultCache.validatePage(pageNo, pageSize);
        ScreeningSnapshotView snapshot = getSavedResult(resultId);
        snapshot.getResult().setTotal(snapshot.getResult().getRows().size());
        snapshot.getResult().setRows(AnalysisResultCache.slice(snapshot.getResult().getRows(), pageNo, pageSize));
        snapshot.getResult().setPageNo(pageNo);
        snapshot.getResult().setPageSize(pageSize);
        return snapshot;
    }

    private void validateRequest(ScreeningQueryRequest request) {
        if (request == null || request.targetType() == null || request.targetScope() == null) {
            throw new BusinessException(40001, "筛选请求不完整");
        }
        assertSupportedTargetType(request.targetType());
        if (request.targetScope().targetType() != request.targetType()) {
            throw new BusinessException(40001, "请求标的类型与范围标的类型不一致");
        }
        marketTargetService.validateScope(request.targetType(), request.targetScope());
        if (request.conditionGroups() == null || request.conditionGroups().isEmpty()) {
            throw new BusinessException(40001, "至少需要一个条件组");
        }
        normalizeLogic(request.groupOperator(), "条件组连接符");
        for (MetricConditionGroupRequest group : request.conditionGroups()) {
            if (group == null || group.conditions() == null || group.conditions().isEmpty()) {
                throw new BusinessException(40001, "条件组至少需要一个条件");
            }
            for (int index = 0; index < group.conditions().size(); index++) {
                MetricConditionRequest condition = group.conditions().get(index);
                validateCondition(condition);
                if (index < group.conditions().size() - 1) {
                    normalizeLogic(condition.nextOperator(), "条件项连接符");
                } else if (condition.nextOperator() != null) {
                    throw new BusinessException(40001, "条件组最后一项不能设置连接符");
                }
            }
        }
        MetricAnalysisService.dependencies(List.of(), request.conditionGroups());
        rowOrder(request);
    }

    private void validateCondition(MetricConditionRequest condition) {
        if (condition == null)
            throw new BusinessException(40001, "条件不能为空");
        MetricAnalysisService.validateExpression(condition.left());
    }

    private ScreeningQueryRequest resolveSort(ScreeningQueryRequest request, String metricCode, String direction) {
        // 未传参数兼容原执行请求；显式空字符串用于取消排序。
        if (metricCode == null && direction == null)
            return request;
        return new ScreeningQueryRequest(request.targetType(), request.targetScope(), request.asOfTime(),
                request.conditionGroups(), request.groupOperator(), metricCode, direction, request.schemaVersion());
    }

    private AnalysisResultCache.RowOrder<ScreeningResultRowView> rowOrder(ScreeningQueryRequest request) {
        if (StringUtils.hasText(request.sortDirection())
                && !Set.of("ASC", "DESC").contains(normalized(request.sortDirection()))) {
            throw new BusinessException(40001, "排序方向只支持 ASC 或 DESC");
        }
        if (!StringUtils.hasText(request.sortMetricCode())) {
            if (StringUtils.hasText(request.sortDirection()))
                throw new BusinessException(40001, "请选择排序指标");
            return null;
        }
        String metricCode = request.sortMetricCode().trim();
        if (!request.conditionGroups().stream().flatMap(g -> g.conditions().stream())
                .anyMatch(c -> c.left().id().equals(metricCode) || c.right() != null
                        && "METRIC".equals(c.right().get("kind"))
                        && metricCode.equals(MetricAnalysisService.map(c.right().get("expression")).get("id")))) {
            throw new BusinessException(40001, "排序指标必须属于本次筛选指标");
        }
        boolean descending = "DESC".equals(normalized(request.sortDirection()));
        Comparator<ScreeningResultRowView> comparator = (left, right) -> compareNullable(
                left.getExpressionValues().get(metricCode), right.getExpressionValues().get(metricCode), descending);
        // 相同指标值按代码稳定排序，使服务端返回顺序可复现。
        return new AnalysisResultCache.RowOrder<>(metricCode + ":" + (descending ? "DESC" : "ASC"), comparator
                .thenComparing(ScreeningResultRowView::getTargetCode, Comparator.nullsLast(String::compareTo)));
    }

    private int compareNullable(Object left, Object right, boolean descending) {
        if (left == null && right == null)
            return 0;
        if (left == null)
            return 1; // 无论升降序，缺失值均置于结果末尾。
        if (right == null)
            return -1;
        int compared;
        try {
            compared = toNumber(left, "").compareTo(toNumber(right, ""));
        } catch (BusinessException ignored) {
            compared = String.valueOf(left).compareTo(String.valueOf(right));
        }
        return descending ? -compared : compared;
    }

    /** 收集所有条件中涉及的指标编码。 */
    private List<String> collectMetricCodes(List<MetricConditionGroupRequest> groups) {
        return MetricAnalysisService.dependencies(List.of(), groups);
    }

    private BigDecimal toNumber(Object value, String message) {
        try {
            return new BigDecimal(String.valueOf(value));
        } catch (NumberFormatException ex) {
            throw new BusinessException(40001, message);
        }
    }

    private String normalizeLogic(String value, String label) {
        String normalized = normalized(value);
        if (!"AND".equals(normalized) && !"OR".equals(normalized)) {
            throw new BusinessException(40001, label + "只支持 AND 或 OR");
        }
        return normalized;
    }

    private String normalized(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }

    private void assertSupportedTargetType(MarketAssetType targetType) {
        if (targetType != MarketAssetType.STOCK && targetType != MarketAssetType.INDEX) {
            throw new BusinessException(40001, "条件筛选当前仅支持股票和指数");
        }
    }
}
