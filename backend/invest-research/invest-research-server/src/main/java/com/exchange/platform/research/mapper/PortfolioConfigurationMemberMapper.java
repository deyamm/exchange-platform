package com.exchange.platform.research.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.PortfolioConfigurationMember;

/** 配置成员仅插入和按冻结顺序读取，不提供覆盖历史操作。 */
public interface PortfolioConfigurationMemberMapper extends BaseMapper<PortfolioConfigurationMember> {
    /** 只读取P所属原记录。 */
    @Select("SELECT * FROM research_portfolio_configuration_member WHERE configuration_id=#{id} ORDER BY order_index")
    List<PortfolioConfigurationMember> members(@Param("id") String id);
}
