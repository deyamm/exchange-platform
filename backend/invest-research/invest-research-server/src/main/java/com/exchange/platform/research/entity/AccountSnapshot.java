package com.exchange.platform.research.entity;

import lombok.Getter;
import lombok.Setter;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.TableId;

/** H日终快照所属持久事实；所有写入由账户锁和同一事务保护。 */
@Getter
@Setter
@TableName("research_account_snapshot")
public class AccountSnapshot {
    @TableId
    private String id;
    private String accountId;
    private java.time.LocalDate tradeDate;
    private Integer revision;
    private String previousId;
    private String reason;
    private Long accountVersion;
    private java.math.BigDecimal cash;
    private java.math.BigDecimal frozen;
    private java.math.BigDecimal marketValue;
    private java.math.BigDecimal totalAssets;
    private String basisJson;
    private java.time.LocalDateTime formedAt;
}
