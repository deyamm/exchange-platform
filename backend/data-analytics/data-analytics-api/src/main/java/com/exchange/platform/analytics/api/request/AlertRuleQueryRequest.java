package com.exchange.platform.analytics.api.request;

import com.exchange.platform.analytics.api.enums.CommonStatus;
import com.exchange.platform.analytics.api.enums.RuleType;
import com.exchange.platform.common.core.enums.MarketAssetType;
import lombok.Data;

@Data
public class AlertRuleQueryRequest {
    private String keyword;
    private String ruleName;
    private String ruleCode;
    private RuleType ruleType;
    private String targetCode;
    private MarketAssetType targetType;
    private String groupCode;
    private String metricCode;
    private String metricCategory;
    private CommonStatus status;
    private boolean selectable;
    private String bindingTargetCode;
    private Integer pageNo = 1;
    private Integer pageSize = 20;
}
