package com.exchange.platform.research.mapper;

import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.*;

/** Digest-wide current facts, short operation pins and immutable cleanup previews/audits belong to S. */
public interface StrategyArtifactCleanupMapper extends StrategyArtifactGate {
    String MATCH = "(JSON_SEARCH(v.snapshot_json,'one',#{digest},NULL,'$.templates.*.implementationDigest') IS NOT NULL "
        + "OR EXISTS (SELECT 1 FROM research_strategy_dependency d JOIN research_strategy_version c ON c.id=d.child_id "
        + "WHERE d.parent_id=v.id AND JSON_SEARCH(c.snapshot_json,'one',#{digest},NULL,'$.templates.*.implementationDigest') IS NOT NULL))";
    String VERSION_IDS = "SELECT v.id FROM research_strategy_version v WHERE " + MATCH;

    /** P owns the fixed association; archived originals remain visible but cannot recover execution. */
    @Select("SELECT JSON_OBJECT('id',p.id,'versionId',p.strategy_version_id,'status',p.status,'revision',p.version) "
        + "FROM research_portfolio p WHERE p.portfolio_type='STRATEGY' AND p.source='INDEPENDENT' "
        + "AND p.strategy_version_id IN (" + VERSION_IDS + ") ORDER BY p.id LIMIT 10001")
    List<String> portfolios(String digest);

    /** Pending/retryable plans protect bytes. Irreversible success with a saved analysis needs only originals. */
    @Select("SELECT JSON_OBJECT('id',b.id,'versionId',r.version_id,'status',b.status) "
        + "FROM research_backtest_artifact_reference r JOIN research_backtest_task b ON b.id=r.task_id "
        + "WHERE r.digest=#{digest} AND NOT (b.status='SUCCEEDED' "
        + "AND EXISTS (SELECT 1 FROM research_backtest_attempt a JOIN research_backtest_analysis p "
        + "ON p.success_attempt_key=a.id AND p.task_id=b.id WHERE a.task_id=b.id AND a.status='SUCCEEDED' "
        + "AND a.completed_days=a.total_days AND p.status='SUCCEEDED') "
        + "AND NOT EXISTS (SELECT 1 FROM research_backtest_attempt a WHERE a.task_id=b.id "
        + "AND a.status NOT IN ('SUCCEEDED','FAILED','CANCELLED'))) ORDER BY b.id,r.version_id LIMIT 10001")
    List<String> backtestTasks(String digest);

    /** Gate-fenced reference reads do not lock rows held across existing H remote work.
     * Source-free metadata is bounded; limit overflow is a refusal rather than partial safety evidence. */
    @Select("SELECT JSON_OBJECT('code',implementation_code,'version',version,'source',source) "
        + "FROM research_strategy_implementation_version WHERE digest=#{digest} ORDER BY implementation_code,version LIMIT 10001")
    List<String> implementations(String digest);

    @Select("SELECT JSON_OBJECT('code',template_code,'version',version) FROM research_strategy_template_version "
        + "WHERE implementation_digest=#{digest} ORDER BY template_code,version LIMIT 10001")
    List<String> templates(String digest);

    @Select("SELECT JSON_OBJECT('id',v.id,'strategyId',s.id,'code',s.code,'version',v.version,'status',s.status) "
        + "FROM research_strategy_version v JOIN research_strategy s ON s.id=v.strategy_id WHERE " + MATCH + " ORDER BY v.id LIMIT 10001")
    List<String> versions(String digest);

    @Select("SELECT JSON_OBJECT('id',s.id,'code',s.code,'status',s.status,'revision',d.revision) "
        + "FROM research_strategy s JOIN research_strategy_draft d ON d.strategy_id=s.id "
        + "WHERE JSON_SEARCH(d.references_json,'one',#{digest},NULL,'$.*.implementationDigest') IS NOT NULL "
        + "OR (JSON_UNQUOTE(JSON_EXTRACT(d.references_json,'$.COMPLETE.implementationCode'))='builtin-composite' "
        + "AND EXISTS (SELECT 1 FROM JSON_TABLE(d.draft_json,'$.template.values.children[*]' "
        + "COLUMNS(code VARCHAR(64) PATH '$.\"strategy-code\"',version VARCHAR(16) PATH '$.version')) refs "
        + "JOIN research_strategy cs ON cs.code=refs.code JOIN research_strategy_version v ON v.strategy_id=cs.id AND v.version=refs.version "
        + "WHERE " + MATCH + ")) ORDER BY s.id LIMIT 10001")
    List<String> drafts(String digest);

