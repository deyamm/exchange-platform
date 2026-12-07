-- 标签公共定义：同类型名称唯一，具体标的的判断与依据保存到来源表。
CREATE TABLE IF NOT EXISTS tag_definition (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    tag_code VARCHAR(64) NOT NULL,
    tag_name VARCHAR(128) NOT NULL,
    target_type VARCHAR(16) NOT NULL,
    category VARCHAR(64) NULL,
    color VARCHAR(16) NOT NULL DEFAULT '#409EFF',
    description VARCHAR(1000) NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ENABLED',
    activation_version BIGINT NOT NULL DEFAULT 1,
    created_by VARCHAR(64) NULL,
    updated_by VARCHAR(64) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_tag_code (tag_code),
    UNIQUE KEY uk_tag_name (target_type, tag_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 第一版一条规则最多维护一个标签，一个标签可关联多条规则。
CREATE TABLE IF NOT EXISTS tag_rule_binding (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    tag_id BIGINT NOT NULL,
    rule_id BIGINT NOT NULL,
    created_by VARCHAR(64) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_tag_rule (rule_id),
    KEY idx_tag_rules (tag_id, rule_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 来源独立保存：MANUAL 与各 RULE:规则ID 互不覆盖，租约与执行世代保护自动结果回写。
CREATE TABLE IF NOT EXISTS target_tag_source (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    tag_id BIGINT NOT NULL,
    target_type VARCHAR(16) NOT NULL,
    target_code VARCHAR(64) NOT NULL,
    target_name_snapshot VARCHAR(128) NULL,
    source_type VARCHAR(16) NOT NULL,
    source_key VARCHAR(80) NOT NULL,
    rule_id BIGINT NULL,
    rule_tag_binding_id BIGINT NULL,
    rule_target_binding_id BIGINT NULL,
    rule_config_version BIGINT NULL,
    tag_activation_version BIGINT NULL,
    state VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    reason VARCHAR(64) NULL,
    last_truth VARCHAR(16) NULL,
    last_known_truth VARCHAR(16) NULL,
    last_known_at DATETIME NULL,
    feature_description VARCHAR(2000) NULL,
    judgement_basis TEXT NULL,
    review_at DATETIME NULL,
    condition_snapshot_json LONGTEXT NULL,
    evidence_json LONGTEXT NULL,
    input_fingerprint VARCHAR(128) NULL,
    effective_as_of_time DATETIME NULL,
    window_start DATETIME NULL,
    window_end DATETIME NULL,
    last_attempt_at DATETIME NULL,
    evaluated_at DATETIME NULL,
    next_refresh_at DATETIME NULL,
    evaluation_revision BIGINT NOT NULL DEFAULT 0,
    lease_token VARCHAR(64) NULL,
    lease_until DATETIME NULL,
    created_by VARCHAR(64) NULL,
    updated_by VARCHAR(64) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_tag_source (tag_id, target_type, target_code, source_key),
    KEY idx_target_tags (target_type, target_code, state, tag_id),
    KEY idx_tag_targets (tag_id, state, target_type, target_code),
    KEY idx_rule_tag_sources (rule_id, rule_target_binding_id),
    KEY idx_tag_refresh (source_type, next_refresh_at, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- 当前有效状态的统一读模型；来源行保留历史，查询时再校验关联、版本和新鲜度。
CREATE OR REPLACE VIEW target_tag_effective AS
SELECT
    s.id AS source_id,
    s.tag_id,
    s.target_type,
    s.target_code,
    s.target_name_snapshot,
    s.source_type,
    s.rule_id,
    s.updated_at,
    CASE
        -- 停用定义立即隐藏全部贡献；手工来源启用后沿用其显式保存的状态。
        WHEN d.status <> 'ENABLED' THEN 'INACTIVE'
        WHEN s.source_type = 'MANUAL' THEN s.state
        -- 规则或候选关联已撤销时，历史自动来源不再贡献当前标签。
        WHEN r.id IS NULL OR r.status <> 1 OR b.id IS NULL OR t.id IS NULL THEN 'INACTIVE'
        WHEN m.metric_code IS NULL OR m.status <> 1 THEN 'PENDING'
        -- 配置、绑定或激活版本不匹配以及刷新过期，均等待后续调度重新确认。
        WHEN s.rule_tag_binding_id <> b.id OR s.rule_target_binding_id <> t.id
            OR s.rule_config_version <> r.config_version OR s.tag_activation_version <> d.activation_version
            OR s.next_refresh_at IS NULL OR s.next_refresh_at <= CURRENT_TIMESTAMP THEN 'PENDING'
        ELSE s.state
    END AS effective_state
FROM target_tag_source s
JOIN tag_definition d ON d.id = s.tag_id
LEFT JOIN alert_rule r ON r.id = s.rule_id
LEFT JOIN app_metric m ON m.metric_code = r.metric_code
LEFT JOIN tag_rule_binding b ON b.rule_id = r.id AND b.tag_id = s.tag_id
LEFT JOIN alert_rule_target t ON t.rule_id = r.id AND t.target_type = s.target_type AND t.target_code = s.target_code
UNION ALL
-- 未初始化候选也计入待确认，避免来源尚未落库时被误认为已经全部计算完成。
SELECT
    NULL,
    b.tag_id,
    t.target_type,
    t.target_code,
    t.target_name_snapshot,
    'RULE',
    r.id,
    t.created_at,
    'PENDING'
FROM tag_rule_binding b
JOIN tag_definition d ON d.id = b.tag_id AND d.status = 'ENABLED'
JOIN alert_rule r ON r.id = b.rule_id AND r.status = 1
JOIN alert_rule_target t ON t.rule_id = r.id
LEFT JOIN target_tag_source s ON s.tag_id = b.tag_id AND s.target_type = t.target_type
    AND s.target_code = t.target_code AND s.source_key = CONCAT('RULE:', r.id)
WHERE s.id IS NULL;
