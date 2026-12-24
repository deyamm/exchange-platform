package com.exchange.platform.research.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.StrategyDraft;

/** Single mutable draft row per strategy, guarded by expected revision. */
public interface StrategyDraftMapper extends BaseMapper<StrategyDraft> {
    /** Reads the draft revision under the enclosing identity lock. */
    @Select("SELECT revision FROM research_strategy_draft WHERE strategy_id=#{id}")
    Long revision(@Param("id") String id);

    /** Replaces the raw draft only when the caller supplied the current revision. */
    @Update("UPDATE research_strategy_draft SET revision=revision+1,draft_json=#{draft},validation_json=#{validation},references_json=#{references},updated_at=#{time} WHERE strategy_id=#{id} AND revision=#{expected}")
    int updateDraft(@Param("id") String id, @Param("expected") long expected, @Param("draft") String draft,
            @Param("validation") String validation, @Param("references") String references, @Param("time") java.time.LocalDateTime time);
}
