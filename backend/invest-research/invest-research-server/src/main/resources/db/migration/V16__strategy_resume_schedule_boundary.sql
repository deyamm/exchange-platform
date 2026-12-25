-- Persist the trusted logical restart boundary without modifying prior event identities.
ALTER TABLE research_strategy_instance
    ADD COLUMN schedule_not_before DATETIME(6) NULL;
