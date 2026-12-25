package com.exchange.platform.research.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Getter;
import lombok.Setter;

/** H original adoption, configuration, plan and automatic confirmation; never an S ledger. */
@Getter
@Setter
@TableName("research_account_execution")
public class AccountExecution {
    @TableId private String id;
    private String accountId;
    private String decisionId;
    private String instanceId;
    private String versionId;
    private String attemptId;
    private String adoptionStatus;
    private String executionStatus;
    private Long revision;
    private java.time.LocalDate effectiveDate;
    private java.time.LocalDateTime decisionTime;
    private String configurationJson;
    private String planJson;
    private String resultJson;
    private String reason;
}
