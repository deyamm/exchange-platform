package com.exchange.platform.research.mapper;

import org.apache.ibatis.annotations.*;
import com.exchange.platform.research.entity.Portfolio;
import com.exchange.platform.research.entity.PortfolioBuildPreview;
import com.exchange.platform.research.entity.PortfolioConfigVersion;
import com.exchange.platform.research.entity.PortfolioTargetSnapshot;

/** 组合所属记录统一以主档锁提交；不可变记录仅提供INSERT和SELECT。 */
public interface PortfolioBuildMapper {

    /** 与主档写入串行；清会话缓存以保证锁后配置复核读取实际最新提交。 */
    @Select("SELECT * FROM portfolio WHERE id=#{id} FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    Portfolio lockPortfolio(long id);

    /** 服务端生成的预览ID不能跨组合读取。 */
    @Select("SELECT * FROM portfolio_build_preview WHERE id=#{previewId} AND portfolio_id=#{portfolioId}")
    PortfolioBuildPreview preview(@Param("portfolioId") long portfolioId, @Param("previewId") String previewId);

    /** 保存同次不可变预览，不更新当前引用。 */
    @Insert("INSERT INTO portfolio_build_preview(id,portfolio_id,master_revision,allocation_revision,"
            + "base_target_generation,master_json,allocation_json,scope_json,build_json,calculation_json,created_at,expires_at) "
            + "VALUES(#{id},#{portfolioId},#{masterRevision},#{allocationRevision},#{baseTargetGeneration},"
            + "#{masterJson},#{allocationJson},#{scopeJson},#{buildJson},#{calculationJson},#{createdAt},#{expiresAt})")
    int insertPreview(PortfolioBuildPreview value);

    /** 单预览唯一目标是业务幂等身份，不使用requestId替代。 */
    @Select("SELECT * FROM portfolio_target_snapshot WHERE preview_id=#{previewId} AND portfolio_id=#{portfolioId}")
    PortfolioTargetSnapshot confirmed(@Param("portfolioId") long portfolioId, @Param("previewId") String previewId);

    /** 新增资产配置版本及当次范围证据。 */
    @Insert("INSERT INTO portfolio_asset_config_version(portfolio_id,configuration_json,evidence_json) "
            + "VALUES(#{portfolioId},#{configurationJson},#{evidenceJson})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertAssetVersion(PortfolioConfigVersion value);

    /** 新增构建配置版本及算法/实际行业依据。 */
    @Insert("INSERT INTO portfolio_build_config_version(portfolio_id,configuration_json,evidence_json) "
            + "VALUES(#{portfolioId},#{configurationJson},#{evidenceJson})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertBuildVersion(PortfolioConfigVersion value);

    /** 新增完整目标快照，失败必须回滚同次版本。 */
    @Insert("INSERT INTO portfolio_target_snapshot(portfolio_id,preview_id,asset_config_version,"
            + "build_config_version,generation,master_json,calculation_json,confirmed_at) VALUES(#{portfolioId},"
            + "#{previewId},#{assetConfigVersion},#{buildConfigVersion},#{generation},#{masterJson},"
            + "#{calculationJson},#{confirmedAt})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertTarget(PortfolioTargetSnapshot value);

    /** 当前引用独立递增目标世代，不修改主档revision或可编辑配置CAS。 */
    @Update("UPDATE portfolio SET current_config_version=#{assetVersion},current_target_id=#{targetId},"
            + "target_generation=target_generation+1 WHERE id=#{id} AND target_generation=#{generation}")
    int advance(@Param("id") long id, @Param("generation") long generation,
            @Param("assetVersion") long assetVersion, @Param("targetId") long targetId);
}
