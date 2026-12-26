package com.exchange.platform.research.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.HistoricalBinding;

import org.apache.ibatis.annotations.Select;

/** Account lock precedes binding access; S callers already hold the S instance lock. */
public interface HistoricalBindingMapper extends StrategyArtifactGate, BaseMapper<HistoricalBinding> {
    /** 账户锁后锁定唯一H绑定，遵守S→H顺序。 */
    @Select("SELECT * FROM research_historical_binding WHERE account_id=#{id} FOR UPDATE")
    HistoricalBinding lock(String id);

    /** Used only beneath the S gate; an occupied H row is a retryable conflict. */
    @Select("SELECT * FROM research_historical_binding WHERE account_id=#{id} FOR UPDATE NOWAIT")
    HistoricalBinding lockAvailable(String id);
}
