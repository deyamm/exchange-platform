package com.exchange.platform.analytics.service.impl;
import com.exchange.platform.analytics.api.request.MetricConditionRequest;
import com.exchange.platform.analytics.api.request.MetricConditionGroupRequest;

import java.util.*;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.exchange.platform.analytics.api.enums.CommonStatus;
import com.exchange.platform.analytics.api.enums.RuleType;
import com.exchange.platform.analytics.api.response.AlertMessageView;
import com.exchange.platform.analytics.entity.*;
import com.exchange.platform.analytics.mapper.*;
import com.exchange.platform.analytics.service.AlertMessageService;
import com.exchange.platform.analytics.service.MetricValueQueryService;
import com.exchange.platform.analytics.service.support.AlertEvaluationWriter;
import com.exchange.platform.analytics.service.support.AlertEvaluationWriter.WorkItem;
import com.exchange.platform.common.core.enums.MarketAssetType;

@Service
public class AlertMessageServiceImpl implements AlertMessageService {
    private static final Logger log = LoggerFactory.getLogger(AlertMessageServiceImpl.class);
    private static final int BATCH_SIZE = 200;
    private final AlertRuleMapper ruleMapper;
    private final AlertMessageMapper messageMapper;
    private final AlertRuleTargetMapper targetMapper;
    private final MetricMapper metricMapper;
    private final MetricValueQueryService metricValueQueryService;
    private final AlertEvaluationWriter writer;

    public AlertMessageServiceImpl(AlertRuleMapper ruleMapper, AlertMessageMapper messageMapper,
            AlertRuleTargetMapper targetMapper, MetricMapper metricMapper,
            MetricValueQueryService metricValueQueryService, AlertEvaluationWriter writer) {
        this.ruleMapper = ruleMapper;
        this.messageMapper = messageMapper;
        this.targetMapper = targetMapper;
        this.metricMapper = metricMapper;
        this.metricValueQueryService = metricValueQueryService;
        this.writer = writer;
    }

    /** 远程取数不持有行锁；每个关联通过独立 Spring 事务组件提交。 */
    @Override
    public int evaluateEnabledRules() {
        List<AlertRule> rules = ruleMapper.selectList(new LambdaQueryWrapper<AlertRule>()
                .eq(AlertRule::getRuleType, RuleType.METRIC).eq(AlertRule::getStatus, CommonStatus.ENABLED));
        if (rules.isEmpty()) return 0;
        List<String> codes = rules.stream().map(AlertRule::getMetricCode).filter(StringUtils::hasText).distinct().toList();
        if (codes.isEmpty()) return 0;
        Map<String, AppMetric> metrics = metricMapper.selectList(new LambdaQueryWrapper<AppMetric>()
                .in(AppMetric::getMetricCode, codes))
                .stream().collect(Collectors.toMap(AppMetric::getMetricCode, metric -> metric));
        List<WorkItem> batch = new ArrayList<>();
        int generated = 0;
        for (AlertRule rule : rules) {
            AppMetric metric = metrics.get(rule.getMetricCode());
            if (metric == null || metric.getStatus() != CommonStatus.ENABLED
                    || !Set.of("STOCK", "INDEX").contains(Objects.toString(metric.getTargetType(), ""))) continue;
            long afterId = 0;
            while (true) {
                List<AlertRuleTarget> bindings = targetMapper.selectBatch(rule.getId(), afterId, BATCH_SIZE);
                if (bindings.isEmpty()) break;
                for (AlertRuleTarget target : bindings) {
                    afterId = target.getId();
                    if (!metric.getTargetType().equals(target.getTargetType())) continue;
                    batch.add(
                            new WorkItem(rule.getId(), rule.getConfigVersion(), target.getId(), target.getTargetType(),
                                    target.getTargetCode(), rule.getMetricCode(), rule.getConditionJson()));
                    if (batch.size() == BATCH_SIZE) {
                        generated += evaluateBatch(batch);
                        batch.clear();
                    }
                }
                if (bindings.size() < BATCH_SIZE) break;
            }
        }
        return generated + evaluateBatch(batch);
    }

    /** 按规则及配置版本复用条件计算，再逐绑定交给独立事务核对并提交。 */
    private int evaluateBatch(List<WorkItem> batch) {
        Map<String, List<WorkItem>> groups = batch.stream().collect(Collectors.groupingBy(
                item -> item.ruleId() + ":" + item.configVersion(), LinkedHashMap::new, Collectors.toList()));
        int generated = 0;
        for (var items : groups.values()) {
            var first = items.get(0);
            try {
                var condition = new com.fasterxml.jackson.databind.ObjectMapper().readValue(first.conditionJson(),
                        MetricConditionRequest.class);
                var values = metricValueQueryService.evaluate(MarketAssetType.fromCode(first.targetType()),
                        items.stream().map(WorkItem::targetCode).distinct().toList(), List.of(),
                        List.of(new MetricConditionGroupRequest(List.of(condition))), "AND", null, 2, "SUMMARY", null);
                for (var item : items) {
                    var value = values.get(item.targetCode());
                    if (value == null || !item.targetType().equals(value.get("targetType"))
                            || !item.targetCode().equals(value.get("targetCode")))
                        continue;
                    try {
                        generated += writer.commit(item, value);
                    } catch (RuntimeException ex) {
                        log.warn("提醒提交失败 ruleId={} bindingId={}", item.ruleId(), item.bindingId(), ex);
                    }
                }
            } catch (Exception ex) {
                log.warn("提醒计算失败 ruleId={}", first.ruleId(), ex);
            }
        }
        return generated;
    }


    @Override
    @Transactional(readOnly = true)
    public List<AlertMessageView> listRecent(String targetType, String targetCode, int limit) {
        log.info("[Service] listRecent targetType={}, targetCode={}, limit={}", targetType, targetCode, limit);
        int safeLimit = Math.max(1, Math.min(limit, 50));
        return messageMapper.selectList(new LambdaQueryWrapper<AlertMessage>()
                .eq(StringUtils.hasText(targetType), AlertMessage::getTargetType, targetType)
                .eq(StringUtils.hasText(targetCode), AlertMessage::getTargetCode, targetCode)
                .orderByDesc(AlertMessage::getTriggeredAt).last("LIMIT " + safeLimit))
                .stream().map(this::toView).toList();
    }

    private AlertMessageView toView(AlertMessage m) {
        AlertMessageView v = new AlertMessageView();
        v.setId(m.getId()); v.setRuleId(m.getRuleId()); v.setTargetType(m.getTargetType()); v.setTargetCode(m.getTargetCode());
        v.setTargetNameSnapshot(m.getTargetNameSnapshot()); v.setMetricCode(m.getMetricCode()); v.setMetricNameSnapshot(m.getMetricNameSnapshot());
        v.setUnitSnapshot(m.getUnitSnapshot());
        v.setOperator(m.getOperator());
        v.setThreshold(m.getThreshold());
        v.setTriggerValue(m.getTriggerValue());
        v.setEvidenceJson(m.getEvidenceJson());
        v.setEvaluationKey(m.getEvaluationKey());
        v.setMessageTitle(m.getMessageTitle());
        v.setMessageContent(m.getMessageContent());
        v.setDataTime(m.getDataTime());
        v.setTriggeredAt(m.getTriggeredAt());
        v.setReadStatus(m.getReadStatus()); v.setProcessStatus(m.getProcessStatus()); return v;
    }
}
