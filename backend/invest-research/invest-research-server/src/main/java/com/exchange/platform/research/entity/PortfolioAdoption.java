package com.exchange.platform.research.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

/** P adoption original: a decision is considered once, independently of S calculation success. */
@Getter
@Setter
@TableName("research_portfolio_adoption")
public class PortfolioAdoption {
    @TableId
    private String id;
    private String portfolioId;
    private String instanceId;
    private String decisionId;
    private String versionId;
    private String attemptId;
    private String adoptionStatus;
    private String reason;
    private String configurationId;
    private String stateId;
    private LocalDateTime submittedAt;
}
