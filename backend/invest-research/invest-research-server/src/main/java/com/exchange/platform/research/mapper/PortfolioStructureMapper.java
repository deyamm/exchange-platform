package com.exchange.platform.research.mapper;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import com.exchange.platform.research.entity.PortfolioConfiguration;
import com.exchange.platform.research.entity.PortfolioSnapshot;

/** P-05专属只读投影，不修改P-03/P-04原Mapper及写入规则。 */
public interface PortfolioStructureMapper {
    /** 按受信时点取已接受配置，忽略替换/撤销的未生效记录。 */
    @Select("""
        SELECT * FROM research_portfolio_configuration
        WHERE portfolio_id=#{id} AND state='ACCEPTED' AND effective_at<=#{at}
        ORDER BY effective_at DESC,source_version DESC,id DESC LIMIT 1
        """)
    PortfolioConfiguration effective(@Param("id") String id, @Param("at") LocalDateTime at);

    /** 仅返回原日期当前有效修订，失效/缺日由调用方明确披露。 */
    @Select("""
        SELECT * FROM research_portfolio_snapshot
        WHERE portfolio_id=#{id} AND current_slot BETWEEN #{start} AND #{end}
        ORDER BY trade_date,id LIMIT 367
        """)
    List<PortfolioSnapshot> observations(@Param("id") String id,
        @Param("start") LocalDate start, @Param("end") LocalDate end);
}
