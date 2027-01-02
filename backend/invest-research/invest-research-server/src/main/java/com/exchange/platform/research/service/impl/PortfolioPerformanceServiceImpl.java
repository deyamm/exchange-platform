package com.exchange.platform.research.service.impl;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.data.client.DataServiceClient;
import com.exchange.platform.data.client.dto.AccountReturnPlan;
import com.exchange.platform.data.client.dto.DatasetRowsQuery;
import com.exchange.platform.data.client.dto.PortfolioPerformancePlan;
import com.exchange.platform.data.client.dto.PortfolioValuationResult;
import com.exchange.platform.collection.api.response.execution.MetricDatasetExecutionView;
import com.exchange.platform.research.entity.Portfolio;
import com.exchange.platform.research.entity.PortfolioConfiguration;
import com.exchange.platform.research.entity.PortfolioSnapshot;
import com.exchange.platform.research.mapper.PortfolioMapper;
import com.exchange.platform.research.mapper.PortfolioConfigurationMemberMapper;
import com.exchange.platform.research.entity.PortfolioConfigurationMember;
import com.exchange.platform.research.mapper.PortfolioConfigurationMapper;
import com.exchange.platform.research.mapper.PortfolioSnapshotMapper;
import com.exchange.platform.research.mapper.PortfolioPerformanceMapper;
import com.exchange.platform.research.service.PortfolioPerformanceService;
import com.exchange.platform.research.service.support.AccountPortfolioIdentity;
import com.exchange.platform.research.service.support.DailyPriceData;
import com.exchange.platform.research.service.support.PublishedTradingCalendar;
import com.exchange.platform.research.service.support.TradingDayWindow;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** 只读P账务事实；Python承接确定性绩效，Java不重复计算。 */
@Service
public class PortfolioPerformanceServiceImpl implements PortfolioPerformanceService {
    private final PortfolioMapper portfolios;
    private final PortfolioSnapshotMapper snapshots;
    private final PortfolioConfigurationMapper configurations;
    private final PortfolioConfigurationMemberMapper configurationMembers;
    private final PortfolioPerformanceMapper reads;
    private final PublishedTradingCalendar calendar;
    private final DailyPriceData prices;
    private final DataServiceClient python;
    private final ObjectMapper json;
    private final Clock clock;
    private final String riskId;
    private final String riskDaily;

    /** 共享原持久化/受控行情/统一绩效配置，不引入H/S/B对象依赖。 */
    public PortfolioPerformanceServiceImpl(PortfolioMapper portfolios, PortfolioSnapshotMapper snapshots,
            PortfolioConfigurationMapper configurations, PortfolioConfigurationMemberMapper configurationMembers,
            PortfolioPerformanceMapper reads,
            PublishedTradingCalendar calendar, DailyPriceData prices, DataServiceClient python,
            ObjectMapper json, Clock clock,
            @Value("${investment.performance.risk-free-config-id:}") String riskId,
            @Value("${investment.performance.risk-free-daily:}") String riskDaily) {
        this.portfolios = portfolios;
        this.snapshots = snapshots;
        this.configurations = configurations;
        this.configurationMembers = configurationMembers;
        this.reads = reads;
        this.calendar = calendar;
        this.prices = prices;
        this.python = python;
        this.json = json;
        this.clock = clock;
        this.riskId = riskId;
        this.riskDaily = riskDaily;
    }

