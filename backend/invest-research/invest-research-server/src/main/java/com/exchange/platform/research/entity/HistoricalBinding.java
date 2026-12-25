package com.exchange.platform.research.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Getter;
import lombok.Setter;

/** H owns a permanent strategy binding and the trusted attempt clock. */
@Getter
@Setter
@TableName("research_historical_binding")
public class HistoricalBinding {
    @TableId private String accountId;
    private String taskId;
    private String attemptId;
    private String strategyId;
    private String versionId;
    private String version;
    private String arrangementJson;
    private String instanceId;
    private Boolean active;
    private java.time.LocalDateTime logicalTime;
    private Long revision;
    private Long accountVersion;
    private String stateJson;
}
