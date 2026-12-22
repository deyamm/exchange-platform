package com.exchange.platform.research.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.PortfolioValuationAttempt;

/** 原尝试只追加，查询失败原因不会读取市场或触发补算。 */
public interface PortfolioValuationAttemptMapper extends BaseMapper<PortfolioValuationAttempt> {
    /** 同毫秒按业务ID稳定排序。 */
    @Select("SELECT * FROM research_portfolio_valuation_attempt WHERE portfolio_id=#{id} ORDER BY finished_at DESC,id DESC LIMIT 1")
    PortfolioValuationAttempt latest(@Param("id") String id);
}
