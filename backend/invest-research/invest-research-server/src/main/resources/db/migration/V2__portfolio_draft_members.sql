CREATE TABLE research_portfolio_draft_member (
    id VARCHAR(64) COLLATE utf8mb4_bin NOT NULL COMMENT '草稿成员身份',
    portfolio_id VARCHAR(64) COLLATE utf8mb4_bin NOT NULL COMMENT '独立组合身份',
    asset_type VARCHAR(16) NOT NULL COMMENT 'MarketAssetType',
    asset_code VARCHAR(64) COLLATE utf8mb4_bin NOT NULL COMMENT '完整已发布标的编码',
    asset_name VARCHAR(200) NOT NULL COMMENT '保存时解析的已发布名称',
    weight_ratio DECIMAL(15,14) NOT NULL DEFAULT 0.00000000000000 COMMENT '归一比例0到1，输入百分数除100精确转换',
    order_index INT NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_research_portfolio_member (portfolio_id, asset_type, asset_code),
    UNIQUE KEY uk_research_portfolio_order (portfolio_id, order_index)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='仅保存独立组合当前草稿成员，不表示已生效配置';
