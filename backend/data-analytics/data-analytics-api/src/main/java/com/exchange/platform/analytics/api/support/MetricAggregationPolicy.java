package com.exchange.platform.analytics.api.support;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/** 仅按来源字段类型和粗粒度语义决定聚合方法的统一规则。 */
public final class MetricAggregationPolicy {
    public static final Set<String> SEMANTICS = Set.of("NUMBER", "PERCENT", "PRICE", "AMOUNT", "QUANTITY");

    private MetricAggregationPolicy() {
    }

    /** 将数据库字段类型归一为计算协议类型；未知字段按文本处理。 */
    public static String dataType(String fieldType) {
        String type = fieldType == null ? "" : fieldType.toUpperCase(Locale.ROOT).replaceAll("\\(.*", "").trim();
        if (Set.of("BOOL", "BOOLEAN", "BIT").contains(type)) {
            return "BOOLEAN";
        }
        if (Set.of("BYTE", "SHORT", "INTEGER", "LONG", "INT", "TINYINT", "SMALLINT", "MEDIUMINT", "BIGINT",
                "DECIMAL", "NUMERIC", "NUMBER", "FLOAT", "DOUBLE", "REAL").contains(type)) {
            return "NUMBER";
        }
        if (type.equals("DATE")) {
            return "DATE";
        }
        if (Set.of("DATETIME", "TIMESTAMP", "TIMESTAMPTZ").contains(type)) {
            return "DATETIME";
        }
        return "TEXT";
    }

    /** 校验语义与字段类型一致，不根据单位文本或指标名称猜测。 */
    public static void validate(String dataType, String semanticType) {
        if ("NUMBER".equals(dataType)) {
            if (!SEMANTICS.contains(semanticType == null ? "" : semanticType)) {
                throw new IllegalArgumentException("数值指标必须选择数值、百分比、价格、金额或数量语义");
            }
        } else if (semanticType != null && !semanticType.isBlank()) {
            throw new IllegalArgumentException("非数值指标不能配置数值语义");
        }
    }

    /** 操作人员决定聚合的业务含义，规则只限制粗类型适用性。 */
    public static List<String> methods(String dataType, String semanticType) {
        validate(dataType, semanticType);
        if (!"NUMBER".equals(dataType)) {
            return List.of("NONE");
        }
        return "PERCENT".equals(semanticType)
                ? List.of("NONE", "AVG", "SUM", "MIN", "MAX", "GEO_AVG")
                : List.of("NONE", "AVG", "SUM", "MIN", "MAX", "GEO_AVG", "CGR");
    }

    /** 百分比可以显式选择增长因子均值，其他数值仅提供原值几何均值。 */
    public static List<String> geometricModes(String dataType, String semanticType) {
        return !"NUMBER".equals(dataType) ? List.of()
                : "PERCENT".equals(semanticType) ? List.of("VALUE", "GROWTH_FACTOR") : List.of("VALUE");
    }
}
