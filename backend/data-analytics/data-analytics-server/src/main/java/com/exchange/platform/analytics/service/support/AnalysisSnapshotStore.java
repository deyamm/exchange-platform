package com.exchange.platform.analytics.service.support;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.stereotype.Component;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.exchange.platform.analytics.api.enums.ResultType;
import com.exchange.platform.analytics.entity.*;
import com.exchange.platform.analytics.mapper.*;
import com.exchange.platform.common.core.exception.BusinessException;

/** Snapshot and app_result are committed together; duplicate recovery runs after rollback. */
@Component
public class AnalysisSnapshotStore {
    private final AnalysisSnapshotMapper snapshots;
    private final AppResultMapper results;
    private final AnalysisParameterCodec codec;
    private final TransactionTemplate transaction;
    public AnalysisSnapshotStore(AnalysisSnapshotMapper snapshots, AppResultMapper results, AnalysisParameterCodec codec,
            PlatformTransactionManager manager) {
        this.snapshots = snapshots; this.results = results; this.codec = codec;
        transaction = new TransactionTemplate(manager); transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }
    public Map<String, Object> normalizeView(Map<String, Object> raw) {
        Map<String, Object> view = new TreeMap<>();
        Object size = raw == null ? null : raw.get("pageSize");
        int pageSize = size == null ? 20 : parseSize(size);
        AnalysisResultCache.validatePage(1, pageSize); view.put("pageSize", pageSize);
        if (raw != null) for (String key : List.of("sortMetricCode", "sortDirection")) {
            Object value = raw.get(key); if (value != null && !value.toString().isBlank()) view.put(key, value.toString().trim());
        }
        return view;
    }
    private int parseSize(Object size) {
        try { int value = Integer.parseInt(size.toString()); return value; }
        catch (NumberFormatException e) { throw new BusinessException(40001, "每页条数无效"); }
    }
    public AnalysisSnapshot save(ResultType type, AnalysisExecution execution, Map<String, Object> rawView, LocalDateTime asOf) {
        Map<String, Object> view = normalizeView(rawView);
        if (type != ResultType.FILTERING) { view.remove("sortMetricCode"); view.remove("sortDirection"); }
        if (type == ResultType.COMPARISON) view.clear();
        String json = codec.write(view);
        String hash;
        try { hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(json.getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
        AnalysisSnapshot existing = find(execution.getExecutionId(), hash);
        if (existing != null) return existing;
        try {
            return transaction.execute(status -> {
                var snapshot = new AnalysisSnapshot().setResultId(UUID.randomUUID().toString().replace("-", ""))
                        .setExecutionId(execution.getExecutionId()).setSchemaVersion(2).setViewStateJson(json)
                        .setViewStateHash(hash).setCreatedAt(LocalDateTime.now());
                snapshots.insert(snapshot);
                results.insert(new AppResult().setResultId(snapshot.getResultId()).setResultType(type)
                        .setRelatedObjectType("ANALYSIS_SNAPSHOT_V2").setRelatedObjectId(execution.getExecutionId())
                        .setSourceDataTime(asOf).setCreatedAt(snapshot.getCreatedAt())
                        .setResultSummaryJson(codec.write(Map.of("schemaVersion", 2, "executionId", execution.getExecutionId(),
                                "resultId", snapshot.getResultId(), "resultType", type.name(), "count", execution.getResultCount()))));
                return snapshot;
            });
        } catch (DuplicateKeyException conflict) {
            var committed = find(execution.getExecutionId(), hash);
            if (committed == null) throw conflict;
            return committed;
        }
    }
    public AnalysisSnapshot get(String id) { return snapshots.selectById(id); }
    private AnalysisSnapshot find(String execution, String hash) {
        return snapshots.selectOne(new LambdaQueryWrapper<AnalysisSnapshot>().eq(AnalysisSnapshot::getExecutionId, execution)
                .eq(AnalysisSnapshot::getViewStateHash, hash));
    }
}
