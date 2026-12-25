package com.exchange.platform.research.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

/** One stable logical event independent of transport requests and worker attempts. */
@Getter
@Setter
@TableName("research_strategy_event")
public class StrategyEvent {
    @TableId
    private String id;
    private String instanceId;
    private String eventType;
    private java.time.LocalDateTime logicalTime;
    private String triggerSource;
    private String status;
    private Integer attemptCount;
    private String currentAttemptId;
    private java.time.LocalDateTime createdAt;
    private java.time.LocalDateTime updatedAt;
}
