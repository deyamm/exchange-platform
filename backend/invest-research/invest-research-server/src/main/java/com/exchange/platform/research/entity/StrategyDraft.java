package com.exchange.platform.research.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

/** Mutable draft with a monotonically increasing revision and preserved raw values. */
@Getter
@Setter
@TableName("research_strategy_draft")
public class StrategyDraft {
    @TableId
    private String strategyId;
    private Long revision;
    private String draftJson;
    private String validationJson;
    private String referencesJson;
    private LocalDateTime updatedAt;

}
