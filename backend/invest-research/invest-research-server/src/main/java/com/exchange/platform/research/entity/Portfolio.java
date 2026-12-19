package com.exchange.platform.research.entity;

import java.time.LocalDateTime;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 研究组合主档持久化实体，仅保存身份、属性、基准快照及启停状态。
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

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    @TableField(fill = FieldFill.INSERT)
    private String createdBy;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private String updatedBy;
}
