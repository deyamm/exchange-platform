package com.exchange.platform.research.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

/** P拥有的主档持久化对象，时间使用UTC，不承载成员和运行状态。 */
@Getter
@Setter
@TableName("research_portfolio")
public class Portfolio {
    @TableId
    private String id;
    private String code;
    private String name;
    private String description;
    private String portfolioType;
    private String source;
    private String assetTypes;
    private String benchmarkCode;
    private String benchmarkName;
    private String status;
    private Long version;
    private String fixedAssetType;
    private String strategyId;
    private String strategyVersion;
    private String strategyVersionId;
    private LocalDateTime archivedAt;
    private java.time.LocalDate valuationCutoffDate;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
