package com.exchange.platform.analytics.service.masterdata;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.exchange.platform.analytics.api.enums.ExchangeType;
import com.exchange.platform.analytics.api.enums.IndexCategory;
import com.exchange.platform.analytics.api.enums.MappingMode;
import com.exchange.platform.analytics.api.enums.MasterDataType;
import com.exchange.platform.analytics.api.enums.PublisherCode;
import com.exchange.platform.analytics.api.enums.StockMarketType;
import com.exchange.platform.analytics.api.registry.MasterDataTypeDefinition;
import com.exchange.platform.analytics.api.registry.MdFieldDefinition;
import com.exchange.platform.analytics.api.registry.StorageDefinition;
import com.exchange.platform.analytics.api.registry.ValidationRule;

/** 主数据类型、字段、业务主键和存储定义的统一注册表。 */
@Component
public class MasterDataTypeRegistry {
    private final Map<MasterDataType, MasterDataTypeDefinition> definitions = new EnumMap<>(MasterDataType.class);

    public MasterDataTypeRegistry() {
        register(
            definition(MasterDataType.MARKET_ASSET_STOCK,
                List.of(field("assetCode", "资产代码", "STRING", true),
                    field("assetName", "资产名称", "STRING", true),
                    enumField("marketType", "市场类型", false, StockMarketType.class),
                    enumField("exchangeCode", "交易所", false, ExchangeType.class),
                    field("currencyCode", "币种", "STRING", false),
                    field("listDate", "上市日期", "DATE", false),
                    field("delistDate", "退市日期", "DATE", false)
                ),
                new StorageDefinition("md_market_asset_stock", Map.ofEntries(
                    Map.entry("assetCode", "asset_code"), 
                    Map.entry("assetName", "asset_name"),
                    Map.entry("marketType", "market_type"),
                    Map.entry("exchangeCode", "exchange_code"), 
                    Map.entry("currencyCode", "currency_code"),
                    Map.entry("listDate", "list_date"), 
                    Map.entry("delistDate", "delist_date"))
                ),
                List.of(new ValidationRule("DATE_ORDER", List.of("listDate", "delistDate")))
            )
        );

        register(
            definition(MasterDataType.MARKET_ASSET_INDEX,
                List.of(field("assetCode", "资产代码", "STRING", true),
                    field("assetName", "资产名称", "STRING", true),
                    enumField("publisherCode", "发布方代码", false, PublisherCode.class),
                    enumField("indexCategory", "指数分类", false, IndexCategory.class),
                    field("launchDate", "发布日期", "DATE", false),
                    field("endDate", "终止日期", "DATE", false)
                ),
                new StorageDefinition("md_market_asset_index", Map.ofEntries(
                    Map.entry("assetCode", "asset_code"), 
                    Map.entry("assetName", "asset_name"),
                    Map.entry("publisherCode", "publisher_code"),
                    Map.entry("indexCategory", "index_category"), 
                    Map.entry("launchDate", "launch_date"), 
                    Map.entry("endDate", "end_date"))
                ),
                List.of(
                    new ValidationRule("DATE_ORDER", List.of("launchDate", "endDate"))
                )
            )
        );
        // 三所日历合并为公共日历，日期是唯一业务主键，不保存交易所字段。
        register(new MasterDataTypeDefinition(MasterDataType.MARKET_TRADE_CAL, "公共交易日历", "MARKET", "CALENDAR",
                List.of(field("cal_date", "日历日期", "DATE", true),
                        field("is_open", "是否开市", "INTEGER", true),
                        field("pretrade_date", "前一交易日", "DATE", true)),
                List.of("cal_date"),
                new StorageDefinition("md_market_trade_cal", Map.of("cal_date", "cal_date",
                        "is_open", "is_open", "pretrade_date", "pretrade_date")),
                List.of(new ValidationRule("TRADE_CALENDAR", List.of()))));

    }

    public List<MasterDataTypeDefinition> list() { return List.copyOf(definitions.values()); }
    public MasterDataTypeDefinition get(MasterDataType type) { return definitions.get(type); }
    public MasterDataTypeDefinition require(MasterDataType type) {
        MasterDataTypeDefinition definition = get(type);
        if (definition == null) throw new IllegalArgumentException("未注册的主数据类型: " + type);
        return definition;
    }

    private void register(MasterDataTypeDefinition definition) {
        if (definitions.putIfAbsent(definition.typeCode(), definition) != null) {
            throw new IllegalStateException("重复注册主数据类型: " + definition.typeCode());
        }
    }

    private MasterDataTypeDefinition definition(MasterDataType type, List<MdFieldDefinition> fields, StorageDefinition storage, List<ValidationRule> rules) {
        return new MasterDataTypeDefinition(type, type.getDisplayName(), type.getDomain(), type.getCategory(), fields, List.of("assetCode"), storage, rules);
    }

    private MdFieldDefinition field(String code, String name, String valueType, boolean required) {
        return new MdFieldDefinition(code, name, valueType, required,
            null, List.of(MappingMode.FIELD, MappingMode.CONSTANT));
    }

    private MdFieldDefinition enumField(String code, String name, boolean required, Class<? extends Enum<?>> enumType) {
        return new MdFieldDefinition(code, name, "ENUM", required, enumType.getName(),
            List.of(MappingMode.FIELD, MappingMode.CONSTANT));
    }
}
