package com.exchange.platform.research.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

/** Immutable original S decision; adoption and asset facts belong to the environment. */
@Getter
@Setter
@TableName("research_strategy_decision")
public class StrategyDecision {
    @TableId
    private String id;
    private String eventId;
    private String runId;
    private String instanceId;
    private String versionId;
    private String status;
    private String resultJson;
    private java.time.LocalDateTime committedAt;
}
