package com.exchange.platform.research.entity;

import lombok.Getter;
import lombok.Setter;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.TableId;

/** H日终快照所属持久事实；所有写入由账户锁和同一事务保护。 */
@Getter
@Setter
@TableName("research_account_snapshot_position")
public class AccountSnapshotPosition {
    @TableId
    private String id;
    private String snapshotId;
    private String assetCode;
    private String assetName;
    private java.math.BigDecimal quantity;
    private java.math.BigDecimal frozenQuantity;
    private java.math.BigDecimal averageCost;
    private java.math.BigDecimal price;
    private java.math.BigDecimal marketValue;
    private java.time.LocalDate sourceDate;
    private String valuationStatus;
    private String evidenceJson;
}
