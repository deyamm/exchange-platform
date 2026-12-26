package com.exchange.platform.research.mapper;

import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;

/** S local writes acquire this row before identity/template/instance/H locks. No remote work holds it. */
public interface StrategyArtifactGate {
    /** A current locking read also clears MyBatis session reads made before waiting. */
    @Select("SELECT id FROM research_strategy_artifact_gate WHERE id=1 FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    int lockArtifactGate();
}
