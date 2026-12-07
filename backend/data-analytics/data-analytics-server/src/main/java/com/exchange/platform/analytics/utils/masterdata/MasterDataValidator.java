package com.exchange.platform.analytics.utils.masterdata;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.exchange.platform.analytics.api.registry.MasterDataTypeDefinition;
import com.exchange.platform.analytics.api.registry.MdFieldDefinition;
import com.exchange.platform.analytics.api.registry.ValidationRule;

public class MasterDataValidator {

    public static void validate(MasterDataTypeDefinition definition, List<Map<String, Object>> candidates) {
        Set<BusinessKey> keys = new HashSet<>();
        for (Map<String, Object> candidate : candidates) {
            for (MdFieldDefinition field : definition.fields()) {
                if (field.required() && candidate.get(field.fieldCode()) == null) {
                    throw new IllegalArgumentException("字段 " + field.fieldCode() + " 必填");
                }
            }
            Map<String, Object> keyValues = definition.businessKeyOf(candidate);
            if (!keys.add(new BusinessKey(keyValues)))
                throw new IllegalArgumentException("重复业务主键: " + keyValues);
        }
        for (ValidationRule rule : definition.validationRules()) {
            switch (rule.type()) {
            case "INTEGER_MIN" -> validateMin(rule, candidates);
            case "DATE_ORDER" -> validateDateOrder(rule, candidates);
            case "TRADE_CALENDAR" -> validateCalendar(candidates);
            default -> throw new IllegalArgumentException("不支持的主数据规则: " + rule.type());
            }
        }
    }

    public static void validateMin(ValidationRule rule, List<Map<String, Object>> rows) {
        String field = rule.arguments().get(0);
        int min = Integer.parseInt(rule.arguments().get(1));
        for (Map<String, Object> row : rows) {
            Object value = row.get(field);
            if (value != null && ((Number) value).intValue() < min)
                throw new IllegalArgumentException("字段 " + field + " 不得小于 " + min);
        }
    }

    public static void validateDateOrder(ValidationRule rule, List<Map<String, Object>> rows) {
        String from = rule.arguments().get(0), to = rule.arguments().get(1);
        for (Map<String, Object> row : rows) {
            Object left = row.get(from), right = row.get(to);
            if (left != null && right != null && ((LocalDate) left).isAfter((LocalDate) right))
                throw new IllegalArgumentException("字段 " + from + " 不得晚于 " + to);
        }
    }

    /** 校验公共日历自然日连续、开市标识及前一交易日链，禁止补造工作日。 */
    public static void validateCalendar(List<Map<String, Object>> rows) {
        List<Map<String, Object>> ordered = rows.stream().sorted(java.util.Comparator.comparing(row -> (LocalDate) row.get("cal_date")))
                .toList();
        if (ordered.isEmpty()) {
            throw new IllegalArgumentException("交易日历不能为空");
        }
        LocalDate previousDate = null;
        LocalDate lastOpen = null;
        for (Map<String, Object> row : ordered) {
            LocalDate current = (LocalDate) row.get("cal_date");
            LocalDate previousTrade = (LocalDate) row.get("pretrade_date");
            Object open = row.get("is_open");
            if (previousTrade == null && !current.equals(LocalDate.of(1990, 12, 19))) {
                throw new IllegalArgumentException("前一交易日不能为空：" + current);
            }
            if (!(Integer.valueOf(0).equals(open) || Integer.valueOf(1).equals(open))
                    || (previousTrade != null && !previousTrade.isBefore(current))) {
                throw new IllegalArgumentException("日历开市标识或前一交易日无效：" + current);
            }
            if (previousDate != null && !previousDate.plusDays(1).equals(current)) {
                throw new IllegalArgumentException("交易日历缺少自然日：" + previousDate.plusDays(1));
            }
            if (lastOpen != null && !lastOpen.equals(previousTrade)) {
                throw new IllegalArgumentException("前一交易日链不一致：" + current);
            }
            if (Integer.valueOf(1).equals(open)) {
                lastOpen = current;
            }
            previousDate = current;
        }
    }

    public static record BusinessKey(Map<String, Object> values) {
        public BusinessKey {
            values = Map.copyOf(new LinkedHashMap<>(values));
        }
    }
}
