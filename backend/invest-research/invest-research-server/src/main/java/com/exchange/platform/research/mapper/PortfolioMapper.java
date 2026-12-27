package com.exchange.platform.research.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.Portfolio;

/** 主档行锁与明确的可空字段替换，避免默认NOT_NULL策略阻止清空。 */
public interface PortfolioMapper extends StrategyArtifactGate, BaseMapper<Portfolio> {
    /** 日任务按身份游标分批，不无界加载主档或重复处理已完成归档组合。 */
    @Select("""
        SELECT p.* FROM research_portfolio p
        WHERE p.id > #{afterId} AND p.portfolio_type IN ('CUSTOM','STRATEGY') AND p.source='INDEPENDENT'
          AND (p.status='PUBLISHED' OR p.status='ARCHIVED' AND p.valuation_cutoff_date IS NOT NULL
            AND NOT EXISTS (SELECT 1 FROM research_portfolio_snapshot s
              WHERE s.portfolio_id=p.id AND s.current_slot=p.valuation_cutoff_date))
        ORDER BY p.id LIMIT 100
        """)
    java.util.List<Portfolio> valuationBatch(@Param("afterId") String afterId);

    /** 在本地事务中串行化同一主档的修改、复制及生命周期动作。 */
    @Select("SELECT * FROM research_portfolio WHERE id = #{id} FOR UPDATE")
    Portfolio lockById(@Param("id") String id);

    /** Gate holders never wait for a row held across a remote benchmark read. */
    @Select("SELECT * FROM research_portfolio WHERE id = #{id} FOR UPDATE NOWAIT")
    Portfolio lockNowait(@Param("id") String id);

    /** 显式替换全部基础字段并提升版本；业务编码和身份保持稳定。 */
    @Update("""
        UPDATE research_portfolio SET name=#{p.name}, description=#{p.description},
            asset_types=#{p.assetTypes}, benchmark_code=#{p.benchmarkCode},
            benchmark_name=#{p.benchmarkName}, status=#{p.status},
            fixed_asset_type=#{p.fixedAssetType}, archived_at=#{p.archivedAt},
            valuation_cutoff_date=#{p.valuationCutoffDate},
            version=version+1, updated_at=#{p.updatedAt}
        WHERE id=#{p.id} AND version=#{p.version}
        """)
    int replace(@Param("p") Portfolio portfolio);
}
