package com.exchange.platform.research.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.AccountEvent;

/** H所属表访问；事务与业务规则由Service负责。 */
public interface AccountEventMapper extends BaseMapper<AccountEvent> {
    /** 创建唯一冲突后的当前读，避免旧事务快照遗漏刚提交的初始事件。 */
    @org.apache.ibatis.annotations.Select("SELECT * FROM research_account_event WHERE account_id=#{id} AND event_id=#{event} FOR UPDATE")
    AccountEvent lockEvent(@org.apache.ibatis.annotations.Param("id") String id,
        @org.apache.ibatis.annotations.Param("event") String event);
}
