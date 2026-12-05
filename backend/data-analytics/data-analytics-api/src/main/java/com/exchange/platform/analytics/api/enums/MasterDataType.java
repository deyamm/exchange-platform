package com.exchange.platform.analytics.api.enums;

import com.baomidou.mybatisplus.annotation.IEnum;

/**
 * 系统内置的主数据业务类型。它与 MarketAssetType 分离：MarketAssetType 描述资产， MasterDataType
 * 描述一次发布产生的实体型主数据。
 */
public enum MasterDataType implements IEnum<String> {
    MARKET_ASSET_STOCK("股票主数据", "MARKET_ASSET", "ENTITY"), 
    MARKET_ASSET_INDEX("指数主数据", "MARKET_ASSET", "ENTITY"),
    MARKET_TRADE_CAL("公共交易日历", "MARKET", "CALENDAR");

    private final String displayName;
    private final String domain;
    private final String category;

    MasterDataType(String displayName, String domain, String category) {
        this.displayName = displayName;
        this.domain = domain;
        this.category = category;
    }

    @Override 
    public String getValue() {
        return this.name();
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getDomain() {
        return domain;
    }

    public String getCategory() {
        return category;
    }
}
