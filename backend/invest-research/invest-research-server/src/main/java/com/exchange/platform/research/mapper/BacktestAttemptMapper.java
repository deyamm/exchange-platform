package com.exchange.platform.research.mapper;

import java.util.List;
import org.apache.ibatis.annotations.*;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.BacktestAttempt;

/** All control mutations lock task first, then attempt; remote work holds neither lock. */
public interface BacktestAttemptMapper extends BaseMapper<BacktestAttempt> {
    /** Serializes starts/retries without taking the global artifact gate. */
    @Select("SELECT id FROM research_backtest_task WHERE id=#{id} FOR UPDATE")
    String lockTask(String id);

    /** Current control read after the task lock. */
    @Select("SELECT * FROM research_backtest_attempt WHERE id=#{id} FOR UPDATE")
    BacktestAttempt lock(String id);

    /** Exact idempotency key, independent from HTTP tracing. */
    @Select("SELECT * FROM research_backtest_attempt WHERE task_id=#{task} AND request_key=#{key}")
    BacktestAttempt byRequest(@Param("task") String task, @Param("key") String key);

    /** Most recent original attempt; indexed and bounded. */
    @Select("SELECT * FROM research_backtest_attempt WHERE task_id=#{task} ORDER BY attempt_no DESC LIMIT 1")
    BacktestAttempt latest(String task);

    /** One queued task per worker; the transaction rechecks every condition. */
    @Select("SELECT * FROM research_backtest_attempt WHERE status='QUEUED' ORDER BY created_at,id LIMIT 1")
    List<BacktestAttempt> queued();

    /** Expired work never resumes; termination is retried until H/S fencing succeeds. */
    @Select("SELECT * FROM research_backtest_attempt WHERE status='TERMINATING' OR "
            + "(status IN ('RUNNING','CANCEL_REQUESTED') AND lease_until<=UTC_TIMESTAMP(6)+INTERVAL 8 HOUR) "
            + "ORDER BY created_at,id LIMIT 10")
    List<BacktestAttempt> interrupted();

    /** A dead/expired worker cannot revive its lease or a terminating attempt. */
    @Update("UPDATE research_backtest_attempt SET lease_until=UTC_TIMESTAMP(6)+INTERVAL 8 HOUR+INTERVAL 60 SECOND "
            + "WHERE worker_token=#{token} AND status IN ('RUNNING','CANCEL_REQUESTED') "
            + "AND id=#{id} "
            + "AND lease_until>UTC_TIMESTAMP(6)+INTERVAL 8 HOUR")
    int heartbeat(@Param("token") String token, @Param("id") String id);

    /** Database time avoids host timezone and clock drift for leases. */
    @Select("SELECT UTC_TIMESTAMP(6)+INTERVAL 8 HOUR")
    java.time.LocalDateTime now();

    /** Task summary is mutable; its plan, input and reference rows remain immutable. */
    @Update("UPDATE research_backtest_task SET status=#{status} WHERE id=#{task}")
    int taskStatus(@Param("task") String task, @Param("status") String status);

    /** Finalization explicitly clears the nullable unique reservation. */
    @Update("UPDATE research_backtest_attempt SET active_task_key=NULL WHERE id=#{id}")
    int release(String id);
}
