package com.exchange.platform.research.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.AccountSnapshotHead;

/** H快照所属表访问，业务事务由Service组织。 */
public interface AccountSnapshotHeadMapper extends BaseMapper<AccountSnapshotHead> {
    /** 账务写入者在同一账户事务内使受影响日及后续快照待复核。 */
    @org.apache.ibatis.annotations.Update("UPDATE research_account_snapshot_head SET invalidated_by=#{reason} "
        + "WHERE account_id=#{accountId} AND trade_date>=#{date}")
    int invalidateState(@org.apache.ibatis.annotations.Param("accountId") String accountId,
        @org.apache.ibatis.annotations.Param("date") java.time.LocalDate date,
        @org.apache.ibatis.annotations.Param("reason") String reason);
}
