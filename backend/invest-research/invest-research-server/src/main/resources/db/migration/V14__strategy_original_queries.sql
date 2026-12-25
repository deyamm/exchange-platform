-- Additive read indexes; no original evidence or previously applied migration is rewritten.
CREATE INDEX idx_strategy_instance_history ON research_strategy_instance(strategy_id, version, created_at, id);
CREATE INDEX idx_strategy_instance_created ON research_strategy_instance(created_at, id);
CREATE INDEX idx_strategy_event_history ON research_strategy_event(instance_id, created_at, id);
CREATE INDEX idx_strategy_event_created ON research_strategy_event(created_at, id);
CREATE INDEX idx_strategy_run_history ON research_strategy_run(started_at, id);
CREATE INDEX idx_strategy_decision_history ON research_strategy_decision(committed_at, id);
