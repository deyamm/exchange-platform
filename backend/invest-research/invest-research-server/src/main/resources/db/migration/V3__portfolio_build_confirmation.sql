-- 可编辑配置、预览、不可变配置版本、目标和当前引用分离。
ALTER TABLE portfolio
    ADD COLUMN current_config_version BIGINT NULL,
    ADD COLUMN current_target_id BIGINT NULL,
    ADD COLUMN target_generation BIGINT NOT NULL DEFAULT 0,
    ADD CONSTRAINT ck_portfolio_target_generation CHECK (target_generation >= 0);

CREATE TABLE portfolio_build_preview (
    id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    portfolio_id BIGINT NOT NULL,
    master_revision BIGINT NOT NULL,
    allocation_revision BIGINT NOT NULL,
    base_target_generation BIGINT NOT NULL,
    master_json JSON NOT NULL,
    allocation_json JSON NOT NULL,
    scope_json JSON NOT NULL,
    build_json JSON NOT NULL,
    calculation_json JSON NOT NULL,
    created_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_build_preview_owner (portfolio_id, id),
    KEY idx_build_preview_portfolio (portfolio_id, created_at),
    CONSTRAINT fk_build_preview_portfolio FOREIGN KEY (portfolio_id) REFERENCES portfolio(id),
    CONSTRAINT ck_build_preview_expiry CHECK (expires_at > created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE portfolio_asset_config_version (
    id BIGINT NOT NULL AUTO_INCREMENT,
    portfolio_id BIGINT NOT NULL,
    configuration_json JSON NOT NULL,
    evidence_json JSON NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_asset_version_owner (portfolio_id, id),
    CONSTRAINT fk_asset_version_portfolio FOREIGN KEY (portfolio_id) REFERENCES portfolio(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE portfolio_build_config_version (
    id BIGINT NOT NULL AUTO_INCREMENT,
    portfolio_id BIGINT NOT NULL,
    configuration_json JSON NOT NULL,
    evidence_json JSON NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_build_version_owner (portfolio_id, id),
    CONSTRAINT fk_build_version_portfolio FOREIGN KEY (portfolio_id) REFERENCES portfolio(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE portfolio_target_snapshot (
    id BIGINT NOT NULL AUTO_INCREMENT,
    portfolio_id BIGINT NOT NULL,
    preview_id CHAR(36) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    asset_config_version BIGINT NOT NULL,
    build_config_version BIGINT NOT NULL,
    generation BIGINT NOT NULL,
    master_json JSON NOT NULL,
    calculation_json JSON NOT NULL,
    confirmed_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uk_target_preview (preview_id),
    UNIQUE KEY uk_target_generation (portfolio_id, generation),
    UNIQUE KEY uk_target_owner (portfolio_id, id),
    CONSTRAINT fk_target_portfolio FOREIGN KEY (portfolio_id) REFERENCES portfolio(id),
    CONSTRAINT fk_target_preview FOREIGN KEY (portfolio_id, preview_id)
        REFERENCES portfolio_build_preview(portfolio_id, id),
    CONSTRAINT fk_target_asset_version FOREIGN KEY (portfolio_id, asset_config_version)
        REFERENCES portfolio_asset_config_version(portfolio_id, id),
    CONSTRAINT fk_target_build_version FOREIGN KEY (portfolio_id, build_config_version)
        REFERENCES portfolio_build_config_version(portfolio_id, id),
    CONSTRAINT ck_target_generation CHECK (generation > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

ALTER TABLE portfolio
    ADD CONSTRAINT fk_portfolio_current_asset FOREIGN KEY (id, current_config_version)
        REFERENCES portfolio_asset_config_version(portfolio_id, id),
    ADD CONSTRAINT fk_portfolio_current_target FOREIGN KEY (id, current_target_id)
        REFERENCES portfolio_target_snapshot(portfolio_id, id);
