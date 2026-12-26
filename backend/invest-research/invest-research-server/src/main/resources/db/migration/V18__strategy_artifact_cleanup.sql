-- S-owned lifecycle coordination; old identities, definitions and execution results remain immutable.
CREATE TABLE research_strategy_artifact_gate (
    id INT PRIMARY KEY
) ENGINE=InnoDB;
INSERT INTO research_strategy_artifact_gate(id) VALUES(1);
ALTER TABLE research_strategy_artifact MODIFY content MEDIUMBLOB NULL,
    ADD cleaned_at DATETIME(6) NULL;
CREATE TABLE research_strategy_artifact_operation (
    operation_id VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    digest CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY(operation_id,digest), KEY ix_s_artifact_operation(digest)
) ENGINE=InnoDB;
CREATE TABLE research_strategy_artifact_cleanup (
    id VARCHAR(32) PRIMARY KEY,
    implementation_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    version VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    digest CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    impact_json MEDIUMTEXT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    confirmed_at DATETIME(6) NULL,
    KEY ix_s_artifact_cleanup(digest,created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
