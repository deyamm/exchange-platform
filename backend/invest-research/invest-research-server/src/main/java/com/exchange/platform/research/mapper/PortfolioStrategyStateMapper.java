package com.exchange.platform.research.mapper;

import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Options;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.PortfolioStrategyState;

/** State identity is derived from original local facts and the exact logical time. */
public interface PortfolioStrategyStateMapper extends BaseMapper<PortfolioStrategyState> {
    /** Current locking paths must not reuse a Repeatable Read snapshot from before the P lock. */
    @Select("SELECT * FROM research_portfolio_strategy_state WHERE portfolio_id=#{id} AND logical_time=#{time} AND input_hash=#{hash}")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    PortfolioStrategyState original(@Param("id") String id, @Param("time") LocalDateTime time, @Param("hash") String hash);
}
