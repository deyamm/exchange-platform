package com.exchange.platform.research.service.support;

import com.exchange.platform.common.core.exception.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;

/** 页面结果只用于核对，报告始终保存服务端计算值。 */
public final class ReportResultCheck {
    /** 仅提供结果核对方法。 */
    private ReportResultCheck() {
    }

    /** 事实变化后要求重新查询，避免保存与页面所见不同的结果。 */
    public static void verify(JsonNode expected, JsonNode actual) {
        if (expected != null && !expected.isNull() && !expected.equals(actual)) {
            throw new BusinessException(40901, "数据已变化，请重新查询后保存");
        }
    }
}
