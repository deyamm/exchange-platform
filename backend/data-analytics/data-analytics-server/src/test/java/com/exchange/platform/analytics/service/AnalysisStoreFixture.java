package com.exchange.platform.analytics.service;

import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import java.util.*;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.exchange.platform.analytics.entity.*;
import com.exchange.platform.analytics.mapper.*;
import com.exchange.platform.analytics.service.support.*;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

/** In-memory mapper I/O; codecs, stores and service logic remain real. */
final class AnalysisStoreFixture {
    final AnalysisExecutionMapper executionMapper = mock(AnalysisExecutionMapper.class);
    final AnalysisSnapshotMapper snapshotMapper = mock(AnalysisSnapshotMapper.class);
    final MetricMapper metricMapper = mock(MetricMapper.class);
    final CollectionDatasetMetadataClient datasets = mock(CollectionDatasetMetadataClient.class);
    final MarketTargetService targets = mock(MarketTargetService.class);
    final Map<String, AnalysisExecution> executionRows = new LinkedHashMap<>();
    final Map<String, AnalysisSnapshot> snapshotRows = new LinkedHashMap<>();
    final Map<String, AppResult> resultRows = new LinkedHashMap<>();
    final AnalysisParameterCodec codec;
    final AnalysisExecutionStore executions;
    final AnalysisSnapshotStore snapshots;
    AnalysisStoreFixture(com.fasterxml.jackson.databind.ObjectMapper json, AppResultMapper results) {
        codec = new AnalysisParameterCodec(json);
        when(executionMapper.insert(any(AnalysisExecution.class))).thenAnswer(call -> {
            AnalysisExecution row = call.getArgument(0); executionRows.put(row.getExecutionId(), row); return 1;
        });
        when(executionMapper.selectOne(any())).thenAnswer(call -> {
            var values = values(call.getArgument(0));
            return executionRows.values().stream().filter(row -> values.contains(row.getExecutionId()) && values.contains(row.getResultType())).findFirst().orElse(null);
        });
        when(snapshotMapper.insert(any(AnalysisSnapshot.class))).thenAnswer(call -> {
            AnalysisSnapshot row = call.getArgument(0); snapshotRows.put(row.getResultId(), row); return 1;
        });
        when(snapshotMapper.selectOne(any())).thenAnswer(call -> {
            var values = values(call.getArgument(0));
            return snapshotRows.values().stream().filter(row -> values.contains(row.getExecutionId()) && values.contains(row.getViewStateHash())).findFirst().orElse(null);
        });
        when(snapshotMapper.selectById(anyString())).thenAnswer(call -> snapshotRows.get(call.getArgument(0)));
        when(results.insert(any(AppResult.class))).thenAnswer(call -> {
            AppResult row = call.getArgument(0); resultRows.put(row.getResultId(), row); return 1;
        });
        when(results.selectOne(any())).thenAnswer(call -> {
            var values = values(call.getArgument(0));
            return resultRows.values().stream().filter(row -> values.contains(row.getResultId()) && values.contains(row.getResultType())).findFirst().orElse(null);
        });
        when(metricMapper.selectList(any())).thenReturn(List.of(new AppMetric().setMetricCode("M").setMetricName("历史指标").setUnit("元").setTargetType("STOCK")));
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        executions = new AnalysisExecutionStore(executionMapper, metricMapper, codec, datasets, targets, transactions);
        snapshots = new AnalysisSnapshotStore(snapshotMapper, results, codec, transactions);
        // Lambda metadata normally comes from MyBatis bootstrapping.
        for (Class<?> type : List.of(AnalysisExecution.class, AnalysisSnapshot.class, AppResult.class))
            com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(new org.apache.ibatis.builder.MapperBuilderAssistant(new org.apache.ibatis.session.Configuration(), ""), type);
    }
    private static Collection<Object> values(AbstractWrapper<?, ?, ?> wrapper) {
        wrapper.getSqlSegment(); return wrapper.getParamNameValuePairs().values();
    }
}
