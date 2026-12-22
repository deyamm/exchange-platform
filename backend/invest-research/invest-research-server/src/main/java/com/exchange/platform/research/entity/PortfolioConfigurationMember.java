package com.exchange.platform.research.entity;

import java.math.BigDecimal;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

/** 与草稿隔离的冻结成员；创建后没有业务更新或删除入口。 */
@Getter
@Setter
@TableName("research_portfolio_configuration_member")
public class PortfolioConfigurationMember {
    @TableId
    private String id;
    private String configurationId;
    private String assetType;
    private String assetCode;
    private String assetName;
    private BigDecimal weightRatio;
    private Integer orderIndex;
}
