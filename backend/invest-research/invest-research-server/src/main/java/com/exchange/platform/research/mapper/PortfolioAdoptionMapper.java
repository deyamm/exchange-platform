package com.exchange.platform.research.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.PortfolioAdoption;
import com.exchange.platform.research.entity.StrategyDecision;

/** Adoption uniqueness is global to the immutable S decision; source scope is checked in P. */
public interface PortfolioAdoptionMapper extends BaseMapper<PortfolioAdoption> {
    /** Bounded original page, newest first with a stable tie breaker. */
    @Select("SELECT * FROM research_portfolio_adoption WHERE portfolio_id=#{id} ORDER BY submitted_at DESC,id DESC LIMIT #{limit} OFFSET #{offset}")
    List<PortfolioAdoption> page(@Param("id") String id, @Param("offset") long offset, @Param("limit") int limit);

    /** Server poller retries unrecorded decisions, including after a process/SQL failure. */
    @Select("""
        SELECT d.* FROM research_strategy_decision d
        JOIN research_portfolio_strategy_binding b ON b.instance_id=d.instance_id
        LEFT JOIN research_portfolio_adoption a ON a.decision_id=d.id
        WHERE a.id IS NULL ORDER BY d.committed_at,d.id LIMIT 20
        """)
    List<StrategyDecision> pending();
}
