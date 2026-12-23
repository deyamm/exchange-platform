package com.exchange.platform.data.client.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Python精确收益结果，数值文本及原快照身份由H再次核验后保存。 */
public record AccountReturnResult(int schemaVersion, String calculationVersion, LocalDate startDate,
        LocalDate endDate, List<Map<String, Object>> points, Map<String, Object> summary,
        Map<String, Object> benchmark) {
}
