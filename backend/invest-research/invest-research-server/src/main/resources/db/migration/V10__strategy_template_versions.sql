-- S-02 fixed template snapshots are separate from S-04 implementation bytes and metadata.
CREATE TABLE research_strategy_template (
    code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    kind VARCHAR(16) NOT NULL,
    stage VARCHAR(16) NULL,
    source VARCHAR(16) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE research_strategy_template_version (
    id VARCHAR(32) NOT NULL,
    template_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    version VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    name VARCHAR(100) NOT NULL,
    description VARCHAR(1000) NOT NULL,
    kind VARCHAR(16) NOT NULL,
    stage VARCHAR(16) NULL,
    source VARCHAR(16) NOT NULL,
    parameters_json MEDIUMTEXT NOT NULL,
    capabilities_json MEDIUMTEXT NOT NULL,
    implementation_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    implementation_version VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    implementation_digest CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_strategy_template_version (template_code, version),
    KEY ix_strategy_template_catalog (kind, stage, template_code, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
