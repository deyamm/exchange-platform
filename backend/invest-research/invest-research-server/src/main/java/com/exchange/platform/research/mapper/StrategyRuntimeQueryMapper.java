package com.exchange.platform.research.mapper;

import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.SelectProvider;
import com.exchange.platform.research.api.request.StrategyRuntimeQuery;
import com.exchange.platform.research.api.response.StrategyRuntimeRow;

/** S-owned, bounded read projections; all identifiers come from the provider's fixed whitelist. */
public interface StrategyRuntimeQueryMapper {
    /** Counts matching facts without loading large JSON columns. */
    @SelectProvider(type = StrategyRuntimeQuerySql.class, method = "count")
    long count(@Param("kind") String kind, @Param("query") StrategyRuntimeQuery query);

    /** Stable descending timestamp/id pagination in the same read transaction as count. */
    @SelectProvider(type = StrategyRuntimeQuerySql.class, method = "page")
    List<StrategyRuntimeRow> page(@Param("kind") String kind, @Param("query") StrategyRuntimeQuery query);

    /** Reads one small original identity without any executable-version check. */
    @SelectProvider(type = StrategyRuntimeQuerySql.class, method = "one")
    StrategyRuntimeRow one(@Param("kind") String kind, @Param("id") String id);

    /** Groups database facts; no in-memory scan of attempts or result payloads. */
    @SelectProvider(type = StrategyRuntimeQuerySql.class, method = "counts")
    List<Map<String, Object>> counts(@Param("kind") String kind, @Param("query") StrategyRuntimeQuery query);
}
