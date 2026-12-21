CREATE TABLE research_portfolio (
    id VARCHAR(64) COLLATE utf8mb4_bin NOT NULL COMMENT '稳定组合身份',
    code VARCHAR(64) COLLATE utf8mb4_bin NOT NULL COMMENT '规范大写业务编码',
    name VARCHAR(100) NOT NULL,
    description VARCHAR(1000) NULL,
    portfolio_type VARCHAR(16) NOT NULL,
    source VARCHAR(16) NOT NULL,
    asset_types VARCHAR(128) NOT NULL DEFAULT '' COMMENT 'MarketAssetType规范顺序集合',
    benchmark_code VARCHAR(64) NULL,
    benchmark_name VARCHAR(200) NULL,
    status VARCHAR(16) NOT NULL,
    version BIGINT NOT NULL,
    created_at DATETIME(3) NOT NULL COMMENT 'UTC',
    updated_at DATETIME(3) NOT NULL COMMENT 'UTC',
    PRIMARY KEY (id),
    UNIQUE KEY uk_research_portfolio_code (code),
    KEY idx_research_portfolio_created (created_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='独立组合主档，非成员/配置/估值事实';
