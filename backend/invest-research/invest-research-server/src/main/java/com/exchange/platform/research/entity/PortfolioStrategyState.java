package com.exchange.platform.research.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

/** Immutable prepared P state and its original source references; never a daily NAV. */
@Getter
@Setter
@TableName("research_portfolio_strategy_state")
public class PortfolioStrategyState {
    @TableId
    private String id;
    private String portfolioId;
    private LocalDateTime logicalTime;
    private String inputHash;
    private String stateJson;
    private String evidenceJson;
    private LocalDateTime createdAt;
}
