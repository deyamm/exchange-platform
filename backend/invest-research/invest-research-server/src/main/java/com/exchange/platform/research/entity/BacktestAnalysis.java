package com.exchange.platform.research.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** B owns immutable original analysis and diagnostics; H remains the only ledger. */
@Getter
@Setter
@TableName("research_backtest_analysis")
public class BacktestAnalysis {
    @TableId
    private String id;
    private String taskId;
    private String attemptId;
    private String accountId;
    private String returnId;
    private String successAttemptKey;
    private String calculationVersion;
    private String inputDigest;
    private String status;
    private String inputJson;
    private String resultJson;
    private String diagnostic;
    private LocalDateTime createdAt;
}
