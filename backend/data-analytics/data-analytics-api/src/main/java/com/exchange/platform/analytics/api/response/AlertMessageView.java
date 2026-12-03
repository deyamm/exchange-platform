package com.exchange.platform.analytics.api.response;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

@Getter @Setter
public class AlertMessageView {
    private Long id;
    private Long ruleId;
    private String targetType;
    private String targetCode;
    private String targetNameSnapshot;
    private String metricCode;
    private String metricNameSnapshot;
    private String unitSnapshot;
    private String operator;
    /** 触发时的条件与计算证据快照，独立于当前规则配置。 */
    private String evidenceJson;
    /** 绑定、配置版本、窗口末期与输入指纹形成的消息幂等键。 */
    private String evaluationKey;
    private BigDecimal threshold;
    private BigDecimal triggerValue;
    private String messageTitle;
    private String messageContent;
    private LocalDateTime dataTime;
    private LocalDateTime triggeredAt;
    private String readStatus;
    private String processStatus;
}
