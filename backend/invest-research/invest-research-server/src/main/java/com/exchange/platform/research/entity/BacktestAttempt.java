package com.exchange.platform.research.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

/** B control state; original H/S state is referenced rather than copied into a second ledger. */
@Getter
@Setter
@TableName("research_backtest_attempt")
public class BacktestAttempt {
    @TableId
    private String id;
    private String taskId;
    private String requestKey;
    private String previousAttemptId;
    private Integer attemptNo;
    private String status;
    private String activeTaskKey;
    private String workerToken;
    private LocalDateTime leaseUntil;
    private Integer completedDays;
    private Integer totalDays;
    private LocalDateTime logicalTime;
    private String phase;
    private String accountId;
    private String instanceId;
    private String currentEventId;
    private String outcome;
    private String diagnosticJson;
    private String returnId;
    private LocalDateTime createdAt;
    private LocalDateTime finishedAt;
}
