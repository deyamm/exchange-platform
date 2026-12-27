package com.exchange.platform.research.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.DailyStrategyBinding;
import org.apache.ibatis.annotations.*;

/** Nullable unique active key serializes replacement without overwriting original references. */
public interface DailyStrategyBindingMapper extends BaseMapper<DailyStrategyBinding>, StrategyArtifactGate {
    @Select("SELECT * FROM research_daily_strategy_binding WHERE active_account_key=#{id}")
    DailyStrategyBinding active(String id);

    @Update("UPDATE research_daily_strategy_binding SET active_account_key=NULL, ended_at=#{endedAt} WHERE id=#{id} AND active_account_key=account_id")
    int end(DailyStrategyBinding binding);
}
