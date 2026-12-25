package com.exchange.platform.research.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

/** Fixed environment binding and isolated cross-event state. */
@Getter
@Setter
@TableName("research_strategy_instance")
public class StrategyInstance {
    @TableId
    private String id;
    private String strategyId;
    private String versionId;
    private String version;
    private String environment;
    private String executionObjectId;
    private String environmentAttemptId;
    private String arrangementJson;
    private String status;
    private Long revision;
    private String stateJson;
    private String activeObjectKey;
    private String activeEventId;
    private java.time.LocalDate scheduleDate;
    private java.time.LocalDateTime scheduleNotBefore;
    private java.time.LocalDateTime createdAt;
    private java.time.LocalDateTime updatedAt;
}
