CREATE TABLE portfolio (
    id BIGINT NOT NULL AUTO_INCREMENT,
    portfolio_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    portfolio_name VARCHAR(128) NOT NULL,
    description VARCHAR(1000) NULL,
    category VARCHAR(32) NOT NULL,
    investment_objective VARCHAR(1000) NULL,
    benchmark_code VARCHAR(64) NULL,
    benchmark_name VARCHAR(128) NULL,
    status VARCHAR(16) NOT NULL,
    revision BIGINT NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    created_by VARCHAR(64) NOT NULL DEFAULT 'system',
    updated_by VARCHAR(64) NOT NULL DEFAULT 'system',
    PRIMARY KEY (id),
    UNIQUE KEY uk_portfolio_code (portfolio_code),
    KEY idx_portfolio_category_status (category, status, id),
    CONSTRAINT ck_portfolio_category CHECK (category IN ('RESEARCH','STRATEGY_MODEL','SIMULATED_INVESTMENT')),
    CONSTRAINT ck_portfolio_status CHECK (status IN ('ENABLED','DISABLED')),
    CONSTRAINT ck_portfolio_revision CHECK (revision >= 0),
    CONSTRAINT ck_portfolio_benchmark CHECK ((benchmark_code IS NULL AND benchmark_name IS NULL)
        OR (benchmark_code IS NOT NULL AND benchmark_name IS NOT NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
