package com.exchange.platform.research.service.impl;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.data.client.DataServiceClient;
import com.exchange.platform.data.client.dto.PortfolioStructurePlan;
import com.exchange.platform.data.client.dto.PortfolioValuationPlan;
import com.exchange.platform.data.client.dto.PortfolioValuationResult;
import com.exchange.platform.research.entity.Portfolio;
import com.exchange.platform.research.entity.PortfolioConfiguration;
import com.exchange.platform.research.entity.PortfolioConfigurationMember;
import com.exchange.platform.research.entity.PortfolioSnapshot;
import com.exchange.platform.research.mapper.PortfolioConfigurationMemberMapper;
import com.exchange.platform.research.mapper.PortfolioMapper;
import com.exchange.platform.research.mapper.PortfolioSnapshotMapper;
import com.exchange.platform.research.mapper.PortfolioStructureMapper;
import com.exchange.platform.research.service.PortfolioStructureService;
import com.exchange.platform.research.service.support.AccountPortfolioIdentity;
import com.exchange.platform.research.service.support.PublishedTradingCalendar;
import com.exchange.platform.research.service.support.TradingDayWindow;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Java只组装P原事实和日历，正式统计交给Python；GET不触发估值/写账。 */
@Service
public class PortfolioStructureServiceImpl implements PortfolioStructureService {
    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
    private final PortfolioMapper portfolios;
    private final PortfolioConfigurationMemberMapper members;
    private final PortfolioSnapshotMapper snapshots;
    private final PortfolioStructureMapper structures;
    private final PublishedTradingCalendar calendar;
    private final DataServiceClient python;
    private final ObjectMapper json;
    private final Clock clock;

    /** 沿用P持久化、A日历及既有跨语言HTTP客户端，不依赖H/S/B。 */
    public PortfolioStructureServiceImpl(PortfolioMapper portfolios,
            PortfolioConfigurationMemberMapper members, PortfolioSnapshotMapper snapshots,
            PortfolioStructureMapper structures, PublishedTradingCalendar calendar,
            DataServiceClient python, ObjectMapper json, Clock clock) {
        this.portfolios = portfolios;
        this.members = members;
        this.snapshots = snapshots;
        this.structures = structures;
        this.calendar = calendar;
        this.python = python;
        this.json = json;
        this.clock = clock;
    }

