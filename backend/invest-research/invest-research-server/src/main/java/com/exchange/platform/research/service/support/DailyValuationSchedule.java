package com.exchange.platform.research.service.support;

import com.exchange.platform.common.core.exception.BusinessException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Map;
import java.util.function.Function;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** 日终账务归属，与委托的交易生效窗口分别管理。 */
@Component
public class DailyValuationSchedule {
    private final PublishedTradingCalendar calendars;
    private final LocalTime time;

    /** 截止时刻统一使用上海时间。 */
    public DailyValuationSchedule(PublishedTradingCalendar calendars,
            @Value("${investment.daily.cutoff:17:30}") String cutoff) {
        this.calendars = calendars;
        this.time = LocalTime.parse(cutoff);
        if (time.isBefore(LocalTime.of(15, 0))) {
            throw new IllegalArgumentException("日终截止时刻不能早于收盘");
        }
    }

    /** 截止时刻本身计入下一交易日。 */
    public LocalDate accountingDate(Instant submitted) {
        return accountingDate(submitted, this::cutoff);
    }

    /** 已建日使用持久截止时刻，配置修改不改变当天归属。 */
    public LocalDate accountingDate(Instant submitted, Function<LocalDate, Instant> cutoffForDay) {
        LocalDate date = submitted.atZone(TradingDayWindow.ZONE).toLocalDate();
        Map<LocalDate, TradingDayWindow.Day> days = calendars.read(date, true);
        for (int offset = 0; offset < TradingDayWindow.MAX_DAYS; offset++) {
            LocalDate candidate = date.plusDays(offset);
            TradingDayWindow.Day day = days.get(candidate);
            if (day == null) {
                throw new BusinessException(50301, "账务归属交易日历不完整");
            }
            if (day.open() && submitted.isBefore(cutoffForDay.apply(candidate))) {
                return candidate;
            }
        }
        throw new BusinessException(50301, "找不到账务归属交易日");
    }

    /** 当日固定截止时间，不取实际执行或重试时间。 */
    public Instant cutoff(LocalDate date) {
        return date.atTime(time).atZone(TradingDayWindow.ZONE).toInstant();
    }

    /** 自动维护只推进已过截止时刻的交易日。 */
    public LocalDate latestClosed(Instant now) {
        LocalDate date = now.atZone(TradingDayWindow.ZONE).toLocalDate();
        Map<LocalDate, TradingDayWindow.Day> days = calendars.read(date, false);
        for (int offset = 0; offset < TradingDayWindow.MAX_DAYS; offset++) {
            LocalDate candidate = date.minusDays(offset);
            TradingDayWindow.Day day = days.get(candidate);
            if (day == null) {
                throw new BusinessException(50301, "日终交易日历不完整");
            }
            if (day.open() && !now.isBefore(cutoff(candidate))) {
                return candidate;
            }
        }
        throw new BusinessException(50301, "找不到已截止交易日");
    }
}
