package com.exchange.platform.research.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

/** Retained worker attempt, lease and original input/output evidence. */
@Getter
@Setter
@TableName("research_strategy_run")
public class StrategyRun {
    @TableId
    private String id;
    private String eventId;
    private Integer attemptNo;
    private String leaseToken;
    private java.time.LocalDateTime leaseUntil;
    private String status;
    private Long instanceRevision;
    private String identityJson;
    private String eventJson;
    private String investmentStateJson;
    private String priorStateJson;
    private String planJson;
    private String resultJson;
    private String diagnosticJson;
    private java.time.LocalDateTime startedAt;
    private java.time.LocalDateTime finishedAt;
}
