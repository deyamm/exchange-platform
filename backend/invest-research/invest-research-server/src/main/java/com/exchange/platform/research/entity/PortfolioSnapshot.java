package com.exchange.platform.research.entity;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

/** P所属不可覆盖原快照；仅当前链指针和失效依据允许更新。 */
@Getter
@Setter
@TableName("research_portfolio_snapshot")
public class PortfolioSnapshot {
    @TableId
    private String id;
    private String portfolioId;
    private LocalDate tradeDate;
    private Integer revision;
    private LocalDate currentSlot;
    private String configurationId;
    private String previousSnapshotId;
    private String revisesSnapshotId;
    private String invalidatedBy;
    private String revisionReason;
    private BigDecimal netValue;
    private BigDecimal dailyReturn;
    private String inputJson;
    private String resultJson;
    private LocalDateTime createdAt;
}
