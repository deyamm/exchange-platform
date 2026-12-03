package com.exchange.platform.analytics.service.support;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import com.exchange.platform.analytics.api.enums.CommonStatus;
import com.exchange.platform.analytics.api.enums.RuleType;
import com.exchange.platform.analytics.entity.*;
import com.exchange.platform.analytics.mapper.*;

/** 规则 → 关联 → runtime 锁序，与管理写入相同；锁后才判定版本和水位。 */
@Component
public class AlertEvaluationWriter {
    /** 计算前固定规则版本与条件；提交时在锁内重新核对，隔离并发配置变更。 */
    public record WorkItem(Long ruleId, Long configVersion, Long bindingId, String targetType, String targetCode,
            String metricCode, String conditionJson) {
    }
    private final AlertRuleMapper rules;
    private final AlertRuleTargetMapper targets;
    private final AlertRuleRuntimeMapper runtimes;
    private final AlertMessageMapper messages;
    private final MetricMapper metrics;

    public AlertEvaluationWriter(AlertRuleMapper rules, AlertRuleTargetMapper targets,
            AlertRuleRuntimeMapper runtimes, AlertMessageMapper messages, MetricMapper metrics) {
        this.rules = rules; this.targets = targets; this.runtimes = runtimes; this.messages = messages; this.metrics = metrics;
    }

