package com.exchange.platform.research.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

/** B task facts have no update/delete application entry in G1. */
@Getter
@Setter
@TableName("research_backtest_task")
public class BacktestTask {
    @TableId
    private String id;
    private String requestKey;
    private String requestJson;
    private String strategyId;
    private String versionId;
    private String status;
    private String planJson;
    private String observationJson;
    private LocalDateTime createdAt;
}
