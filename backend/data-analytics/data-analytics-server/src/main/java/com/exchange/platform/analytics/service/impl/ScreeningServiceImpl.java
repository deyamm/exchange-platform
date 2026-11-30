package com.exchange.platform.analytics.service.impl;

import java.math.BigDecimal;
import com.exchange.platform.analytics.service.support.AnalysisExecutionStore;
import com.exchange.platform.analytics.service.support.AnalysisSnapshotStore;
import com.exchange.platform.analytics.service.support.AnalysisParameterCodec;
import com.exchange.platform.analytics.entity.AnalysisExecution;
import com.exchange.platform.analytics.entity.AnalysisSnapshot;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.exchange.platform.analytics.api.request.MetricConditionGroupRequest;
import com.exchange.platform.analytics.api.request.MetricConditionRequest;
import com.exchange.platform.analytics.api.request.MetricQueryRequest;
import com.exchange.platform.analytics.api.request.ScreeningQueryRequest;
import com.exchange.platform.analytics.api.request.ScreeningResultSaveRequest;
import com.exchange.platform.analytics.api.response.MetricValueView;
import com.exchange.platform.analytics.api.response.ScreeningResultRowView;
import com.exchange.platform.analytics.api.response.ScreeningResultView;
import com.exchange.platform.analytics.api.response.ScreeningSnapshotView;
import com.exchange.platform.analytics.api.response.TargetScopeOptionsView;
import com.exchange.platform.analytics.entity.AppResult;
import com.exchange.platform.analytics.api.enums.ResultType;
import com.exchange.platform.analytics.mapper.AppResultMapper;
import com.exchange.platform.analytics.service.MetricValueQueryService;
import com.exchange.platform.analytics.service.ScreeningService;
import com.exchange.platform.analytics.service.support.MarketTargetService;
import com.exchange.platform.analytics.service.support.AnalysisResultCache;
import com.exchange.platform.analytics.service.support.MarketTargetService.TargetRef;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.exception.BusinessException;

/**
 * 条件筛选计算层。
 *
 * <p>本类负责二维指标矩阵和条件表达式，范围解析由 MarketTargetService 统一处理。指标实际读取必须经由
 * {@link MetricValueQueryService}，因此不会让前端携带 Dataset/字段/SQL，也不会在这里
 * 直接访问物理指标表或执行跨 Dataset JOIN。</p>
 */
@Service
public class ScreeningServiceImpl implements ScreeningService {

    private static final Logger log = LoggerFactory.getLogger(ScreeningServiceImpl.class);
    private static final Set<String> NUMERIC_OPERATORS = Set.of("GT", "GTE", "LT", "LTE");
    private static final Set<String> VALUE_OPERATORS = Set.of("EQ", "NE", "GT", "GTE", "LT", "LTE", "IN", "NOT_IN");
    private static final Set<String> NULL_OPERATORS = Set.of("IS_NULL", "IS_NOT_NULL");

    private final MetricValueQueryService metricValueQueryService;
    private final MarketTargetService marketTargetService;
    private final AnalysisExecutionStore executions;
    private final AnalysisSnapshotStore snapshots;
    private final AnalysisParameterCodec codec;
    private final AppResultMapper appResultMapper;
    private final AnalysisResultCache resultCache;
    private final ObjectMapper objectMapper;

    public ScreeningServiceImpl(MetricValueQueryService metricValueQueryService,
            MarketTargetService marketTargetService, AppResultMapper appResultMapper, AnalysisResultCache resultCache,
            ObjectMapper objectMapper, AnalysisExecutionStore executions, AnalysisSnapshotStore snapshots, AnalysisParameterCodec codec) {
        this.metricValueQueryService = metricValueQueryService;
        this.marketTargetService = marketTargetService;
        this.executions = executions; this.snapshots = snapshots; this.codec = codec;
        this.appResultMapper = appResultMapper;
        this.resultCache = resultCache;
        this.objectMapper = objectMapper.copy().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
    }

