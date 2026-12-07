package com.exchange.platform.analytics.service.support;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.stereotype.Component;
import org.springframework.dao.DuplicateKeyException;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.exchange.platform.analytics.api.enums.ResultType;
import com.exchange.platform.analytics.api.response.AnalysisExecutionContextView;
import com.exchange.platform.analytics.entity.AppResult;
import com.exchange.platform.analytics.mapper.AppResultMapper;
import com.exchange.platform.common.core.exception.BusinessException;

/** One app_result row atomically stores parameters, frozen result and view state. */
@Component
public class AnalysisSnapshotStore {
    private final AppResultMapper results;
    private final AnalysisParameterCodec codec;
    public AnalysisSnapshotStore(AppResultMapper results, AnalysisParameterCodec codec) {
        this.results = results; this.codec = codec;
    }
    public Map<String, Object> normalizeView(Map<String, Object> raw) {
        Map<String, Object> view = new TreeMap<>();
        Object size = raw == null ? null : raw.get("pageSize");
        int pageSize;
        try { pageSize = size == null ? 20 : Integer.parseInt(size.toString()); }
        catch (NumberFormatException e) { throw new BusinessException(40001, "每页条数无效"); }
        AnalysisResultCache.validatePage(1, pageSize); view.put("pageSize", pageSize);
        if (raw != null) for (String key : List.of("sortMetricCode", "sortDirection")) {
            Object value = raw.get(key); if (value != null && !value.toString().isBlank()) view.put(key, value.toString().trim());
        }
        return view;
    }
    public String save(ResultType type, String queryId, Object request, Object result,
            AnalysisExecutionContextView execution, Map<String, Object> rawView, LocalDateTime asOf) {
        Map<String, Object> view = normalizeView(rawView);
        if (type != ResultType.FILTERING) { view.remove("sortMetricCode"); view.remove("sortDirection"); }
        if (type == ResultType.COMPARISON) view.clear();
        String id;
        try { id = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(
                (type.name() + ":" + queryId + ":" + codec.write(view)).getBytes(StandardCharsets.UTF_8))).substring(0, 32); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
        if (find(type, id) != null) return id;
        LocalDateTime now = LocalDateTime.now();
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("schemaVersion", 2);
        snapshot.put("resultId", id);
        snapshot.put("request", request);
        snapshot.put("result", result);
        snapshot.put("execution", execution);
        snapshot.put("viewState", view);
        snapshot.put("executedAt", execution == null ? null : execution.getExecutedAt());
        snapshot.put("savedAt", now);
        // V2 快照必须包含执行上下文，以便回放时对应原定义和计算证据。
        if (execution == null)
            throw new BusinessException(40001, "缺少执行上下文");
        snapshot.put("trust", "VERIFIED");
        try {
            results.insert(new AppResult().setResultId(id).setResultType(type)
                    .setRelatedObjectType("ANALYSIS_SNAPSHOT_V2").setRelatedObjectId(queryId).setSourceDataTime(asOf)
                    .setExecutedAt(execution == null ? now : execution.getExecutedAt()).setCreatedAt(now).setResultSummaryJson(codec.write(snapshot)));
        } catch (DuplicateKeyException conflict) {
            if (find(type, id) == null) throw conflict;
        }
        return id;
    }
    private AppResult find(ResultType type, String id) {
        return results.selectOne(
            new LambdaQueryWrapper<AppResult>()
                .eq(AppResult::getResultId, id)
                .eq(AppResult::getResultType, type)
        );
    }
    public <T> T read(ResultType type, String id, Class<T> snapshotType) {
        if (id == null || id.isBlank()) 
            throw new BusinessException(40001, "结果标识不能为空");
        AppResult row = find(type, id.trim());
        if (row == null) 
            throw new BusinessException(40001, "结果快照不存在：" + id);
        Map<String, Object> data = codec.readMap(row.getResultSummaryJson());
        data.put("resultId", row.getResultId());
        data.put("savedAt", row.getCreatedAt());

        if (!Integer.valueOf(2).equals(data.get("schemaVersion")))
            throw new BusinessException(40001, "仅支持V2快照");
        // Restored snapshots use their persistent result ID for paging; they never depend on an expired query cache.
        if (data.get("result") instanceof Map<?, ?> result) 
            result.remove("queryId");
        return codec.read(codec.write(data), snapshotType);
    }
    public List<Map<String, Object>> recent(ResultType type) {
        if (!Set.of(ResultType.FILTERING, ResultType.RANKING, ResultType.COMPARISON).contains(type))
            throw new BusinessException(40001, "不支持的分析结果类型");
        // MySQL selects the newest ten IDs before projecting JSON; sort the tiny summaries here
        // so its filesort never retains the full result payload.
        return results.selectRecentAnalysis(type).stream().sorted(Comparator
                .comparing(AppResult::getExecutedAt, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(AppResult::getId, Comparator.nullsLast(Comparator.reverseOrder()))).map(row -> {
            Map<String, Object> summary = codec.readMap(row.getResultSummaryJson());
            summary.put("resultId", row.getResultId()); summary.put("savedAt", row.getCreatedAt());
            return summary;
        }).toList();
    }
}
