package com.exchange.platform.analytics.service.impl;

import com.exchange.platform.analytics.service.support.MetricAnalysisService;
import com.exchange.platform.analytics.api.request.MetricConditionRequest;
import com.exchange.platform.analytics.api.request.MetricConditionGroupRequest;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.exchange.platform.analytics.api.enums.CommonStatus;
import com.exchange.platform.analytics.api.enums.RuleType;
import com.exchange.platform.analytics.api.request.*;
import com.exchange.platform.analytics.api.response.*;
import com.exchange.platform.analytics.client.CollectionDatasetMetadataClient;
import com.exchange.platform.analytics.converter.AlertRuleConverter;
import com.exchange.platform.analytics.entity.*;
import com.exchange.platform.analytics.mapper.*;
import com.exchange.platform.analytics.service.AlertRuleService;
import com.exchange.platform.analytics.service.support.MarketTargetService;
import com.exchange.platform.collection.api.enums.DatasetStatus;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.collection.api.response.execution.MetricDatasetConfigView;
import com.exchange.platform.collection.api.response.execution.MetricDatasetExecutionView;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 共享指标规则管理服务，统一维护条件、版本、候选标的及提醒和标签输出。
 */
@Service
public class AlertRuleServiceImpl extends ServiceImpl<AlertRuleMapper, AlertRule> implements AlertRuleService {
    private com.exchange.platform.analytics.service.TagService tags;

    /** 注入标签服务，统一处理共享规则的输出配置和来源失效。 */
    @org.springframework.beans.factory.annotation.Autowired
    public void setTagService(com.exchange.platform.analytics.service.TagService tags) {
        this.tags = tags;
    }

    private final MetricMapper metricMapper;
    private final AlertRuleTargetMapper targetMapper;
    private final AlertRuleRuntimeMapper runtimeMapper;
    private final MarketTargetService marketTargets;
    private final CollectionDatasetMetadataClient metadata;

    /** 注入规则标的、运行状态和指标元数据依赖。 */
    public AlertRuleServiceImpl(MetricMapper metricMapper, AlertRuleTargetMapper targetMapper,
            AlertRuleRuntimeMapper runtimeMapper, MarketTargetService marketTargets,
            CollectionDatasetMetadataClient metadata) {
        this.metricMapper = metricMapper;
        this.targetMapper = targetMapper;
        this.runtimeMapper = runtimeMapper;
        this.marketTargets = marketTargets;
        this.metadata = metadata;
    }

    /** 分页查询共享规则，并批量补充标签输出与命中数量。 */
    @Override
    @Transactional(readOnly = true)
    public PageResult<AlertRuleView> getAlertRuleList(AlertRuleQueryRequest query) {
        if (query == null)
            query = new AlertRuleQueryRequest();
        if (query.getOutputMode() != null && !Set.of("", "NOTICE", "TAG", "BOTH").contains(query.getOutputMode()))
            throw new BusinessException(40001, "输出方式无效");
        if ((StringUtils.hasText(query.getTargetCode()) || StringUtils.hasText(query.getBindingTargetCode())
                || query.isSelectable()) && query.getTargetType() == null) {
            throw new BusinessException(40001, "按标的查询或选择规则时必须提供标的类型");
        }
        int pageNo = pageNo(query.getPageNo()), size = pageSize(query.getPageSize());
        long total = baseMapper.countDefinitions(query);
        List<AlertRule> entities = baseMapper.selectDefinitions(query, (long) (pageNo - 1) * size, size);
        List<AlertRuleView> records = entities.stream().map(AlertRuleConverter::toAlertRuleView).toList();
        decorate(entities, records);
        return new PageResult<>(pageNo, size, total, records);
    }

