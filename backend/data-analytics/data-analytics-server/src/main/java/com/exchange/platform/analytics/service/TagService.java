package com.exchange.platform.analytics.service;

import java.time.LocalDateTime;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.dao.DuplicateKeyException;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.exchange.platform.analytics.api.enums.CommonStatus;
import com.exchange.platform.analytics.api.request.*;
import com.exchange.platform.analytics.entity.*;
import com.exchange.platform.analytics.mapper.*;
import com.exchange.platform.analytics.service.support.MarketTargetService;
import com.exchange.platform.analytics.service.support.MetricAnalysisService;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;

/**
 * 标签业务服务：维护共享标签定义、手工来源，以及规则输出关联。
 * 自动条件计算由现有提醒调度复用；本服务负责管理操作、来源失效和汇总查询。
 */
@Service
public class TagService {
    private final TagDefinitionMapper tags;
    private final TagRuleBindingMapper bindings;
    private final TargetTagSourceMapper sources;
    private final TagQueryMapper queries;
    private final AlertRuleMapper rules;
    private final MarketTargetService market;

    /** 注入标签定义、独立来源、共享规则和标的查询依赖。 */
    public TagService(TagDefinitionMapper tags, TagRuleBindingMapper bindings, TargetTagSourceMapper sources,
            TagQueryMapper queries, AlertRuleMapper rules, MarketTargetService market) {
        this.tags = tags;
        this.bindings = bindings;
        this.sources = sources;
        this.queries = queries;
        this.rules = rules;
        this.market = market;
    }

    /**
     * 按不可变的业务编码取得标签定义，不存在时返回业务错误。
     */
    public TagDefinition get(String code) {
        TagDefinition tag = tags.selectOne(new LambdaQueryWrapper<TagDefinition>().eq(TagDefinition::getTagCode, code));
        if (tag == null)
            throw error("标签不存在");
        return tag;
    }

    /**
     * 在数据库中完成标签筛选、来源汇总和分页，避免把来源数量当成标的数量。
     */
    public PageResult<Map<String, Object>> list(TagQueryRequest q) {
        validateQuery(q);
        int n = page(q), s = size(q);
        return new PageResult<>(n, s, queries.countTags(q), queries.tags(q, (long) (n - 1) * s, s));
    }

    /**
     * 新增或编辑标签定义；已有来源或规则关联后，不允许修改适用标的类型。
     */
    @Transactional(rollbackFor = Exception.class)
    public TagDefinition save(TagSaveRequest request, String actor) {
        requireType(request.targetType());
        validateStatus(request.status());
        if (request.tagName() == null || request.tagName().isBlank())
            throw error("标签名称不能为空");
        TagDefinition found = tags
                .selectOne(new LambdaQueryWrapper<TagDefinition>().eq(TagDefinition::getTagCode, request.tagCode()));
        TagDefinition tag = found == null
                ? new TagDefinition().setTagCode(request.tagCode()).setActivationVersion(1L)
                        .setCreatedBy(actor).setCreatedAt(LocalDateTime.now())
                : tags.lock(found.getId());
        if (found != null && !Objects.equals(tag.getTargetType(), request.targetType().getValue())
                && (bindings.selectCount(
                        new LambdaQueryWrapper<TagRuleBinding>().eq(TagRuleBinding::getTagId, tag.getId())) > 0
                        || sources.selectCount(new LambdaQueryWrapper<TargetTagSource>().eq(TargetTagSource::getTagId,
                                tag.getId())) > 0))
            throw error("已有来源或关联的标签不可修改适用类型");
        if ("DISABLED".equals(tag.getStatus()) && request.status() == CommonStatus.ENABLED)
            tag.setActivationVersion(tag.getActivationVersion() + 1);
        tag.setTagName(request.tagName().trim()).setTargetType(request.targetType().getValue())
                .setCategory(request.category())
                .setColor(request.color()).setDescription(request.description()).setStatus(request.status().name())
                .setUpdatedBy(actor).setUpdatedAt(LocalDateTime.now());
        try {
            if (tag.getId() == null)
                tags.insert(tag);
            else
                tags.updateById(tag);
        } catch (DuplicateKeyException ex) {
            throw error("同类型下标签名称或编码已存在");
        }
        return tag;
    }

