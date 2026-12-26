package com.exchange.platform.research.service.support;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.data.client.dto.AccountReturnPlan;
import com.exchange.platform.data.client.dto.DatasetRowsQuery;
import com.exchange.platform.collection.api.response.execution.MetricDatasetExecutionView;
import com.exchange.platform.research.api.response.AccountSnapshotView;
import com.exchange.platform.research.entity.Account;
import com.exchange.platform.research.entity.AccountEvent;
import com.exchange.platform.research.mapper.AccountEventMapper;
import com.exchange.platform.research.service.AccountSnapshotService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Component;

/** 在账户锁内将H不可变原事实编译为可信收益计划，不重建过去持仓。 */
@Component
public class AccountReturnInputs {
    private final AccountSnapshotService snapshots;
    private final AccountEventMapper events;
    private final PublishedTradingCalendar calendars;
    private final DailyPriceData daily;
    private final AccountBenchmarkResolver benchmarks;
    private final ObjectMapper json;
    private final Clock clock;

    /** 复用H快照原读及既有M/A只读边界，不增加数据源或采集任务。 */
    public AccountReturnInputs(AccountSnapshotService snapshots, AccountEventMapper events,
            PublishedTradingCalendar calendars, DailyPriceData daily, AccountBenchmarkResolver benchmarks,
            ObjectMapper json, Clock clock) {
        this.snapshots = snapshots;
        this.events = events;
        this.calendars = calendars;
        this.daily = daily;
        this.benchmarks = benchmarks;
        this.json = json;
        this.clock = clock;
    }

    /** 校验完整日历、明确闭市边界；缺快照仍保留日期供计算返回诊断。 */
    public AccountReturnPlan compile(Account account, LocalDate start, LocalDate end) {
        return compile(account, start, end, null);
    }

