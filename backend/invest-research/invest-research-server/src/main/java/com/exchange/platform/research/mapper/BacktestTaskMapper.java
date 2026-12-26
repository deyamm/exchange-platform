package com.exchange.platform.research.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.research.entity.BacktestTask;
import org.apache.ibatis.annotations.*;

/** All reference creation is serialized with S cleanup via StrategyArtifactGate. */
public interface BacktestTaskMapper extends BaseMapper<BacktestTask>, StrategyArtifactGate {
    /** Exact case-sensitive business creation identity. */
    @Select("SELECT * FROM research_backtest_task WHERE request_key=#{key}")
    BacktestTask byRequest(String key);

    /** Insert one pending/retryable task reference within the gate transaction. */
    @Insert("INSERT INTO research_backtest_artifact_reference(task_id,version_id,digest) VALUES(#{task},#{version},#{digest})")
    int reference(@Param("task") String task, @Param("version") String version, @Param("digest") String digest);
}
