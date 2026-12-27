package com.exchange.platform.research.mapper;

import org.apache.ibatis.annotations.*;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.StrategyVersion;

/** Immutable snapshots and queryable transitive references share the research transaction. */
public interface StrategyVersionMapper extends StrategyArtifactGate, BaseMapper<StrategyVersion> {
    /** Looks up one exact published identity, never latest. */
    @Select("SELECT v.* FROM research_strategy_version v JOIN research_strategy s ON s.id=v.strategy_id WHERE s.code=#{code} AND v.version=#{version}")
    StrategyVersion byCode(@Param("code") String code, @Param("version") String version);
    /** Root and transitive byte integrity; no source content is returned to the caller. */
    @Select("SELECT COUNT(*) FROM research_strategy_version v "
        + "JOIN JSON_TABLE(v.snapshot_json,'$.templates.*' COLUMNS(digest CHAR(64) PATH '$.implementationDigest')) refs "
        + "LEFT JOIN research_strategy_artifact a ON a.digest=refs.digest AND a.cleaned_at IS NULL AND SHA2(a.content,256)=a.digest "
        + "WHERE (v.id=#{id} OR v.id IN (SELECT child_id FROM research_strategy_dependency WHERE parent_id=#{id})) "
        + "AND a.digest IS NULL")
    int missingArtifacts(String id);

    /** Retains every transitive edge, with direct-reference marker. */
    @Insert("INSERT INTO research_strategy_dependency(parent_id,child_id,direct_reference) VALUES(#{parent},#{child},#{direct})")
    int dependency(@Param("parent") String parent, @Param("child") String child, @Param("direct") boolean direct);
    /** Original closure can be queried without following current drafts. */
    @Select("SELECT child_id FROM research_strategy_dependency WHERE parent_id=#{id} ORDER BY child_id")
    java.util.List<String> closure(@Param("id") String id);
}
