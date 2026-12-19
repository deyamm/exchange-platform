package com.exchange.platform.research.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.Portfolio;

/**
 * 主档数据访问入口，属性更新和启停均由数据库条件更新保护并发。
 */
public interface PortfolioMapper extends BaseMapper<Portfolio> {

    /**
     * 显式赋值以允许清空可选字段；主档属性更新与启停共用 CAS，避免相互覆盖。
     */
    @Update("UPDATE portfolio SET portfolio_name=#{p.portfolioName}, description=#{p.description}, "
            + "investment_objective=#{p.investmentObjective}, benchmark_code=#{p.benchmarkCode}, "
            + "benchmark_name=#{p.benchmarkName}, revision=revision+1, updated_at=CURRENT_TIMESTAMP(6), "
            + "updated_by='system' WHERE id=#{p.id} AND revision=#{p.revision}")
    int updateDetails(@Param("p") Portfolio portfolio);

    /**
     * 仅在 revision 仍匹配时启停并递增并发控制号，返回实际更新行数。
     */
    @Update("UPDATE portfolio SET status=#{status}, revision=revision+1, updated_at=CURRENT_TIMESTAMP(6), "
            + "updated_by='system' WHERE id=#{id} AND revision=#{revision}")
    int updateStatus(@Param("id") long id, @Param("status") String status, @Param("revision") long revision);
}
