package com.exchange.platform.research.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.BacktestAnalysis;
import org.apache.ibatis.annotations.Select;

/** Per-attempt success uniqueness is protected by both the task lock and database constraint. */
public interface BacktestAnalysisMapper extends BaseMapper<BacktestAnalysis> {
    /** Read a successful original before accessing any calculation dependency. */
    @Select("SELECT * FROM research_backtest_analysis WHERE success_attempt_key=#{attempt}")
    BacktestAnalysis success(String attempt);

    /** Last diagnostic is separate from formal successful analysis. */
    @Select("SELECT * FROM research_backtest_analysis WHERE attempt_id=#{attempt} ORDER BY created_at DESC,id DESC LIMIT 1")
    BacktestAnalysis latest(String attempt);
}
