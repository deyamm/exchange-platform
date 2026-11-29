package com.exchange.platform.analytics.service.impl;

import java.math.BigDecimal;
import java.time.LocalDateTime;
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
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.exchange.platform.analytics.api.enums.ResultType;
import com.exchange.platform.analytics.api.request.MetricQueryRequest;
import com.exchange.platform.analytics.api.request.RankingQueryRequest;
import com.exchange.platform.analytics.api.request.RankingResultSaveRequest;
import com.exchange.platform.analytics.api.request.RankingRuleRequest;
import com.exchange.platform.analytics.api.response.MetricValueView;
import com.exchange.platform.analytics.api.response.RankingResultRowView;
import com.exchange.platform.analytics.api.response.RankingResultView;
import com.exchange.platform.analytics.api.response.RankingSnapshotView;
import com.exchange.platform.analytics.entity.AppResult;
import com.exchange.platform.analytics.mapper.AppResultMapper;
import com.exchange.platform.analytics.service.MetricValueQueryService;
import com.exchange.platform.analytics.service.RankingService;
import com.exchange.platform.analytics.service.support.MarketTargetService;
import com.exchange.platform.analytics.service.support.AnalysisResultCache;
import com.exchange.platform.analytics.service.support.MarketTargetService.TargetRef;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.exception.BusinessException;

/** 多字段排序：缺失值始终最后，最后以 targetCode ASC 稳定兜底。 */
@Service
public class RankingServiceImpl implements RankingService {

    private static final Logger log = LoggerFactory.getLogger(RankingServiceImpl.class);
    private final MetricValueQueryService metricValueQueryService;
    private final MarketTargetService marketTargetService;
    private final AppResultMapper appResultMapper;
    private final AnalysisResultCache resultCache;
    private final ObjectMapper objectMapper;

    public RankingServiceImpl(MetricValueQueryService metricValueQueryService, MarketTargetService marketTargetService,
            AppResultMapper appResultMapper, AnalysisResultCache resultCache, ObjectMapper objectMapper) {
        this.metricValueQueryService = metricValueQueryService;
        this.marketTargetService = marketTargetService;
        this.appResultMapper = appResultMapper;
        this.resultCache = resultCache;
        this.objectMapper = objectMapper.copy().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
    }

    @Override
    @Transactional(readOnly = true)
    public RankingResultView execute(RankingQueryRequest request, int pageNo, int pageSize) {
        log.info("[Service] execute request={}", request);
        validate(request);
        AnalysisResultCache.validatePage(pageNo, pageSize);
        Map<String, TargetRef> targets = marketTargetService
            .resolveScope(request.targetType(), request.targetScope()).stream()
            .collect(Collectors.toMap(TargetRef::targetCode, target -> target, (first, ignored) -> first, LinkedHashMap::new));
        List<RankingRuleRequest> rules = orderedRules(request.rankingRules());
        List<String> metrics = rules.stream().map(r -> r.metricCode().trim()).toList();
        Map<String, Map<String, Object>> matrix = new LinkedHashMap<>();
        targets.keySet().forEach(code -> {
            Map<String, Object> values = new LinkedHashMap<>();
            metrics.forEach(metric -> values.put(metric, null));
            matrix.put(code, values);
        });
        if (!targets.isEmpty()) {
            List<MetricValueView> values = metricValueQueryService.queryMetricValues(new MetricQueryRequest(
                    request.targetType(), new ArrayList<>(targets.keySet()), metrics, request.asOfTime()));
            values.forEach(value -> {
                Map<String, Object> row = matrix.get(value.getTargetCode());
                if (row != null && row.containsKey(value.getMetricCode()))
                    row.put(value.getMetricCode(), value.getValue());
            });
        }
        List<RankingResultRowView> rows = targets.entrySet().stream().map(entry -> {
            RankingResultRowView row = new RankingResultRowView();
            row.setTargetCode(entry.getKey());
            row.setTargetName(entry.getValue().targetName());
            row.setMetricValues(matrix.get(entry.getKey()));
            return row;
        }).collect(Collectors.toCollection(ArrayList::new));
        Comparator<RankingResultRowView> comparator = Comparator.comparing(RankingResultRowView::getTargetCode);
        for (int i = rules.size() - 1; i >= 0; i--) {
            RankingRuleRequest rule = rules.get(i);
            Comparator<RankingResultRowView> key = (left, right) -> compareNullable(
                    left.getMetricValues().get(rule.metricCode().trim()),
                    right.getMetricValues().get(rule.metricCode().trim()),
                    "DESC".equals(normalizeDirection(rule.sortDirection())));
            comparator = key.thenComparing(comparator);
        }
        rows.sort(comparator);
        int topN = request.topN() == null ? 50 : request.topN();
        if (topN > 0 && rows.size() > topN)
            rows = new ArrayList<>(rows.subList(0, topN));
        for (int i = 0; i < rows.size(); i++)
            rows.get(i).setRank(i + 1L);
        String queryId = resultCache.store(ResultType.RANKING, request, rows);
        return getResultPage(queryId, pageNo, pageSize);
    }

