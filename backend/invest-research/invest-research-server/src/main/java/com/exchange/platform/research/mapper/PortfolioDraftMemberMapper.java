package com.exchange.platform.research.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.PortfolioDraftMember;

/** 当前组合草稿成员的有序读写。 */
@Mapper
public interface PortfolioDraftMemberMapper extends BaseMapper<PortfolioDraftMember> {
    @Select("SELECT * FROM research_portfolio_draft_member WHERE portfolio_id=#{portfolioId} ORDER BY order_index")
    List<PortfolioDraftMember> selectByPortfolio(@Param("portfolioId") String portfolioId);

    @Delete("DELETE FROM research_portfolio_draft_member WHERE portfolio_id=#{portfolioId}")
    int deleteByPortfolio(@Param("portfolioId") String portfolioId);
}
