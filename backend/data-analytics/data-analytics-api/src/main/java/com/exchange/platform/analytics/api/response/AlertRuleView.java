package com.exchange.platform.analytics.api.response;

import java.time.LocalDateTime;
import java.math.BigDecimal;

import com.exchange.platform.analytics.api.enums.CommonStatus;
import com.exchange.platform.analytics.api.enums.RuleType;
import com.exchange.platform.common.core.enums.MarketAssetType;

import lombok.Getter;
import lombok.Setter;

/**
 * 规则定义视图，结合继承的指标信息、候选绑定数量与标签输出统计。
 */
@Getter
@Setter
public class AlertRuleView {

    /**
     * 编辑时回传的配置版本，用于拒绝覆盖已变更的规则。
     */
    private Long configVersion;
    private boolean notificationEnabled;
    private java.util.List<java.util.Map<String, Object>> outputTags = java.util.List.of();

    /**
     * 该规则当前有效的自动标签标的数，不等于标签的全部来源汇总数。
     */
    private long activeTagTargetCount;

    /**
     * 包含未知、过期、待重算和尚未初始化的自动候选标的数。
     */
    private long pendingTagTargetCount;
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
