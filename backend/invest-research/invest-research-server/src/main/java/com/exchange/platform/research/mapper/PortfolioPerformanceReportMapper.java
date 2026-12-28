package com.exchange.platform.research.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.PortfolioPerformanceReport;

/** 只追加分析原件，按所属组合及事件唯一。 */
public interface PortfolioPerformanceReportMapper extends BaseMapper<PortfolioPerformanceReport> {
    /** 唯一键并发竞争后当前读，仅锁P分析原件，不锁H账。 */
    @org.apache.ibatis.annotations.Select("SELECT * FROM research_portfolio_performance WHERE portfolio_id=#{id} AND event_id=#{event} FOR UPDATE")
    PortfolioPerformanceReport currentEvent(@org.apache.ibatis.annotations.Param("id") String id,
        @org.apache.ibatis.annotations.Param("event") String event);
}
