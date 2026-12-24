package com.exchange.platform.research.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

/** Immutable S publication; no update or delete business entry exists. */
@Getter
@Setter
@TableName("research_strategy_version")
public class StrategyVersion {
    @TableId
    private String id;
    private String strategyId;
    private String version;
    private Long draftRevision;
    private String snapshotJson;
    private LocalDateTime createdAt;
}
