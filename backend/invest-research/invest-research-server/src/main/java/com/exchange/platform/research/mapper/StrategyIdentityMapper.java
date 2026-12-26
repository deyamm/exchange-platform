package com.exchange.platform.research.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.StrategyIdentity;

/** S-01 identity lookup and conditional draft revision updates. */
public interface StrategyIdentityMapper extends StrategyArtifactGate, BaseMapper<StrategyIdentity> {
    /** Changes only the runtime admission generation; editable metadata does not invalidate a fixed version. */
    @Update("UPDATE research_strategy SET activation_revision=activation_revision+1 WHERE id=#{id}")
    int advanceActivation(@Param("id") String id);

    /** Locks one identity so revision check and draft replacement are serialized. */
    @Select("SELECT id FROM research_strategy WHERE id=#{id} FOR UPDATE")
    String lock(@Param("id") String id);

    /** Locks the exact template/implementation/artifact chain, rejecting a missing or changed byte identity. */
    @Select("SELECT v.implementation_digest FROM research_strategy_template_version v "
        + "JOIN research_strategy_implementation_version i ON i.implementation_code=v.implementation_code "
        + "AND i.version=v.implementation_version AND i.digest=v.implementation_digest "
        + "JOIN research_strategy_artifact a ON a.digest=i.digest AND SHA2(a.content,256)=i.digest "
        + "WHERE v.template_code=#{code} AND v.version=#{version} FOR UPDATE")
    String lockReference(@Param("code") String code, @Param("version") String version);

    /** Own and transitive fixed versions cannot be reactivated after any byte dependency is gone. */
    @Select("SELECT COUNT(*) FROM research_strategy_version root JOIN research_strategy_version v ON "
        + "(v.id=root.id OR EXISTS (SELECT 1 FROM research_strategy_dependency d WHERE d.parent_id=root.id AND d.child_id=v.id)) "
        + "JOIN JSON_TABLE(v.snapshot_json,'$.templates.*' COLUMNS(digest CHAR(64) PATH '$.implementationDigest')) refs "
        + "LEFT JOIN research_strategy_artifact a ON a.digest=refs.digest AND a.cleaned_at IS NULL AND SHA2(a.content,256)=a.digest "
        + "WHERE root.strategy_id=#{id} AND a.digest IS NULL")
    int unavailablePublishedReferences(@Param("id") String id);

    /** A composite draft's child versions are executable references even before the parent is published. */
    @Select("SELECT root.id FROM research_strategy_version root JOIN research_strategy s ON s.id=root.strategy_id "
        + "WHERE s.code=#{code} AND root.version=#{version} AND NOT EXISTS (SELECT 1 FROM research_strategy_version v "
        + "JOIN JSON_TABLE(v.snapshot_json,'$.templates.*' COLUMNS(digest CHAR(64) PATH '$.implementationDigest')) refs "
        + "LEFT JOIN research_strategy_artifact a ON a.digest=refs.digest AND a.cleaned_at IS NULL AND SHA2(a.content,256)=a.digest "
        + "WHERE (v.id=root.id OR EXISTS (SELECT 1 FROM research_strategy_dependency d WHERE d.parent_id=root.id AND d.child_id=v.id)) "
        + "AND a.digest IS NULL)")
    String retainedChild(@Param("code") String code, @Param("version") String version);

    /** Updates only editable identity metadata; status is changed through its own operation. */
    @Update("UPDATE research_strategy SET name=#{name},description=#{description},style_tags_json=#{tags},method_tags_json=#{methods},mode=#{mode},updated_at=#{time} WHERE id=#{id}")
    int updateEditable(@Param("id") String id, @Param("name") String name, @Param("description") String description,
            @Param("tags") String tags, @Param("methods") String methods, @Param("mode") String mode, @Param("time") java.time.LocalDateTime time);
}
