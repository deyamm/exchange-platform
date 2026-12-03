package com.exchange.platform.analytics.api.request;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;
import com.exchange.platform.analytics.api.enums.CommonStatus;
import com.exchange.platform.analytics.api.enums.RuleType;

/**
 * 保存共享指标规则定义及提醒、标签两种输出；候选标的通过关联接口独立维护。
 * 新增输出字段为 null 时保留既有配置，兼容旧客户端。
 */
public record AlertRuleSaveRequest(
        @NotBlank @Size(max = 64) String ruleCode,
        @NotBlank @Size(max = 128) String ruleName,
        RuleType ruleType,
        String metricCode,
        // 完整共享 V2 条件；主指标应与左侧表达式指标一致。
        Object condition,
        CommonStatus status,
        @Size(max = 500) String description,
        // 提醒开关；null 表示兼容旧客户端并保留当前配置。
        Boolean notificationEnabled,
        // 第一期最多一个输出标签；null 保留关联，空列表显式撤销。
        java.util.List<String> tagCodes,
        // 编辑器读取的配置版本，服务端在规则行锁内校验。
        Long expectedConfigVersion) {

    /**
     * 兼容原有七参数调用方；不主动改写提醒开关和标签输出。
     */
    public AlertRuleSaveRequest(String ruleCode, String ruleName, RuleType ruleType, String metricCode,
            Object condition,
            CommonStatus status, String description) {
        this(ruleCode, ruleName, ruleType, metricCode, condition, status, description, null, null, null);
    }
}
