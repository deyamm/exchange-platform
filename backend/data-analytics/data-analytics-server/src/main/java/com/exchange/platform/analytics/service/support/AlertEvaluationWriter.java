package com.exchange.platform.analytics.service.support;

import java.math.BigDecimal;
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
import com.alibaba.fastjson.JSON;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.exchange.platform.analytics.api.enums.CommonStatus;
import com.exchange.platform.analytics.api.enums.RuleType;
import com.exchange.platform.analytics.api.response.MetricValueView;
import com.exchange.platform.analytics.entity.*;
import com.exchange.platform.analytics.mapper.*;

/** 规则 → 关联 → runtime 锁序，与管理写入相同；锁后才判定版本和水位。 */
@Component
public class AlertEvaluationWriter {
    public record WorkItem(Long ruleId, Long configVersion, Long bindingId, String targetType, String targetCode, String metricCode) {}
    private final AlertRuleMapper rules;
    private final AlertRuleTargetMapper targets;
    private final AlertRuleRuntimeMapper runtimes;
    private final AlertMessageMapper messages;
    private final MetricMapper metrics;

    public AlertEvaluationWriter(AlertRuleMapper rules, AlertRuleTargetMapper targets,
            AlertRuleRuntimeMapper runtimes, AlertMessageMapper messages, MetricMapper metrics) {
        this.rules = rules; this.targets = targets; this.runtimes = runtimes; this.messages = messages; this.metrics = metrics;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public int commit(WorkItem item, MetricValueView value) {
        if (!Objects.equals(item.targetType(), value.getTargetType()) || !Objects.equals(item.targetCode(), value.getTargetCode())
                || !Objects.equals(item.metricCode(), value.getMetricCode())) return 0;
        LocalDateTime dataTime = parseTime(value.getDataTime());
        BigDecimal number = decimal(value.getValue());
        if (dataTime == null || number == null) return 0;
        AlertRule rule = rules.selectForUpdate(item.ruleId());
        if (rule == null || rule.getStatus() != CommonStatus.ENABLED || rule.getRuleType() != RuleType.METRIC
                || !Objects.equals(item.configVersion(), rule.getConfigVersion()) || !Objects.equals(item.metricCode(), rule.getMetricCode())) return 0;
        AlertRuleTarget target = targets.selectForUpdate(item.bindingId());
        if (target == null || !Objects.equals(target.getRuleId(), item.ruleId())
                || !Objects.equals(target.getTargetType(), item.targetType()) || !Objects.equals(target.getTargetCode(), item.targetCode())) return 0;
        AppMetric metric = metrics.selectOne(new LambdaQueryWrapper<AppMetric>().eq(AppMetric::getMetricCode, item.metricCode()));
        if (metric == null || metric.getStatus() != CommonStatus.ENABLED || !Objects.equals(metric.getTargetType(), item.targetType())) return 0;
        AlertRuleRuntime runtime = runtimes.selectForUpdate(item.bindingId());
        if (runtime != null && runtime.getLastEvaluatedDataTime() != null && !dataTime.isAfter(runtime.getLastEvaluatedDataTime())) return 0;
        Map<String, Object> condition = parseCondition(rule.getConditionJson());
        String operator = String.valueOf(condition.get("operator"));
        BigDecimal threshold = decimal(condition.get("threshold"));
        if (threshold == null || !Set.of("GT", "GTE", "LT", "LTE", "EQ", "NE").contains(operator)) return 0;
        boolean matched = compare(number, operator, threshold);
        boolean wasTrue = runtime != null && Boolean.TRUE.equals(runtime.getConditionTrue());
        if (runtime == null) runtime = new AlertRuleRuntime().setRuleId(item.ruleId()).setBindingId(item.bindingId());
        runtime.setConfigVersion(item.configVersion()).setLastEvaluatedDataTime(dataTime).setConditionTrue(matched).setUpdatedAt(LocalDateTime.now());
        if (runtime.getId() == null) runtimes.insert(runtime); else runtimes.updateById(runtime);
        if (!matched || wasTrue) return 0;
        String metricName = StringUtils.hasText(metric.getMetricName()) ? metric.getMetricName() : item.metricCode();
        String unit = Objects.toString(metric.getUnit(), "");
        String name = StringUtils.hasText(target.getTargetNameSnapshot()) ? target.getTargetNameSnapshot() : item.targetCode();
        String symbol = Map.of("GT", ">", "GTE", "≥", "LT", "<", "LTE", "≤", "EQ", "=", "NE", "≠").get(operator);
        AlertMessage message = new AlertMessage().setRuleId(item.ruleId()).setTargetType(item.targetType()).setTargetCode(item.targetCode())
                .setTargetNameSnapshot(name).setMetricCode(item.metricCode()).setMetricNameSnapshot(metricName).setUnitSnapshot(unit)
                .setOperator(operator).setThreshold(threshold).setTriggerValue(number).setMessageTitle(name + " · " + metricName + " 指标提醒")
                .setMessageContent(metricName + "当前值为 " + number.stripTrailingZeros().toPlainString() + unit + "，已满足“" + symbol + " "
                        + threshold.stripTrailingZeros().toPlainString() + unit + "”的提醒条件。")
                .setDataTime(dataTime).setTriggeredAt(LocalDateTime.now()).setReadStatus("UNREAD").setProcessStatus("PENDING").setCreatedAt(LocalDateTime.now());
        try { messages.insert(message); return 1; }
        catch (DuplicateKeyException duplicate) { return 0; } // MySQL 单语句重复键不回滚同事务内已确认水位。
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> parseCondition(String json) {
        try { Map<String, Object> result = JSON.parseObject(json, Map.class); return result == null ? Map.of() : result; }
        catch (RuntimeException ex) { return Map.of(); }
    }
    private static BigDecimal decimal(Object value) {
        try { return value == null ? null : new BigDecimal(String.valueOf(value)); } catch (RuntimeException ex) { return null; }
    }
    private static boolean compare(BigDecimal value, String op, BigDecimal threshold) {
        int c = value.compareTo(threshold);
        return switch (op) { case "GT" -> c > 0; case "GTE" -> c >= 0; case "LT" -> c < 0; case "LTE" -> c <= 0; case "EQ" -> c == 0; case "NE" -> c != 0; default -> false; };
    }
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
