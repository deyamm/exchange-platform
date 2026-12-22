package com.exchange.platform.research.service.support;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Component;
import com.exchange.platform.common.core.exception.BusinessException;

/** 无状态的统一09:15规则，只有已验证日历可决定窗口；不拥有P/H运行状态。 */
@Component
public class TradingDayWindow {
    public static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final LocalTime CUTOVER = LocalTime.of(9, 15);
    public static final int MAX_DAYS = 370;

    /** 保留日历前交易日以核验自然日连续性及交易链。 */
    public record Day(LocalDate date, boolean open, LocalDate previousTradingDate) { }

    /** 日期切换点总是北京时间09:15，不依赖宿主机时区。 */
    public Instant cutover(LocalDate date) {
        return date.atTime(CUTOVER).atZone(ZONE).toInstant();
    }

    /** 选严格晚于提交时点的首个开市日，缺失日期禁止猜测。 */
    public LocalDate next(Instant submitted, Map<LocalDate, Day> days) {
        LocalDate start = submitted.atZone(ZONE).toLocalDate();
        Day previous = null;
        for (int offset = 0; offset < MAX_DAYS; offset++) {
            Day day = require(days, start.plusDays(offset));
            if (previous != null) {
                LocalDate expected = previous.open() ? previous.date() : previous.previousTradingDate();
                if (!Objects.equals(expected, day.previousTradingDate())) {
                    throw unavailable("前一交易日链不一致：" + day.date());
                }
            }
            if (day.open() && cutover(day.date()).isAfter(submitted)) {
                return day.date();
            }
            previous = day;
        }
        throw unavailable("前瞻超过" + MAX_DAYS + "自然日");
    }

    /** 归档截止包含当天（若为交易日）；缺失或断链不能冻结错误截止。 */
    public LocalDate lastOnOrBefore(LocalDate date, Map<LocalDate, Day> days) {
        Day next = null;
        for (int offset = 0; offset < MAX_DAYS; offset++) {
            Day day = require(days, date.minusDays(offset));
            if (next != null) {
                LocalDate expected = day.open() ? day.date() : day.previousTradingDate();
                if (!Objects.equals(expected, next.previousTradingDate())) {
                    throw unavailable("归档前一交易日链不一致：" + next.date());
                }
            }
            if (day.open()) return day.date();
            next = day;
        }
        throw unavailable("回溯超过" + MAX_DAYS + "自然日");
    }

    private Day require(Map<LocalDate, Day> days, LocalDate date) {
        Day day = days.get(date);
        if (day == null || !date.equals(day.date()) || day.previousTradingDate() != null
                && !day.previousTradingDate().isBefore(date)) {
            throw unavailable("未完整覆盖或记录无效：" + date);
        }
        return day;
    }

    private BusinessException unavailable(String reason) {
        return new BusinessException(50301, "已发布交易日历不可用：" + reason);
    }
}
