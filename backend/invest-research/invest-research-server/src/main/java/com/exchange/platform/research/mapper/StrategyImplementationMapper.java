package com.exchange.platform.research.mapper;

import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.StrategyImplementationVersion;

/** 版本使用既有分页，专属SQL只用于身份锁、原字节和只增检查记录。 */
public interface StrategyImplementationMapper extends StrategyArtifactGate, BaseMapper<StrategyImplementationVersion> {
    /** 主档唯一键同时串行同一实现的并发登记；不覆盖类型或阶段。 */
    @Insert("INSERT INTO research_strategy_implementation(code,kind,stage,created_at) VALUES(#{code},#{kind},#{stage},#{time}) "
        + "ON DUPLICATE KEY UPDATE code=VALUES(code)")
    int lockIdentity(@Param("code") String code, @Param("kind") String kind,
            @Param("stage") String stage, @Param("time") LocalDateTime time);

    /** 锁后复核身份归属，禁止同编码升级时改成其他阶段。 */
    @Select("SELECT CONCAT(kind,':',COALESCE(stage,'')) FROM research_strategy_implementation WHERE code=#{code}")
    String identity(@Param("code") String code);

    /** Stable source ownership is checked under the implementation identity lock. */
    @Select("SELECT source FROM research_strategy_implementation_version WHERE implementation_code=#{code} ORDER BY created_at,id LIMIT 1")
    String identitySource(@Param("code") String code);

    /** 摘要唯一且只插入；冲突不改变已有原字节。 */
    @Insert("INSERT INTO research_strategy_artifact(digest,content,created_at) VALUES(#{digest},#{content},#{time}) "
        + "ON DUPLICATE KEY UPDATE digest=VALUES(digest)")
    int retain(@Param("digest") String digest, @Param("content") byte[] content, @Param("time") LocalDateTime time);

    /** Cleaned digests can never be rehydrated, including through another identity or source. */
    @Select("SELECT COUNT(*) FROM research_strategy_artifact WHERE digest=#{digest} AND cleaned_at IS NOT NULL")
    int cleaned(@Param("digest") String digest);

    /** 从独立制品表原读，不依赖当前Python部署目录。 */
    @Select("SELECT content FROM research_strategy_artifact WHERE digest=#{digest}")
    com.exchange.platform.research.entity.StrategyArtifact content(@Param("digest") String digest);

    /** 检查结果只追加，登记失败也保留字段诊断。 */
    @Insert("INSERT INTO research_strategy_implementation_check(implementation_code,version,result_json,checked_at) "
        + "VALUES(#{code},#{version},#{result},#{time})")
    int recordCheck(@Param("code") String code, @Param("version") String version,
            @Param("result") String result, @Param("time") LocalDateTime time);

    /** 最近检查是有时间的观测，不改变登记时原检查。 */
    @Select("SELECT result_json FROM research_strategy_implementation_check WHERE implementation_code=#{code} "
        + "AND version=#{version} AND (JSON_UNQUOTE(JSON_EXTRACT(result_json,'$.digest'))=#{digest} "
        + "OR JSON_TYPE(JSON_EXTRACT(result_json,'$.digest'))='NULL') ORDER BY id DESC LIMIT 1")
    String latestCheck(@Param("code") String code, @Param("version") String version, @Param("digest") String digest);
}