    /**
     * 切换标签启停状态；重新启用时递增激活版本，使自动来源重新计算。
     */
    @Transactional(rollbackFor = Exception.class)
    public TagDefinition status(String code, CommonStatus status, String actor) {
        validateStatus(status);
        TagDefinition tag = tags.lock(get(code).getId());
        if (!status.name().equals(tag.getStatus())) {
            if (status == CommonStatus.ENABLED)
                tag.setActivationVersion(tag.getActivationVersion() + 1);
            tag.setStatus(status.name()).setUpdatedBy(actor).setUpdatedAt(LocalDateTime.now());
            tags.updateById(tag);
        }
        return tag;
    }

    /**
     * 仅删除从未使用的标签，保留已使用标签的来源和判断依据。
     */
    @Transactional(rollbackFor = Exception.class)
    public void delete(String code) {
        TagDefinition tag = tags.lock(get(code).getId());
        if (bindings.selectCount(new LambdaQueryWrapper<TagRuleBinding>().eq(TagRuleBinding::getTagId, tag.getId())) > 0
                || sources.selectCount(
                        new LambdaQueryWrapper<TargetTagSource>().eq(TargetTagSource::getTagId, tag.getId())) > 0)
            throw error("标签已经使用，请停用以保留依据");
        tags.deleteById(tag.getId());
    }

    /**
     * 批量保存共享手工来源：先去重并校验全部已发布标的，再原子写入。
     * 重复打标更新现有来源，保留首次创建人并记录本次操作人。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Integer> manual(String code, ManualTagRequest request, String actor) {
        TagDefinition tag = tags.lock(get(code).getId());
        if (!"ENABLED".equals(tag.getStatus()))
            throw error("标签已停用");
        if (request.targets() == null || request.targets().isEmpty() || request.targets().size() > 200)
            throw error("请选择1至200个标的");
        // 先统一去重和校验整批标的，任一标的无效时不进入写入循环。
        LinkedHashSet<String> selected = new LinkedHashSet<String>();
        for (ManualTagRequest.Target ref : request.targets()) {
            if (ref == null || ref.targetType() == null || !ref.targetType().getValue().equals(tag.getTargetType())
                    || ref.targetCode() == null || ref.targetCode().isBlank())
                throw error("标的类型不匹配或编码为空");
            selected.add(ref.targetCode().trim());
        }
        List<MarketTargetService.TargetRef> resolved = market.findByCodes(MarketAssetType.fromCode(tag.getTargetType()), selected);
        HashMap<String, String> names = new HashMap<String, String>();
        resolved.forEach(ref -> names.put(ref.targetCode(), ref.targetName()));
        List<String> missing = selected.stream().filter(value -> !names.containsKey(value)).toList();
        if (!missing.isEmpty())
            throw error("标的不存在或尚未发布：" + String.join(",", missing));
        // 同一标签和标的只维护一条共享手工来源，重复打标更新内容而不覆盖创建人。
        int added = 0;
        LocalDateTime now = LocalDateTime.now();
        for (String target : selected) {
            TargetTagSource source = sources.selectOne(identity(tag.getId(), tag.getTargetType(), target, "MANUAL"));
            if (source == null) {
                added++;
                source = new TargetTagSource().setTagId(tag.getId()).setTargetType(tag.getTargetType())
                        .setTargetCode(target).setSourceKey("MANUAL").setSourceType("MANUAL").setEvaluationRevision(0L)
                        .setCreatedBy(actor).setCreatedAt(now);
            }
            source.setTargetNameSnapshot(names.get(target)).setFeatureDescription(request.featureDescription())
                    .setJudgementBasis(request.judgementBasis()).setReviewAt(request.reviewAt()).setState("ACTIVE")
                    .setReason("MANUAL").setUpdatedBy(actor).setUpdatedAt(now);
            if (source.getId() == null)
                sources.insert(source);
            else
                sources.updateById(source);
        }
        return Map.of("processed", selected.size(), "added", added, "updated", selected.size() - added);
    }

    /**
     * 只撤销指定标的的手工来源，不删除其他规则贡献或历史说明。
     */
    @Transactional(rollbackFor = Exception.class)
    public void removeManual(String code, MarketAssetType type, String target, String actor) {
        requireType(type);
        TagDefinition tag = tags.lock(get(code).getId());
        sources.update(null, new LambdaUpdateWrapper<TargetTagSource>().eq(TargetTagSource::getTagId, tag.getId())
                .eq(TargetTagSource::getTargetType, type.getValue()).eq(TargetTagSource::getTargetCode, target)
                .eq(TargetTagSource::getSourceKey, "MANUAL").set(TargetTagSource::getState, "INACTIVE")
                .set(TargetTagSource::getReason, "MANUAL_REMOVED").set(TargetTagSource::getUpdatedBy, actor)
                .set(TargetTagSource::getUpdatedAt, LocalDateTime.now()));
    }

