package com.exchange.platform.research.entity;

import java.math.BigDecimal;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

/** P-02拥有的草稿成分；不表示已生效配置或账户持仓。 */
@Getter
@Setter
@TableName("research_portfolio_draft_member")
public class PortfolioDraftMember {
    @TableId
    private String id;
    private String portfolioId;
    private String assetType;
    private String assetCode;
    private String assetName;
    private BigDecimal weightRatio;
    private Integer orderIndex;
}