    /** 独立事务提交单个绑定的状态与消息；仅在确定结论由未满足转为满足时生成消息。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public int commit(WorkItem item, Map<String, Object> result) {
        if (!Objects.equals(item.targetType(), result.get("targetType"))
                || !Objects.equals(item.targetCode(), result.get("targetCode"))
                || !MetricAnalysisService.VERSION.equals(result.get("calculationVersion")))
            return 0;
        String truth = Objects.toString(result.get("groupTruth"), "UNKNOWN");
        // UNKNOWN 不推进水位或条件状态，避免缺失数据打断已有命中状态。
        if (!Set.of("TRUE", "FALSE").contains(truth))
            return 0;
        var condition = MetricAnalysisService.readCondition(item.conditionJson());
        var dependencies = MetricAnalysisService.dependencies(java.util.List.of(),
                java.util.List.of(new com.exchange.platform.analytics.api.request.MetricConditionGroupRequest(
                        java.util.List.of(condition))));
        AppMetric metric = null;
        // 所有依赖指标按编码顺序加锁，再按规则、关联、runtime 的顺序提交。
        for (String dependency : dependencies.stream().sorted().toList()) {
            AppMetric locked = metrics.selectByMetricCodeForUpdate(dependency);
            if (locked == null || locked.getStatus() != CommonStatus.ENABLED
                    || !Objects.equals(locked.getTargetType(), item.targetType()))
                return 0;
            if (Objects.equals(dependency, item.metricCode()))
                metric = locked;
        }
        var proof = MetricAnalysisService
                .map(MetricAnalysisService.map(result.get("conditionResults")).get(condition.id()));
        if (!truth.equals(proof.get("truth")))
            return 0;
        LocalDateTime dataTime = parseTime((String) proof.get("windowEnd"));
        String fingerprint = Objects.toString(result.get("inputFingerprint"), "");
        if (dataTime == null || fingerprint.isBlank())
            return 0;
        // 耗时计算在事务外完成；锁后必须重新校验规则版本、条件及绑定仍有效。
        AlertRule rule = rules.selectForUpdate(item.ruleId());
        if (rule == null || rule.getStatus() != CommonStatus.ENABLED || rule.getRuleType() != RuleType.METRIC
                || !Objects.equals(item.configVersion(), rule.getConfigVersion())
                || !Objects.equals(item.metricCode(), rule.getMetricCode())
                || !MetricAnalysisService.conditionDefinition(condition).equals(MetricAnalysisService
                        .conditionDefinition(MetricAnalysisService.readCondition(rule.getConditionJson()))))
            return 0;
        AlertRuleTarget target = targets.selectForUpdate(item.bindingId());
        if (target == null || !Objects.equals(target.getRuleId(), item.ruleId())
                || !Objects.equals(target.getTargetType(), item.targetType())
                || !Objects.equals(target.getTargetCode(), item.targetCode()))
            return 0;
        AlertRuleRuntime runtime = runtimes.selectForUpdate(item.bindingId());
        // Same-anchor correction replay is intentionally disabled without monotonic source versions.
        if (runtime != null && runtime.getLastEvaluatedDataTime() != null
                && !dataTime.isAfter(runtime.getLastEvaluatedDataTime()))
            return 0;
        boolean matched = "TRUE".equals(truth),
                wasTrue = runtime != null && Boolean.TRUE.equals(runtime.getConditionTrue());
        if (runtime == null)
            runtime = new AlertRuleRuntime().setRuleId(item.ruleId()).setBindingId(item.bindingId());
        runtime.setConfigVersion(item.configVersion()).setLastEvaluatedDataTime(dataTime)
                .setInputFingerprint(fingerprint).setConditionTrue(matched).setUpdatedAt(LocalDateTime.now());
        if (runtime.getId() == null)
            runtimes.insert(runtime);
        else
            runtimes.updateById(runtime);
        // 已确定的 TRUE/FALSE 均推进状态；连续 TRUE 不重复提醒。
        if (!matched || wasTrue)
            return 0;
        String name = StringUtils.hasText(target.getTargetNameSnapshot())
                ? target.getTargetNameSnapshot()
                : item.targetCode();
        var last = MetricAnalysisService.map(proof.get("lastPoint"));
        var left = MetricAnalysisService.map(last.get("leftValue"));
        var right = MetricAnalysisService.map(last.get("rightValue"));
        // 保存计算证据和条件快照，使历史消息不受后续规则编辑影响。
        var evidence = new java.util.LinkedHashMap<String, Object>(result);
        evidence.put("conditionSnapshot", MetricAnalysisService.map(condition));
        // 绑定、配置版本、窗口末期和输入指纹共同组成消息幂等键。
        String key = MetricAnalysisService.hash(java.util.List.of(item.ruleId(), item.bindingId(), item.configVersion(),
                dataTime.toString(), fingerprint));
        AlertMessage message = new AlertMessage().setRuleId(item.ruleId()).setTargetType(item.targetType())
                .setTargetCode(item.targetCode()).setTargetNameSnapshot(name).setMetricCode(item.metricCode())
                .setMetricNameSnapshot(metric == null ? item.metricCode() : metric.getMetricName())
                .setUnitSnapshot(Objects.toString(left.get("outputUnit"), "")).setOperator(condition.operator())
                .setEvaluationKey(key).setEvidenceJson(MetricAnalysisService.json(evidence))
                .setMessageTitle(name + " · 指标提醒")
                .setMessageContent("条件满足：左值 " + left.get("value") + " " + condition.operator() + " 右值 "
                        + right.get("value") + "；窗口 " + proof.get("windowStart") + " 至 " + proof.get("windowEnd")
                        + "，命中 " + proof.get("matchedCount") + "/" + proof.get("expectedCount"))
                .setDataTime(dataTime).setTriggeredAt(LocalDateTime.now()).setReadStatus("UNREAD")
                .setProcessStatus("PENDING").setCreatedAt(LocalDateTime.now());
        try {
            messages.insert(message);
            return 1;
        } catch (DuplicateKeyException duplicate) {
            return 0;
        }
    }

    /** 接受时间戳及周期日期，将周期末期统一为 runtime 水位。 */
    private static LocalDateTime parseTime(String value) {
        if (value == null) return null;
        try { return LocalDateTime.parse(value); }
        catch (RuntimeException ignored) {
            try { return OffsetDateTime.parse(value).toLocalDateTime(); }
            catch (RuntimeException ignored2) {
                try { return LocalDate.parse(value).atStartOfDay(); } catch (RuntimeException ignored3) { return null; }
            }
        }
    }
}
