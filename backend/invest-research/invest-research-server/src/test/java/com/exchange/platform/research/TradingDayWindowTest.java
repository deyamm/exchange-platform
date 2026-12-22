package com.exchange.platform.research;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import com.exchange.platform.research.service.support.TradingDayWindow;
import com.exchange.platform.research.service.support.PublishedTradingCalendar;
import com.exchange.platform.analytics.client.MasterDataClient;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.common.core.result.ApiResponse;

/** 已知日期和独立期望核对边界，日历桩仅验证规则与分页拒绝，不当作真实A集成。 */
class TradingDayWindowTest {
    private final TradingDayWindow rule = new TradingDayWindow();
    private final LocalDate thursday = LocalDate.of(2026, 12, 17);

    private Map<LocalDate, TradingDayWindow.Day> days() {
        Map<LocalDate, TradingDayWindow.Day> result = new HashMap<>();
        LocalDate previous = thursday.minusDays(1);
        for (int offset = 0; offset < 12; offset++) {
            LocalDate date = thursday.plusDays(offset);
            boolean open = date.getDayOfWeek().getValue() < 6 && !date.equals(LocalDate.of(2026, 12, 21));
            result.put(date, new TradingDayWindow.Day(date, open, previous));
            if (open) previous = date;
        }
        return result;
    }

    @Test
    void selectsStrictlyLaterCutoverAcrossWeekendAndHoliday() {
        var calendar = days();
        assertThat(rule.next(Instant.parse("2026-12-17T01:14:00Z"), calendar)).isEqualTo(thursday);
        assertThat(rule.next(Instant.parse("2026-12-17T01:15:00Z"), calendar)).isEqualTo(thursday.plusDays(1));
        assertThat(rule.next(Instant.parse("2026-12-17T01:15:00.001Z"), calendar)).isEqualTo(thursday.plusDays(1));
        assertThat(rule.next(Instant.parse("2026-12-18T01:15:00Z"), calendar)).isEqualTo(thursday.plusDays(5));
        assertThat(rule.next(Instant.parse("2026-12-19T16:00:00Z"), calendar)).isEqualTo(thursday.plusDays(5));
        assertThat(rule.cutover(thursday)).isEqualTo(Instant.parse("2026-12-17T01:15:00Z"));
        assertThat(rule.lastOnOrBefore(thursday.plusDays(4), calendar)).isEqualTo(thursday.plusDays(1));
    }

    @Test
    void refusesCoverageEdgesMissingDatesAndBrokenPreviousChain() {
        var calendar = days();
        assertThatThrownBy(() -> rule.next(Instant.parse("2026-12-16T01:14:00Z"), calendar)).hasMessageContaining("未完整覆盖");
        calendar.remove(thursday.plusDays(2));
        assertThatThrownBy(() -> rule.next(Instant.parse("2026-12-18T01:15:00Z"), calendar)).hasMessageContaining("未完整覆盖");
        var broken = days();
        broken.put(thursday.plusDays(1), new TradingDayWindow.Day(thursday.plusDays(1), true, thursday.minusDays(1)));
        assertThatThrownBy(() -> rule.next(Instant.parse("2026-12-17T01:15:00Z"), broken)).hasMessageContaining("链不一致");
    }

    @Test
    void calendarAdapterRequiresCompleteStablePagesAndUniqueIdentity() {
        MasterDataClient client = mock(MasterDataClient.class);
        List<Map<String, Object>> first = new ArrayList<>();
        for (int offset = 0; offset < 200; offset++) first.add(Map.of("cal_date", thursday.plusDays(offset).toString(), "is_open", 1));
        when(client.publishedRows(any())).thenReturn(
            ApiResponse.success(new PageResult<>(1, 200, 201, first), "test"),
            ApiResponse.success(new PageResult<>(2, 200, 201, List.of(Map.of("cal_date", thursday.plusDays(200).toString(), "is_open", 0))), "test"));
        assertThat(new PublishedTradingCalendar(client).read(thursday, true)).hasSize(201);
        reset(client);
        when(client.publishedRows(any())).thenReturn(
            ApiResponse.success(new PageResult<>(1, 200, 201, first), "test"),
            ApiResponse.success(new PageResult<>(2, 200, 201, List.of()), "test"));
        assertThatThrownBy(() -> new PublishedTradingCalendar(client).read(thursday, true)).hasMessageContaining("分页不完整");
        reset(client);
        when(client.publishedRows(any())).thenReturn(ApiResponse.success(new PageResult<>(1, 200, 2,
            List.of(first.get(0), first.get(0))), "test"));
        assertThatThrownBy(() -> new PublishedTradingCalendar(client).read(thursday, true)).hasMessageContaining("分页不完整");
        reset(client);
        when(client.publishedRows(any())).thenReturn(ApiResponse.success(new PageResult<>(1, 200, 1,
            List.of(Map.of("cal_date", thursday.toString(), "is_open", 3))), "test"));
        assertThatThrownBy(() -> new PublishedTradingCalendar(client).read(thursday, true)).hasMessageContaining("分页不完整");
    }
}
