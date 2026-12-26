package com.exchange.platform.research.mapper;

import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.StrategyInstance;

/** Serializes one instance's state chain and uses a unique active-object key across service processes. */
public interface StrategyInstanceMapper extends StrategyArtifactGate, BaseMapper<StrategyInstance> {
    /** Database-authoritative Shanghai wall time prevents worker clock skew from extending leases. */
    @Select("SELECT UTC_TIMESTAMP(6) + INTERVAL 8 HOUR")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    LocalDateTime now();

    /** All event/control/commit mutations acquire this lock before event, attempt or environment locks. */
    @Select("SELECT * FROM research_strategy_instance WHERE id=#{id} FOR UPDATE")
    StrategyInstance lock(@Param("id") String id);

    /** H may retain the instance lock across market work; never wait while holding the S gate. */
    @Select("SELECT * FROM research_strategy_instance WHERE id=#{id} FOR UPDATE NOWAIT")
    StrategyInstance lockAvailable(@Param("id") String id);

    /** Explicit null assignment releases an instance; MyBatis NOT_NULL updates cannot do this safely. */
    @Update("UPDATE research_strategy_instance SET status=#{status},revision=#{revision},state_json=#{stateJson},"
        + "active_object_key=#{activeObjectKey},active_event_id=#{activeEventId},schedule_date=#{scheduleDate},"
        + "schedule_not_before=#{scheduleNotBefore},"
        + "updated_at=#{updatedAt} WHERE id=#{id}")
    int save(StrategyInstance instance);

    /** Bounded keyset scanning avoids loading the full instance catalog in a scheduler tick. */
    @Select("SELECT * FROM research_strategy_instance WHERE status='RUNNING' AND id>#{after} ORDER BY id LIMIT 20")
    List<StrategyInstance> running(@Param("after") String after);

    /** Locks an activation generation, including root and transitive child strategy identities. */
    @Select("SELECT JSON_OBJECT('status',status,'revision',activation_revision) FROM research_strategy WHERE id=#{id} FOR UPDATE")
    String identity(@Param("id") String id);
}
