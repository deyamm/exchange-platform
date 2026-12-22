package com.exchange.platform.research.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

/** 估值执行尝试，不与成功净值身份或内容混用。 */
@Getter
@Setter
@TableName("research_portfolio_valuation_attempt")
public class PortfolioValuationAttempt {
    @TableId
    private String id;
    private String portfolioId;
    private LocalDate throughDate;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
    private Integer calculatedDays;
    private Boolean complete;
    private String diagnostic;
}
