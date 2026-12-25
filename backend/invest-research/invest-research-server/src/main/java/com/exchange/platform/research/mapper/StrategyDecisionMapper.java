package com.exchange.platform.research.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.StrategyDecision;

/** Only the runtime commit transaction creates a decision, with one decision per logical event. */
public interface StrategyDecisionMapper extends BaseMapper<StrategyDecision> {
}