    /** 一致只读视图内绑定原列及JSON，缺日不补造净值。 */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public JsonNode analyze(String id, LocalDate from, LocalDate to, String endSnapshotId) {
        AccountPortfolioIdentity.requireIndependent(id);
        if (from == null || to == null || from.isAfter(to)
                || to.isAfter(LocalDate.now(clock.withZone(ZoneId.of("Asia/Shanghai"))))
                || ChronoUnit.DAYS.between(from, to) >= 3660
                || endSnapshotId != null && endSnapshotId.length() > 40) {
            throw new BusinessException(40001, "起止日期须有效且不晚于今日，区间最多3660自然日");
        }
        Portfolio portfolio = portfolios.selectById(id);
        if (portfolio == null) {
            throw new BusinessException(40401, "组合不存在");
        }
        if (!"INDEPENDENT".equals(portfolio.getSource())) {
            throw new BusinessException(40903, "本接口仅支持独立组合");
        }
        List<PortfolioSnapshot> rows = new ArrayList<>();
        if (endSnapshotId == null || endSnapshotId.isBlank()) {
            endSnapshotId = null;
            rows.addAll(reads.observations(id, from, to));
        } else {
            PortfolioSnapshot cursor = owned(id, endSnapshotId);
            if (!cursor.getTradeDate().equals(to)) {
                throw new BusinessException(40001, "末端快照日期须等于查询止日");
            }
            HashSet<String> seen = new HashSet<>();
            while (cursor != null && !cursor.getTradeDate().isBefore(from)) {
                if (!seen.add(cursor.getId()) || rows.size() >= 3660) {
                    throw unavailable("原前序链重复或超限");
                }
                rows.add(cursor);
                cursor = cursor.getPreviousSnapshotId() == null ? null : owned(id, cursor.getPreviousSnapshotId());
            }
            Collections.reverse(rows);
        }
        if (rows.size() > 3660) {
            throw unavailable("快照超限");
        }
        List<PortfolioPerformancePlan.Snapshot> originals = rows.stream().map(row -> original(id, row)).toList();
        if (originals.stream().mapToLong(row -> row.result().members().size()).sum() > 100000) {
            throw unavailable("区间成分超过100000行，未裁剪日期");
        }
        PortfolioPerformancePlan.Snapshot baseline = rows.isEmpty() || rows.get(0).getPreviousSnapshotId() == null
            ? null : original(id, owned(id, rows.get(0).getPreviousSnapshotId()));
        List<LocalDate> dates = new ArrayList<>();
        String diagnostic = null;
        try {
            Map<LocalDate, TradingDayWindow.Day> days = calendar.readRange(from, to);
            dates = days.values().stream().filter(TradingDayWindow.Day::open)
                .map(TradingDayWindow.Day::date).sorted().toList();
        } catch (BusinessException failure) {
            diagnostic = "已发布日历不可用，不能证明区间完整性：" + failure.getMessage();
        }
        List<LocalDate> benchmarkDates = new ArrayList<>();
        if (!originals.isEmpty()) {
            benchmarkDates.add(originals.get(0).result().previousDate());
        }
        benchmarkDates.addAll(dates);
        PortfolioPerformancePlan plan = new PortfolioPerformancePlan(1, id, "INDEPENDENT", from, to,
            endSnapshotId, originals, baseline, dates, diagnostic, benchmark(portfolio, benchmarkDates),
            riskId.isBlank() ? null : riskId, riskDaily.isBlank() ? null : riskDaily);
        try {
            if (json.writeValueAsBytes(plan).length > 8 * 1024 * 1024) {
                throw unavailable("原输入超过8MiB，未裁剪事实");
            }
            JsonNode result = python.evaluatePortfolioPerformance(plan);
            verify(plan, result);
            return result;
        } catch (BusinessException failure) {
            throw failure;
        } catch (RuntimeException | JsonProcessingException failure) {
            throw unavailable("计算服务不可用或账务事实校验失败");
        }
    }

    /** 精确所属组合记录编号；可以读失效修订，不能串入其他组合。 */
    private PortfolioSnapshot owned(String id, String snapshotId) {
        PortfolioSnapshot row = snapshots.selectById(snapshotId);
        if (row == null || !id.equals(row.getPortfolioId())) {
            throw new BusinessException(40401, "快照不存在或不属于组合");
        }
        return row;
    }

    /** 原配置类别/前序/修订和数值同行核对，不读取当前成员。 */
    private PortfolioPerformancePlan.Snapshot original(String id, PortfolioSnapshot row) {
        try {
            PortfolioValuationResult result = json.readValue(row.getResultJson(), PortfolioValuationResult.class);
            PortfolioConfiguration config = configurations.selectById(row.getConfigurationId());
            if (result == null || config == null || !id.equals(row.getPortfolioId())
                    || !id.equals(config.getPortfolioId()) || row.getRevision() == null || row.getRevision() < 1
                    || result.schemaVersion() != 1 || !"p-theory-v1".equals(result.calculationVersion())
                    || !row.getTradeDate().equals(result.tradeDate())
                    || row.getCurrentSlot() != null && !row.getTradeDate().equals(row.getCurrentSlot())
                    || !row.getConfigurationId().equals(result.configurationId())
                    || result.members() == null || row.getNetValue() == null || row.getDailyReturn() == null
                    || row.getNetValue().compareTo(new BigDecimal(result.netValue())) != 0
                    || row.getDailyReturn().compareTo(new BigDecimal(result.dailyReturn())) != 0) {
                throw unavailable("原列/JSON/配置身份不一致");
            }
            List<PortfolioConfigurationMember> frozen = configurationMembers.members(config.getId());
            Map<String, PortfolioConfigurationMember> byCode = new LinkedHashMap<>();
            for (PortfolioConfigurationMember member : frozen) {
                byCode.put(member.getAssetCode(), member);
            }
            if (byCode.size() != result.members().size()) {
                throw unavailable("原配置成员数量不匹配");
            }
            for (PortfolioValuationResult.Position member : result.members()) {
                PortfolioConfigurationMember expected = byCode.remove(member.assetCode());
                if (expected == null || !Objects.equals(expected.getAssetName(), member.assetName())
                        || expected.getWeightRatio().compareTo(new BigDecimal(member.configuredWeight())) != 0) {
                    throw unavailable("原配置成员身份/权重不匹配");
                }
            }
            return new PortfolioPerformancePlan.Snapshot(row.getId(), row.getRevision(), row.getPreviousSnapshotId(),
                row.getCurrentSlot() != null, config.getAssetType(), result);
        } catch (JsonProcessingException | IllegalArgumentException failure) {
            throw unavailable("快照格式非法");
        }
    }