    /**
     * 分页查询标签下的标的，或在 code 为空时查询指定标的的标签。
     */
    public PageResult<Map<String, Object>> targets(String code, TagQueryRequest q) {
        validateQuery(q);
        Long id = code == null ? null : get(code).getId();
        if (id == null && (q.getTargetType() == null || q.getTargetCode() == null || q.getTargetCode().isBlank()))
            throw error("查询标的标签必须提供标的类型和编码");
        int n = page(q), s = size(q);
        List<Map<String, Object>> records = queries.targets(id, q, (long) (n - 1) * s, s);
        for (Map<String, Object> record : records) {
            String types = Objects.toString(record.get("sourceTypes"), "");
            record.put("sourceTypes", types.isEmpty() ? List.of() : Arrays.asList(types.split(",")));
        }
        return new PageResult<>(n, s, queries.countTargets(id, q), records);
    }

    /**
     * 按标签及完整标的身份分页读取来源，包含尚未初始化的自动候选来源。
     */
    public PageResult<Map<String, Object>> sources(String code, MarketAssetType type, String target, int page,
            int size) {
        requireType(type);
        TagDefinition tag = get(code);
        int n = Math.max(1, page), s = Math.max(1, Math.min(200, size));
        return new PageResult<>(n, s, queries.countSources(tag.getId(), type.getValue(), target),
                queries.sources(tag.getId(), type.getValue(), target, (long) (n - 1) * s, s));
    }

    /**
     * 核对来源所属标签后返回保存的证据快照，不按当前指标值重算历史依据。
     */
    public Map<String, Object> evidence(String code, Long id) {
        TagDefinition tag = get(code);
        TargetTagSource source = sources.selectById(id);
        if (source == null || !tag.getId().equals(source.getTagId()))
            throw error("来源不存在");
        return MetricAnalysisService.map(source.getEvidenceJson() == null
                ? Map.of()
                : com.alibaba.fastjson.JSON.parseObject(source.getEvidenceJson()));
    }

    /**
     * 分页查询当前关联的规则，供标签管理页面复用规则编辑入口。
     */
    public PageResult<Map<String, Object>> rules(String code, int page, int size) {
        TagDefinition tag = get(code);
        int n = Math.max(1, page), s = Math.max(1, Math.min(200, size));
        return new PageResult<>(n, s,
                bindings.selectCount(
                        new LambdaQueryWrapper<TagRuleBinding>().eq(TagRuleBinding::getTagId, tag.getId())),
                queries.rules(tag.getId(), (long) (n - 1) * s, s));
    }

