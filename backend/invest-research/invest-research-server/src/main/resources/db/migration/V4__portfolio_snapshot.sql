-- P理论原快照只追加。current_slot仅表达当前有效链，历史修订不覆盖原输入/输出。
CREATE TABLE research_portfolio_snapshot (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    portfolio_id VARCHAR(64) NOT NULL,
    trade_date DATE NOT NULL,
    revision INT NOT NULL,
    current_slot DATE NULL,
    configuration_id VARCHAR(64) NOT NULL,
    previous_snapshot_id VARCHAR(64) NULL,
    revises_snapshot_id VARCHAR(64) NULL,
    invalidated_by VARCHAR(64) NULL,
    revision_reason VARCHAR(500) NULL,
    net_value DECIMAL(38,18) NOT NULL,
    daily_return DECIMAL(38,18) NOT NULL,
    input_json LONGTEXT NOT NULL,
    result_json LONGTEXT NOT NULL,
    created_at DATETIME(3) NOT NULL,
    UNIQUE KEY uk_portfolio_snapshot_revision (portfolio_id, trade_date, revision),
    UNIQUE KEY uk_portfolio_snapshot_current (portfolio_id, current_slot),
    KEY idx_portfolio_snapshot_history (portfolio_id, trade_date, revision)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 执行尝试与成功快照分离，失败保留诊断，不产生成功净值。
CREATE TABLE research_portfolio_valuation_attempt (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    portfolio_id VARCHAR(64) NOT NULL,
    through_date DATE NOT NULL,
    started_at DATETIME(3) NOT NULL,
    finished_at DATETIME(3) NOT NULL,
    calculated_days INT NOT NULL,
    complete BOOLEAN NOT NULL,
    diagnostic VARCHAR(2000) NULL,
    KEY idx_portfolio_valuation_attempt (portfolio_id, finished_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
