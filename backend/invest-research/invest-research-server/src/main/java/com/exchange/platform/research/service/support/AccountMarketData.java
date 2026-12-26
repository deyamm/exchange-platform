package com.exchange.platform.research.service.support;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.data.client.DataServiceClient;
import com.exchange.platform.data.client.dto.AccountMarketPlan;
import com.exchange.platform.data.client.dto.AccountMarketResult;

/** H日线输入经M绑定和Python来源适配，不接受客户端物理表或价格。 */
@Component
public class AccountMarketData {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(AccountMarketData.class);
    private final DailyPriceData daily;
    private final DataServiceClient python;
    private final PublishedTradingCalendar calendars;
    private final TradingDayWindow window;

    public AccountMarketData(DailyPriceData daily, DataServiceClient python,
            PublishedTradingCalendar calendars, TradingDayWindow window) {
        this.daily = daily;
        this.python = python;
        this.calendars = calendars;
        this.window = window;
    }

    /** 保存当次可信读取计划到来源证据；已有报价/计算字段保持兼容。 */
    public AccountMarketResult evaluate(String code, LocalDate effectiveDate, LocalDate previousTradeDate,
            Instant visibleAt, boolean valuation) {
        LocalDate localDate = visibleAt.atZone(TradingDayWindow.ZONE).toLocalDate();
        LocalDate lastClosed = visibleAt.atZone(TradingDayWindow.ZONE).toLocalTime().isBefore(java.time.LocalTime.of(15, 0))
            ? localDate.minusDays(1) : localDate;
        LocalDate first = valuation ? effectiveDate : previousTradeDate;
        if (first.isAfter(lastClosed)) first = lastClosed;
        var days = calendars.read(first, false);
        java.util.ArrayList<LocalDate> dates = new java.util.ArrayList<>();
        LocalDate cursor = window.lastOnOrBefore(first, days);
        for (int i = 0; i < 30 && cursor != null && days.containsKey(cursor); i++) {
            dates.add(cursor);
            var day = days.get(cursor);
            cursor = day.previousTradingDate();
        }
        var plan = new AccountMarketPlan(1, code, effectiveDate, visibleAt.toString(),
            valuation ? "VALUATION" : "REFERENCE", daily.stockReads(code, dates));
        try {
            AccountMarketResult result = python.evaluateAccountMarket(plan);
            if (result == null || result.schemaVersion() != 1 || !"h-market-v1".equals(result.calculationVersion())
                    || !code.equals(result.assetCode()) || !effectiveDate.equals(result.effectiveDate())
                    || result.sourceDate() == null || result.sourceDate().isAfter(effectiveDate)
                    || result.close() == null || result.referencePrice() == null
                    || new java.math.BigDecimal(result.close()).signum() <= 0
                    || new java.math.BigDecimal(result.referencePrice()).signum() <= 0
                    || result.events() == null || result.evidence() == null) {
                throw new IllegalArgumentException("invalid H market response");
            }
            Map<String, Object> evidence = new LinkedHashMap<>(result.evidence());
            evidence.put("inputPlan", plan);
            return new AccountMarketResult(result.schemaVersion(), result.calculationVersion(), result.assetCode(),
                result.effectiveDate(), result.sourceDate(), result.close(), result.referencePrice(),
                result.suspended(), result.events(), evidence);
        } catch (RuntimeException failure) {
            LOG.warn("H market input unavailable for {} effective {} visible {}: {}", code, effectiveDate, visibleAt, failure.toString());
            throw new BusinessException(50301, "H股票参考价或估值数据暂不可用，拒绝提交 date=" + effectiveDate
                    + ";target=" + code + ";source=DS_STOCK_DAILY_PRICE/COMPANY_ACTION;field="
                    + (valuation ? "close" : "pre_close/referencePrice") + ";phase="
                    + (valuation ? "VALUATION" : "REFERENCE"));
        }
    }
}
