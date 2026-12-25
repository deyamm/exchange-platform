-- D4/G4: existing daily accounts and V1~V14 are unchanged.
CREATE TABLE research_historical_binding (
    account_id VARCHAR(64) PRIMARY KEY,
    task_id VARCHAR(64) NOT NULL,
    attempt_id VARCHAR(64) NOT NULL,
    strategy_id VARCHAR(64) NOT NULL,
    version_id VARCHAR(64) NOT NULL,
    version VARCHAR(32) NOT NULL,
    arrangement_json TEXT NOT NULL,
    instance_id VARCHAR(64) NULL,
    active BOOLEAN NOT NULL,
    logical_time DATETIME(3) NOT NULL COMMENT 'Asia/Shanghai trusted logical time',
    revision BIGINT NOT NULL,
    account_version BIGINT NOT NULL,
    state_json MEDIUMTEXT NOT NULL,
    UNIQUE KEY uk_h_binding_attempt (task_id, attempt_id),
    UNIQUE KEY uk_h_binding_instance (instance_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE research_account_execution (
    id VARCHAR(64) PRIMARY KEY,
    account_id VARCHAR(64) NOT NULL,
    decision_id VARCHAR(64) NOT NULL,
    instance_id VARCHAR(64) NOT NULL,
    version_id VARCHAR(64) NOT NULL,
    attempt_id VARCHAR(64) NOT NULL,
    adoption_status VARCHAR(16) NOT NULL,
    execution_status VARCHAR(32) NOT NULL,
    revision BIGINT NOT NULL,
    effective_date DATE NULL,
    decision_time DATETIME(3) NOT NULL COMMENT 'original S logical time, Asia/Shanghai',
    configuration_json MEDIUMTEXT NULL,
    plan_json MEDIUMTEXT NULL,
    result_json MEDIUMTEXT NULL,
    reason VARCHAR(1000) NULL,
    UNIQUE KEY uk_h_execution_decision (decision_id),
    KEY idx_h_execution_due (account_id, execution_status, effective_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
