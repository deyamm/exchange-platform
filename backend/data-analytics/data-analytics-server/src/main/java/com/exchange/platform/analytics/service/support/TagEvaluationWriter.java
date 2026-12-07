package com.exchange.platform.analytics.service.support;

import java.time.*;
import java.util.*;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.annotation.*;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.exchange.platform.analytics.api.enums.CommonStatus;
import com.exchange.platform.analytics.entity.*;
import com.exchange.platform.analytics.mapper.*;
import com.exchange.platform.analytics.service.TagService;
import com.exchange.platform.analytics.service.support.AlertEvaluationWriter.WorkItem;
import com.exchange.platform.analytics.api.request.MetricConditionRequest;

/**
 * 自动标签来源的租约与结果写入组件。
 * 执行世代独立于提醒消息的数据时间水位，使同一报告期的修订和补齐可以更新标签。
 */
@Component
public class TagEvaluationWriter {

    /**
     * 一次计算的提交凭证，绑定来源、关联、激活版本、执行世代及随机租约令牌。
     */
    public record Ticket(
            Long sourceId,
            Long tagId,
            Long associationId,
            Long activationVersion,
            long revision,
            String token) {
    }

    private final TagDefinitionMapper tags;
    private final TagRuleBindingMapper associations;
    private final TargetTagSourceMapper sources;
    private final AlertRuleMapper rules;
    private final AlertRuleTargetMapper targets;

    /**
     * 一次成功提交后的新鲜度间隔，与报告期有效时间分开管理。
     */
    private final long refreshMs;

    /**
     * 单次计算租约期限；超时结果会被拒绝，由后续调度重新领取。
     */
    private final long leaseMs;

    /** 注入租约管理依赖，并为刷新间隔和租约期限设置最小值。 */
    public TagEvaluationWriter(TagDefinitionMapper tags, TagRuleBindingMapper associations,
            TargetTagSourceMapper sources,
            AlertRuleMapper rules, AlertRuleTargetMapper targets,
            @Value("${tag.evaluation.refresh-interval-ms:300000}") long refreshMs,
            @Value("${tag.evaluation.lease-ms:120000}") long leaseMs) {
        this.tags = tags;
        this.associations = associations;
        this.sources = sources;
        this.rules = rules;
        this.targets = targets;
        this.refreshMs = Math.max(1000, refreshMs);
        this.leaseMs = Math.max(1000, leaseMs);
    }

