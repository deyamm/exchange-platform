-- B owns immutable configuration and durable references; there are no execution attempts in G1.
CREATE TABLE research_backtest_task (
    id VARCHAR(40) NOT NULL PRIMARY KEY COMMENT 'Server-owned B task identity',
    request_key VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'Creation idempotency identity',
    request_json JSON NOT NULL COMMENT 'Exact accepted business input',
    strategy_id VARCHAR(40) NOT NULL,
    version_id VARCHAR(40) NOT NULL,
    status VARCHAR(24) NOT NULL COMMENT 'CONFIGURED does not mean execution ready',
    plan_json JSON NOT NULL COMMENT 'Immutable strategy closure, calendar, rules and environment',
    observation_json JSON NOT NULL COMMENT 'Creation-time observations only',
    created_at DATETIME(6) NOT NULL,
    UNIQUE KEY uk_backtest_request (request_key),
    KEY idx_backtest_created (created_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='B-01 immutable historical task plans';

CREATE TABLE research_backtest_artifact_reference (
    task_id VARCHAR(40) NOT NULL,
    version_id VARCHAR(40) NOT NULL COMMENT 'Exact root or transitive strategy version',
    digest CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    PRIMARY KEY (task_id, version_id, digest),
    KEY idx_backtest_digest (digest, task_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='Gate-fenced durable pending/retryable B references';