    @Select("SELECT JSON_OBJECT('id',i.id,'versionId',i.version_id,'environment',i.environment,'status',i.status,'revision',i.revision,"
        + "'irreversibleHistory',IF(i.environment='HISTORICAL_BACKTEST' AND i.status='STOPPED' AND EXISTS "
        + "(SELECT 1 FROM research_historical_binding b WHERE b.instance_id=i.id AND b.account_id=i.execution_object_id "
        + "AND b.version_id=i.version_id AND b.attempt_id=i.environment_attempt_id AND b.active=0) "
        + "OR i.environment='DAILY_ACCOUNT' AND i.status='STOPPED' AND EXISTS "
        + "(SELECT 1 FROM research_daily_strategy_binding b WHERE b.instance_id=i.id AND b.account_id=i.execution_object_id "
        + "AND b.version_id=i.version_id AND b.id=i.environment_attempt_id AND b.active_account_key IS NULL) "
        + "OR i.environment='INDEPENDENT_PORTFOLIO' AND i.status='STOPPED' AND EXISTS "
        + "(SELECT 1 FROM research_portfolio_strategy_binding b JOIN research_portfolio p ON p.id=b.portfolio_id "
        + "WHERE b.instance_id=i.id AND p.id=i.execution_object_id AND p.id=i.environment_attempt_id "
        + "AND p.strategy_version_id=i.version_id AND p.portfolio_type='STRATEGY' AND p.source='INDEPENDENT' "
        + "AND p.status='ARCHIVED'),TRUE,FALSE)) "
        + "FROM research_strategy_instance i WHERE i.version_id IN (" + VERSION_IDS + ") ORDER BY i.id LIMIT 10001")
    List<String> instances(String digest);

    @Select("SELECT JSON_OBJECT('accountId',account_id,'instanceId',instance_id,'versionId',version_id,'active',active,'revision',revision) "
        + "FROM research_historical_binding WHERE version_id IN (" + VERSION_IDS + ") "
        + "UNION ALL SELECT JSON_OBJECT('accountId',account_id,'instanceId',instance_id,'versionId',version_id,'active',active_account_key IS NOT NULL,'revision',id) "
        + "FROM research_daily_strategy_binding WHERE version_id IN (" + VERSION_IDS + ") LIMIT 10001")
    List<String> bindings(String digest);

    @Select("SELECT JSON_OBJECT('id',e.id,'status',e.status,'attemptId',e.current_attempt_id) FROM research_strategy_event e "
        + "JOIN research_strategy_instance i ON i.id=e.instance_id WHERE i.version_id IN (" + VERSION_IDS + ") "
        + "AND e.status IN ('PENDING','RUNNING') ORDER BY e.id LIMIT 10001")
    List<String> events(String digest);

    @Select("SELECT JSON_OBJECT('id',r.id,'status',r.status,'leaseUntil',r.lease_until) FROM research_strategy_run r "
        + "JOIN research_strategy_event e ON e.id=r.event_id JOIN research_strategy_instance i ON i.id=e.instance_id "
        + "WHERE i.version_id IN (" + VERSION_IDS + ") AND (r.status='RUNNING' OR r.status IN ('CANCELLED','EXPIRED') AND r.lease_until>UTC_TIMESTAMP(6)+INTERVAL 8 HOUR) "
        + "ORDER BY r.id LIMIT 10001")
    List<String> runs(String digest);

    @Select("SELECT JSON_OBJECT('id',id,'accountId',account_id,'status',execution_status) FROM research_account_execution "
        + "WHERE version_id IN (" + VERSION_IDS + ") AND execution_status IN ('PENDING_WINDOW','READY') ORDER BY id LIMIT 10001")
    List<String> pendingAdoptions(String digest);

    @Select("SELECT JSON_OBJECT('id',operation_id,'createdAt',created_at) FROM research_strategy_artifact_operation "
        + "WHERE digest=#{digest} ORDER BY operation_id LIMIT 10001")
    List<String> operations(String digest);

    @Select("SELECT COUNT(*) FROM research_strategy_artifact WHERE digest=#{digest} AND cleaned_at IS NOT NULL")
    int cleaned(String digest);

    @Select("SELECT COUNT(*) FROM research_strategy_artifact WHERE digest=#{digest} AND content IS NOT NULL AND SHA2(content,256)=digest")
    int present(String digest);

    @Select("SELECT JSON_OBJECT('id',id,'code',implementation_code,'version',version,'digest',digest,"
        + "'impact',CAST(impact_json AS JSON),'confirmedAt',confirmed_at,'expired',expires_at<UTC_TIMESTAMP(6)+INTERVAL 8 HOUR) "
        + "FROM research_strategy_artifact_cleanup WHERE id=#{id} FOR UPDATE")
    String preview(String id);

    @Insert("INSERT INTO research_strategy_artifact_cleanup VALUES(#{id},#{code},#{version},#{digest},#{impact},"
        + "UTC_TIMESTAMP(6)+INTERVAL 8 HOUR,UTC_TIMESTAMP(6)+INTERVAL 8 HOUR+INTERVAL 5 MINUTE,NULL)")
    int previewInsert(@Param("id") String id, @Param("code") String code, @Param("version") String version,
        @Param("digest") String digest, @Param("impact") String impact);

    @Update("UPDATE research_strategy_artifact SET content=NULL,cleaned_at=UTC_TIMESTAMP(6)+INTERVAL 8 HOUR "
        + "WHERE digest=#{digest} AND cleaned_at IS NULL AND content IS NOT NULL")
    int clean(String digest);

    @Update("UPDATE research_strategy_artifact_cleanup SET confirmed_at=UTC_TIMESTAMP(6)+INTERVAL 8 HOUR WHERE id=#{id} AND confirmed_at IS NULL")
    int confirm(String id);

    @Insert("INSERT INTO research_strategy_artifact_operation VALUES(#{id},#{digest},UTC_TIMESTAMP(6)+INTERVAL 8 HOUR)")
    int pin(@Param("id") String id, @Param("digest") String digest);

    @Delete("DELETE FROM research_strategy_artifact_operation WHERE operation_id=#{id}")
    int unpin(String id);
}
