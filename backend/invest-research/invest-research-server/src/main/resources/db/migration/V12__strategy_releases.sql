-- S owns immutable published configuration; diagnostics remain separate observations.
CREATE TABLE research_strategy_version (
  id VARCHAR(40) NOT NULL PRIMARY KEY,
  strategy_id VARCHAR(40) NOT NULL,
  version VARCHAR(20) NOT NULL,
  draft_revision BIGINT NOT NULL,
  snapshot_json JSON NOT NULL,
  created_at DATETIME(6) NOT NULL,
  UNIQUE KEY uk_strategy_version (strategy_id, version),
  KEY idx_strategy_version_created (strategy_id, created_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE research_strategy_dependency (
  parent_id VARCHAR(40) NOT NULL,
  child_id VARCHAR(40) NOT NULL,
  direct_reference BOOLEAN NOT NULL,
  PRIMARY KEY(parent_id, child_id),
  KEY idx_strategy_dependency_child (child_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
