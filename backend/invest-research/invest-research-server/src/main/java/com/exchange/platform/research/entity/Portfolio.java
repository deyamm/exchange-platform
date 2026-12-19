package com.exchange.platform.research.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 研究组合主档和当前确认引用；配置版本与目标明细使用独立不可变记录。
 */
@Data
@TableName("portfolio")
public class Portfolio {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String portfolioCode;
    private String portfolioName;
    private String description;
    private String category;
    private String investmentObjective;
    private String benchmarkCode;
    private String benchmarkName;
    private String status;

    /**
     * 主档并发控制号，不是资产配置或目标版本。
     */
    private Long revision;

    /** 显式确认产生的不可变资产配置版本及当前目标；与主档CAS独立。 */
    private Long currentConfigVersion;
    private Long currentTargetId;
    private Long targetGeneration;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    @TableField(fill = FieldFill.INSERT)
    private String createdBy;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private String updatedBy;
}
