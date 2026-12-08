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
import com.exchange.platform.analytics.service.support.MetricAnalysisService;
import com.exchange.platform.analytics.service.support.AlertEvaluationWriter.WorkItem;
import com.exchange.platform.common.core.enums.MarketAssetType;

/**
 * 复用原有提醒调度执行共享指标条件，再分别提交提醒消息与标签来源。
 */
@Service
public class AlertMessageServiceImpl implements AlertMessageService {
    private static final Logger log = LoggerFactory.getLogger(AlertMessageServiceImpl.class);
    private com.exchange.platform.analytics.service.support.TagEvaluationWriter tags;

    /** 注入自动标签写入组件，使标签与提醒复用同一次条件计算。 */
    @org.springframework.beans.factory.annotation.Autowired
    public void setTagWriter(com.exchange.platform.analytics.service.support.TagEvaluationWriter tags) {
        this.tags = tags;
    }

    private static final int BATCH_SIZE = 200;
    private final AlertRuleMapper ruleMapper;
    private final AlertMessageMapper messageMapper;
    private final AlertRuleTargetMapper targetMapper;
    private final MetricMapper metricMapper;
    private final MetricValueQueryService metricValueQueryService;
    private final AlertEvaluationWriter writer;

    /** 注入提醒查询、指标取数与事务提交依赖。 */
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
        if (rules.isEmpty())
            return 0;
        List<String> codes = rules.stream().map(AlertRule::getMetricCode).filter(StringUtils::hasText).distinct()
                .toList();
        if (codes.isEmpty())
            return 0;
        Map<String, AppMetric> metrics = metricMapper
                .selectList(new LambdaQueryWrapper<AppMetric>().in(AppMetric::getMetricCode, codes)).stream()
                .collect(Collectors.toMap(AppMetric::getMetricCode, metric -> metric));
        List<WorkItem> batch = new ArrayList<>();
        int generated = 0;
        for (AlertRule rule : rules) {
            AppMetric metric = metrics.get(rule.getMetricCode());
            if (metric == null || metric.getStatus() != CommonStatus.ENABLED
                    || !Set.of("STOCK", "INDEX").contains(Objects.toString(metric.getTargetType(), "")))
                continue;
            long afterId = 0;
            while (true) {
                List<AlertRuleTarget> bindings = targetMapper.selectBatch(rule.getId(), afterId, BATCH_SIZE);
                if (bindings.isEmpty())
                    break;
                for (AlertRuleTarget target : bindings) {
                    afterId = target.getId();
                    if (!metric.getTargetType().equals(target.getTargetType()))
                        continue;
                    batch.add(
                            new WorkItem(rule.getId(), rule.getConfigVersion(), target.getId(), target.getTargetType(),
                                    target.getTargetCode(), rule.getMetricCode(), rule.getConditionJson()));
                    if (batch.size() == BATCH_SIZE) {
                        generated += evaluateBatch(batch);
                        batch.clear();
                    }
                }
                if (bindings.size() < BATCH_SIZE)
                    break;
            }
        }
        return generated + evaluateBatch(batch);
    }

    /**
     * 按规则和配置版本分组共享一次条件计算；标签任务需要完整证据。 单个绑定或标签租约准备失败不会阻止其他绑定和既有提醒输出。
     */
    private int evaluateBatch(List<WorkItem> batch) {
        Map<String, List<WorkItem>> groups = batch.stream().collect(Collectors.groupingBy(
                item -> item.ruleId() + ":" + item.configVersion(), LinkedHashMap::new, Collectors.toList()));
        int generated = 0;
        for (List<AlertEvaluationWriter.WorkItem> originalItems : groups.values()) {
            ArrayList<AlertEvaluationWriter.WorkItem> items = new ArrayList<WorkItem>();
            for (AlertEvaluationWriter.WorkItem item : originalItems) {
                try {
                    items.add(tags == null ? item : item.withTagTicket(tags.claim(item)));
                } catch (RuntimeException ex) {
                    // 标签租约领取失败时仍保留原任务，避免新增输出阻断既有提醒。
                    items.add(item);
                    log.warn("标签计算准备失败 ruleId={} bindingId={}", item.ruleId(), item.bindingId(), ex);
                }
            }
            if (items.isEmpty())
                continue;
            // 同一规则版本共享一次取数和条件计算，有标签凭证时请求完整证据。
            AlertEvaluationWriter.WorkItem first = items.get(0);
            try {
                MetricConditionRequest condition = new com.fasterxml.jackson.databind.ObjectMapper().readValue(first.conditionJson(),
                        MetricConditionRequest.class);
                MetricAnalysisService.Evaluation evaluation = metricValueQueryService.evaluate(MarketAssetType.fromCode(first.targetType()),
                        items.stream().map(WorkItem::targetCode).distinct().toList(),
                        MetricAnalysisService.compileDefinition(List.of(), List.of(new MetricConditionGroupRequest(List.of(condition)))), "AND", null, 2, "AUTO");
                for (AlertEvaluationWriter.WorkItem item : items) {
                    Map<String, Object> value = evaluation.targets().get(item.targetCode());
                    if (value == null || !item.targetType().equals(value.get("targetType"))
                            || !item.targetCode().equals(value.get("targetCode")))
                        continue;
                    try {
                        Map<String, Object> evidence = new java.util.LinkedHashMap<>(value);
                        evidence.put("metadata", evaluation.displayMetadata().get("metadata"));
                        generated += writer.commit(item, evidence);
                    } catch (RuntimeException ex) {
                        log.warn("提醒提交失败 ruleId={} bindingId={}", item.ruleId(), item.bindingId(), ex);
                    }
                }
            } catch (Exception ex) {
                if (tags != null)
                    for (AlertEvaluationWriter.WorkItem item : items) {
                        try {
                            tags.failed(item);
                        } catch (RuntimeException ignored) {
                            log.warn("标签失败状态保存失败 bindingId={}", item.bindingId());
                        }
                    }
                log.warn("提醒计算失败 ruleId={}", first.ruleId(), ex);
            }
        }
        return generated;
    }

    /** 按可选标的身份查询最近提醒，并限制单次返回数量。 */
    @Override
    @Transactional(readOnly = true)
    public List<AlertMessageView> listRecent(String targetType, String targetCode, int limit) {
        log.info("[Service] listRecent targetType={}, targetCode={}, limit={}", targetType, targetCode, limit);
        int safeLimit = Math.max(1, Math.min(limit, 50));
        return messageMapper
                .selectList(new LambdaQueryWrapper<AlertMessage>()
                        .eq(StringUtils.hasText(targetType), AlertMessage::getTargetType, targetType)
                        .eq(StringUtils.hasText(targetCode), AlertMessage::getTargetCode, targetCode)
                        .orderByDesc(AlertMessage::getTriggeredAt).last("LIMIT " + safeLimit))
                .stream().map(this::toView).toList();
    }

    /** 转换已保存的提醒快照，保留触发时的指标、证据和展示信息。 */
    private AlertMessageView toView(AlertMessage m) {
        AlertMessageView v = new AlertMessageView();
        v.setId(m.getId());
        v.setRuleId(m.getRuleId());
        v.setTargetType(m.getTargetType());
        v.setTargetCode(m.getTargetCode());
        v.setTargetNameSnapshot(m.getTargetNameSnapshot());
        v.setMetricCode(m.getMetricCode());
        v.setMetricNameSnapshot(m.getMetricNameSnapshot());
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
        v.setReadStatus(m.getReadStatus());
        v.setProcessStatus(m.getProcessStatus());
        return v;
    }
}
