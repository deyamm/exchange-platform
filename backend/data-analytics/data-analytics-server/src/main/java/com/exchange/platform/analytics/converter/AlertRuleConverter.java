package com.exchange.platform.analytics.converter;

import com.alibaba.fastjson.JSON;
import com.exchange.platform.analytics.api.response.AlertRuleView;
import com.exchange.platform.analytics.entity.AlertRule;
import com.exchange.platform.common.core.enums.MarketAssetType;

/**
 * 将规则定义和继承的指标信息转换为页面视图，标签输出由业务层批量补充。
 */
public class AlertRuleConverter {

    /** 工具类不需要实例化。 */
    private AlertRuleConverter() {
    }

    /**
     * 转换规则基础字段和完整条件，保留配置版本供编辑请求回传。
     */
    public static AlertRuleView toAlertRuleView(AlertRule entity) {
        if (entity == null) {
            return null;
        }
        AlertRuleView view = new AlertRuleView();
        view.setConfigVersion(entity.getConfigVersion());
        view.setNotificationEnabled(!Boolean.FALSE.equals(entity.getNotificationEnabled()));
        view.setRuleCode(entity.getRuleCode());
        view.setRuleName(entity.getRuleName());
        view.setRuleType(entity.getRuleType());
        view.setTargetType(MarketAssetType.fromCode(entity.getInheritedTargetType()));
        view.setGroupCode(entity.getGroupCode());
        view.setMetricCode(entity.getMetricCode());
        view.setMetricName(entity.getMetricName());
        view.setMetricCategory(entity.getMetricCategory());
        view.setUnit(entity.getUnit());
        view.setTargetCount(entity.getTargetCount());
        view.setBoundToTarget(entity.isBoundToTarget());
        view.setMetricAvailable(entity.isMetricAvailable());
        Object condition = JSON.parse(entity.getConditionJson());
        view.setCondition(condition);
        view.setNoticeChannels(JSON.parse(entity.getNoticeChannelsJson()));
        view.setStatus(entity.getStatus());
        view.setDescription(entity.getDescription());
        view.setCreatedAt(entity.getCreatedAt());
        view.setUpdatedAt(entity.getUpdatedAt());
        return view;
    }
}
