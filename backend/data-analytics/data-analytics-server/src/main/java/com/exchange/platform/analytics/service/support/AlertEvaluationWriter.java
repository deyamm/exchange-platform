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
import com.exchange.platform.analytics.api.request.MetricConditionRequest;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * 按依赖指标、规则、标签、标的绑定和运行状态顺序加锁，独立提交单个候选结果。
 */
@Component
public class AlertEvaluationWriter {

    /**
     * 计算前固定规则条件、版本和标的绑定，附带可选的标签租约凭证。
     */

    /** 保留原有调用方式，创建不携带标签租约的计算快照。 */
    public record WorkItem(Long ruleId, Long configVersion, Long bindingId, String targetType, String targetCode,
            String metricCode, String conditionJson, TagEvaluationWriter.Ticket tagTicket) {
        public WorkItem(Long ruleId, Long configVersion, Long bindingId, String targetType, String targetCode,
                String metricCode, String conditionJson) {
            this(ruleId, configVersion, bindingId, targetType, targetCode, metricCode, conditionJson, null);
        }

        /**
         * 为共享计算附加标签提交凭证，不改变原有规则和标的快照。
         */
        public WorkItem withTagTicket(TagEvaluationWriter.Ticket ticket) {
            return new WorkItem(ruleId, configVersion, bindingId, targetType, targetCode, metricCode, conditionJson,
                    ticket);
        }
    }

    private TagEvaluationWriter tags;

    /** 注入标签写入组件，在提醒事务内提交合法的自动标签结果。 */
    @org.springframework.beans.factory.annotation.Autowired
    public void setTagWriter(TagEvaluationWriter tags) {
        this.tags = tags;
    }

    private final AlertRuleMapper rules;
    private final AlertRuleTargetMapper targets;
    private final AlertRuleRuntimeMapper runtimes;
    private final AlertMessageMapper messages;
    private final MetricMapper metrics;

    /** 注入规则、候选绑定、运行状态、消息和指标的数据访问依赖。 */
    public AlertEvaluationWriter(AlertRuleMapper rules, AlertRuleTargetMapper targets, AlertRuleRuntimeMapper runtimes,
            AlertMessageMapper messages, MetricMapper metrics) {
        this.rules = rules;
        this.targets = targets;
        this.runtimes = runtimes;
        this.messages = messages;
        this.metrics = metrics;
    }

