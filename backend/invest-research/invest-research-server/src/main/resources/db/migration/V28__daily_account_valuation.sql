-- 全新日常账务实现；不从当前余额倒推历史状态。
CREATE TABLE research_account_accounting_state (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    account_id VARCHAR(64) NOT NULL,
    account_version BIGINT NOT NULL,
    effective_date DATE NOT NULL,
    submitted_at DATETIME(3) NOT NULL COMMENT '操作提交时间，UTC',
    basis_json LONGTEXT NOT NULL,
    UNIQUE KEY uk_account_state_version (account_id, account_version),
    KEY idx_account_state_day (account_id, effective_date, account_version)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE research_account_day (
    id VARCHAR(64) NOT NULL PRIMARY KEY,
    account_id VARCHAR(64) NOT NULL,
    trade_date DATE NOT NULL,
    cutoff_at DATETIME(3) NOT NULL COMMENT '固定日终截止时间，UTC',
    basis_json LONGTEXT NULL COMMENT '取价前冻结的完整账务依据',
    status VARCHAR(24) NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    diagnostic VARCHAR(1000) NULL,
    snapshot_id VARCHAR(64) NULL,
    result_json LONGTEXT NULL COMMENT '当日净值、收益及核对结果',
    completed_at DATETIME(3) NULL,
    UNIQUE KEY uk_account_day (account_id, trade_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

ALTER TABLE research_account_event ADD COLUMN effective_date DATE NULL COMMENT '日常操作账务归属日，历史账户使用逻辑时钟';
