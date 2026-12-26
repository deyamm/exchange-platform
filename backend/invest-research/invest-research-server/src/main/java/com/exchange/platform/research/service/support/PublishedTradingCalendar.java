package com.exchange.platform.research.service.support;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import com.exchange.platform.analytics.api.enums.MasterDataType;
import com.exchange.platform.analytics.api.request.PublishedMasterDataQueryRequest;
import com.exchange.platform.analytics.client.MasterDataClient;
import com.exchange.platform.common.core.exception.BusinessException;

/** 只经A生产查询读取已发布公共日历，核对全部分页与身份，不直接读写A表。 */
@Component
public class PublishedTradingCalendar {
    private final MasterDataClient client;

    public PublishedTradingCalendar(MasterDataClient client) {
        this.client = client;
    }

    /** 明确请求有界自然日期集合；缺日由窗口规则在实际消费时拒绝。 */
    public Map<LocalDate, TradingDayWindow.Day> read(LocalDate anchor, boolean forward) {
        List<Object> dates = new ArrayList<>();
        for (int offset = 0; offset < TradingDayWindow.MAX_DAYS; offset++) {
            dates.add((forward ? anchor.plusDays(offset) : anchor.minusDays(offset)).toString());
        }
        Map<LocalDate, TradingDayWindow.Day> result = new HashMap<>();
        try {
            Long total = null;
            for (int page = 1; ; page++) {
                var response = client.publishedRows(new PublishedMasterDataQueryRequest(
                    MasterDataType.MARKET_TRADE_CAL, null, Map.of(), Map.of("cal_date", dates),
                    List.of(), "cal_date", true, page, 200));
                if (response == null || response.code() != 0 || response.data() == null
                        || response.data().records() == null) throw unavailable();
                var rows = response.data();
                if (total == null) total = rows.total();
                if (total < 0 || total > dates.size() || rows.total() != total
                        || rows.records().size() != Math.min(200L, total - (page - 1L) * 200L)) {
                    throw unavailable();
                }
                for (Map<String, Object> row : rows.records()) {
                    LocalDate date = LocalDate.parse(String.valueOf(row.get("cal_date")));
                    String open = String.valueOf(row.get("is_open"));
                    Object rawPrevious = row.get("pretrade_date");
                    LocalDate previous = rawPrevious == null ? null : LocalDate.parse(rawPrevious.toString());
                    if (!dates.contains(date.toString()) || !("0".equals(open) || "1".equals(open))
                            || previous != null && !previous.isBefore(date)
                            || result.putIfAbsent(date, new TradingDayWindow.Day(date, "1".equals(open), previous)) != null) {
                        throw unavailable();
                    }
                }
                if (result.size() == total) return Map.copyOf(result);
            }
        } catch (BusinessException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            throw unavailable();
        }
    }

    /** 分段读取同一发布日历，支持B原计划长区间；不裁剪或推测缺失日期。 */
    public Map<LocalDate, TradingDayWindow.Day> readRange(LocalDate start, LocalDate end) {
        if (start == null || end == null || start.isAfter(end)
                || java.time.temporal.ChronoUnit.DAYS.between(start, end) > 24900) {
            throw unavailable();
        }
        Map<LocalDate, TradingDayWindow.Day> result = new HashMap<>();
        LocalDate cursor = start;
        while (!cursor.isAfter(end)) {
            LocalDate last = cursor.plusDays(TradingDayWindow.MAX_DAYS - 1);
            if (last.isAfter(end)) {
                last = end;
            }
            Map<LocalDate, TradingDayWindow.Day> block = read(last, false);
            for (LocalDate date = cursor; !date.isAfter(last); date = date.plusDays(1)) {
                TradingDayWindow.Day day = block.get(date);
                if (day == null) {
                    throw unavailable();
                }
                result.put(date, day);
            }
            cursor = last.plusDays(1);
        }
        TradingDayWindow.Day previous = null;
        for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
            TradingDayWindow.Day day = result.get(date);
            if (previous != null && !java.util.Objects.equals(day.previousTradingDate(),
                    previous.open() ? previous.date() : previous.previousTradingDate())) {
                throw unavailable();
            }
            previous = day;
        }
        return Map.copyOf(result);
    }

    private BusinessException unavailable() {
        return new BusinessException(50301, "已发布交易日历查询失败或分页不完整，请补齐后重试");
    }
}
