package com.exchange.platform.analytics.api.request;

import com.exchange.platform.analytics.api.enums.CommonStatus;
import com.exchange.platform.analytics.api.enums.RuleType;
import com.exchange.platform.common.core.enums.MarketAssetType;
import lombok.Data;

/**
 * 共享提醒规则分页条件，可按标的、适用类型及提醒或标签输出筛选。
 */
@Data
public class AlertRuleQueryRequest {

    /**
     * 按提醒、标签或两种输出同时存在筛选，空值表示不限。
     */
    private String outputMode;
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