    /** H历史输入从原INITIAL流水固定份额原点，不构造伪日终。 */
    public AccountReturnPlan compile(Account account, LocalDate start, LocalDate end,
            com.exchange.platform.research.service.AccountService.HistoricalContext context) {
        java.time.Instant asOf = context == null ? clock.instant() : context.businessTime().toInstant();
        if (asOf.isBefore(end.atTime(15, 0).atZone(TradingDayWindow.ZONE).toInstant())) {
            throw new BusinessException(40901, "收益终点尚未闭市");
        }
        Map<LocalDate, TradingDayWindow.Day> calendar = context == null ? calendars.read(end, false)
                : calendars.readRange(start, end);
        List<LocalDate> dates = new ArrayList<>();
        TradingDayWindow.Day previous = null;
        for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
            TradingDayWindow.Day day = calendar.get(date);
            if (day == null) {
                throw new BusinessException(50301, "收益区间交易日历不完整");
            }
            if (previous != null && !Objects.equals(day.previousTradingDate(),
                    previous.open() ? previous.date() : previous.previousTradingDate())) {
                throw new BusinessException(50301, "收益区间前交易日链不一致");
            }
            if (day.open()) {
                dates.add(date);
            }
            previous = day;
        }
        if (dates.isEmpty() || !dates.get(0).equals(start) || !dates.get(dates.size() - 1).equals(end)) {
            throw new BusinessException(40001, "收益起止日期必须为已发布交易日");
        }
        List<AccountSnapshotView> original = context == null ? snapshots.series(account.getId(), start, end)
                : snapshots.historicalSeries(context, account.getId(), start, end);
        if (original.stream().mapToLong(row -> row.positions().size()).sum() > 100000) {
            throw new BusinessException(40901, "历史收益明细超过100000条资源边界，未裁剪任何日期");
        }
        List<Map<String, Object>> sources = original.stream().map(this::snapshot).toList();
        List<AccountEvent> ledger = events.selectList(new QueryWrapper<AccountEvent>()
                .eq("account_id", account.getId()).last("LIMIT 20001"));
        if (ledger.size() > 20000) {
            throw new BusinessException(40901, "资金事件超过本次已验证收益规模，未保存结果");
        }
        List<Map<String, Object>> facts = ledger.stream().map(this::event).toList();
        Map<String, Object> origin = null;
        if (context != null) {
            AccountEvent initial = ledger.stream().filter(row -> "INITIAL".equals(row.getEventType())).findFirst()
                    .orElseThrow(() -> new BusinessException(40901, "历史账户缺少原初始资金事实"));
            if (ledger.stream().filter(row -> "INITIAL".equals(row.getEventType())).count() != 1) {
                throw new BusinessException(40901, "历史账户原初始资金不唯一");
            }
            if (!start.equals(initial.getBusinessTime().atOffset(java.time.ZoneOffset.UTC)
                    .atZoneSameInstant(TradingDayWindow.ZONE).toLocalDate())) {
                throw new BusinessException(40001, "历史收益必须从原INITIAL所在交易日开始");
            }
            origin = Map.of("eventId", initial.getId(), "version",
                    tree(initial.getResultJson()).required("version").longValue(),
                    "capital", initial.getCashAfter().toPlainString(), "shares",
                    initial.getSharesAfter().toPlainString(),
                    "segment", initial.getSegment(), "businessTime",
                    initial.getBusinessTime().atOffset(java.time.ZoneOffset.UTC).toString());
        }
        return new AccountReturnPlan(1, start, end, dates, sources, facts, benchmark(account, dates, context != null),
                origin);
    }

    /** 原输入中的Decimal通过BigDecimal树解析，禁止默认DoubleNode丢失份额精度。 */
    private Map<String, Object> snapshot(AccountSnapshotView source) {
        JsonNode basis = tree(source.basisJson());
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("tradeDate", source.tradeDate());
        value.put("snapshotId", source.id());
        value.put("status", source.status());
        value.put("accountVersion", source.accountVersion());
        value.put("ledgerCount", basis.required("ledgerCount").longValue());
        value.put("cash", source.cash());
        value.put("frozen", source.frozen());
        value.put("marketValue", source.marketValue());
        value.put("totalAssets", source.totalAssets());
        value.put("shares", basis.required("shares").decimalValue().toPlainString());
        value.put("segment", basis.required("segment").intValue());
        List<Map<String, Object>> holdings = new ArrayList<>();
        for (JsonNode item : basis.required("holdings")) {
            Map<String, Object> holding = new LinkedHashMap<>();
            for (String field : List.of("assetCode", "quantity", "averageCost", "realizedPnl", "fees")) {
                JsonNode original = item.required(field);
                holding.put(field, original.isNumber() ? original.decimalValue().toPlainString() : original.asText());
            }
            holdings.add(holding);
        }
        value.put("holdings", holdings);
        value.put("positions", source.positions().stream().map(item -> Map.<String, Object>of(
            "assetCode", item.assetCode(), "quantity", item.quantity(), "price", item.price(),
            "marketValue", item.marketValue())).toList());
        return value;
    }

    /** 原响应的账户version是已有单调账务身份，不能按事件随机ID推断水位。 */
    private Map<String, Object> event(AccountEvent source) {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("id", source.getId());
        value.put("version", tree(source.getResultJson()).required("version").longValue());
        value.put("eventType", source.getEventType());
        value.put("cashDelta", source.getCashDelta().toPlainString());
        value.put("frozenDelta", source.getFrozenDelta().toPlainString());
        value.put("cashBefore", source.getCashBefore().toPlainString());
        value.put("cashAfter", source.getCashAfter().toPlainString());
        value.put("sharesBefore", source.getSharesBefore().toPlainString());
        value.put("sharesAfter", source.getSharesAfter().toPlainString());
        value.put("segment", source.getSegment());
        value.put("calculation", source.getCalculationJson() == null ? null : tree(source.getCalculationJson()));
        return value;
    }

    /** 未选基准零调用；只读固定指数Dataset，口径列没有绑定时明确交给计算返回未知。 */
    private AccountReturnPlan.Benchmark benchmark(Account account, List<LocalDate> dates, boolean historical) {
        if (account.getBenchmarkCode() == null) {
            return new AccountReturnPlan.Benchmark("NOT_CONFIGURED", null, null, "未配置基准", List.of());
        }
        try {
            if (!historical) benchmarks.resolve(account.getBenchmarkCode());
            MetricDatasetExecutionView binding = daily.binding("DS_INDEX_DAILY_PRICE", "INDEX");
            List<String> fields = new ArrayList<>(List.of("full_symbol", "trade_date", "close"));
            Map<String, String> columns = new LinkedHashMap<>();
            for (String optional : List.of("series_type", "return_basis")) {
                if (binding.getFields().containsKey(optional)) {
                    fields.add(optional);
                }
            }
            for (String field : fields) {
                String physical = binding.getFields().get(field);
                if (physical == null || physical.isBlank()) {
                    throw new BusinessException(50301, "基准绑定不完整");
                }
                columns.put(field, physical);
            }
            List<DatasetRowsQuery> reads = dates.stream().map(date -> daily.read(binding, fields, columns,
                account.getBenchmarkCode(), date)).toList();
            return new AccountReturnPlan.Benchmark("READY", account.getBenchmarkCode(), account.getBenchmarkName(), null, reads);
        } catch (BusinessException failure) {
            return new AccountReturnPlan.Benchmark("UNAVAILABLE", account.getBenchmarkCode(), account.getBenchmarkName(),
                "基准身份或日线绑定暂不可用，账户收益仍可独立使用", List.of());
        }
    }

    /** 只解析本域保存的原JSON，保留所有Decimal精度。 */
    private JsonNode tree(String value) {
        try {
            return json.reader().with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).readTree(value);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("H原收益输入无法读取", failure);
        }
    }
}
