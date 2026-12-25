package com.exchange.platform.research.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.StrategyRun;

/** Original worker attempts are retained after failure, cancellation and lease loss. */
public interface StrategyRunMapper extends BaseMapper<StrategyRun> {
    /** Reads the current lease/token only after its owning instance and event have been locked. */
    @Select("SELECT * FROM research_strategy_run WHERE id=#{id} FOR UPDATE")
    StrategyRun lock(@Param("id") String id);
}
