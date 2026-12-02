package com.exchange.platform.analytics.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.exchange.platform.analytics.api.enums.CommonStatus;
import com.exchange.platform.analytics.api.request.*;
import com.exchange.platform.analytics.api.response.*;
import com.exchange.platform.analytics.entity.AlertRule;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.page.PageResult;

public interface AlertRuleService extends IService<AlertRule> {
    PageResult<AlertRuleView> getAlertRuleList(AlertRuleQueryRequest query);
    AlertRuleView getAlertRule(String ruleCode);
    AlertRuleView saveOrUpdateAlertRule(AlertRuleSaveRequest request);
    AlertRuleView updateAlertRuleStatus(String ruleCode, CommonStatus status);
    void deleteAlertRule(String ruleCode);
    PageResult<AlertRuleTargetView> getTargets(String ruleCode, Integer pageNo, Integer pageSize);
    AlertRuleTargetView addTarget(String ruleCode, AlertRuleTargetSaveRequest request);
    long removeTarget(String ruleCode, MarketAssetType targetType, String targetCode);
}