    /**
     * 在独立短事务中取得计算租约；配置未变且租约有效或尚未到期时跳过。
     * 返回凭证后释放行锁，远程取数和条件计算由调用方在事务外执行。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public Ticket claim(WorkItem item) {
        AlertRule rule = rules.selectForUpdate(item.ruleId());
        if (!validRule(rule, item))
            return null;
        TagRuleBinding link = associations
                .selectOne(new LambdaQueryWrapper<TagRuleBinding>().eq(TagRuleBinding::getRuleId, item.ruleId()));
        if (link == null)
            return null;
        TagDefinition tag = tags.lock(link.getTagId());
        if (tag == null || !"ENABLED".equals(tag.getStatus()) || !tag.getTargetType().equals(item.targetType()))
            return null;
        AlertRuleTarget target = targets.selectForUpdate(item.bindingId());
        if (!validTarget(target, item))
            return null;
        LocalDateTime now = LocalDateTime.now();
        TargetTagSource source = sources.selectOne(
                TagService.identity(tag.getId(), item.targetType(), item.targetCode(), "RULE:" + item.ruleId()));
        if (source == null) {
            source = new TargetTagSource().setTagId(tag.getId()).setTargetType(item.targetType())
                    .setTargetCode(item.targetCode())
                    .setTargetNameSnapshot(target.getTargetNameSnapshot()).setSourceType("RULE")
                    .setSourceKey("RULE:" + item.ruleId())
                    .setRuleId(item.ruleId()).setState("PENDING").setEvaluationRevision(0L).setCreatedBy("system")
                    .setCreatedAt(now);
            sources.insert(source);
        } else
            source = sources.lock(source.getId());
        // 规则版本、标签激活版本以及两类关联身份共同决定旧结果是否仍属于当前配置。
        boolean same = Objects.equals(source.getRuleConfigVersion(), item.configVersion())
                && Objects.equals(source.getRuleTagBindingId(), link.getId())
                && Objects.equals(source.getRuleTargetBindingId(), item.bindingId())
                && Objects.equals(source.getTagActivationVersion(), tag.getActivationVersion());
        if (same && source.getLeaseUntil() != null && source.getLeaseUntil().isAfter(now))
            return null;
        if (same && source.getNextRefreshAt() != null && source.getNextRefreshAt().isAfter(now))
            return null;
        // 每次实际领取都递增执行世代并更换令牌，迟到任务无法使用旧凭证提交。
        source.setRuleTagBindingId(link.getId()).setRuleTargetBindingId(item.bindingId())
                .setRuleConfigVersion(item.configVersion())
                .setTagActivationVersion(tag.getActivationVersion())
                .setEvaluationRevision(source.getEvaluationRevision() + 1)
                .setLeaseToken(UUID.randomUUID().toString()).setLeaseUntil(now.plusNanos(leaseMs * 1000000))
                .setLastAttemptAt(now).setUpdatedAt(now);
        if (!same)
            source.setState("PENDING").setReason("RECALCULATING").setNextRefreshAt(now);
        sources.updateById(source);
        return new Ticket(source.getId(), tag.getId(), link.getId(), tag.getActivationVersion(),
                source.getEvaluationRevision(), source.getLeaseToken());
    }

    /**
     * 先锁标签，再由调用方锁标的绑定和提醒运行状态，保持管理与计算的锁序一致。
     */
    public TagDefinition lockTag(Ticket ticket) {
        return ticket == null ? null : tags.lock(ticket.tagId());
    }

    /**
     * 在提醒提交事务内校验凭证并保存标签结果，调用前已依次锁定指标、规则、标签和标的。
     * 未知结果进入待确认，保留最近确定结论；过期或被替换的租约不能覆盖新结果。
     */
    public void commit(WorkItem item, Map<String, Object> result, TagDefinition tag) {
        TagEvaluationWriter.Ticket ticket = item.tagTicket();
        if (ticket == null || tag == null || !"ENABLED".equals(tag.getStatus())
                || !Objects.equals(tag.getActivationVersion(), ticket.activationVersion()))
            return;
        TagRuleBinding link = associations.selectById(ticket.associationId());
        if (link == null || !Objects.equals(link.getRuleId(), item.ruleId())
                || !Objects.equals(link.getTagId(), tag.getId()))
            return;
        // 先核对关联仍存在，再锁来源检查执行世代、令牌和期限，拒绝过期回写。
        TargetTagSource source = sources.lock(ticket.sourceId());
        LocalDateTime now = LocalDateTime.now();
        if (source == null || !Objects.equals(source.getRuleConfigVersion(), item.configVersion())
                || !Objects.equals(source.getRuleTargetBindingId(), item.bindingId())
                || !Objects.equals(source.getEvaluationRevision(), ticket.revision())
                || !Objects.equals(source.getLeaseToken(), ticket.token())
                || source.getLeaseUntil() == null || !source.getLeaseUntil().isAfter(now))
            return;
        String truth = Objects.toString(result.get("groupTruth"), "UNKNOWN");
        if (!Set.of("TRUE", "FALSE", "UNKNOWN").contains(truth))
            return;
        Map<String, Object> evidence = source.getEvidenceJson() == null
                ? new LinkedHashMap<String, Object>()
                : MetricAnalysisService.map(com.alibaba.fastjson.JSON.parseObject(source.getEvidenceJson()));
        // 保存当次条件与结果快照；最近尝试可以是未知，最近确定结论单独保留。
        LinkedHashMap<String, Object> attempt = new LinkedHashMap<String, Object>();
        attempt.put("analysis", result);
        attempt.put("condition", MetricAnalysisService.readCondition(item.conditionJson()));
        attempt.put("configVersion", item.configVersion());
        attempt.put("evaluatedAt", now.toString());
        evidence.put("latestAttempt", attempt);
        MetricConditionRequest condition = MetricAnalysisService.readCondition(item.conditionJson());
        Map<String, Object> proof = MetricAnalysisService
                .map(MetricAnalysisService.map(result.get("conditionResults")).get(condition.id()));
        if (!truth.equals(proof.get("truth")))
            return;
        source.setLastTruth(truth)
                .setState("TRUE".equals(truth) ? "ACTIVE" : "FALSE".equals(truth) ? "INACTIVE" : "PENDING")
                .setReason(
                        "TRUE".equals(truth) ? "CONDITION_TRUE" : "FALSE".equals(truth) ? "CONDITION_FALSE" : "UNKNOWN")
                .setConditionSnapshotJson(item.conditionJson()).setEvidenceJson(MetricAnalysisService.json(evidence))
                .setInputFingerprint(Objects.toString(result.get("inputFingerprint"), ""))
                .setEffectiveAsOfTime(time(result.get("effectiveAsOfTime")))
                .setWindowStart(time(proof.get("windowStart"))).setWindowEnd(time(proof.get("windowEnd")))
                .setEvaluatedAt(now).setUpdatedAt(now).setUpdatedBy("system")
                .setNextRefreshAt(now.plusNanos(refreshMs * 1000000));
        // UNKNOWN 只进入待确认，不把历史确定判断误写成不满足或继续有效。
        if (!"UNKNOWN".equals(truth)) {
            source.setLastKnownTruth(truth).setLastKnownAt(now);
            evidence.put("lastDeterminate", attempt);
            source.setEvidenceJson(MetricAnalysisService.json(evidence));
        }
        sources.updateById(source);
        sources.clearLease(source.getId());
    }

