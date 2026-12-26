package com.exchange.platform.research.mapper;

import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import java.time.LocalDateTime;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.StrategyTemplateVersion;

/** S-02版本及稳定身份锁；SQL不覆盖已发布快照。 */
public interface StrategyTemplateMapper extends StrategyArtifactGate, BaseMapper<StrategyTemplateVersion> {
    /** 主档唯一键串行同一模板身份的并发登记，不覆盖类型阶段。 */
    @Insert("INSERT INTO research_strategy_template(code,kind,stage,source,created_at) VALUES(#{code},#{kind},#{stage},'BUILTIN',#{time}) "
        + "ON DUPLICATE KEY UPDATE code=VALUES(code)")
    int lockIdentity(@Param("code") String code, @Param("kind") String kind, @Param("stage") String stage,
            @Param("time") LocalDateTime time);

    /** Newly created identities inherit the trusted admission source before their first version. */
    @org.apache.ibatis.annotations.Update("UPDATE research_strategy_template t SET source=#{source} WHERE code=#{code} "
        + "AND NOT EXISTS (SELECT 1 FROM research_strategy_template_version v WHERE v.template_code=t.code)")
    int assignSource(@Param("code") String code, @Param("source") String source);

    /** Existing identities keep source ownership across versions. */
    @Select("SELECT source FROM research_strategy_template WHERE code=#{code}")
    String identitySource(@Param("code") String code);

    /** 锁后复核稳定身份所属阶段。 */
    @Select("SELECT CONCAT(kind,':',COALESCE(stage,'')) FROM research_strategy_template WHERE code=#{code}")
    String identity(@Param("code") String code);

    /** 提交前锁定已检查的原实现版本，避免悬挂或替换引用。 */
    @Select("SELECT i.digest FROM research_strategy_implementation_version i JOIN research_strategy_artifact a ON a.digest=i.digest AND a.cleaned_at IS NULL AND SHA2(a.content,256)=i.digest WHERE i.implementation_code=#{code} AND i.version=#{version} FOR UPDATE")
    String lockImplementation(@Param("code") String code, @Param("version") String version);
}
