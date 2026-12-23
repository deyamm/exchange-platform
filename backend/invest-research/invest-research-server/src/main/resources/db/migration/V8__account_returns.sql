CREATE TABLE research_account_return (
    id VARCHAR(64) COLLATE utf8mb4_bin NOT NULL COMMENT 'H收益原结果身份',
    account_id VARCHAR(64) COLLATE utf8mb4_bin NOT NULL,
    event_id VARCHAR(64) COLLATE utf8mb4_bin NOT NULL COMMENT '账户内幂等请求身份',
    start_date DATE NOT NULL COMMENT '日终区间起点',
    end_date DATE NOT NULL COMMENT '日终区间终点',
    benchmark_code VARCHAR(64) COLLATE utf8mb4_bin NULL,
    input_json LONGTEXT NOT NULL COMMENT '原账务/快照/日历及基准绑定输入',
    result_json LONGTEXT NOT NULL COMMENT '精确原结果及基准来源依据',
    created_at DATETIME(3) NOT NULL COMMENT 'UTC审计时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_h_return_request (account_id, event_id),
    KEY idx_h_return_account_date (account_id, created_at, id),
    CONSTRAINT ck_h_return_dates CHECK (start_date <= end_date),
    CONSTRAINT fk_h_return_account FOREIGN KEY (account_id) REFERENCES research_account(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='H-07不可变收益原输入和结果';
