ALTER TABLE research_portfolio
    ADD COLUMN fixed_asset_type VARCHAR(16) NULL COMMENT '首次发布永久固定，撤销及清空不解除',
    ADD COLUMN archived_at DATETIME(3) NULL COMMENT 'UTC受信归档时刻',
    ADD COLUMN valuation_cutoff_date DATE NULL COMMENT '归档前最后应完成估值的交易日，非成功估值事实';

CREATE TABLE research_portfolio_configuration (
    id VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    portfolio_id VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    source_version BIGINT NOT NULL COMMENT '提交所冻结的主档及草稿版本',
    asset_type VARCHAR(16) NOT NULL,
    submitted_at DATETIME(3) NOT NULL COMMENT 'UTC服务端确认时刻',
    effective_date DATE NOT NULL COMMENT 'Asia/Shanghai交易日',
    effective_at DATETIME(3) NOT NULL COMMENT '该交易日09:15转换为UTC，冻结后不重查日历',
    state VARCHAR(16) NOT NULL COMMENT 'ACCEPTED/REPLACED/CANCELLED',
    ended_at DATETIME(3) NULL COMMENT 'UTC替换或撤销时刻',
    replaced_by VARCHAR(64) COLLATE utf8mb4_bin NULL,
    active_slot DATE NULL COMMENT 'ACCEPTED占用effective_date，结束后NULL，唯一键保证同日唯一',
    PRIMARY KEY (id),
    UNIQUE KEY uk_portfolio_configuration_slot (portfolio_id, active_slot),
    KEY idx_portfolio_configuration_history (portfolio_id, submitted_at, id),
    KEY idx_portfolio_configuration_effective (portfolio_id, effective_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='P不可变配置内容及可追溯生命周期；不是净值快照';

CREATE TABLE research_portfolio_configuration_member (
    id VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    configuration_id VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    asset_type VARCHAR(16) NOT NULL,
    asset_code VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    asset_name VARCHAR(200) NOT NULL,
    weight_ratio DECIMAL(15,14) NOT NULL,
    order_index INT NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_configuration_member (configuration_id, asset_type, asset_code),
    UNIQUE KEY uk_configuration_order (configuration_id, order_index)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='完整冻结成员与权重；零权重身份保留，不共享可变草稿';
