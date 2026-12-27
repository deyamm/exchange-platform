-- P owns the unique lifetime binding, prepared reference states and adoption originals.
-- Existing CUSTOM/G1 rows need no backfill. UTC for P timestamps; logical_time is Shanghai.
CREATE TABLE research_portfolio_strategy_binding (
    portfolio_id VARCHAR(40) PRIMARY KEY,
    instance_id VARCHAR(40) NOT NULL,
    UNIQUE KEY uk_p_strategy_instance (instance_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE research_portfolio_strategy_state (
    id VARCHAR(40) PRIMARY KEY,
    portfolio_id VARCHAR(40) NOT NULL,
    logical_time DATETIME(6) NOT NULL,
    input_hash CHAR(64) NOT NULL,
    state_json MEDIUMTEXT NOT NULL,
    evidence_json MEDIUMTEXT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    UNIQUE KEY uk_p_strategy_state (portfolio_id, logical_time, input_hash)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE research_portfolio_adoption (
    id VARCHAR(40) PRIMARY KEY,
    portfolio_id VARCHAR(40) NOT NULL,
    instance_id VARCHAR(40) NOT NULL,
    decision_id VARCHAR(40) NOT NULL,
    version_id VARCHAR(40) NOT NULL,
    attempt_id VARCHAR(100) NOT NULL,
    adoption_status VARCHAR(20) NOT NULL,
    reason VARCHAR(1000) NOT NULL,
    configuration_id VARCHAR(40) NULL,
    state_id VARCHAR(40) NULL,
    submitted_at DATETIME(6) NOT NULL,
    UNIQUE KEY uk_p_adoption_decision (decision_id),
    KEY idx_p_adoption_page (portfolio_id, submitted_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- S weights are exact ratios with up to 18 fractional places; CUSTOM drafts stay at their old precision.
ALTER TABLE research_portfolio_configuration_member MODIFY weight_ratio DECIMAL(19,18) NOT NULL;
