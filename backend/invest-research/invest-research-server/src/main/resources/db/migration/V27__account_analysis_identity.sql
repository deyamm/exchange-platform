-- ACCOUNT:<H account id> shares P's append-only analysis repository.
-- H ledger/snapshot/return tables remain untouched; no old report is rewritten.
ALTER TABLE research_portfolio_performance
    MODIFY portfolio_id VARCHAR(80) NOT NULL,
    MODIFY end_snapshot_id VARCHAR(64) NULL;
