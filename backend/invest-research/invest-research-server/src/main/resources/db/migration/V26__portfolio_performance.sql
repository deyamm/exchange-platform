-- Append-only P analysis freezes optional benchmark evidence and performance rules.
-- Existing P-03/P-04 facts remain unchanged; no backfill or H/account state.
CREATE TABLE research_portfolio_performance (
    id VARCHAR(40) NOT NULL PRIMARY KEY,
    portfolio_id VARCHAR(40) NOT NULL,
    event_id VARCHAR(64) NOT NULL,
    from_date DATE NOT NULL,
    to_date DATE NOT NULL,
    end_snapshot_id VARCHAR(40) NULL,
    result_json JSON NOT NULL,
    created_at DATETIME(6) NOT NULL,
    UNIQUE KEY uk_portfolio_performance_event (portfolio_id,event_id),
    KEY idx_portfolio_performance_history (portfolio_id,created_at,id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='P-06/P-07 immutable theoretical analysis';
