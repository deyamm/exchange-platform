package com.exchange.platform.analytics.service.impl;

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
import com.exchange.platform.analytics.api.request.MetricQueryRequest;
import com.exchange.platform.analytics.api.response.AlertMessageView;
import com.exchange.platform.analytics.api.response.MetricValueView;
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
                    batch.add(new WorkItem(rule.getId(), rule.getConfigVersion(), target.getId(),
                            target.getTargetType(), target.getTargetCode(), rule.getMetricCode()));
                    if (batch.size() == BATCH_SIZE) { generated += evaluateBatch(batch); batch.clear(); }
                }
                if (bindings.size() < BATCH_SIZE) break;
            }
        }
        return generated + evaluateBatch(batch);
    }

    private int evaluateBatch(List<WorkItem> batch) {
        Map<String, List<WorkItem>> groups = batch.stream().collect(Collectors.groupingBy(
                item -> item.targetType() + "\u0000" + item.metricCode(), LinkedHashMap::new, Collectors.toList()));
        int generated = 0;
        for (List<WorkItem> items : groups.values()) {
            WorkItem first = items.get(0);
            Map<String, MetricValueView> values = new HashMap<>();
            try {
                var rows = metricValueQueryService.queryMetricValues(new MetricQueryRequest(MarketAssetType.fromCode(first.targetType()),
                        items.stream().map(WorkItem::targetCode).distinct().toList(), List.of(first.metricCode()), null));
                for (MetricValueView row : rows) values.put(key(row.getTargetType(), row.getTargetCode(), row.getMetricCode()), row);
            } catch (RuntimeException ex) {
                log.warn("提醒取数失败 targetType={} metricCode={}", first.targetType(), first.metricCode(), ex);
                continue;
            }
            for (WorkItem item : items) {
                MetricValueView value = values.get(key(item.targetType(), item.targetCode(), item.metricCode()));
                if (value == null) continue;
                try { generated += writer.commit(item, value); }
                catch (RuntimeException ex) { log.warn("提醒提交失败 ruleId={} bindingId={}", item.ruleId(), item.bindingId(), ex); }
            }
        }
        return generated;
    }

    private static String key(String type, String target, String metric) { return type + "\u0000" + target + "\u0000" + metric; }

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
        v.setUnitSnapshot(m.getUnitSnapshot()); v.setOperator(m.getOperator()); v.setThreshold(m.getThreshold()); v.setTriggerValue(m.getTriggerValue());
        v.setMessageTitle(m.getMessageTitle()); v.setMessageContent(m.getMessageContent()); v.setDataTime(m.getDataTime()); v.setTriggeredAt(m.getTriggeredAt());
        v.setReadStatus(m.getReadStatus()); v.setProcessStatus(m.getProcessStatus()); return v;
    }
}