    /**
     * 取得规则当前输出的标签编码；新规则没有持久化 ID 时返回空集合。
     */
    public List<String> codes(Long ruleId) {
        return ruleId == null ? List.of() : queries.tagCodes(ruleId);
    }

    /**
     * 在调用方已锁定规则的事务中保存标签输出，第一期每条规则最多关联一个标签。
     * codes 为 null 表示旧客户端未提交该字段，保留原关联；空列表表示显式撤销输出。
     */
    public void configure(AlertRule rule, List<String> codes, String targetType, boolean reset) {
        TagRuleBinding current = bindings
                .selectOne(new LambdaQueryWrapper<TagRuleBinding>().eq(TagRuleBinding::getRuleId, rule.getId()));
        // 省略输出字段表示兼容保留；显式提交空列表才会解除原关联。
        if (codes != null) {
            if (codes.size() > 1 || codes.stream().anyMatch(c -> c == null || c.isBlank()))
                throw error("第一期一条规则最多维护一个标签");
            TagDefinition next = codes.isEmpty() ? null : get(codes.get(0));
            if (next != null) {
                next = tags.lock(next.getId());
                if (!next.getTargetType().equals(targetType))
                    throw error("标签和指标的适用类型不一致");
                if (!"ENABLED".equals(next.getStatus())
                        && (current == null || !current.getTagId().equals(next.getId())))
                    throw error("新关联标签必须启用");
            }
            if (current != null && (next == null || !current.getTagId().equals(next.getId()))) {
                // 先撤销旧规则来源，再创建新关联；历史来源保留但不再贡献当前标签。
                bindings.deleteById(current.getId());
                invalidate(rule.getId(), null, "OUTPUT_REMOVED");
                current = null;
            }
            if (next != null && current == null)
                bindings.insert(new TagRuleBinding().setRuleId(rule.getId()).setTagId(next.getId())
                        .setCreatedBy("system").setCreatedAt(LocalDateTime.now()));
        } else if (current != null && !getById(current.getTagId()).getTargetType().equals(targetType)) {
            throw error("标签和指标的适用类型不一致");
        }
        // 条件或状态变化需要重算；仅非条件输出变化时允许沿用已确认的计算结论。
        if (reset)
            invalidate(rule.getId(), null,
                    rule.getStatus() == CommonStatus.ENABLED ? "RECALCULATING" : "RULE_DISABLED");
        else
            sources.update(null, new LambdaUpdateWrapper<TargetTagSource>().eq(TargetTagSource::getRuleId, rule.getId())
                    .set(TargetTagSource::getRuleConfigVersion, rule.getConfigVersion()));
    }

    /**
     * 按内部 ID 校验标签仍然存在，用于校验保留关联的适用类型。
     */
    private TagDefinition getById(Long id) {
        TagDefinition t = tags.selectById(id);
        if (t == null)
            throw error("标签不存在");
        return t;
    }

    /**
     * 使规则或单个候选绑定的自动来源失效，同时清除租约，阻止旧计算回写。
     * 调用方负责持有规则锁，并将版本变化与来源失效放在同一事务中。
     */
    public void invalidate(Long ruleId, Long targetBindingId, String reason) {
        LambdaUpdateWrapper<TargetTagSource> update = new LambdaUpdateWrapper<TargetTagSource>().eq(TargetTagSource::getRuleId, ruleId);
        if (targetBindingId != null)
            update.eq(TargetTagSource::getRuleTargetBindingId, targetBindingId);
        sources.update(null,
                update.set(TargetTagSource::getState, "RECALCULATING".equals(reason) ? "PENDING" : "INACTIVE")
                        .set(TargetTagSource::getReason, reason).set(TargetTagSource::getNextRefreshAt, null)
                        .set(TargetTagSource::getLeaseToken, null).set(TargetTagSource::getLeaseUntil, null)
                        .set(TargetTagSource::getUpdatedAt, LocalDateTime.now()));
    }

