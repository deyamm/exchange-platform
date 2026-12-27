package com.exchange.platform.research.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Options;
import com.exchange.platform.research.entity.PortfolioConfiguration;
import com.exchange.platform.research.entity.PortfolioSnapshot;

/** Locking reads after the P row avoid stale MVCC facts in S final commit transactions. */
public interface PortfolioStrategyFactsMapper {
    /** Full immutable configuration timeline, bounded rather than silently truncated. */
    @Select("SELECT * FROM research_portfolio_configuration WHERE portfolio_id=#{id} ORDER BY effective_date,source_version,id LIMIT 10001 FOR SHARE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<PortfolioConfiguration> configurations(@Param("id") String id);

    /** Current original chain including IDs/revisions; superseded snapshots never feed live state. */
    @Select("SELECT * FROM research_portfolio_snapshot WHERE portfolio_id=#{id} AND current_slot IS NOT NULL ORDER BY trade_date LIMIT 10001 FOR SHARE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<PortfolioSnapshot> snapshots(@Param("id") String id);
}
