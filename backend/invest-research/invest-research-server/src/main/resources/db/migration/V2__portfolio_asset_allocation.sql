CREATE TABLE portfolio_asset_allocation (
    portfolio_id BIGINT NOT NULL,
    revision BIGINT NOT NULL,
    configuration_json JSON NOT NULL,
    resolved_scope_json JSON NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    created_by VARCHAR(64) NOT NULL DEFAULT 'system',
    updated_by VARCHAR(64) NOT NULL DEFAULT 'system',
    PRIMARY KEY (portfolio_id),
    CONSTRAINT fk_allocation_portfolio FOREIGN KEY (portfolio_id) REFERENCES portfolio(id),
    CONSTRAINT ck_allocation_revision CHECK (revision > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
