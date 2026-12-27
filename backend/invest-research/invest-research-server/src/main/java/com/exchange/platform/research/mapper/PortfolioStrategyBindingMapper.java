package com.exchange.platform.research.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.PortfolioStrategyBinding;

/** P row lock serializes first binding; primary/unique keys fence concurrent creates. */
public interface PortfolioStrategyBindingMapper extends BaseMapper<PortfolioStrategyBinding> {
}
