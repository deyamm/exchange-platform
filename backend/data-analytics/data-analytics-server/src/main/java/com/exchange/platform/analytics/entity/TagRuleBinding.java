package com.exchange.platform.analytics.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 标签与共享指标规则的关联；更换关联会产生新的 ID，用于拒绝旧任务回写。
 */
@Data
@Accessors(chain = true)
@TableName("tag_rule_binding")
public class TagRuleBinding {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long tagId;
    private Long ruleId;
    private String createdBy;
    private LocalDateTime createdAt;
}