    /** 读取完整规则定义与输出统计，供编辑和关联标签时使用。 */
    @Override
    @Transactional(readOnly = true)
    public AlertRuleView getAlertRule(String ruleCode) {
        AlertRuleQueryRequest query = new AlertRuleQueryRequest();
        query.setRuleCode(ruleCode);
        List<AlertRule> records = baseMapper.selectDefinitions(query, 0, 1);
        if (records.isEmpty())
            throw missingRule();
        AlertRuleView view = AlertRuleConverter.toAlertRuleView(records.get(0));
        decorate(records, List.of(view));
        return view;
    }

    /** 校验完整指标条件后保存共享规则，同步配置版本、提醒水位和标签输出。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AlertRuleView saveOrUpdateAlertRule(AlertRuleSaveRequest request) {
        if (request == null || request.ruleType() != RuleType.METRIC)
            throw new BusinessException(40001, "当前只支持指标提醒规则");
        if (!StringUtils.hasText(request.ruleCode()) || !StringUtils.hasText(request.ruleName()))
            throw new BusinessException(40001, "规则编码和名称不能为空");
        validateStatus(request.status());
        MetricConditionRequest condition;
        try {
            condition = new com.fasterxml.jackson.databind.ObjectMapper().convertValue(request.condition(),
                    MetricConditionRequest.class);
        } catch (RuntimeException ex) {
            throw new BusinessException(40001, "提醒条件必须为V2结构");
        }
        List<String> dependencies = MetricAnalysisService.dependencies(List.of(),
                List.of(new MetricConditionGroupRequest(List.of(condition))));
        String conditionJson = MetricAnalysisService.json(MetricAnalysisService.conditionDefinition(condition));
        if (!Objects.equals(request.metricCode(), condition.left().metricCode()))
            throw new BusinessException(40001, "主指标必须与条件左指标一致");
        AppMetric metric = null;
        // 条件左右两侧均可能引用指标；按编码排序加锁，避免不同规则出现锁序倒置。
        LinkedHashMap<String, AppMetric> lockedDependencies = new java.util.LinkedHashMap<String, AppMetric>();
        for (String dependency : dependencies.stream().sorted().toList()) {
            AppMetric locked = lockMetric(dependency);
            validateNumericMetric(locked);
            lockedDependencies.put(dependency, locked);
            if (Objects.equals(dependency, request.metricCode()))
                metric = locked;
        }
        if (metric == null)
            throw new BusinessException(40001, "缺少提醒主指标");
        for (String dependency : dependencies) {
            AppMetric dependencyMetric = lockedDependencies.get(dependency);
            if (!Objects.equals(metric.getTargetType(), dependencyMetric.getTargetType()))
                throw new BusinessException(40001, "提醒依赖类型不一致");
        }
        // 保存时验证两侧表达式的时间能力，避免不可执行的聚合/观察定义进入规则。
        for (Map<String, Object> expression : java.util.stream.Stream.concat(
                java.util.stream.Stream.of(MetricAnalysisService.map(condition.left())),
                condition.right() != null && "METRIC".equals(condition.right().get("kind"))
                        ? java.util.stream.Stream.of(MetricAnalysisService.map(condition.right().get("expression")))
                        : java.util.stream.Stream.<java.util.Map<String, Object>>empty())
                .toList()) {
            if (condition.observation() == null
                    && "NONE".equals(MetricAnalysisService.map(expression.get("aggregation")).get("method"))
                    && !expression.containsKey("samplePeriod"))
                continue;
            AppMetric dependency = lockedDependencies.get(expression.get("metricCode"));
            MetricDatasetExecutionView source = metadata.getDatasetsForMetricExecution(List.of(dependency.getDatasetCode()))
                    .get(dependency.getDatasetCode());
            if (source == null || source.getDatasetStatus() != DatasetStatus.ENABLED)
                throw new BusinessException(40001, "指标时间能力不可用");
            MetricAnalysisService.assertObservation(expression, condition.observation(),
                    com.exchange.platform.analytics.service.support.MetricCapabilityResolver.resolve(dependency, source));
        }
        AlertRule entity = baseMapper.selectByCodeForUpdate(request.ruleCode());
        boolean resetTags = false;
        if (entity == null) {
            if (request.expectedConfigVersion() != null)
                throw new BusinessException(40901, "规则已被删除，请刷新");
            entity = new AlertRule().setRuleCode(request.ruleCode()).setConfigVersion(1L);
        } else {
            if (request.expectedConfigVersion() != null
                    && !Objects.equals(request.expectedConfigVersion(), entity.getConfigVersion()))
                throw new BusinessException(40901, "规则已被修改，请刷新后重试");
            if (entity.getRuleType() != RuleType.METRIC)
                throw new BusinessException(40001, "不能将其他类型规则改写为指标提醒");
            long count = targetCount(entity.getId());
            if (count > 0) {
                // 校验关联本身的完整类型，避免依赖已失效的指标元数据。
                long incompatible = targetMapper.selectCount(new LambdaQueryWrapper<AlertRuleTarget>()
                        .eq(AlertRuleTarget::getRuleId, entity.getId())
                        .ne(AlertRuleTarget::getTargetType, metric.getTargetType()));
                if (incompatible > 0)
                    throw new BusinessException(40001, "更换标的类型前请先移除全部关联");
            }
            // 比较规范化的完整条件；窗口或右侧表达式变化同样使配置版本失效。
            boolean conditionChanged = !Objects.equals(entity.getMetricCode(), request.metricCode())
                    || !MetricAnalysisService
                            .conditionDefinition(MetricAnalysisService.readCondition(entity.getConditionJson()))
                            .equals(MetricAnalysisService.conditionDefinition(condition));
            boolean statusChanged = entity.getStatus() != request.status();
            boolean outputChanged = request.notificationEnabled() != null
                    && !Objects.equals(request.notificationEnabled(), entity.getNotificationEnabled())
                    || request.tagCodes() != null && tags != null
                            && !request.tagCodes().equals(tags.codes(entity.getId()));
            resetTags = conditionChanged || statusChanged;
            if (conditionChanged || statusChanged || outputChanged) {
                entity.setConfigVersion(entity.getConfigVersion() + 1);
                if (conditionChanged)
                    clearRuntime(entity.getId());
                else
                    carryRuntimeVersion(entity);
            }
        }
        boolean notification = request.notificationEnabled() == null
                ? !Boolean.FALSE.equals(entity.getNotificationEnabled())
                : request.notificationEnabled();
        List<String> tagCodes = request.tagCodes() == null
                ? (tags == null ? List.<String>of() : tags.codes(entity.getId()))
                : request.tagCodes();
        if (!notification && tagCodes.isEmpty())
            throw new BusinessException(40001, "至少开启提醒或标签输出");
        entity.setNotificationEnabled(notification);
        entity.setRuleName(request.ruleName().trim()).setRuleType(RuleType.METRIC)
                .setMetricCode(metric.getMetricCode()).setConditionJson(conditionJson)
                .setNoticeChannelsJson("[\"IN_APP\"]").setStatus(request.status())
                .setDescription(request.description());
        if (entity.getId() == null)
            baseMapper.insert(entity);
        else
            baseMapper.updateById(entity);
        if (tags != null)
            tags.configure(entity, request.tagCodes(), metric.getTargetType(), resetTags);
        return definitionView(entity, metric);
    }

    /** 切换规则状态并递增配置版本，使旧任务与自动标签来源同步失效。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AlertRuleView updateAlertRuleStatus(String ruleCode, CommonStatus status) {
        validateStatus(status);
        AlertRule rule = requireLocked(ruleCode);
        if (rule.getStatus() != status) {
            rule.setStatus(status).setConfigVersion(rule.getConfigVersion() + 1);
            carryRuntimeVersion(rule); // 使旧任务失效，但重新启用不重置水位。
            baseMapper.updateById(rule);
            if (tags != null)
                tags.invalidate(rule.getId(), null, status == CommonStatus.ENABLED ? "RECALCULATING" : "RULE_DISABLED");
        }
        return definitionView(rule, metricMapper.selectOne(new LambdaQueryWrapper<AppMetric>()
                .eq(AppMetric::getMetricCode, rule.getMetricCode())));
    }

    /** 删除规则及候选绑定、运行状态，同时保留标签来源的失效记录。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteAlertRule(String ruleCode) {
        AlertRule rule = baseMapper.selectByCodeForUpdate(ruleCode);
        if (rule == null)
            return;
        if (tags != null)
            tags.removeRule(rule.getId());
        clearRuntime(rule.getId());
        targetMapper.delete(new LambdaQueryWrapper<AlertRuleTarget>().eq(AlertRuleTarget::getRuleId, rule.getId()));
        baseMapper.deleteById(rule.getId());
    }

    /** 分页返回规则绑定的候选标的。 */
    @Override
    @Transactional(readOnly = true)
    public PageResult<AlertRuleTargetView> getTargets(String ruleCode, Integer pageNo, Integer pageSize) {
        AlertRule rule = baseMapper.selectOne(new LambdaQueryWrapper<AlertRule>().eq(AlertRule::getRuleCode, ruleCode));
        if (rule == null)
            throw missingRule();
        int no = pageNo(pageNo), size = pageSize(pageSize);
        Page<AlertRuleTarget> page = targetMapper.selectPage(new Page<AlertRuleTarget>(no, size),
                new LambdaQueryWrapper<AlertRuleTarget>().eq(AlertRuleTarget::getRuleId, rule.getId())
                        .orderByAsc(AlertRuleTarget::getId));
        return new PageResult<>(no, size, page.getTotal(), page.getRecords().stream()
                .map(target -> targetView(target, page.getTotal())).toList());
    }

