package com.exchange.platform.research.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** H retains every replacement; only activeAccountKey grants current ownership. */
@Getter
@Setter
@TableName("research_daily_strategy_binding")
public class DailyStrategyBinding {
    @TableId private String id;
    private String accountId;
    private String activeAccountKey;
    private String previousBindingId;
    private String strategyId;
    private String versionId;
    private String version;
    private String arrangementJson;
    private String confirmationMode;
    private String instanceId;
    private LocalDateTime createdAt;
    private LocalDateTime endedAt;
}
