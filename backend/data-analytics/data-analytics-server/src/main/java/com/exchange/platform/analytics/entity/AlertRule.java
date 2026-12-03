package com.exchange.platform.analytics.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.exchange.platform.analytics.api.enums.CommonStatus;
import com.exchange.platform.analytics.api.enums.RuleType;

import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 共享提醒规则定义，指标条件和候选范围由提醒与标签输出共同复用。
 */
@Data
@Accessors(chain = true)
@TableName("alert_rule")
public class AlertRule {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("rule_code")
    private String ruleCode;

    /**
     * 关闭提醒仅停止消息输出，条件计算和标签来源维护继续执行。
     */
    private Boolean notificationEnabled = true;

    @TableField("rule_name")
    private String ruleName;

    @TableField("rule_type")
    private RuleType ruleType;

    @TableField("group_code")
    private String groupCode;

    @TableField("metric_code")
    private String metricCode;

    @TableField("config_version")
    private Long configVersion;

    @TableField(exist = false)
    private String inheritedTargetType;
    @TableField(exist = false)
    private String metricName;
    @TableField(exist = false)
    private String metricCategory;
    @TableField(exist = false)
    private String unit;
    @TableField(exist = false)
    private long targetCount;
    @TableField(exist = false)
    private boolean boundToTarget;
    @TableField(exist = false)
    private boolean metricAvailable;

    @TableField("condition_json")
    private String conditionJson;

    @TableField("notice_channels_json")
    private String noticeChannelsJson;

    @TableField("status")
    private CommonStatus status;

    @TableField("description")
    private String description;

    @TableField(value = "created_at", fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(value = "updated_at", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    @TableField(value = "created_by", fill = FieldFill.INSERT)
    private String createdBy;

    @TableField(value = "updated_by", fill = FieldFill.INSERT_UPDATE)
    private String updatedBy;
}
