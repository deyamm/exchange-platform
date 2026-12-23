-- S所属稳定身份、原字节、固定版本与只增检查记录分离；不依赖P/H/模板/Runner表。
CREATE TABLE research_strategy_implementation (
    code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    kind VARCHAR(16) NOT NULL,
    stage VARCHAR(16) NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE research_strategy_artifact (
    digest CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    content MEDIUMBLOB NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (digest)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE research_strategy_implementation_version (
    id VARCHAR(32) NOT NULL,
    implementation_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    version VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    name VARCHAR(100) NOT NULL,
    source VARCHAR(16) NOT NULL,
    kind VARCHAR(16) NOT NULL,
    stage VARCHAR(16) NULL,
    digest CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    declaration_json MEDIUMTEXT NOT NULL,
    registration_check_json MEDIUMTEXT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_strategy_implementation_version (implementation_code, version),
    KEY ix_strategy_implementation_catalog (implementation_code, created_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE research_strategy_implementation_check (
    id BIGINT NOT NULL AUTO_INCREMENT,
    implementation_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    version VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    result_json MEDIUMTEXT NOT NULL,
    checked_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    KEY ix_strategy_implementation_check (implementation_code, version, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
