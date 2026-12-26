-- B analysis facts are immutable; failed computations retain diagnostics without a success key.
CREATE TABLE research_backtest_analysis (
    id VARCHAR(40) NOT NULL PRIMARY KEY,
    task_id VARCHAR(40) NOT NULL,
    attempt_id VARCHAR(40) NOT NULL,
    account_id VARCHAR(40) NOT NULL,
    return_id VARCHAR(40) NOT NULL,
    success_attempt_key VARCHAR(40) NULL,
    calculation_version VARCHAR(32) NOT NULL,
    input_digest CHAR(64) NULL,
    status VARCHAR(16) NOT NULL,
    input_json JSON NULL,
    result_json JSON NULL,
    diagnostic VARCHAR(512) NULL,
    created_at DATETIME(6) NOT NULL,
    UNIQUE KEY uk_backtest_analysis_success (success_attempt_key),
    KEY idx_backtest_analysis_attempt (attempt_id, created_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='B-04/05 immutable original analysis, not an asset ledger';
