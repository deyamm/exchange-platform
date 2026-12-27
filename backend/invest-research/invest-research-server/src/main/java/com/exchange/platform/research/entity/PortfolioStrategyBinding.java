package com.exchange.platform.research.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

/** Permanent P-owned runtime identity, including stopped instances. */
@Getter
@Setter
@TableName("research_portfolio_strategy_binding")
public class PortfolioStrategyBinding {
    @TableId
    private String portfolioId;
    private String instanceId;
}