    @Override
    public RankingResultView getResultPage(String queryId, int pageNo, int pageSize) {
        var cached = resultCache.page(ResultType.RANKING, queryId, pageNo, pageSize,
                RankingQueryRequest.class, RankingResultRowView.class);
        RankingResultView result = new RankingResultView();
        result.setQueryId(queryId);
        result.setPageNo(pageNo);
        result.setPageSize(pageSize);
        result.setTotal(cached.total());
        result.setRows(cached.rows());
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public RankingSnapshotView saveResult(RankingResultSaveRequest save) {
        log.info("[Service] saveResult request={}", save);
        var cached = resultCache.all(ResultType.RANKING, save.queryId(),
                RankingQueryRequest.class, RankingResultRowView.class);
        RankingSnapshotView snapshot = new RankingSnapshotView();
        snapshot.setResultId(java.util.UUID.randomUUID().toString().replace("-", ""));
        snapshot.setExecutedAt(cached.executedAt());
        snapshot.setRequest(cached.request());
        RankingResultView fullResult = new RankingResultView();
        fullResult.setTotal(cached.total());
        fullResult.setRows(cached.rows());
        snapshot.setResult(fullResult);
        appResultMapper.insert(new AppResult().setResultId(snapshot.getResultId()).setResultType(ResultType.RANKING)
                .setRelatedObjectType("RANKING_SNAPSHOT").setResultSummaryJson(objectMapper.valueToTree(snapshot).toString())
                .setSourceDataTime(cached.request().asOfTime()).setCreatedAt(LocalDateTime.now()));
        fullResult.setRows(AnalysisResultCache.slice(cached.rows(), 1, AnalysisResultCache.DEFAULT_PAGE_SIZE));
        fullResult.setPageNo(1);
        fullResult.setPageSize(AnalysisResultCache.DEFAULT_PAGE_SIZE);
        return snapshot;
    }

    @Override
    @Transactional(readOnly = true)
    public RankingSnapshotView getSavedResult(String resultId) {
        log.info("[Service] getSavedResult resultId={}", resultId);
        if (!StringUtils.hasText(resultId))
            throw new BusinessException(40001, "排行结果标识不能为空");
        AppResult entity = appResultMapper.selectOne(new LambdaQueryWrapper<AppResult>()
                .eq(AppResult::getResultId, resultId.trim()).eq(AppResult::getResultType, ResultType.RANKING));
        if (entity == null || !StringUtils.hasText(entity.getResultSummaryJson()))
            throw new BusinessException(40001, "排行结果不存在：" + resultId);
        try {
            return objectMapper.readValue(entity.getResultSummaryJson(), RankingSnapshotView.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("读取排行结果快照失败", e);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public RankingSnapshotView getSavedResult(String resultId, int pageNo, int pageSize) {
        AnalysisResultCache.validatePage(pageNo, pageSize);
        RankingSnapshotView snapshot = getSavedResult(resultId);
        // 旧快照的 total 可能是截取 Top N 前的范围总数，回看时按真实行数分页。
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
            if (rule == null || !StringUtils.hasText(rule.metricCode()))
                throw new BusinessException(40001, "排行指标不能为空");
            if (!codes.add(rule.metricCode().trim()))
                throw new BusinessException(40001, "排行指标不能重复：" + rule.metricCode());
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