    /**
     * 删除规则时撤销其自动贡献及标签关联，保留来源行供历史依据查询。
     */
    public void removeRule(Long id) {
        invalidate(id, null, "RULE_DELETED");
        bindings.delete(new LambdaQueryWrapper<TagRuleBinding>().eq(TagRuleBinding::getRuleId, id));
    }

    /**
     * 请求异步刷新：将空闲来源标为待确认，由后续调度执行，不抢占有效租约。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> refresh(String code) {
        AlertRule rule = rules.selectByCodeForUpdate(code);
        if (rule == null || codes(rule.getId()).isEmpty() || rule.getStatus() != CommonStatus.ENABLED)
            throw error("规则未启用或没有标签输出");
        // 只标记空闲或已过期来源，正在计算的来源继续持有原租约，不并发抢算。
        sources.update(null, new LambdaUpdateWrapper<TargetTagSource>().eq(TargetTagSource::getRuleId, rule.getId())
                .and(w -> w.isNull(TargetTagSource::getLeaseUntil).or().lt(TargetTagSource::getLeaseUntil,
                        LocalDateTime.now()))
                .set(TargetTagSource::getState, "PENDING").set(TargetTagSource::getNextRefreshAt, null));
        long pending = outputs(List.of(rule.getId())).stream()
                .mapToLong(output -> ((Number) output.get("pendingTargetCount")).longValue()).sum();
        return Map.of("accepted", true, "pendingTargetCount", pending);
    }

    /**
     * 批量补充规则列表的输出标签和命中统计，避免逐条查询。
     */
    public List<Map<String, Object>> outputs(List<Long> ids) {
        return ids.isEmpty() ? List.of() : queries.ruleOutputs(ids);
    }

    /**
     * 构造来源唯一身份：标签、标的类型、标的编码和来源键必须同时匹配。
     */
    public static LambdaQueryWrapper<TargetTagSource> identity(Long tag, String type, String code, String key) {
        return new LambdaQueryWrapper<TargetTagSource>().eq(TargetTagSource::getTagId, tag)
                .eq(TargetTagSource::getTargetType, type)
                .eq(TargetTagSource::getTargetCode, code).eq(TargetTagSource::getSourceKey, key);
    }

    /**
     * 校验前端状态和来源筛选值，避免无效参数被当成无筛选条件。
     */
    private static void validateQuery(TagQueryRequest q) {
        if (q.getState() != null && !Set.of("", "ACTIVE", "PENDING", "INACTIVE").contains(q.getState()))
            throw error("标签状态无效");
        if (q.getSourceType() != null && !Set.of("", "RULE", "MANUAL", "BOTH").contains(q.getSourceType()))
            throw error("来源类型无效");
        if (q.getTargetType() != null)
            requireType(q.getTargetType());
    }

    /**
     * 限制第一期支持的标的类型为股票和指数。
     */
    public static void requireType(MarketAssetType type) {
        if (type != MarketAssetType.STOCK && type != MarketAssetType.INDEX)
            throw error("当前仅支持股票和指数");
    }

    /**
     * 标签定义只允许启用和停用两种管理状态。
     */
    private static void validateStatus(CommonStatus s) {
        if (s != CommonStatus.ENABLED && s != CommonStatus.DISABLED)
            throw error("标签状态无效");
    }

    /**
     * 将页码约束为正整数，并兼容未提交分页参数的调用方。
     */
    private static int page(TagQueryRequest q) {
        return q.getPageNo() == null ? 1 : Math.max(1, q.getPageNo());
    }

    /**
     * 限制单页最多 200 条，防止查询一次返回全部来源。
     */
    private static int size(TagQueryRequest q) {
        return q.getPageSize() == null ? 20 : Math.max(1, Math.min(200, q.getPageSize()));
    }

    /**
     * 复用应用配置模块的业务异常约定。
     */
    private static BusinessException error(String text) {
        return new BusinessException(40001, text);
    }
}