    /**
     * 在同一短事务内提交合法的标签更新与提醒状态。 标签先消费未知及同报告期修订结果，提醒分支继续遵守原有水位和消息幂等规则。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public int commit(WorkItem item, Map<String, Object> result) {
        if (!Objects.equals(item.targetType(), result.get("targetType"))
                || !Objects.equals(item.targetCode(), result.get("targetCode"))
                || !MetricAnalysisService.VERSION.equals(result.get("calculationVersion")))
            return 0;
        String truth = Objects.toString(result.get("groupTruth"), "UNKNOWN");
        if (!Set.of("TRUE", "FALSE", "UNKNOWN").contains(truth))
            return 0;
        MetricConditionRequest condition = MetricAnalysisService.readCondition(item.conditionJson());
        List<String> dependencies = MetricAnalysisService.dependencies(java.util.List.of(),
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
        // 耗时计算在事务外完成；锁后必须重新校验规则版本、条件及绑定仍有效。
        AlertRule rule = rules.selectForUpdate(item.ruleId());
        if (rule == null || rule.getStatus() != CommonStatus.ENABLED || rule.getRuleType() != RuleType.METRIC
                || !Objects.equals(item.configVersion(), rule.getConfigVersion())
                || !Objects.equals(item.metricCode(), rule.getMetricCode())
                || !MetricAnalysisService.conditionDefinition(condition).equals(MetricAnalysisService
                        .conditionDefinition(MetricAnalysisService.readCondition(rule.getConditionJson()))))
            return 0;
        TagDefinition tag = tags == null ? null : tags.lockTag(item.tagTicket());
        AlertRuleTarget target = targets.selectForUpdate(item.bindingId());
        if (target == null || !Objects.equals(target.getRuleId(), item.ruleId())
                || !Objects.equals(target.getTargetType(), item.targetType())
                || !Objects.equals(target.getTargetCode(), item.targetCode()))
            return 0;
        AlertRuleRuntime runtime = runtimes.selectForUpdate(item.bindingId());
        // 标签先消费未知和同报告期修订结果；后面的提醒水位、连续满足判断只约束消息。
        if (tags != null)
            tags.commit(item, result, tag);
        if ("UNKNOWN".equals(truth))
            return 0;
        Map<String, Object> proof = MetricAnalysisService
                .map(MetricAnalysisService.map(result.get("conditionResults")).get(condition.id()));
        if (!truth.equals(proof.get("truth")))
            return 0;
        LocalDateTime dataTime = parseTime(
                Objects.toString(proof.get("actualDataTime"), (String) proof.get("windowEnd")));
        String fingerprint = Objects.toString(result.get("inputFingerprint"), "");
        if (dataTime == null || fingerprint.isBlank())
            return 0;
        // 提醒仍要求报告期水位前进；标签同周期重算已在上方完成，不会重复生成消息。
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
        if (!matched || wasTrue || Boolean.FALSE.equals(rule.getNotificationEnabled()))
            return 0;
        String name = StringUtils.hasText(target.getTargetNameSnapshot()) ? target.getTargetNameSnapshot()
                : item.targetCode();
        Map<String, Object> last = MetricAnalysisService.map(proof.get("lastPoint"));
        if (proof.get("lastPointIndex") instanceof Number index) {
            List<Map<String, Object>> points = MetricAnalysisService
                    .list(MetricAnalysisService.map(result.get("observationPoints")).get(condition.id()));
            if (index.intValue() < 0 || index.intValue() >= points.size())
                throw new IllegalArgumentException("条件观察点引用无效");
            last = points.get(index.intValue());
        }
        Map<String, Object> left = MetricAnalysisService.map(last.get("leftValue"));
        Map<String, Object> right = MetricAnalysisService.map(last.get("rightValue"));
        if (last.get("leftValueRef") != null)
            left = MetricAnalysisService.map(MetricAnalysisService.map(result.get("expressionValues")).get(last.get("leftValueRef")));
        if (last.get("rightValueRef") != null)
            right = MetricAnalysisService.map(MetricAnalysisService.map(result.get("expressionValues")).get(last.get("rightValueRef")));
        Map<String, Object> metadata = MetricAnalysisService.map(result.get("metadata"));
        Map<String, Object> definition = MetricAnalysisService
                .map(MetricAnalysisService.map(metadata.get("conditions")).get(condition.id()));
        if (right.isEmpty())
            right = MetricAnalysisService.map(definition.get("rightConstant"));
        Map<String, Object> leftMetadata = MetricAnalysisService
                .map(MetricAnalysisService.map(metadata.get("expressions")).get(condition.left().id()));
        // 保存计算证据和条件快照，使历史消息不受后续规则编辑影响。
        LinkedHashMap<String, Object> evidence = new java.util.LinkedHashMap<String, Object>(result);
        evidence.put("conditionSnapshot", MetricAnalysisService.map(condition));
        // 绑定、配置版本、窗口末期和输入指纹共同组成消息幂等键。
        String key = MetricAnalysisService.hash(java.util.List.of(item.ruleId(), item.bindingId(), item.configVersion(),
                dataTime.toString(), fingerprint));
        AlertMessage message = new AlertMessage().setRuleId(item.ruleId()).setTargetType(item.targetType())
                .setTargetCode(item.targetCode()).setTargetNameSnapshot(name).setMetricCode(item.metricCode())
                .setMetricNameSnapshot(metric == null ? item.metricCode() : metric.getMetricName())
                .setUnitSnapshot(Objects.toString(leftMetadata.getOrDefault("outputUnit", left.get("outputUnit")), ""))
                .setOperator(condition.operator())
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
        if (value == null)
            return null;
        try {
            return LocalDateTime.parse(value);
        } catch (RuntimeException ignored) {
            try {
                return OffsetDateTime.parse(value).toLocalDateTime();
            } catch (RuntimeException ignored2) {
                try {
                    return LocalDate.parse(value).atStartOfDay();
                } catch (RuntimeException ignored3) {
                    return null;
                }
            }
        }
    }
}