    /** 配置基准只绑定BD-09；口径从来源字段确认，不凭指数名称猜复权。 */
    private AccountReturnPlan.Benchmark benchmark(Portfolio portfolio, List<LocalDate> dates) {
        if (portfolio.getBenchmarkCode() == null) {
            return new AccountReturnPlan.Benchmark("NOT_CONFIGURED", null, null, "未配置基准", List.of());
        }
        try {
            MetricDatasetExecutionView binding = prices.binding("DS_INDEX_DAILY_PRICE", "INDEX");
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
                    throw unavailable("基准绑定不完整");
                }
                columns.put(field, physical);
            }
            List<DatasetRowsQuery> queries = dates.stream().map(date -> prices.read(binding, fields, columns,
                portfolio.getBenchmarkCode(), date)).toList();
            return new AccountReturnPlan.Benchmark("READY", portfolio.getBenchmarkCode(), portfolio.getBenchmarkName(), null, queries);
        } catch (BusinessException failure) {
            return new AccountReturnPlan.Benchmark("UNAVAILABLE", portfolio.getBenchmarkCode(), portfolio.getBenchmarkName(),
                "基准日线绑定不可用；理论表现仍可独立读取", List.of());
        }
    }

    /** 逐日核验响应引用、版本、日期及精确原值，拒绝错组合/缺点。 */
    private void verify(PortfolioPerformancePlan plan, JsonNode result) throws JsonProcessingException {
        if (result == null || result.path("schemaVersion").asInt() != 1
                || !"p-performance-v1".equals(result.path("calculationVersion").asText())
                || !plan.portfolioId().equals(result.path("portfolioId").asText())
                || !"INDEPENDENT".equals(result.path("source").asText())
                || !plan.fromDate().toString().equals(result.path("fromDate").asText())
                || !plan.toDate().toString().equals(result.path("toDate").asText())
                || !Objects.equals(plan.endSnapshotId(), result.path("endSnapshotId").textValue())
                || !Objects.equals(plan.benchmark().code(), result.at("/benchmark/code").textValue())
                || !json.valueToTree(plan.expectedDates()).equals(result.at("/rules/expectedDates"))
                || result.path("points").size() != plan.observations().size()
                || !result.path("contributions").isObject() || !result.path("weighted").isObject()
                || !result.path("equal").isObject() || json.writeValueAsBytes(result).length > 8 * 1024 * 1024) {
            throw unavailable("结果身份/版本/资源边界不匹配");
        }
        verifyMetrics(result);
        for (int i = 0; i < plan.observations().size(); i++) {
            PortfolioPerformancePlan.Snapshot expected = plan.observations().get(i);
            JsonNode point = result.path("points").get(i);
            if (!expected.snapshotId().equals(point.path("snapshotId").asText())
                    || expected.revision() != point.path("revision").asInt()
                    || !expected.result().configurationId().equals(point.path("configurationId").asText())
                    || !expected.result().tradeDate().toString().equals(point.path("tradeDate").asText())
                    || !expected.result().netValue().equals(point.path("nav").asText())
                    || !expected.result().equalNetValue().equals(point.path("equalNav").asText())) {
                throw unavailable("逐日引用/数值不匹配");
            }
        }
    }

    /** 所有正式指标必须遵守18位Decimal文本及不可用原因协议。 */
    private void verifyMetrics(JsonNode node) {
        if (node.isObject() && node.has("status") && node.has("value")) {
            String status = node.path("status").asText();
            if ("AVAILABLE".equals(status)) {
                if (!node.path("value").isTextual()
                        || !node.path("value").asText().matches("-?(0|[1-9][0-9]{0,37})\\.[0-9]{18}")) {
                    throw unavailable("指标数值协议不一致");
                }
            } else if (!"UNAVAILABLE".equals(status) || !node.path("value").isNull()
                    || node.path("reason").asText().isBlank()) {
                throw unavailable("指标缺失协议不一致");
            }
        }
        if (node.isContainerNode()) {
            for (JsonNode child : node) {
                verifyMetrics(child);
            }
        }
    }

    /** 已有P局部依赖错误码，不吞错为空成功。 */
    private BusinessException unavailable(String message) {
        return new BusinessException(50303, "P-06/P-07 " + message);
    }
}
