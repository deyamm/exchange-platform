-- Preserve saved V2 snapshots in app_result before removing the two redundant tables.
-- Unsaved executions are intentionally not migrated into saved history.
UPDATE app_result r
JOIN app_analysis_snapshot s ON s.result_id = r.result_id
JOIN app_analysis_execution e ON e.execution_id = s.execution_id
SET r.result_summary_json = JSON_OBJECT(
    'schemaVersion', 3,
    'resultId', r.result_id,
    'savedAt', DATE_FORMAT(s.created_at, '%Y-%m-%dT%H:%i:%s.%f'),
    'executedAt', DATE_FORMAT(e.executed_at, '%Y-%m-%dT%H:%i:%s.%f'),
    'trust', 'VERIFIED',
    'request', JSON_MERGE_PATCH(e.scope_params_json, e.metric_params_json, e.execution_params_json),
    'viewState', s.view_state_json,
    'execution', JSON_OBJECT(
        'schemaVersion', 3, 'executionId', e.execution_id, 'executedAt', DATE_FORMAT(e.executed_at, '%Y-%m-%dT%H:%i:%s.%f'),
        'trust', 'VERIFIED',
        'request', JSON_MERGE_PATCH(e.scope_params_json, e.metric_params_json, e.execution_params_json),
        'displayMetadata', e.display_metadata_json, 'resolvedScope', e.resolved_scope_json
    ),
    'result', IF(r.result_type = 4, e.result_payload_json,
        JSON_OBJECT('rows', e.result_payload_json, 'total', e.result_count))
), r.related_object_type = 'ANALYSIS_SNAPSHOT_V3'
WHERE r.related_object_type = 'ANALYSIS_SNAPSHOT_V2';

DROP TABLE app_analysis_snapshot;
DROP TABLE app_analysis_execution;

-- Keep recent-history selection on a small indexed timestamp rather than sorting large JSON payloads.
ALTER TABLE app_result
    ADD COLUMN executed_at DATETIME(3) NULL COMMENT '分析执行时间，保存结果时一并写入',
    ADD INDEX idx_app_result_type_execution (result_type, executed_at, id);

UPDATE app_result
SET executed_at = CASE
    WHEN JSON_TYPE(JSON_EXTRACT(result_summary_json, '$.executedAt')) = 'STRING'
        THEN CAST(REPLACE(JSON_UNQUOTE(JSON_EXTRACT(result_summary_json, '$.executedAt')), 'T', ' ') AS DATETIME(3))
    ELSE created_at
END
WHERE related_object_type IN ('ANALYSIS_SNAPSHOT_V3', 'SCREENING_SNAPSHOT', 'RANKING_SNAPSHOT', 'COMPARISON_SNAPSHOT');
