CREATE TABLE app_analysis_execution (
  id BIGINT NOT NULL AUTO_INCREMENT,
  execution_id CHAR(32) NOT NULL,
  result_type TINYINT NOT NULL,
  target_type VARCHAR(16) NOT NULL,
  schema_version SMALLINT NOT NULL,
  scope_params_json JSON NOT NULL,
  metric_params_json JSON NOT NULL,
  execution_params_json JSON NOT NULL,
  resolved_scope_json JSON NOT NULL,
  display_metadata_json JSON NOT NULL,
  result_payload_json JSON NOT NULL,
  result_count BIGINT NOT NULL,
  executed_at DATETIME(3) NOT NULL,
  created_at DATETIME(3) NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_analysis_execution_id (execution_id),
  KEY idx_analysis_execution_type_time (result_type, executed_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE app_analysis_snapshot (
  result_id VARCHAR(64) NOT NULL,
  execution_id CHAR(32) NOT NULL,
  schema_version SMALLINT NOT NULL,
  view_state_json JSON NOT NULL,
  view_state_hash CHAR(64) NOT NULL,
  created_at DATETIME(3) NOT NULL,
  PRIMARY KEY (result_id),
  UNIQUE KEY uk_analysis_snapshot_execution_view (execution_id, view_state_hash),
  KEY idx_analysis_snapshot_execution (execution_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
