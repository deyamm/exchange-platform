CREATE TABLE IF NOT EXISTS alert_rule (
    id BIGINT NOT NULL AUTO_INCREMENT,
    rule_code VARCHAR(64) NOT NULL,
    rule_name VARCHAR(128) NOT NULL,
    rule_type TINYINT NOT NULL DEFAULT 0,
    target_code VARCHAR(64) NULL,
    target_type VARCHAR(16) NULL COMMENT '标的类型：STOCK/INDEX/FUTURE/FUND/BOND',
    group_code VARCHAR(64) NULL,
    metric_code VARCHAR(64) NULL,
    condition_json JSON NULL,
    notice_channels_json JSON NULL,
    effective_start_time DATETIME NULL,
    effective_end_time DATETIME NULL,
    config_version BIGINT NOT NULL DEFAULT 1,
    notification_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    status TINYINT NOT NULL DEFAULT 1,
    description VARCHAR(500) NULL,
    created_at DATETIME DEFAULT NULL COMMENT '创建时间',
    updated_at DATETIME DEFAULT NULL COMMENT '更新时间',
    created_by VARCHAR(64) NULL,
    updated_by VARCHAR(64) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_alert_rule_code (rule_code),
    KEY idx_alert_rule_target (target_code),
    INDEX idx_alert_rule_target_type_code (target_type, target_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='提醒规则表';

CREATE TABLE IF NOT EXISTS alert_rule_runtime (
    id BIGINT NOT NULL AUTO_INCREMENT,
    rule_id BIGINT NOT NULL,
    last_evaluated_data_time DATETIME NULL,
    binding_id BIGINT NOT NULL,
    -- 记录最近已确定结论的输入摘要，配合时间水位追溯计算来源。
    input_fingerprint VARCHAR(64) NULL,
    config_version BIGINT NOT NULL DEFAULT 1,
    condition_true TINYINT(1) NOT NULL DEFAULT 0,
    updated_at DATETIME DEFAULT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_alert_rule_runtime_binding (binding_id),
    KEY idx_alert_rule_runtime_rule (rule_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='提醒规则运行状态';

CREATE TABLE IF NOT EXISTS alert_message (
    id BIGINT NOT NULL AUTO_INCREMENT,
    rule_id BIGINT NOT NULL,
    target_type VARCHAR(16) NOT NULL,
    target_code VARCHAR(64) NOT NULL,
    target_name_snapshot VARCHAR(128) NULL,
    metric_code VARCHAR(64) NOT NULL,
    metric_name_snapshot VARCHAR(128) NULL,
    unit_snapshot VARCHAR(32) NULL,
    operator VARCHAR(16) NOT NULL,
    threshold DECIMAL(38,18) NULL,
    trigger_value DECIMAL(38,18) NULL,
    -- 完整条件与计算证据是消息回放依据；传统单值阈值字段允许为空。
    evidence_json JSON NOT NULL,
    evaluation_key VARCHAR(64) NOT NULL,
    message_title VARCHAR(256) NOT NULL,
    message_content VARCHAR(1000) NOT NULL,
    data_time DATETIME NOT NULL,
    triggered_at DATETIME NOT NULL,
    read_status VARCHAR(16) NOT NULL DEFAULT 'UNREAD',
    process_status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    created_at DATETIME DEFAULT NULL,
    PRIMARY KEY (id),
    -- 消息身份包含绑定、配置版本、窗口末期和输入指纹。
    UNIQUE KEY uk_alert_message_evaluation (evaluation_key),
    KEY idx_alert_message_target_time (target_type, target_code, triggered_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='指标提醒消息';

CREATE TABLE IF NOT EXISTS alert_rule_target (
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
