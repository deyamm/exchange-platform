package com.exchange.platform.analytics.api.response;

import java.time.LocalDateTime;
import java.math.BigDecimal;

import com.exchange.platform.analytics.api.enums.CommonStatus;
import com.exchange.platform.analytics.api.enums.RuleType;
import com.exchange.platform.common.core.enums.MarketAssetType;

import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AlertRuleView {

    private String ruleCode;
    private String ruleName;
    private RuleType ruleType;
    /** 从当前指标继承。 */
    private MarketAssetType targetType;
    private String groupCode;
    private String metricCode;
    private String metricName;
    private String metricCategory;
    private String unit;
    private long targetCount;
    private boolean boundToTarget;
    private boolean metricAvailable;
    private String operator;
    private BigDecimal threshold;
    private Object condition;
    private Object noticeChannels;
    private CommonStatus status;
    private String description;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
