package com.exchange.platform.research.mapper;

import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.PortfolioConfiguration;

/** 所有写入方先锁同一主档；日期占用唯一键为数据库最终守卫。 */
public interface PortfolioConfigurationMapper extends BaseMapper<PortfolioConfiguration> {
    /** 按生效顺序读取全部历史，旧内容及已结束状态保留。 */
    @Select("SELECT * FROM research_portfolio_configuration WHERE portfolio_id=#{id} ORDER BY effective_date, source_version, id")
    List<PortfolioConfiguration> history(@Param("id") String id);

    /** 仅结束尚未到达切换点的有效记录；不能更改原配置内容。 */
    @Update("""
        UPDATE research_portfolio_configuration SET state=#{state}, ended_at=#{at},
            replaced_by=#{replacedBy}, active_slot=NULL
        WHERE id=#{id} AND state='ACCEPTED' AND effective_at > #{at}
        """)
    int endPending(@Param("id") String id, @Param("state") String state,
        @Param("at") LocalDateTime at, @Param("replacedBy") String replacedBy);
}
