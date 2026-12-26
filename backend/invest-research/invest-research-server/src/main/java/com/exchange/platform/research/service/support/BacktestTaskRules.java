package com.exchange.platform.research.service.support;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.Set;
import com.exchange.platform.common.core.exception.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;

/** Strict business input; original date/decimal text is preserved rather than normalized. */
public final class BacktestTaskRules {
    /** Stateless input rules have no instances. */
    private BacktestTaskRules() {
    }

    /** Reject unknown controls and validate exact H-compatible capital and literal past dates. */
    public static void validate(JsonNode request, LocalDate today) {
        Set<String> required = Set.of("requestKey", "strategyId", "version", "startDate", "endDate", "initialCapital");
        if (request == null || !request.isObject()) {
            throw invalid("请求必须是对象");
        }
        Set<String> keys = StrategyDeclarationRules.keys(request);
        Set<String> allowed = new HashSet<>(required);
        allowed.add("benchmarkCode");
        if (!keys.containsAll(required) || !allowed.containsAll(keys)) {
            throw invalid("存在缺失或未知字段");
        }
        for (String key : keys) {
            if (!request.path(key).isTextual() || request.path(key).asText().isBlank()) {
                throw invalid(key + "必须为非空文本");
            }
        }
        if (!request.path("requestKey").asText().matches("[A-Za-z0-9-]{8,64}")) {
            throw invalid("requestKey格式非法");
        }
        if (!request.path("strategyId").asText().matches("[A-Za-z0-9-]{1,40}")) {
            throw invalid("strategyId格式非法");
        }
        if (!request.path("version").asText().matches("[0-9]{1,5}\\.[0-9]{1,5}\\.[0-9]{1,5}")) {
            throw invalid("version须为固定三段版本");
        }
        LocalDate start = date(request, "startDate");
        LocalDate end = date(request, "endDate");
        if (start.isAfter(end) || !end.isBefore(today)) {
            throw invalid("历史区间须起始不晚于结束，且结束早于北京时间今天");
        }
        if (java.time.temporal.ChronoUnit.DAYS.between(start, end) > 24900) {
            throw invalid("历史区间超过现有日历读取边界");
        }
        String money = request.path("initialCapital").asText();
        if (!money.matches("(0|[1-9][0-9]{0,15})(\\.[0-9]{1,2})?") || new BigDecimal(money).signum() <= 0) {
            throw invalid("initialCapital须为正十进制文本，最多16位整数及2位小数（统一H资金精度）");
        }
        if (request.has("benchmarkCode") && request.path("benchmarkCode").asText().length() > 64) {
            throw invalid("benchmarkCode过长");
        }
    }

    /** ISO date-only values exclude coercion, offsets and impossible calendar dates. */
    public static LocalDate date(JsonNode request, String key) {
        String value = request.path(key).asText();
        try {
            if (!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
                throw invalid(key + "须为ISO日期");
            }
            return LocalDate.parse(value);
        } catch (DateTimeParseException invalid) {
            throw invalid(key + "日期非法");
        }
    }

    /** Business diagnostics identify this configuration boundary. */
    private static BusinessException invalid(String message) {
        return new BusinessException(40001, "回测配置：" + message);
    }
}
