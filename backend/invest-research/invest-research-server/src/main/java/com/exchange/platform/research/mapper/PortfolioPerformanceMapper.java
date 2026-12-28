package com.exchange.platform.research.mapper;

import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import com.exchange.platform.research.entity.PortfolioSnapshot;

/** 独立区间契约最多3660自然日；超限不静默截断。 */
public interface PortfolioPerformanceMapper {
    /** 只读当前有效链，原修订链另按P-04原ID追溯。 */
    @Select("SELECT * FROM research_portfolio_snapshot WHERE portfolio_id=#{id} "
        + "AND current_slot BETWEEN #{start} AND #{end} ORDER BY trade_date,id LIMIT 3661")
    List<PortfolioSnapshot> observations(@Param("id") String id,
        @Param("start") LocalDate start, @Param("end") LocalDate end);
}
