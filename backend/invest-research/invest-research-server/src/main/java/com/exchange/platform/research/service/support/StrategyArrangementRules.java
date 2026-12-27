package com.exchange.platform.research.service.support;

import com.exchange.platform.common.core.exception.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalTime;

/** Shared fixed-event schedule validation for S admission and H replacement preflight. */
public final class StrategyArrangementRules {
    private StrategyArrangementRules() { }

    public static void validate(JsonNode arrangement, JsonNode configured) {
        if (arrangement == null || !arrangement.isObject() || configured.isEmpty()
                || !StrategyDeclarationRules.keys(arrangement).equals(StrategyDeclarationRules.keys(configured))) {
            throw new BusinessException(40001, "运行安排须恰好覆盖原版本事件");
        }
        for (JsonNode value : arrangement) {
            if (!value.isTextual() || !value.asText().matches("[0-2][0-9]:[0-5][0-9]:[0-5][0-9]")) {
                throw new BusinessException(40001, "运行时间须为上海本地HH:mm:ss");
            }
            try {
                LocalTime.parse(value.asText());
            } catch (java.time.DateTimeException failure) {
                throw new BusinessException(40001, "运行时间非法");
            }
        }
    }
}