    @Override
    public ScreeningResultView execute(ScreeningQueryRequest request, int pageNo, int pageSize) {
        log.info("[Service] execute request={}", request);
        validateRequest(request);
        AnalysisResultCache.validatePage(pageNo, pageSize);
        
        // 解析标的范围
        Map<String, TargetRef> targets = marketTargetService
            .resolveScope(request.targetType(), request.targetScope()).stream()
            .collect(Collectors.toMap(TargetRef::targetCode, target -> target, (first, ignored) -> first, LinkedHashMap::new));
        List<String> metricCodes = collectMetricCodes(request.conditionGroups());

        // 先为每个“标的 × 指标”补 null。统一取数接口没有返回记录也必须被解释为 missing，不能变成 0。
        Map<String, Map<String, Object>> matrix = new LinkedHashMap<>();
        targets.keySet().forEach(targetCode -> {
            Map<String, Object> values = new LinkedHashMap<>();
            metricCodes.forEach(metricCode -> values.put(metricCode, null));
            matrix.put(targetCode, values);
        });
        if (!targets.isEmpty()) {
            // 从数据源查询指标值
            List<MetricValueView> metricValues = metricValueQueryService.queryMetricValues(
                new MetricQueryRequest(
                    request.targetType(), new ArrayList<>(targets.keySet()), metricCodes, request.asOfTime()
                )
            );
            // 将指标值填入 标的代码 * 指标 矩阵
            for (MetricValueView metricValue : metricValues) {
                Map<String, Object> targetValues = matrix.get(metricValue.getTargetCode());
                if (targetValues != null && targetValues.containsKey(metricValue.getMetricCode())) {
                    targetValues.put(metricValue.getMetricCode(), metricValue.getValue());
                }
            }
        }

        List<ScreeningResultRowView> rows = new ArrayList<>();
        for (Map.Entry<String, TargetRef> entry : targets.entrySet()) {
            Map<String, Object> values = matrix.get(entry.getKey());
            if (matchesAllGroups(values, request.conditionGroups(), request.groupOperator())) {
                ScreeningResultRowView row = new ScreeningResultRowView();
                row.setTargetCode(entry.getKey());
                row.setTargetName(entry.getValue().targetName());
                row.setMetricValues(values);
                rows.add(row);
            }
        }
        // 保留原始命中顺序，所有排序视图都引用同一份指标值，取消排序时可恢复。
        AnalysisExecution execution = executions.create(ResultType.FILTERING, request, rows,
                new ArrayList<>(targets.keySet()), metricCodes, rows.size());
        String queryId = execution.getExecutionId();
        try { resultCache.store(ResultType.FILTERING, queryId, execution.getExecutedAt(), request, rows); }
        catch (org.springframework.dao.DataAccessException cacheUnavailable) { log.warn("执行已持久化，缓存写入失败", cacheUnavailable); }
        return getResultPage(queryId, pageNo, pageSize);
    }

    @Override
    public ScreeningResultView getResultPage(String queryId, int pageNo, int pageSize) {
        return getResultPage(queryId, pageNo, pageSize, null, null);
    }

