package com.exchange.platform.analytics.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.exchange.platform.analytics.entity.AppResult;
import com.exchange.platform.analytics.api.enums.ResultType;

public interface AppResultMapper extends BaseMapper<AppResult> {
    /** Only ten summaries cross the database boundary; complete result matrices stay in storage. */
    @Select("""
        SELECT r.result_id, r.created_at, r.executed_at, r.id,
          JSON_OBJECT(
            'executedAt', JSON_EXTRACT(r.result_summary_json, '$.executedAt'),
            'request', JSON_EXTRACT(r.result_summary_json, '$.request'),
            'displayMetadata', JSON_EXTRACT(r.result_summary_json, '$.execution.displayMetadata'),
            'scopeCount', JSON_EXTRACT(r.result_summary_json, '$.execution.resolvedScope.count'),
            'resultCount', CAST(COALESCE(JSON_EXTRACT(r.result_summary_json, '$.result.total'),
                JSON_LENGTH(JSON_EXTRACT(r.result_summary_json, '$.result.targets')),
                JSON_LENGTH(JSON_EXTRACT(r.result_summary_json, '$.result.rows')), 0) AS UNSIGNED)
          ) AS result_summary_json
        FROM (
          SELECT id, executed_at
          FROM app_result
          WHERE result_type = #{type}
            AND related_object_type IN ('ANALYSIS_SNAPSHOT_V3', 'SCREENING_SNAPSHOT', 'RANKING_SNAPSHOT', 'COMPARISON_SNAPSHOT')
          ORDER BY executed_at DESC, id DESC
          LIMIT 10
        ) recent
        JOIN app_result r ON r.id = recent.id
        """)
    List<AppResult> selectRecentAnalysis(@Param("type") ResultType type);
}
