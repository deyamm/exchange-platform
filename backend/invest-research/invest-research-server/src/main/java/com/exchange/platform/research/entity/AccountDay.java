package com.exchange.platform.research.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** 账户日常估值依据，由账户锁和本地事务保护。 */
@Getter
@Setter
@TableName("research_account_day")
public class AccountDay {
    @TableId
    private String id;
    private String accountId;
    private LocalDate tradeDate;
    private LocalDateTime cutoffAt;
    private String basisJson;
    private String status;
    private Integer attempts;
    private String diagnostic;
    private String snapshotId;
    private String resultJson;
    private LocalDateTime completedAt;
}
