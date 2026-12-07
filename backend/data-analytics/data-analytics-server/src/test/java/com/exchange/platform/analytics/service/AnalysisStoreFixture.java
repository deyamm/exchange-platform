package com.exchange.platform.analytics.service;

import static org.mockito.Mockito.*;
import java.util.*;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.exchange.platform.analytics.client.CollectionDatasetMetadataClient;
import com.exchange.platform.analytics.entity.*;
import com.exchange.platform.analytics.mapper.*;
import com.exchange.platform.analytics.service.support.*;

/** In-memory mapper I/O; cache, codecs and snapshot logic remain real. */
final class AnalysisStoreFixture {
    final MetricMapper metricMapper = mock(MetricMapper.class);
    final CollectionDatasetMetadataClient datasets = mock(CollectionDatasetMetadataClient.class);
    final MarketTargetService targets = mock(MarketTargetService.class);
    final Map<String, AppResult> resultRows = new LinkedHashMap<>();
    final AnalysisParameterCodec codec;
    final AnalysisExecutionContextFactory executions;
    final AnalysisSnapshotStore snapshots;
    AnalysisStoreFixture(com.fasterxml.jackson.databind.ObjectMapper json, AppResultMapper results) {
        codec = new AnalysisParameterCodec(json);
        when(results.insert(any(AppResult.class))).thenAnswer(call -> {
            AppResult row = call.getArgument(0); resultRows.put(row.getResultId(), row); return 1;
        });
        when(results.selectOne(any())).thenAnswer(call -> {
            Collection<Object> values = values(call.getArgument(0));
            return resultRows.values().stream().filter(row -> values.contains(row.getResultId()) && values.contains(row.getResultType())).findFirst().orElse(null);
        });
        when(metricMapper.selectList(any())).thenReturn(List.of(new AppMetric().setMetricCode("M").setMetricName("历史指标").setUnit("元").setTargetType("STOCK")));
        executions = new AnalysisExecutionContextFactory(metricMapper, codec, datasets, targets);
        snapshots = new AnalysisSnapshotStore(results, codec);
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(new org.apache.ibatis.builder.MapperBuilderAssistant(new org.apache.ibatis.session.Configuration(), ""), AppResult.class);
    }
    private static Collection<Object> values(AbstractWrapper<?, ?, ?> wrapper) {
        wrapper.getSqlSegment(); return wrapper.getParamNameValuePairs().values();
    }
}
