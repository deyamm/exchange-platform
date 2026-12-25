-- S owns runtime facts. Existing publications and P/H ledgers are unchanged.
ALTER TABLE research_strategy ADD COLUMN activation_revision BIGINT NOT NULL DEFAULT 0;

CREATE TABLE research_strategy_instance (
    id VARCHAR(40) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    strategy_id VARCHAR(40) NOT NULL,
    version_id VARCHAR(40) NOT NULL,
    version VARCHAR(20) NOT NULL,
    environment VARCHAR(32) NOT NULL,
    execution_object_id VARCHAR(100) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    environment_attempt_id VARCHAR(100) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    arrangement_json JSON NOT NULL,
    status VARCHAR(16) NOT NULL,
    revision BIGINT NOT NULL DEFAULT 0,
    state_json MEDIUMTEXT NOT NULL,
    active_object_key CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
    active_event_id VARCHAR(40) NULL,
    schedule_date DATE NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    UNIQUE KEY uk_strategy_active_object (active_object_key),
    KEY idx_strategy_instance_scan (status, id),
    KEY idx_strategy_instance_version (version_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE research_strategy_event (
    id VARCHAR(40) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    instance_id VARCHAR(40) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    event_type VARCHAR(16) NOT NULL,
    logical_time DATETIME(6) NOT NULL,
    trigger_source VARCHAR(16) NOT NULL,
    status VARCHAR(16) NOT NULL,
    attempt_count INT NOT NULL DEFAULT 0,
    current_attempt_id VARCHAR(40) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    UNIQUE KEY uk_strategy_logical_event (instance_id, event_type, logical_time),
    KEY idx_strategy_event_work (status, updated_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE research_strategy_run (
    id VARCHAR(40) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    event_id VARCHAR(40) NOT NULL,
    attempt_no INT NOT NULL,
    lease_token VARCHAR(40) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    lease_until DATETIME(6) NOT NULL,
    status VARCHAR(16) NOT NULL,
    instance_revision BIGINT NOT NULL,
    identity_json MEDIUMTEXT NOT NULL,
    event_json JSON NOT NULL,
    investment_state_json MEDIUMTEXT NULL,
    prior_state_json MEDIUMTEXT NOT NULL,
    plan_json MEDIUMTEXT NULL,
    result_json MEDIUMTEXT NULL,
    diagnostic_json JSON NULL,
    started_at DATETIME(6) NOT NULL,
    finished_at DATETIME(6) NULL,
    UNIQUE KEY uk_strategy_run_attempt (event_id, attempt_no),
    KEY idx_strategy_run_lease (status, lease_until, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE research_strategy_decision (
    id VARCHAR(40) CHARACTER SET ascii COLLATE ascii_bin NOT NULL PRIMARY KEY,
    event_id VARCHAR(40) NOT NULL,
    run_id VARCHAR(40) NOT NULL,
    instance_id VARCHAR(40) NOT NULL,
    version_id VARCHAR(40) NOT NULL,
    status VARCHAR(16) NOT NULL,
    result_json MEDIUMTEXT NOT NULL,
    committed_at DATETIME(6) NOT NULL,
    UNIQUE KEY uk_strategy_event_decision (event_id),
    UNIQUE KEY uk_strategy_run_decision (run_id),
    KEY idx_strategy_decision_instance (instance_id, committed_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
