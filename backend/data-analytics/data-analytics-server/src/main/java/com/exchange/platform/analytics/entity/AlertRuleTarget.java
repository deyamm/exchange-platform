package com.exchange.platform.analytics.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import lombok.experimental.Accessors;

@Data
@Accessors(chain = true)
@TableName("alert_rule_target")
public class AlertRuleTarget {
    @TableId(type = IdType.AUTO) private Long id;
    private Long ruleId;
    private String targetType;
    private String targetCode;
    private String targetNameSnapshot;
    private LocalDateTime createdAt;
}
