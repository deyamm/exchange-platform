ALTER TABLE alert_rule ADD COLUMN config_version BIGINT NOT NULL DEFAULT 1;

CREATE TABLE alert_rule_target (
    id BIGINT NOT NULL AUTO_INCREMENT,
    rule_id BIGINT NOT NULL,
    target_type VARCHAR(16) NOT NULL,
    target_code VARCHAR(64) NOT NULL,
    target_name_snapshot VARCHAR(128) NULL,
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_alert_rule_target (rule_id, target_type, target_code),
    KEY idx_alert_rule_target_reverse (target_type, target_code, rule_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='提醒规则标的关联';


ALTER TABLE alert_rule_runtime
    ADD COLUMN binding_id BIGINT NULL,
    ADD COLUMN config_version BIGINT NOT NULL DEFAULT 1;

ALTER TABLE alert_rule_runtime
    MODIFY binding_id BIGINT NOT NULL,
    DROP INDEX uk_alert_rule_runtime_rule,
    ADD UNIQUE KEY uk_alert_rule_runtime_binding (binding_id),
    ADD KEY idx_alert_rule_runtime_rule (rule_id);
ALTER TABLE alert_message
    DROP INDEX uk_alert_message_idempotent,
    ADD UNIQUE KEY uk_alert_message_idempotent (rule_id, target_type, target_code, metric_code, data_time);
