-- H G2证券账务；V1~V5保持不可变。所有账户内写入使用research_account行锁。
ALTER TABLE research_account ADD COLUMN securities_date DATE NULL;
ALTER TABLE research_account ADD COLUMN securities_diagnostic VARCHAR(1000) NULL;
CREATE TABLE research_account_position (
    id VARCHAR(64) PRIMARY KEY,
    account_id VARCHAR(64) NOT NULL,
    asset_code VARCHAR(64) NOT NULL,
    asset_name VARCHAR(200) NOT NULL,
    quantity DECIMAL(38,18) NOT NULL,
    frozen_quantity DECIMAL(38,18) NOT NULL,
    average_cost DECIMAL(38,18) NOT NULL,
    realized_pnl DECIMAL(18,2) NOT NULL,
    fees DECIMAL(18,2) NOT NULL,
    UNIQUE KEY uk_h_position (account_id, asset_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE research_account_order (
    id VARCHAR(64) PRIMARY KEY,
    account_id VARCHAR(64) NOT NULL,
    event_id VARCHAR(64) NOT NULL,
    payload TEXT NOT NULL,
    asset_code VARCHAR(64) NOT NULL,
    asset_name VARCHAR(200) NOT NULL,
    side VARCHAR(8) NOT NULL,
    quantity DECIMAL(38,18) NOT NULL,
    status VARCHAR(16) NOT NULL,
    effective_date DATE NOT NULL,
    reserved_cash DECIMAL(18,2) NOT NULL,
    fee DECIMAL(18,2) NOT NULL,
    reference_price DECIMAL(38,18) NOT NULL,
    preview_json LONGTEXT NOT NULL,
    result_json LONGTEXT NULL,
    diagnostic VARCHAR(1000) NULL,
    submitted_at DATETIME(3) NOT NULL,
    processed_at DATETIME(3) NULL,
    UNIQUE KEY uk_h_order_event (account_id, event_id),
    KEY idx_h_order_due (account_id, status, effective_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE research_account_action (
    id VARCHAR(64) PRIMARY KEY,
    account_id VARCHAR(64) NOT NULL,
    asset_code VARCHAR(64) NOT NULL,
    source_key VARCHAR(200) NOT NULL,
    ex_date DATE NOT NULL,
    source_json LONGTEXT NOT NULL,
    result_json LONGTEXT NOT NULL,
    created_at DATETIME(3) NOT NULL,
    UNIQUE KEY uk_h_action_event (account_id, source_key),
    KEY idx_h_action_account (account_id, ex_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