    /** 按统一锁序校验并绑定已发布标的；已有绑定直接返回。 */
    @Override
    // 初始指标定位发生在规则锁之前；READ_COMMITTED 让等待锁后能看到并发事务刚提交的关联。
    @Transactional(rollbackFor = Exception.class, isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public AlertRuleTargetView addTarget(String ruleCode, AlertRuleTargetSaveRequest request) {
        if (request == null || !supported(request.targetType()) || !StringUtils.hasText(request.targetCode()))
            throw new BusinessException(40001, "请选择有效的股票或指数");
        AlertRule snapshot = baseMapper
                .selectOne(new LambdaQueryWrapper<AlertRule>().eq(AlertRule::getRuleCode, ruleCode));
        if (snapshot == null)
            throw missingRule();
        AppMetric metric = lockMetric(snapshot.getMetricCode());
        AlertRule rule = requireLocked(ruleCode);
        if (!Objects.equals(rule.getMetricCode(), metric.getMetricCode()))
            throw new BusinessException(40001, "规则指标已变更，请刷新后重试");
        if (rule.getRuleType() != RuleType.METRIC || rule.getStatus() != CommonStatus.ENABLED)
            throw new BusinessException(40001, "规则已停用或不支持添加标的，请刷新规则");
        if (!request.targetType().getValue().equals(metric.getTargetType()))
            throw new BusinessException(40001, "标的类型与规则指标不一致");
        String code = request.targetCode().trim();
        AlertRuleTarget existing = targetMapper.selectOne(identity(rule.getId(), request.targetType(), code));
        if (existing != null)
            return targetView(existing, targetCount(rule.getId()));
        List<MarketTargetService.TargetRef> refs = marketTargets.findByCodes(request.targetType(), List.of(code));
        MarketTargetService.TargetRef target = refs.stream()
                .filter(ref -> code.equals(ref.targetCode()) && request.targetType() == ref.targetType())
                .findFirst().orElseThrow(() -> new BusinessException(40001, "标的不存在或尚未发布"));
        AlertRuleTarget binding = new AlertRuleTarget().setRuleId(rule.getId())
                .setTargetType(request.targetType().getValue())
                .setTargetCode(code).setTargetNameSnapshot(target.targetName()).setCreatedAt(LocalDateTime.now());
        targetMapper.insert(binding); // 规则行锁串行化同规则绑定，唯一键作最后约束。
        return targetView(binding, targetCount(rule.getId()));
    }

    /** 解除完整标的身份对应的绑定，并使其自动标签来源和运行状态失效。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public long removeTarget(String ruleCode, MarketAssetType targetType, String targetCode) {
        if (!supported(targetType) || !StringUtils.hasText(targetCode))
            throw new BusinessException(40001, "解除关联必须提供完整标的身份");
        AlertRule rule = requireLocked(ruleCode);
        AlertRuleTarget target = targetMapper.selectOne(identity(rule.getId(), targetType, targetCode));
        if (target != null) {
            targetMapper.selectForUpdate(target.getId());
            if (tags != null)
                tags.invalidate(rule.getId(), target.getId(), "TARGET_REMOVED");
            runtimeMapper.delete(
                    new LambdaQueryWrapper<AlertRuleRuntime>().eq(AlertRuleRuntime::getBindingId, target.getId()));
            targetMapper.deleteById(target.getId());
        }
        return targetCount(rule.getId());
    }

    /** 锁定已启用的股票或指数指标，供规则保存和标的绑定共用。 */
    private AppMetric lockMetric(String code) {
        if (!StringUtils.hasText(code))
            throw new BusinessException(40001, "请选择指标");
        AppMetric metric = metricMapper.selectByMetricCodeForUpdate(code);
        if (metric == null || metric.getStatus() != CommonStatus.ENABLED)
            throw new BusinessException(40001, "指标不存在或未启用");
        if (!Set.of("STOCK", "INDEX").contains(Objects.toString(metric.getTargetType(), "")))
            throw new BusinessException(40001, "当前提醒仅支持股票和指数指标");
        return metric;
    }

    /** 确认指标来源、标的类型和数值字段仍可用于条件计算。 */
    private void validateNumericMetric(AppMetric metric) {
        if (!StringUtils.hasText(metric.getDatasetCode()) || !StringUtils.hasText(metric.getFieldCode()))
            throw new BusinessException(40001, "指标来源配置不完整");
        MetricDatasetConfigView dataset = metadata.getDatasetsForMetricConfiguration(List.of(metric.getDatasetCode()))
                .get(metric.getDatasetCode());
        if (dataset == null || dataset.getDatasetStatus() != DatasetStatus.ENABLED
                || dataset.getAssetType() == null || !dataset.getAssetType().getValue().equals(metric.getTargetType())
                || dataset.getFields() == null
                || dataset.getFields().stream()
                        .noneMatch(field -> Objects.equals(metric.getFieldCode(), field.getFieldCode())
                                && "NUMBER".equals(com.exchange.platform.analytics.api.support.MetricAggregationPolicy.dataType(field.getFieldType()))))
            throw new BusinessException(40001, "请选择来源有效的数值指标");
    }

    /** 取得规则行锁；规则不存在时返回统一业务错误。 */
    private AlertRule requireLocked(String code) {
        AlertRule rule = baseMapper.selectByCodeForUpdate(code);
        if (rule == null)
            throw missingRule();
        return rule;
    }

    /** 组合规则、指标与输出统计，返回保存或状态切换后的最新视图。 */
    private AlertRuleView definitionView(AlertRule rule, AppMetric metric) {
        rule.setTargetCount(targetCount(rule.getId()));
        if (metric != null)
            rule.setInheritedTargetType(metric.getTargetType()).setMetricName(metric.getMetricName())
                    .setMetricCategory(metric.getMetricCategory()).setUnit(metric.getUnit())
                    .setMetricAvailable(metric.getStatus() == CommonStatus.ENABLED
                            && Set.of("STOCK", "INDEX").contains(Objects.toString(metric.getTargetType(), "")));
        AlertRuleView view = AlertRuleConverter.toAlertRuleView(rule);
        decorate(List.of(rule), List.of(view));
        return view;
    }

    /**
     * 为一页规则批量补充输出标签和自动命中统计，避免逐行访问标签表。
     */
    private void decorate(List<AlertRule> entities, List<AlertRuleView> views) {
        if (tags == null || entities.isEmpty())
            return;
        List<Map<String, Object>> outputs = tags.outputs(entities.stream().map(AlertRule::getId).toList());
        for (int i = 0; i < entities.size(); i++) {
            final Long id = entities.get(i).getId();
            List<Map<String, Object>> matches = outputs.stream().filter(o -> o.get("ruleId") instanceof Number n && n.longValue() == id)
                    .toList();
            views.get(i).setOutputTags(matches);
            views.get(i).setActiveTagTargetCount(
                    matches.stream().mapToLong(o -> ((Number) o.get("activeTargetCount")).longValue()).sum());
            views.get(i).setPendingTagTargetCount(
                    matches.stream().mapToLong(o -> ((Number) o.get("pendingTargetCount")).longValue()).sum());
        }
    }

    /** 统计规则当前绑定的候选标的数量。 */
    private long targetCount(Long ruleId) {
        return targetMapper
                .selectCount(new LambdaQueryWrapper<AlertRuleTarget>().eq(AlertRuleTarget::getRuleId, ruleId));
    }

    /** 清除旧条件的提醒运行状态，使后续计算重新建立水位。 */
    private void clearRuntime(Long ruleId) {
        runtimeMapper.delete(new LambdaQueryWrapper<AlertRuleRuntime>().eq(AlertRuleRuntime::getRuleId, ruleId));
    }

    /** 保留提醒水位并迁移配置版本，避免仅修改输出或状态时重复提醒。 */
    private void carryRuntimeVersion(AlertRule rule) {
        runtimeMapper.update(null,
                new LambdaUpdateWrapper<AlertRuleRuntime>().eq(AlertRuleRuntime::getRuleId, rule.getId())
                        .set(AlertRuleRuntime::getConfigVersion, rule.getConfigVersion()));
    }

    /** 使用规则、标的类型与编码构造完整绑定身份。 */
    private static LambdaQueryWrapper<AlertRuleTarget> identity(Long ruleId, MarketAssetType type, String code) {
        return new LambdaQueryWrapper<AlertRuleTarget>().eq(AlertRuleTarget::getRuleId, ruleId)
                .eq(AlertRuleTarget::getTargetType, type.getValue()).eq(AlertRuleTarget::getTargetCode, code);
    }

    /** 将候选绑定转换为前端视图，并携带当前绑定总数。 */
    private static AlertRuleTargetView targetView(AlertRuleTarget target, long count) {
        return new AlertRuleTargetView(target.getId(), MarketAssetType.fromCode(target.getTargetType()),
                target.getTargetCode(), target.getTargetNameSnapshot(), target.getCreatedAt(), count);
    }

    /** 限制规则状态为启用或停用。 */
    private static void validateStatus(CommonStatus status) {
        if (status != CommonStatus.ENABLED && status != CommonStatus.DISABLED)
            throw new BusinessException(40001, "规则状态只允许启用或停用");
    }

    /** 判断标的类型是否属于规则支持的股票或指数。 */
    private static boolean supported(MarketAssetType type) {
        return type == MarketAssetType.STOCK || type == MarketAssetType.INDEX;
    }

    /** 将缺省或无效页码归一为第一页。 */
    private static int pageNo(Integer value) {
        return value == null || value < 1 ? 1 : value;
    }

    /** 设置默认页大小并限制单页最多返回 200 条。 */
    private static int pageSize(Integer value) {
        return value == null || value < 1 ? 20 : Math.min(200, value);
    }

    /** 构造规则不存在时的统一业务错误。 */
    private static BusinessException missingRule() {
        return new BusinessException(40401, "提醒规则不存在，请刷新后重试");
    }
}
