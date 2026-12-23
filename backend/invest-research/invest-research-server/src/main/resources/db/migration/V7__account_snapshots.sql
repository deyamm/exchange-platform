-- H-06 owns immutable daily facts; the small head row alone tracks revision validity.
CREATE TABLE research_account_snapshot (
    id VARCHAR(64) COLLATE utf8mb4_bin PRIMARY KEY,
    account_id VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    trade_date DATE NOT NULL,
    revision INT NOT NULL,
    previous_id VARCHAR(64) COLLATE utf8mb4_bin NULL,
    reason VARCHAR(500) NOT NULL,
    account_version BIGINT NOT NULL,
    cash DECIMAL(18,2) NOT NULL,
    frozen DECIMAL(18,2) NOT NULL,
    market_value DECIMAL(18,2) NOT NULL,
    total_assets DECIMAL(18,2) NOT NULL,
    basis_json LONGTEXT NOT NULL,
    formed_at DATETIME(3) NOT NULL,
    CONSTRAINT ck_h_snapshot_balance CHECK (cash >= 0 AND frozen >= 0 AND frozen <= cash
        AND market_value >= 0 AND total_assets = cash + market_value),
    UNIQUE KEY uk_h_snapshot_revision (account_id, trade_date, revision)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE research_account_snapshot_position (
    id VARCHAR(64) COLLATE utf8mb4_bin PRIMARY KEY,
    snapshot_id VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    asset_code VARCHAR(64) NOT NULL,
    asset_name VARCHAR(200) NOT NULL,
    quantity DECIMAL(38,18) NOT NULL,
    frozen_quantity DECIMAL(38,18) NOT NULL,
    average_cost DECIMAL(38,18) NOT NULL,
    price DECIMAL(38,18) NOT NULL,
    market_value DECIMAL(18,2) NOT NULL,
    source_date DATE NOT NULL,
    valuation_status VARCHAR(40) NOT NULL,
    evidence_json LONGTEXT NOT NULL,
    CONSTRAINT ck_h_snapshot_quantity CHECK (quantity > 0 AND frozen_quantity >= 0
        AND frozen_quantity <= quantity AND price > 0 AND market_value >= 0),
    UNIQUE KEY uk_h_snapshot_position (snapshot_id, asset_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE research_account_snapshot_head (
    id VARCHAR(64) COLLATE utf8mb4_bin PRIMARY KEY,
    account_id VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    trade_date DATE NOT NULL,
    snapshot_id VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    invalidated_by VARCHAR(64) COLLATE utf8mb4_bin NULL,
    UNIQUE KEY uk_h_snapshot_day (account_id, trade_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE research_account_snapshot_request (
    id VARCHAR(64) COLLATE utf8mb4_bin PRIMARY KEY,
    account_id VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    event_id VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    payload TEXT NOT NULL,
    snapshot_id VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    UNIQUE KEY uk_h_snapshot_request (account_id, event_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
