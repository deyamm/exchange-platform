package com.exchange.platform.research.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** Immutable H actual-state reference, scoped to the original binding and S logical event. */
@Getter
@Setter
@TableName("research_daily_account_state")
public class DailyAccountState {
    @TableId private String id;
    private String accountId;
    private String bindingId;
    private String instanceId;
    private LocalDateTime logicalTime;
    private Long accountVersion;
    private Integer captureWindow;
    private String stateJson;
    private LocalDateTime capturedAt;
}
