package com.exchange.platform.analytics.api.support;

import java.util.*;

/** 指标字段的源单位、统一计算单位及固定十进制倍率。 */
public final class MetricUnitPolicy {
    /** 源单位编码、展示名称、规范单位及源值乘数。 */
    public record Unit(String code, String label, String base, String scale, String semantic) {
    }

    private static final Map<String, Unit> UNITS = new LinkedHashMap<>();
    static {
        add("NUMBER", "数值", "NUMBER", "1", "NUMBER");
        add("MULTIPLE", "倍", "MULTIPLE", "1", "NUMBER");
        add("PERCENT", "百分数", "RATIO", "0.01", "PERCENT");
        add("RATIO", "比例", "RATIO", "1", "PERCENT");
        add("CNY", "元", "CNY", "1", "PRICE");
        add("POINT", "点", "POINT", "1", "PRICE");
        String[] prefixes = { "", "THOUSAND_", "TEN_THOUSAND_", "MILLION_", "HUNDRED_MILLION_", "BILLION_" };
        String[] labels = { "", "千", "万", "百万", "亿", "十亿" };
        String[] scales = { "1", "1000", "10000", "1000000", "100000000", "1000000000" };
        for (int i = 0; i < prefixes.length; i++) {
            if (i > 0)
                add(prefixes[i] + "CNY", labels[i] + "元", "CNY", scales[i], "AMOUNT");
            for (String[] kind : new String[][] { { "SHARE", "股" }, { "ITEM", "个" }, { "UNIT", "份" } })
                add(prefixes[i] + kind[0], labels[i] + kind[1], kind[0], scales[i], "QUANTITY");
        }
    }

    private MetricUnitPolicy() {
    }

    private static void add(String code, String label, String base, String scale, String semantic) {
        UNITS.put(code, new Unit(code, label, base, scale, semantic));
    }

    /** 只接受当前固定单位，拒绝跨计量种类的组合。 */
    public static Unit resolve(String semantic, String code) {
        if (semantic == null || semantic.isBlank())
            return new Unit("", "", "TEXT", "1", "");
        String fallback = switch (semantic) {
        case "PERCENT" -> "RATIO";
        case "PRICE", "AMOUNT" -> "CNY";
        case "QUANTITY" -> "SHARE";
        default -> "NUMBER";
        };
        String key = code == null || code.isBlank() ? fallback : code;
        Unit unit = UNITS.get(key);
        if (unit == null
                || !(unit.semantic().equals(semantic) || "AMOUNT".equals(semantic) && "CNY".equals(unit.code())))
            throw new IllegalArgumentException("单位与指标语义不匹配");
        return unit;
    }
}
