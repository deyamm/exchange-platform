package com.exchange.platform.research.entity;

import lombok.Getter;
import lombok.Setter;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.TableId;

/** H日终快照所属持久事实；所有写入由账户锁和同一事务保护。 */
@Getter
@Setter
@TableName("research_account_snapshot_request")
public class AccountSnapshotRequestRecord {
    @TableId
    private String id;
    private String accountId;
    private String eventId;
    private String payload;
    private String snapshotId;
}
