package com.exchange.platform.research.mapper;

import org.apache.ibatis.annotations.*;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.AssetAllocation;

/** 配置提交以数据库CAS保护；组合主档行锁负责与启停及首次创建串行。 */
public interface AssetAllocationMapper extends BaseMapper<AssetAllocation> {

    /** 显式更新JSON与审计时间，只有旧revision匹配才写入。 */
    @Update("UPDATE portfolio_asset_allocation SET configuration_json=#{a.configurationJson}, "
            + "resolved_scope_json=#{a.resolvedScopeJson}, revision=revision+1, "
            + "updated_at=CURRENT_TIMESTAMP(6), updated_by='system' "
            + "WHERE portfolio_id=#{a.portfolioId} AND revision=#{expected}")
    int replace(@Param("a") AssetAllocation allocation, @Param("expected") long expected);

    /** 所有配置保存均在远程读取完成后锁定本地主档，复核启停及编辑世代。 */
    @Select("SELECT revision FROM portfolio WHERE id=#{id} FOR UPDATE")
    Long lockPortfolio(@Param("id") long id);
}
