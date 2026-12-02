package com.exchange.platform.analytics.api.request;

import java.math.BigDecimal;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;
import com.exchange.platform.analytics.api.enums.CommonStatus;
import com.exchange.platform.analytics.api.enums.RuleType;

/** 只保存规则定义；标的通过关联接口单独维护，类型和分类从指标继承。 */
public record AlertRuleSaveRequest(
    @NotBlank @Size(max = 64) String ruleCode,
    @NotBlank @Size(max = 128) String ruleName,
    RuleType ruleType,
    String metricCode,
    Object condition,
    String operator,
    BigDecimal threshold,
    CommonStatus status,
    @Size(max = 500) String description
) {}
