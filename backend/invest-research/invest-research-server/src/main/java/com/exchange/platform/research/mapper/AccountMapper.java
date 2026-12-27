package com.exchange.platform.research.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.Account;

/** H所属表访问；事务与业务规则由Service负责。 */
public interface AccountMapper extends BaseMapper<Account> {
    /** 单账户数据库行锁，串行化现金/预留/状态和份额提交。 */
    @org.apache.ibatis.annotations.Select("SELECT * FROM research_account WHERE id=#{id} FOR UPDATE")
    Account lockById(String id);

    /** S gate holders must reject a busy H account instead of waiting behind remote work. */
    @org.apache.ibatis.annotations.Select("SELECT * FROM research_account WHERE id=#{id} FOR UPDATE NOWAIT")
    Account lockAvailable(String id);

    /** 当前读用于创建唯一键冲突后安全读取先提交的原结果。 */
    @org.apache.ibatis.annotations.Select("SELECT * FROM research_account WHERE owner_id=#{owner} "
        + "AND account_type=#{type} AND create_event_id=#{event} FOR UPDATE")
    Account lockCreation(@org.apache.ibatis.annotations.Param("owner") String owner,
        @org.apache.ibatis.annotations.Param("type") String type,
        @org.apache.ibatis.annotations.Param("event") String event);

    @org.apache.ibatis.annotations.Select("SELECT COUNT(*) FROM research_daily_strategy_binding b LEFT JOIN research_strategy_instance i ON i.id=b.instance_id "
        + "WHERE b.active_account_key=#{id} AND (i.status='RUNNING' OR EXISTS (SELECT 1 FROM research_account_execution e "
        + "WHERE e.instance_id=b.instance_id AND e.execution_status IN ('PENDING_WINDOW','READY')))")
    int activeDailyStrategy(String id);

    /** 显式支持清除可选基准/说明，不受默认NOT_NULL字段策略影响。 */
    @org.apache.ibatis.annotations.Update("UPDATE research_account SET name=#{name}, description=#{description}, "
        + "benchmark_code=#{benchmarkCode}, benchmark_name=#{benchmarkName}, status=#{status}, management_mode=#{managementMode}, "
        + "cash=#{cash}, frozen=#{frozen}, shares=#{shares}, segment=#{segment}, valuation_kind=#{valuationKind}, "
        + "securities_date=#{securitiesDate}, securities_diagnostic=#{securitiesDiagnostic}, "
        + "version=#{version}, business_time=#{businessTime}, updated_at=#{updatedAt} WHERE id=#{id}")
    int replace(Account account);
}
