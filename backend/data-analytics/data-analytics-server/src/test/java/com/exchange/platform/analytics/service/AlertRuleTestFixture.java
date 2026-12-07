package com.exchange.platform.analytics.service;

import static org.mockito.Mockito.*;
import java.util.List;
import java.util.Map;
import com.exchange.platform.analytics.api.enums.*;
import com.exchange.platform.analytics.client.CollectionDatasetMetadataClient;
import com.exchange.platform.analytics.entity.*;
import com.exchange.platform.analytics.mapper.*;
import com.exchange.platform.analytics.service.impl.AlertRuleServiceImpl;
import com.exchange.platform.analytics.service.support.*;
import com.exchange.platform.collection.api.enums.DatasetStatus;
import com.exchange.platform.collection.api.response.execution.MetricDatasetConfigView;
import com.exchange.platform.collection.api.response.dataType.DataTypeFieldView;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import org.apache.ibatis.builder.MapperBuilderAssistant;

class AlertRuleTestFixture {
    static {
        MybatisConfiguration config = new com.baomidou.mybatisplus.core.MybatisConfiguration();
        MapperBuilderAssistant assistant = new org.apache.ibatis.builder.MapperBuilderAssistant(config, "alert-rule-tests");
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(assistant, AlertRuleRuntime.class);
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(assistant, AlertRule.class);
        com.baomidou.mybatisplus.core.metadata.TableInfoHelper.initTableInfo(assistant, AlertRuleTarget.class);
    }
    final AlertRuleMapper rules = mock(AlertRuleMapper.class);
    final MetricMapper metrics = mock(MetricMapper.class);
    final AlertRuleTargetMapper targets = mock(AlertRuleTargetMapper.class);
    final AlertRuleRuntimeMapper runtimes = mock(AlertRuleRuntimeMapper.class);
    final MarketTargetService market = mock(MarketTargetService.class);
    final CollectionDatasetMetadataClient metadata = mock(CollectionDatasetMetadataClient.class);
    final AlertRuleServiceImpl service = service(rules, metrics, targets, runtimes, market, metadata);

    static AlertRuleServiceImpl service(AlertRuleMapper rules, MetricMapper metrics, AlertRuleTargetMapper targets,
            AlertRuleRuntimeMapper runtimes, MarketTargetService market, CollectionDatasetMetadataClient metadata) {
        return new AlertRuleServiceImpl(metrics, targets, runtimes, market, metadata) {{ baseMapper = rules; }};
    }
    static AlertRule rule() {
        return new AlertRule().setId(1L).setRuleCode("R").setRuleName("规则").setRuleType(RuleType.METRIC)
                .setMetricCode("M").setConditionJson(com.exchange.platform.analytics.service.support.MetricAnalysisService.json(TemporalTestSupport.condition("M","GT",10,null))).setConfigVersion(1L).setStatus(CommonStatus.ENABLED);
    }
    static AppMetric metric() {
        return new AppMetric().setMetricCode("M").setMetricName("指标").setTargetType("STOCK").setMetricCategory("FINANCE")
                .setDatasetCode("D").setFieldCode("value").setSemanticType("PERCENT").setUnit("%").setStatus(CommonStatus.ENABLED);
    }
    static AlertRuleTarget target(long id, String type, String code) {
        return new AlertRuleTarget().setId(id).setRuleId(1L).setTargetType(type).setTargetCode(code).setTargetNameSnapshot("名称" + code);
    }
    static void metadata(CollectionDatasetMetadataClient client) {
        DataTypeFieldView field = new DataTypeFieldView(); field.setFieldCode("value"); field.setFieldType("DECIMAL");
        MetricDatasetConfigView dataset = new MetricDatasetConfigView(); dataset.setDatasetCode("D"); dataset.setDatasetStatus(DatasetStatus.ENABLED);
        dataset.setAssetType(MarketAssetType.STOCK); dataset.setFields(List.of(field));
        when(client.getDatasetsForMetricConfiguration(List.of("D"))).thenReturn(Map.of("D", dataset));
    }
}
