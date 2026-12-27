package com.exchange.platform.research.mapper;

import java.util.List;
import org.apache.ibatis.annotations.*;

/** B result discovery uses indexed identities, bounded summaries and independent user annotations. */
public interface BacktestResultMapper {
    String FILTER = " FROM research_backtest_attempt a JOIN research_backtest_task t ON t.id=a.task_id "
            + "WHERE a.status IN ('SUCCEEDED','FAILED','CANCELLED') "
            + "AND (#{task} IS NULL OR a.task_id=#{task}) "
            + "AND (#{status} IS NULL OR a.status=#{status}) "
            + "AND (#{strategy} IS NULL OR t.strategy_id=#{strategy}) "
            + "AND (#{version} IS NULL OR t.version_id=#{version}) "
            + "AND (#{label} IS NULL OR EXISTS (SELECT 1 FROM research_backtest_result_tag g "
            + "WHERE g.attempt_id=a.id AND g.label=#{label})) "
            + "AND (#{automaticLabel} IS NULL OR BINARY #{automaticLabel} IN ("
            + "CONCAT('策略:',t.strategy_id),CONCAT('版本:',t.version_id),"
            + "CONCAT('区间:',JSON_UNQUOTE(JSON_EXTRACT(t.request_json,'$.startDate')),'~',JSON_UNQUOTE(JSON_EXTRACT(t.request_json,'$.endDate'))),"
            + "CONCAT('基准:',COALESCE(JSON_UNQUOTE(JSON_EXTRACT(t.request_json,'$.benchmarkCode')),'未配置')),"
            + "CONCAT('规则:',JSON_UNQUOTE(JSON_EXTRACT(t.plan_json,'$.rules.version'))))) ";

    /** Count and list share exactly the same AND filters. */
    @Select("SELECT COUNT(*)" + FILTER)
    long count(@Param("task") String task, @Param("status") String status,
            @Param("strategy") String strategy, @Param("version") String version, @Param("label") String label, @Param("automaticLabel") String automaticLabel);

    /** Avoid loading calendars, closures or analysis payloads into a result list. */
    @Select("SELECT JSON_OBJECT('taskId',a.task_id,'attemptId',a.id,'attemptNo',a.attempt_no,'status',a.status,"
            + "'request',CAST(t.request_json AS JSON),'versionId',t.version_id,"
            + "'analysisId',(SELECT p.id FROM research_backtest_analysis p WHERE p.success_attempt_key=a.id))"
            + FILTER + "ORDER BY a.created_at DESC,a.id DESC LIMIT #{size} OFFSET #{offset}")
    List<String> page(@Param("task") String task, @Param("status") String status,
            @Param("strategy") String strategy, @Param("version") String version, @Param("label") String label, @Param("automaticLabel") String automaticLabel,
            @Param("size") int size, @Param("offset") long offset);

    /** Missing annotation has the initial revision zero. */
    @Select("SELECT revision FROM research_backtest_result_annotation WHERE attempt_id=#{attempt}")
    Long revision(String attempt);

    /** Stable binary order and exact matching, independent from A target tags. */
    @Select("SELECT label FROM research_backtest_result_tag WHERE attempt_id=#{attempt} ORDER BY label")
    List<String> labels(String attempt);

    /** Called while the owning task lock is held in the same transaction as all relation writes. */
    @Insert("INSERT INTO research_backtest_result_annotation(attempt_id,task_id,revision) VALUES(#{attempt},#{task},#{revision}) "
            + "ON DUPLICATE KEY UPDATE revision=#{revision}")
    int revisionSave(@Param("task") String task, @Param("attempt") String attempt, @Param("revision") long revision);

    /** Replacement is atomic; failure restores the previous complete set. */
    @Delete("DELETE FROM research_backtest_result_tag WHERE attempt_id=#{attempt}")
    int deleteLabels(String attempt);

    /** The database primary key also prevents duplicate relations. */
    @Insert("INSERT INTO research_backtest_result_tag(attempt_id,label) VALUES(#{attempt},#{label})")
    int insertLabel(@Param("attempt") String attempt, @Param("label") String label);
}
