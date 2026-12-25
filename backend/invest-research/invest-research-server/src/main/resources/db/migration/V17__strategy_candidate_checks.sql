-- S-04 candidate observations must never become registered implementation versions.
CREATE TABLE research_strategy_candidate_check (
    id CHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    implementation_code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    version VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    digest CHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    result_json MEDIUMTEXT NOT NULL,
    checked_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    KEY ix_strategy_candidate_identity (implementation_code, version, checked_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
