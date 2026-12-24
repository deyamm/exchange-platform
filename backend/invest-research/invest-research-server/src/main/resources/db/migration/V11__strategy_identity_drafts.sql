-- Editable strategy identity and its single optimistic-concurrency draft.
CREATE TABLE research_strategy (
    id VARCHAR(32) NOT NULL,
    code VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    name VARCHAR(100) NOT NULL,
    description VARCHAR(1000) NOT NULL,
    style_tags_json JSON NOT NULL,
    method_tags_json JSON NOT NULL,
    status VARCHAR(16) NOT NULL,
    mode VARCHAR(16) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_research_strategy_code (code),
    KEY ix_research_strategy_status (status, updated_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE research_strategy_draft (
    strategy_id VARCHAR(32) NOT NULL,
    revision BIGINT NOT NULL,
    draft_json MEDIUMTEXT NOT NULL,
    validation_json MEDIUMTEXT NOT NULL,
    references_json MEDIUMTEXT NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (strategy_id),
    CONSTRAINT fk_strategy_draft_identity FOREIGN KEY (strategy_id) REFERENCES research_strategy(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
