package com.exchange.platform.analytics.service.support;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.exchange.platform.analytics.api.enums.MasterDataType;
import com.exchange.platform.analytics.api.request.PublishedMasterDataQueryRequest;
import com.exchange.platform.analytics.service.MasterDataService;
import com.exchange.platform.analytics.utils.masterdata.MasterDataValidator;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;

/** 通过统一主数据查询读取公共日历，向计算端传递已校验的日期快照。 */
public final class MasterDataCalendarReader {
    private static final int MAX_DAYS = 25000;

    private MasterDataCalendarReader() {
    }

    /** 分页有界读取已发布日历，并校验覆盖到执行日期。 */
    public static Map<String, Object> read(MasterDataService service, LocalDate asOf) {
        List<Map<String, Object>> rows = new ArrayList<>();
        boolean complete = false;
        for (int page = 1; page <= MAX_DAYS / 200 + 1 && !complete; page++) {
            PageResult<Map<String, Object>> response = service.queryPublished(new PublishedMasterDataQueryRequest(MasterDataType.MARKET_TRADE_CAL,null, Map.of(), Map.of(), List.of(), "cal_date", true, page, 200));
            if (response == null || response.records() == null || response.records().isEmpty()) {
                break;
            }
            for (Map<String, Object> row : response.records()) {
                LocalDate date = LocalDate.parse(row.get("cal_date").toString());
                if (date.isAfter(asOf)) {
                    complete = true;
                    break;
                }
                Map<String, Object> normalized = new LinkedHashMap<>();
                normalized.put("cal_date", date);
                normalized.put("is_open", new java.math.BigDecimal(row.get("is_open").toString()).intValueExact());
                normalized.put("pretrade_date", LocalDate.parse(row.get("pretrade_date").toString()));
                rows.add(normalized);
                if (rows.size() > MAX_DAYS) {
                    throw new BusinessException(40001, "公共交易日历超过读取上限");
                }
                if (date.equals(asOf)) {
                    complete = true;
                    break;
                }
            }
        }
        try {
            MasterDataValidator.validateCalendar(rows);
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(40001, ex.getMessage());
        }
        if (!rows.get(rows.size() - 1).get("cal_date").equals(asOf)) {
            throw new BusinessException(40001, "MARKET_TRADE_CAL 未覆盖执行日期：" + asOf);
        }
        return Map.of("typeCode", MasterDataType.MARKET_TRADE_CAL.name(), "rows", rows.stream().map(row -> Map.of(
                "cal_date", row.get("cal_date").toString(), "is_open", row.get("is_open"),
                "pretrade_date", row.get("pretrade_date").toString())).toList());
    }
}
