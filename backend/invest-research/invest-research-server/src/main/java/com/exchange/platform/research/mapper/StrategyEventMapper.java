package com.exchange.platform.research.mapper;

import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.StrategyEvent;

/** Durable work queue in the existing S database; logical identity is independent of requestId. */
public interface StrategyEventMapper extends BaseMapper<StrategyEvent> {
    /** Current read after the instance lock; a repeatable-read snapshot may contain a previous attempt. */
    @Select("SELECT * FROM research_strategy_event WHERE id=#{id} FOR UPDATE")
    StrategyEvent lock(@Param("id") String id);

    /** A stop invalidates accepted but unclaimed events as well as the active calculation. */
    @Update("UPDATE research_strategy_event SET status='CANCELLED',updated_at=#{time} WHERE instance_id=#{instance} AND status='PENDING'")
    int cancelPending(@Param("instance") String instance, @Param("time") LocalDateTime time);

    /** Reads the unique logical event under the owning instance lock. */
    @Select("SELECT * FROM research_strategy_event WHERE instance_id=#{instance} AND event_type=#{type} AND logical_time=#{time}")
    StrategyEvent logical(@Param("instance") String instance, @Param("type") String type, @Param("time") LocalDateTime time);

    /** Oldest logical event first; expired running events are examined even after their instance is stopped. */
    @Select("SELECT e.* FROM research_strategy_event e LEFT JOIN research_strategy_run r ON r.id=e.current_attempt_id "
        + "JOIN research_strategy_instance i ON i.id=e.instance_id "
        + "WHERE i.environment<>'HISTORICAL_BACKTEST' AND (e.status='PENDING' OR "
        + "(e.status='RUNNING' AND r.lease_until<=UTC_TIMESTAMP(6)+INTERVAL 8 HOUR)) "
        + "ORDER BY e.logical_time,CASE e.event_type WHEN 'EXIT_RISK' THEN 0 ELSE 1 END,e.id LIMIT 20")
    List<StrategyEvent> work();

    /** Prevents later work from bypassing earlier work within a single state chain. */
    @Select("SELECT COUNT(*) FROM research_strategy_event WHERE instance_id=#{instance} AND id<>#{id} "
        + "AND status IN ('PENDING','RUNNING') AND (logical_time<#{time} OR (logical_time=#{time} "
        + "AND event_type='EXIT_RISK' AND #{type}='DECISION'))")
    int earlier(@Param("instance") String instance, @Param("id") String id,
        @Param("time") LocalDateTime time, @Param("type") String type);
}
