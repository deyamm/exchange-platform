package com.exchange.platform.research.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

/** P分析原结果，只追加；不覆盖配置/估值，也不是H金额账。 */
@Getter
@Setter
@TableName("research_portfolio_performance")
public class PortfolioPerformanceReport {
    @TableId
    private String id;
    private String portfolioId;
    private String eventId;
    private LocalDate fromDate;
    private LocalDate toDate;
    private String endSnapshotId;
    private String resultJson;
    private LocalDateTime createdAt;
}
