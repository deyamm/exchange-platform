package com.exchange.platform.research.entity;

import java.time.LocalDateTime;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

/** Immutable B receipt; S worker attempts and H transactions retain their independent identities. */
@Getter
@Setter
@TableName("research_backtest_event")
public class BacktestEvent {
    @TableId
    private String id;
    private String attemptId;
    private Integer sequenceNo;
    private LocalDateTime logicalTime;
    private String phase;
    private String status;
    private String evidenceJson;
    private LocalDateTime createdAt;
}
