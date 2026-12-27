-- H-owned current binding, immutable replacement history and prepared actual states.
ALTER TABLE research_account DROP CHECK ck_account_kind;
ALTER TABLE research_account ADD CONSTRAINT ck_account_kind CHECK (
    (account_type='DAILY' AND management_mode IN ('CUSTOM','STRATEGY') AND task_id IS NULL AND attempt_id IS NULL)
    OR (account_type='HISTORICAL' AND management_mode='STRATEGY' AND task_id IS NOT NULL AND attempt_id IS NOT NULL)
);
CREATE TABLE research_daily_strategy_binding (
    id VARCHAR(64) PRIMARY KEY,
    account_id VARCHAR(64) NOT NULL,
    active_account_key VARCHAR(64) NULL,
    previous_binding_id VARCHAR(64) NULL,
    strategy_id VARCHAR(64) NOT NULL,
    version_id VARCHAR(64) NOT NULL,
    version VARCHAR(32) NOT NULL,
    arrangement_json TEXT NOT NULL,
    confirmation_mode VARCHAR(16) NOT NULL,
    instance_id VARCHAR(64) NULL,
    created_at DATETIME(3) NOT NULL,
    ended_at DATETIME(3) NULL,
    UNIQUE KEY uk_daily_binding_active (active_account_key),
    UNIQUE KEY uk_daily_binding_instance (instance_id),
    KEY idx_daily_binding_history (account_id, created_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE research_daily_account_state (
    id VARCHAR(64) PRIMARY KEY,
    account_id VARCHAR(64) NOT NULL,
    binding_id VARCHAR(64) NOT NULL,
    instance_id VARCHAR(64) NOT NULL,
    logical_time DATETIME(3) NOT NULL COMMENT 'Asia/Shanghai S logical time',
    account_version BIGINT NOT NULL,
    capture_window TINYINT NOT NULL COMMENT '0 before 09:15, 1 intraday, 2 after close',
    state_json MEDIUMTEXT NOT NULL,
    captured_at DATETIME(3) NOT NULL COMMENT 'Asia/Shanghai trusted wall time',
    UNIQUE KEY uk_daily_state_scope (binding_id, instance_id, logical_time, account_version, capture_window)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
