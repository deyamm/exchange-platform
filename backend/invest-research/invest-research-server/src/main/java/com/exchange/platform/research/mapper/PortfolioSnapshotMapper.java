package com.exchange.platform.research.mapper;

import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.PortfolioSnapshot;

/** 快照并发写入先锁主档，数据库唯一键为最终守卫。 */
public interface PortfolioSnapshotMapper extends BaseMapper<PortfolioSnapshot> {
    /** 最近有效结果，不返回失效的后继。 */
    @Select("SELECT * FROM research_portfolio_snapshot WHERE portfolio_id=#{id} AND current_slot IS NOT NULL ORDER BY trade_date DESC LIMIT 1")
    PortfolioSnapshot latest(@Param("id") String id);

    /** 指定日期的当前有效修订。 */
    @Select("SELECT * FROM research_portfolio_snapshot WHERE portfolio_id=#{id} AND current_slot=#{date}")
    PortfolioSnapshot current(@Param("id") String id, @Param("date") LocalDate date);

    /** 指定日期所有原修订都计入新修订编号。 */
    @Select("SELECT COALESCE(MAX(revision),0)+1 FROM research_portfolio_snapshot WHERE portfolio_id=#{id} AND trade_date=#{date}")
    int nextRevision(@Param("id") String id, @Param("date") LocalDate date);

    /** 只更新有效链状态，原计算/依据及其引用保持不变。 */
    @Update("UPDATE research_portfolio_snapshot SET current_slot=NULL, invalidated_by=#{replacement} WHERE portfolio_id=#{id} AND current_slot>=#{date}")
    int invalidateFrom(@Param("id") String id, @Param("date") LocalDate date,
        @Param("replacement") String replacement);

    /** 有界历史包括失效记录，稳定按日期/修订倒序。 */
    @Select("SELECT * FROM research_portfolio_snapshot WHERE portfolio_id=#{id} ORDER BY trade_date DESC,revision DESC LIMIT #{limit} OFFSET #{offset}")
    List<PortfolioSnapshot> history(@Param("id") String id, @Param("offset") long offset, @Param("limit") int limit);

    /** 历史页总数包含保留的原依据。 */
    @Select("SELECT COUNT(*) FROM research_portfolio_snapshot WHERE portfolio_id=#{id}")
    long countHistory(@Param("id") String id);
}