    /**
     * 将仍有效任务的计算异常保存为未知结果，避免继续展示旧的确定命中。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void failed(WorkItem item) {
        if (item.tagTicket() == null)
            return;
        AlertRule rule = rules.selectForUpdate(item.ruleId());
        if (!validRule(rule, item))
            return;
        TagDefinition tag = lockTag(item.tagTicket());
        if (!validTarget(targets.selectForUpdate(item.bindingId()), item))
            return;
        MetricConditionRequest condition = MetricAnalysisService.readCondition(item.conditionJson());
        commit(item,
                Map.of("groupTruth", "UNKNOWN", "conditionResults", Map.of(condition.id(), Map.of("truth", "UNKNOWN")),
                        "failureReason", "EVALUATION_FAILED"),
                tag);
    }

    /**
     * 确认规则仍启用且版本、条件与计算快照一致。
     */
    private static boolean validRule(AlertRule rule, WorkItem item) {
        return rule != null && rule.getStatus() == CommonStatus.ENABLED
                && Objects.equals(rule.getConfigVersion(), item.configVersion())
                && Objects.equals(rule.getConditionJson(), item.conditionJson());
    }

    /**
     * 核对候选绑定身份，防止解除后重新绑定的标的接受旧任务结果。
     */
    private static boolean validTarget(AlertRuleTarget target, WorkItem item) {
        return target != null && Objects.equals(target.getRuleId(), item.ruleId())
                && Objects.equals(target.getTargetType(), item.targetType())
                && Objects.equals(target.getTargetCode(), item.targetCode());
    }

    /**
     * 兼容分析协议的时间戳和周期日期；无法解析时保留为空。
     */
    static LocalDateTime time(Object value) {
        if (value == null)
            return null;
        try {
            return LocalDateTime.parse(value.toString());
        } catch (RuntimeException ex) {
            try {
                return LocalDate.parse(value.toString()).atStartOfDay();
            } catch (RuntimeException ignored) {
                return null;
            }
        }
    }
}