    /** 同一只读一致视图防止修订途中混入新旧P事实；无锁、无状态回写。 */
    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public JsonNode analyze(String id, LocalDate asOfDate, LocalDate fromDate,
            LocalDate toDate, String weightBasis, int topN) {
        AccountPortfolioIdentity.requireIndependent(id);
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), SHANGHAI);
        validate(asOfDate, fromDate, toDate, weightBasis, topN, now.toLocalDate());
        Portfolio portfolio = portfolios.selectById(id);
        if (portfolio == null) {
            throw new BusinessException(40401, "组合不存在");
        }
        if (!"INDEPENDENT".equals(portfolio.getSource())) {
            throw new BusinessException(40903, "本接口仅支持独立组合来源");
        }
        LocalDateTime localAt = asOfDate.equals(now.toLocalDate()) ? now : asOfDate.atTime(LocalTime.MAX);
        // P-03 effective_at列保存UTC，业务日期/查询时点使用上海语义。
        LocalDateTime at = localAt.atZone(SHANGHAI).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
        PortfolioConfiguration configuration = structures.effective(id, at);
        if (configuration == null) {
            throw new BusinessException(40903, "指定日期没有已生效的P原配置");
        }
        List<PortfolioConfigurationMember> frozen = members.members(configuration.getId());
        List<PortfolioValuationPlan.Member> originalMembers = frozen.stream().map(member ->
            new PortfolioValuationPlan.Member(member.getAssetCode(), member.getAssetName(),
                member.getWeightRatio().toPlainString())).toList();
        List<PortfolioStructurePlan.Classification> classifications = frozen.stream().map(member ->
            new PortfolioStructurePlan.Classification(member.getAssetCode(), asOfDate,
                "P-03冻结完整身份；市场仅由交易所编码后缀确定，行业/板块无历史版本",
                market(member.getAssetCode()), null, null)).toList();
        PortfolioSnapshot selected = snapshots.current(id, asOfDate);
        if (selected != null && !configuration.getId().equals(selected.getConfigurationId())) {
            throw unavailable("同日快照与原生效配置不一致");
        }
        List<PortfolioSnapshot> rows = structures.observations(id, fromDate, toDate);
        if (rows.size() > 366) {
            throw unavailable("区间原快照数量超限");
        }
        List<PortfolioStructurePlan.Snapshot> observations = rows.stream().map(row -> original(id, row)).toList();
        List<LocalDate> dates = new ArrayList<>();
        String calendarDiagnostic = null;
        try {
            Map<LocalDate, TradingDayWindow.Day> days = calendar.readRange(fromDate, toDate);
            dates = days.values().stream().filter(TradingDayWindow.Day::open)
                .map(TradingDayWindow.Day::date).sorted(Comparator.naturalOrder()).toList();
        } catch (BusinessException failure) {
            // 分类/结构仍可读，但不能把没有日历证明的样本包装为完整区间。
            calendarDiagnostic = "观察区间已发布日历不可用：" + failure.getMessage();
        }
        PortfolioStructurePlan plan = new PortfolioStructurePlan(1, id, "INDEPENDENT", asOfDate,
            fromDate, toDate, weightBasis, topN, configuration.getId(), configuration.getEffectiveDate(),
            configuration.getAssetType(), originalMembers, selected == null ? null : original(id, selected),
            observations, dates, calendarDiagnostic, classifications);
        try {
            JsonNode result = python.evaluatePortfolioStructure(plan);
            verify(plan, result);
            return result;
        } catch (BusinessException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            throw unavailable("Python结构分析暂不可用或原事实校验失败");
        }
    }

    /** 有界日期/分母在服务层再校验，不能依赖页面输入限制。 */
    private void validate(LocalDate asOfDate, LocalDate fromDate, LocalDate toDate,
            String basis, int topN, LocalDate today) {
        if (asOfDate == null || fromDate == null || toDate == null || asOfDate.isAfter(today)
                || fromDate.isAfter(toDate) || toDate.isAfter(asOfDate)
                || ChronoUnit.DAYS.between(fromDate, toDate) >= 366
                || !("TOTAL".equals(basis) || "SECURITIES".equals(basis)) || topN < 1 || topN > 500) {
            throw new BusinessException(40001, "日期须满足起日≤止日≤基准日≤今日，区间最多366自然日；分母TOTAL/SECURITIES，Top N为1～500");
        }
    }

    /** 仅稳定身份可确定的交易所后缀；不按当前行业/板块或名称猜测。 */
    private String market(String code) {
        if (code.endsWith(".SH")) {
            return "SSE";
        }
        if (code.endsWith(".SZ")) {
            return "SZSE";
        }
        if (code.endsWith(".BJ")) {
            return "BSE";
        }
        return null;
    }

    /** 原列与JSON身份、日期及修订必须一致，不会回退当前行情重新估值。 */
    private PortfolioStructurePlan.Snapshot original(String id, PortfolioSnapshot row) {
        try {
            PortfolioValuationResult result = json.readValue(row.getResultJson(), PortfolioValuationResult.class);
            if (result == null || !id.equals(row.getPortfolioId()) || !row.getTradeDate().equals(row.getCurrentSlot())
                    || row.getRevision() == null || row.getRevision() < 1
                    || result.schemaVersion() != 1 || !"p-theory-v1".equals(result.calculationVersion())
                    || !row.getTradeDate().equals(result.tradeDate())
                    || !row.getConfigurationId().equals(result.configurationId())
                    || result.netValue() == null || result.dailyReturn() == null
                    || result.members() == null || row.getNetValue() == null || row.getDailyReturn() == null
                    || row.getNetValue().compareTo(new BigDecimal(result.netValue())) != 0
                    || row.getDailyReturn().compareTo(new BigDecimal(result.dailyReturn())) != 0) {
                throw unavailable("P原快照身份/数值不一致");
            }
            return new PortfolioStructurePlan.Snapshot(row.getId(), row.getRevision(), result);
        } catch (JsonProcessingException | IllegalArgumentException failure) {
            throw unavailable("P原快照格式不合法");
        }
    }

    /** 校验计算身份、口径和原引用，拒绝旧版本或跨组合响应。 */
    private void verify(PortfolioStructurePlan plan, JsonNode result) {
        if (result == null || result.path("schemaVersion").asInt() != 1
                || !"p-structure-v1".equals(result.path("calculationVersion").asText())
                || !plan.portfolioId().equals(result.path("portfolioId").asText())
                || !plan.source().equals(result.path("source").asText())
                || !plan.configurationId().equals(result.path("configurationId").asText())
                || !plan.asOfDate().toString().equals(result.path("asOfDate").asText())
                || !plan.fromDate().toString().equals(result.path("fromDate").asText())
                || !plan.toDate().toString().equals(result.path("toDate").asText())
                || !plan.weightBasis().equals(result.path("weightBasis").asText())
                || !plan.effectiveDate().toString().equals(result.path("effectiveDate").asText())
                || plan.topN() != result.at("/concentration/topN").asInt()
                || (plan.snapshot() != null && plan.snapshot().revision() != result.path("snapshotRevision").asInt())
                || !Objects.equals(plan.snapshot() == null ? null : plan.snapshot().snapshotId(),
                    result.path("snapshotId").isNull() ? null : result.path("snapshotId").asText())
                || result.path("members").size() != plan.members().size()
                || !result.path("distributions").isObject() || !result.path("correlation").isObject()
                || result.at("/correlation/snapshots").size() != plan.observations().size()
                || !json.valueToTree(plan.expectedDates()).equals(result.at("/correlation/expectedDates"))) {
            throw unavailable("Python结果身份/版本/原引用不匹配");
        }
        for (int index = 0; index < plan.members().size(); index++) {
            JsonNode member = result.path("members").get(index);
            if (!plan.members().get(index).assetCode().equals(member.path("assetCode").asText())) {
                throw unavailable("Python成分身份不匹配");
            }
            verifyMetric(member.path("configuredWeight"));
            verifyMetric(member.path("currentWeight"));
            verifyMetric(member.path("deviation"));
        }
        verifyMetric(result.at("/cash/currentWeight"));
        verifyMetric(result.at("/concentration/topWeight"));
        if (!result.at("/correlation/pairs").isArray()) {
            throw unavailable("Python相关性明细格式不匹配");
        }
        for (JsonNode pair : result.at("/correlation/pairs")) {
            verifyMetric(pair.path("coefficient"));
            if (!pair.path("commonDates").isArray() || !pair.path("excludedDates").isArray()
                    || pair.path("sampleCount").asInt(-1) != pair.path("commonDates").size()
                    || pair.path("commonDates").size() + pair.path("excludedDates").size() != plan.expectedDates().size()) {
                throw unavailable("Python相关性共同样本数量不匹配");
            }
        }
        for (int index = 0; index < plan.observations().size(); index++) {
            PortfolioStructurePlan.Snapshot expected = plan.observations().get(index);
            JsonNode reference = result.at("/correlation/snapshots").get(index);
            if (!expected.snapshotId().equals(reference.path("snapshotId").asText())
                    || expected.revision() != reference.path("revision").asInt()
                    || !expected.result().tradeDate().toString().equals(reference.path("tradeDate").asText())) {
                throw unavailable("Python区间快照原引用不匹配");
            }
        }
    }

    /** 交换比率必须保持18位文本；未知保留null和明确原因，合法0不误判为缺失。 */
    private void verifyMetric(JsonNode metric) {
        boolean available = "AVAILABLE".equals(metric.path("status").asText());
        boolean unavailable = "UNAVAILABLE".equals(metric.path("status").asText());
        if (available && (!metric.path("value").isTextual()
                || !metric.path("value").asText().matches("-?(0|[1-9][0-9]{0,37})\\.[0-9]{18}"))
                || unavailable && (!metric.path("value").isNull() || metric.path("reason").asText().isBlank())
                || !available && !unavailable) {
            throw unavailable("Python数值/缺失协议不匹配");
        }
    }

    /** 依赖/事实错误沿用P局部错误码，不返回伪造空结果。 */
    private BusinessException unavailable(String message) {
        return new BusinessException(50303, "P-05 " + message);
    }
}
