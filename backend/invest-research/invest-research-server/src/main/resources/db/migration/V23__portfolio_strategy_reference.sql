-- Immutable S identity belongs to P; old CUSTOM rows keep NULL references.
ALTER TABLE research_portfolio
    ADD COLUMN strategy_id VARCHAR(40) NULL,
    ADD COLUMN strategy_version VARCHAR(20) NULL,
    ADD COLUMN strategy_version_id VARCHAR(40) NULL,
    ADD INDEX idx_portfolio_strategy_reference (strategy_version_id, status);
