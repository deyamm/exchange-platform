package com.exchange.platform.research.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.DailyAccountState;
import org.apache.ibatis.annotations.*;
import java.time.LocalDateTime;

/** Prepared state originals are never updated or reconstructed on GET. */
public interface DailyAccountStateMapper extends BaseMapper<DailyAccountState> {
    @Select("SELECT * FROM research_daily_account_state WHERE binding_id=#{binding} AND instance_id=#{instance} AND logical_time=#{time} AND account_version=#{revision} AND capture_window=#{window}")
    DailyAccountState find(@Param("binding") String binding, @Param("instance") String instance,
        @Param("time") LocalDateTime time, @Param("revision") long revision, @Param("window") int window);
}
