package com.exchange.platform.research.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.BacktestEvent;
import org.apache.ibatis.annotations.Select;

/** Sequence allocation happens under the owning B attempt lock. */
public interface BacktestEventMapper extends BaseMapper<BacktestEvent> {
    /** Original receipts remain append-only, including terminal error and cancellation receipts. */
    @Select("SELECT COALESCE(MAX(sequence_no),0)+1 FROM research_backtest_event WHERE attempt_id=#{attempt}")
    int next(String attempt);
}