    @Override
    public ScreeningResultView getResultPage(String queryId, int pageNo, int pageSize,
            String sortMetricCode, String sortDirection) {
        AnalysisResultCache.validatePage(pageNo, pageSize);
        AnalysisResultCache.CachedResult<ScreeningQueryRequest, ScreeningResultRowView> cached;
        try { cached = resultCache.orderedPage(ResultType.FILTERING, queryId, pageNo, pageSize,
                ScreeningQueryRequest.class, ScreeningResultRowView.class,
                request -> rowOrder(resolveSort(request, sortMetricCode, sortDirection))); }
        catch (org.springframework.dao.DataAccessException unavailable) { cached = durablePage(queryId, pageNo, pageSize, sortMetricCode, sortDirection); }
        catch (BusinessException expired) { if (expired.getCode() != 41001) throw expired; cached = durablePage(queryId, pageNo, pageSize, sortMetricCode, sortDirection); }
        ScreeningResultView result = new ScreeningResultView();
        result.setQueryId(queryId);
        AnalysisExecution execution = executions.find(ResultType.FILTERING, queryId);
        if (execution != null) result.setExecution(executions.context(execution, ScreeningQueryRequest.class));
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
    public ScreeningSnapshotView saveResult(ScreeningResultSaveRequest saveRequest) {
        log.info("[Service] saveResult request={}", saveRequest);
        AnalysisExecution execution = executions.find(ResultType.FILTERING, saveRequest.queryId());
        if (execution != null) {
            var view = new java.util.LinkedHashMap<>(snapshots.normalizeView(saveRequest.viewState()));
            String metric = saveRequest.sortMetricCode(); String direction = saveRequest.sortDirection();
            if (metric == null && saveRequest.viewState() != null) metric = (String) saveRequest.viewState().get("sortMetricCode");
            if (direction == null && saveRequest.viewState() != null) direction = (String) saveRequest.viewState().get("sortDirection");
            var effective = resolveSort(codec.request(execution, ScreeningQueryRequest.class), metric, direction);
            rowOrder(effective); // reject invalid or foreign columns before persistence
            view.remove("sortMetricCode"); view.remove("sortDirection");
            if (org.springframework.util.StringUtils.hasText(effective.sortMetricCode())) {
                view.put("sortMetricCode", effective.sortMetricCode());
                view.put("sortDirection", org.springframework.util.StringUtils.hasText(effective.sortDirection()) ? effective.sortDirection() : "ASC");
            }

            var reference = snapshots.save(ResultType.FILTERING, execution, view, codec.request(execution, ScreeningQueryRequest.class).asOfTime());
            return getSavedResult(reference.getResultId(), 1, (Integer) view.get("pageSize"));
        }
        var cached = resultCache.all(ResultType.FILTERING, saveRequest.queryId(),
                ScreeningQueryRequest.class, ScreeningResultRowView.class);
        var legacyView = snapshots.normalizeView(saveRequest.viewState());
        var request = resolveSort(cached.request(), saveRequest.sortMetricCode() != null ? saveRequest.sortMetricCode() : (String) legacyView.get("sortMetricCode"),
                saveRequest.sortDirection() != null ? saveRequest.sortDirection() : (String) legacyView.get("sortDirection"));
        var order = rowOrder(request);
        List<ScreeningResultRowView> rows = new ArrayList<>(cached.rows());
        if (order != null) rows.sort(order.comparator());
        LocalDateTime executedAt = LocalDateTime.now();
        ScreeningSnapshotView snapshot = new ScreeningSnapshotView();
        snapshot.setResultId(java.util.UUID.randomUUID().toString().replace("-", ""));
        snapshot.setExecutedAt(cached.executedAt());
        snapshot.setRequest(request);
        snapshot.setSchemaVersion(1); snapshot.setSavedAt(executedAt); snapshot.setTrust("LEGACY_UNVERIFIED");
        snapshot.setViewState(legacyView);
        ScreeningResultView fullResult = new ScreeningResultView();
        fullResult.setTotal(cached.total());
        fullResult.setRows(rows);
        snapshot.setResult(fullResult);

        AppResult entity = new AppResult();
        entity.setResultId(snapshot.getResultId())
                .setResultType(ResultType.FILTERING)
                .setRelatedObjectType("SCREENING_SNAPSHOT")
                .setResultSummaryJson(objectMapper.valueToTree(snapshot).toString())
                // asOfTime 是用户声明的历史边界；null 明确表示当时按“最新”执行。
                .setSourceDataTime(cached.request().asOfTime())
                .setCreatedAt(executedAt);
        appResultMapper.insert(entity);
        // 持久化完整结果，但响应仍只返回第一页。
        fullResult.setRows(AnalysisResultCache.slice(rows, 1, AnalysisResultCache.DEFAULT_PAGE_SIZE));
        fullResult.setPageNo(1);
        fullResult.setPageSize(AnalysisResultCache.DEFAULT_PAGE_SIZE);
        return snapshot;
    }

    @Override
    @Transactional(readOnly = true)
    public ScreeningSnapshotView getSavedResult(String resultId) {
        log.info("[Service] getSavedResult resultId={}", resultId);
        if (!StringUtils.hasText(resultId)) {
            throw new BusinessException(40001, "筛选结果标识不能为空");
        }
        AppResult entity = appResultMapper.selectOne(new LambdaQueryWrapper<AppResult>()
                .eq(AppResult::getResultId, resultId.trim())
                .eq(AppResult::getResultType, ResultType.FILTERING));
        if (entity == null || !StringUtils.hasText(entity.getResultSummaryJson())) {
            throw new BusinessException(40001, "筛选结果快照不存在：" + resultId);
        }
        if ("ANALYSIS_SNAPSHOT_V2".equals(entity.getRelatedObjectType())) return readDurableSnapshot(entity);
        try {
            var legacy = objectMapper.readValue(entity.getResultSummaryJson(), ScreeningSnapshotView.class);
            legacy.setSchemaVersion(1); legacy.setSavedAt(entity.getCreatedAt()); legacy.setTrust("LEGACY_UNVERIFIED");
            return legacy;
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("读取筛选结果快照失败", e);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public ScreeningSnapshotView getSavedResult(String resultId, int pageNo, int pageSize) {
        AnalysisResultCache.validatePage(pageNo, pageSize);
        ScreeningSnapshotView snapshot = getSavedResult(resultId);
        snapshot.getResult().setTotal(snapshot.getResult().getRows().size());
        snapshot.getResult().setRows(AnalysisResultCache.slice(snapshot.getResult().getRows(), pageNo, pageSize));
        snapshot.getResult().setPageNo(pageNo);
        snapshot.getResult().setPageSize(pageSize);
        return snapshot;
    }

    private ScreeningSnapshotView readDurableSnapshot(AppResult resultEntity) {
        var reference = snapshots.get(resultEntity.getResultId());
        if (reference == null) throw new BusinessException(40001, "快照引用不存在");
        var execution = executions.require(ResultType.FILTERING, reference.getExecutionId());
        var request = codec.request(execution, ScreeningQueryRequest.class);
        var view = codec.readMap(reference.getViewStateJson());
        var rows = new ArrayList<>(codec.rows(execution, ScreeningResultRowView.class));
        var effective = resolveSort(request, (String) view.getOrDefault("sortMetricCode", ""), (String) view.getOrDefault("sortDirection", ""));
        var order = rowOrder(effective); if (order != null) rows.sort(order.comparator());
        var result = new ScreeningResultView(); result.setRows(rows); result.setTotal(rows.size());
        result.setQueryId(execution.getExecutionId()); result.setExecution(executions.context(execution, ScreeningQueryRequest.class));
        var snapshot = new ScreeningSnapshotView(); snapshot.setResultId(reference.getResultId());
        snapshot.setSchemaVersion(2); snapshot.setExecutedAt(execution.getExecutedAt()); snapshot.setSavedAt(resultEntity.getCreatedAt());
        snapshot.setViewState(view); snapshot.setExecution(result.getExecution()); snapshot.setRequest(request); snapshot.setResult(result);
        snapshot.setTrust("VERIFIED"); return snapshot;
    }

    private AnalysisResultCache.CachedResult<ScreeningQueryRequest, ScreeningResultRowView> durablePage(String id, int pageNo, int pageSize, String metric, String direction) {
        var all = executions.all(ResultType.FILTERING, id, ScreeningQueryRequest.class, ScreeningResultRowView.class);
        var rows = new ArrayList<>(all.rows());
        var order = rowOrder(resolveSort(all.request(), metric, direction));
        if (order != null) rows.sort(order.comparator());
        return new AnalysisResultCache.CachedResult<>(all.request(), all.executedAt(), all.total(), AnalysisResultCache.slice(rows, pageNo, pageSize));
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
        rowOrder(request);
    }

    private void validateCondition(MetricConditionRequest condition) {
        if (condition == null || !StringUtils.hasText(condition.metricCode())) {
            throw new BusinessException(40001, "指标条件及指标编码不能为空");
        }
        String operator = normalized(condition.operator());
        if (!VALUE_OPERATORS.contains(operator) && !NULL_OPERATORS.contains(operator)) {
            throw new BusinessException(40001, "不支持的条件操作符：" + condition.operator());
        }
        if (NULL_OPERATORS.contains(operator)) {
            return;
        }
        if (condition.value() == null) {
            throw new BusinessException(40001, "操作符 " + operator + " 必须提供比较值");
        }
        if (("IN".equals(operator) || "NOT_IN".equals(operator)) && valueList(condition.value()).isEmpty()) {
            throw new BusinessException(40001, operator + " 必须提供至少一个比较值");
        }
        if (NUMERIC_OPERATORS.contains(operator)) {
            toNumber(condition.value(), "比较值必须是数值");
        }
    }

    private boolean matchesAllGroups(Map<String, Object> values, List<MetricConditionGroupRequest> groups, String groupOperator) {
        boolean useAnd = "AND".equals(normalizeLogic(groupOperator, "条件组连接符"));
        boolean result = useAnd;
        for (MetricConditionGroupRequest group : groups) {
            boolean groupMatched = matchesGroup(values, group);
            result = useAnd ? result && groupMatched : result || groupMatched;
        }
        return result;
    }

    /** 连续 AND 条件先求值，再将各段按 OR 合并，避免展开造成条件项倍增。 */
    private boolean matchesGroup(Map<String, Object> values, MetricConditionGroupRequest group) {
        boolean result = false;
        boolean andRun = true;
        for (int index = 0; index < group.conditions().size(); index++) {
            MetricConditionRequest condition = group.conditions().get(index);
            boolean conditionMatched = matchesCondition(values.get(condition.metricCode().trim()), condition);
            andRun = andRun && conditionMatched;
            if (index == group.conditions().size() - 1
                    || "OR".equals(normalized(condition.nextOperator()))) {
                result = result || andRun;
                andRun = true;
            }
        }
        return result;
    }

    /** missing 对普通比较永远不命中；只有 IS_NULL 将 null/missing 视为命中。 */
    private boolean matchesCondition(Object actual, MetricConditionRequest condition) {
        String operator = normalized(condition.operator());
        if ("IS_NULL".equals(operator)) return actual == null;
        if ("IS_NOT_NULL".equals(operator)) return actual != null;
        if (actual == null) return false;
        if ("IN".equals(operator) || "NOT_IN".equals(operator)) {
            boolean contains = valueList(condition.value()).stream().anyMatch(expected -> valuesEqual(actual, expected));
            return "IN".equals(operator) ? contains : !contains;
        }
        if (NUMERIC_OPERATORS.contains(operator)) {
            int comparison = toNumber(actual, "指标值不是数值，不能执行数值比较")
                    .compareTo(toNumber(condition.value(), "比较值必须是数值"));
            return switch (operator) {
                case "GT" -> comparison > 0;
                case "GTE" -> comparison >= 0;
                case "LT" -> comparison < 0;
                case "LTE" -> comparison <= 0;
                default -> false;
            };
        }
        boolean equal = valuesEqual(actual, condition.value());
        return "EQ".equals(operator) ? equal : !equal;
    }

    private ScreeningQueryRequest resolveSort(ScreeningQueryRequest request, String metricCode, String direction) {
        // 未传参数兼容原执行请求；显式空字符串用于取消排序。
        if (metricCode == null && direction == null) return request;
        return new ScreeningQueryRequest(request.targetType(), request.targetScope(), request.asOfTime(),
                request.conditionGroups(), request.groupOperator(), metricCode, direction);
    }

    private AnalysisResultCache.RowOrder<ScreeningResultRowView> rowOrder(ScreeningQueryRequest request) {
        if (StringUtils.hasText(request.sortDirection()) && !Set.of("ASC", "DESC").contains(normalized(request.sortDirection()))) {
            throw new BusinessException(40001, "排序方向只支持 ASC 或 DESC");
        }
        if (!StringUtils.hasText(request.sortMetricCode())) {
            if (StringUtils.hasText(request.sortDirection())) throw new BusinessException(40001, "请选择排序指标");
            return null;
        }
        String metricCode = request.sortMetricCode().trim();
        if (!collectMetricCodes(request.conditionGroups()).contains(metricCode)) {
            throw new BusinessException(40001, "排序指标必须属于本次筛选指标");
        }
        boolean descending = "DESC".equals(normalized(request.sortDirection()));
        Comparator<ScreeningResultRowView> comparator = (left, right) -> compareNullable(
                left.getMetricValues().get(metricCode), right.getMetricValues().get(metricCode), descending);
        // 相同指标值按代码稳定排序，使服务端返回顺序可复现。
        return new AnalysisResultCache.RowOrder<>(metricCode + ":" + (descending ? "DESC" : "ASC"),
                comparator.thenComparing(ScreeningResultRowView::getTargetCode, Comparator.nullsLast(String::compareTo)));
    }

    private int compareNullable(Object left, Object right, boolean descending) {
        if (left == null && right == null) return 0;
        if (left == null) return 1; // 无论升降序，缺失值均置于结果末尾。
        if (right == null) return -1;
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
        LinkedHashSet<String> codes = new LinkedHashSet<>();
        groups.forEach(group -> group.conditions().forEach(condition -> codes.add(condition.metricCode().trim())));
        return new ArrayList<>(codes);
    }

    private List<Object> valueList(Object rawValue) {
        if (rawValue instanceof Collection<?> collection) return new ArrayList<>(collection);
        return rawValue == null ? List.of() : List.of(rawValue);
    }

    private boolean valuesEqual(Object left, Object right) {
        if (left == null || right == null) return Objects.equals(left, right);
        try {
            return toNumber(left, "").compareTo(toNumber(right, "")) == 0;
        } catch (BusinessException ignored) {
            return String.valueOf(left).equals(String.valueOf(right));
        }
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
