-- B owns attempt control and immutable boundary receipts. H/S continue to own their facts.
CREATE TABLE research_backtest_attempt (
    id VARCHAR(40) NOT NULL PRIMARY KEY,
    task_id VARCHAR(40) NOT NULL,
    request_key VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    previous_attempt_id VARCHAR(40) NULL,
    attempt_no INT NOT NULL,
    status VARCHAR(24) NOT NULL,
    active_task_key VARCHAR(40) NULL COMMENT 'Unique until H/S termination is confirmed',
    worker_token VARCHAR(40) NULL,
    lease_until DATETIME(6) NULL,
    completed_days INT NOT NULL DEFAULT 0,
    total_days INT NOT NULL,
    logical_time DATETIME(6) NOT NULL,
    phase VARCHAR(32) NOT NULL,
    account_id VARCHAR(40) NULL,
    instance_id VARCHAR(40) NULL,
    current_event_id VARCHAR(40) NULL,
    outcome VARCHAR(24) NULL,
    diagnostic_json JSON NOT NULL,
    return_id VARCHAR(40) NULL COMMENT 'Original H diagnostic return, never B formal performance',
    created_at DATETIME(6) NOT NULL,
    finished_at DATETIME(6) NULL,
    UNIQUE KEY uk_backtest_attempt_request (task_id, request_key),
    UNIQUE KEY uk_backtest_attempt_no (task_id, attempt_no),
    UNIQUE KEY uk_backtest_active_task (active_task_key),
    KEY idx_backtest_attempt_work (status, lease_until, created_at),
    KEY idx_backtest_attempt_task (task_id, attempt_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='B durable attempts; retry always starts from scratch';

CREATE TABLE research_backtest_event (
    id VARCHAR(40) NOT NULL PRIMARY KEY,
    attempt_id VARCHAR(40) NOT NULL,
    sequence_no INT NOT NULL,
    logical_time DATETIME(6) NOT NULL,
    phase VARCHAR(32) NOT NULL,
    status VARCHAR(24) NOT NULL,
    evidence_json JSON NOT NULL,
    created_at DATETIME(6) NOT NULL,
    UNIQUE KEY uk_backtest_event_sequence (attempt_id, sequence_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='B original event receipts and owned S/H references';
