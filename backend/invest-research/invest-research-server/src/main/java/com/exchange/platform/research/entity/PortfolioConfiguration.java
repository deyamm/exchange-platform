package com.exchange.platform.research.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

/** 配置内容提交后不修改；只允许状态、结束时间和替换引用受守卫更新。 */
@Getter
@Setter
@TableName("research_portfolio_configuration")
public class PortfolioConfiguration {
    @TableId
    private String id;
    private String portfolioId;
    private Long sourceVersion;
    private String assetType;
    private LocalDateTime submittedAt;
    private LocalDate effectiveDate;
    private LocalDateTime effectiveAt;
    private String state;
    private LocalDateTime endedAt;
    private String replacedBy;
    private LocalDate activeSlot;
}
