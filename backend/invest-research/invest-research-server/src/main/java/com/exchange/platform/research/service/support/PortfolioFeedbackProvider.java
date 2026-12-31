package com.exchange.platform.research.service.support;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.research.api.response.PortfolioSnapshotView;
import com.exchange.platform.research.api.response.PortfolioValuationStateView;
import com.exchange.platform.research.api.response.StrategyAnalysisReference;
import com.exchange.platform.research.api.response.StrategyFeedbackView.Feedback;
import com.exchange.platform.research.api.response.StrategyFeedbackView.Reference;
import com.exchange.platform.research.entity.PortfolioAdoption;
import com.exchange.platform.research.entity.PortfolioConfiguration;
import com.exchange.platform.research.entity.PortfolioConfigurationMember;
import com.exchange.platform.research.entity.PortfolioPerformanceReport;
import com.exchange.platform.research.entity.PortfolioSnapshot;
import com.exchange.platform.research.mapper.PortfolioAdoptionMapper;
import com.exchange.platform.research.mapper.PortfolioConfigurationMapper;
import com.exchange.platform.research.mapper.PortfolioConfigurationMemberMapper;
import com.exchange.platform.research.mapper.PortfolioPerformanceReportMapper;
import com.exchange.platform.research.mapper.PortfolioSnapshotMapper;
import com.exchange.platform.research.service.PortfolioPerformanceReportService;
import com.exchange.platform.research.service.PortfolioStrategyService;
import com.exchange.platform.research.service.PortfolioValuationService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/** P-owned original adoption/configuration/NAV references; no source I/O or S ledger copies. */
@Component
public class PortfolioFeedbackProvider implements StrategyFeedbackProvider {
    private final PortfolioAdoptionMapper adoptions;
    private final PortfolioConfigurationMapper configurations;
    private final PortfolioSnapshotMapper snapshots;
    private final PortfolioPerformanceReportMapper reports;
    private final ObjectProvider<PortfolioPerformanceReportService> analyses;
    private final Clock clock;
    private final ObjectMapper json;
    private final PortfolioStrategyService strategy;
    private final PortfolioValuationService valuation;
    private final PortfolioConfigurationMemberMapper members;

    /** Existing S SPI receives only bounded P references and exact scope. */
    public PortfolioFeedbackProvider(PortfolioAdoptionMapper adoptions, PortfolioConfigurationMapper configurations,
        PortfolioSnapshotMapper snapshots, Clock clock,
        ObjectMapper json,
        PortfolioStrategyService strategy,
        PortfolioValuationService valuation,
        PortfolioConfigurationMemberMapper members,
        PortfolioPerformanceReportMapper reports,
        ObjectProvider<PortfolioPerformanceReportService> analyses) {
        this.adoptions = adoptions;
        this.configurations = configurations;
        this.snapshots = snapshots;
        this.clock = clock;
        this.json = json;
        this.strategy = strategy;
        this.valuation = valuation;
        this.members = members;
        this.reports = reports;
        this.analyses = analyses;
    }

    /** Only the independent theoretical environment is registered here. */
    @Override
    public String environment() {
        return "INDEPENDENT_PORTFOLIO";
    }

    /** Dynamic lifecycle comes from original P rows; original contents remain immutable. */
    @Override
    public List<Feedback> read(Scope scope) {
        PortfolioAdoption a = adoptions.selectOne(new QueryWrapper<PortfolioAdoption>().eq("decision_id", scope.decisionId()));
        if (a == null) {
            return List.of();
        }
        if (!environment().equals(scope.environment()) || !a.getInstanceId().equals(scope.instanceId())
            || !a.getPortfolioId().equals(scope.executionObjectId()) || !a.getAttemptId().equals(scope.environmentAttemptId())) {
            throw new BusinessException(40901, "组合执行反馈关联信息不匹配");
        }
        List<Reference> refs = new ArrayList<>();
        refs.add(new Reference("RESULT", a.getId()));
        if (a.getStateId() != null) {
            refs.add(new Reference("INVESTMENT_STATE", a.getStateId()));
        }
        String execution = "NO_ACTION";
        LocalDateTime effectiveAt = null;
        long revision = 0;
        if (a.getConfigurationId() != null) {
            PortfolioConfiguration c = configurations.selectById(a.getConfigurationId());
            if (c == null || !a.getPortfolioId().equals(c.getPortfolioId())) {
                throw new BusinessException(40901, "组合执行反馈缺少配置");
            }
            execution = !"ACCEPTED".equals(c.getState()) ? c.getState()
                : c.getEffectiveAt().isAfter(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC)) ? "PENDING" : "EFFECTIVE";
            effectiveAt = c.getEffectiveDate().atTime(9, 15);
            revision = "PENDING".equals(execution) ? 0 : "EFFECTIVE".equals(execution) ? 1 : 2;
            refs.add(new Reference("CONFIGURATION", c.getId()));
            List<PortfolioSnapshot> rows = snapshots.selectList(new QueryWrapper<PortfolioSnapshot>()
                .eq("portfolio_id", a.getPortfolioId()).eq("configuration_id", c.getId())
                .orderByDesc("trade_date", "revision").last("LIMIT 90"));
            for (PortfolioSnapshot snapshot : rows) {
                refs.add(new Reference("PERFORMANCE", snapshot.getId()));
                revision += snapshot.getRevision();
            }
        }
        return List.of(new Feedback("P", a.getId(), revision, a.getDecisionId(), a.getInstanceId(), environment(),
            a.getPortfolioId(), a.getAttemptId(), "ADOPTED".equals(a.getAdoptionStatus()) ? "ADOPTED" : "REJECTED",
            execution, effectiveAt, a.getReason(), List.copyOf(refs)));
    }

    /** Independent performance history for this adoption's exact configuration, including invalid originals. */
    @Override
    public PageResult<Reference> results(Scope scope, int pageNo, int pageSize) {
        List<Feedback> feedback = read(scope);
        PortfolioAdoption adoption = adoptions.selectOne(new QueryWrapper<PortfolioAdoption>()
            .eq("decision_id", scope.decisionId()));
        if (feedback.isEmpty() || adoption == null || adoption.getConfigurationId() == null) {
            return new PageResult<>(pageNo, pageSize, 0L, List.of());
        }
        Page<PortfolioSnapshot> page = snapshots.selectPage(new Page<>(pageNo, pageSize),
            new QueryWrapper<PortfolioSnapshot>().eq("portfolio_id", scope.executionObjectId())
            .eq("configuration_id", adoption.getConfigurationId()).orderByDesc("trade_date", "revision", "id"));
        return new PageResult<>(pageNo, pageSize, page.getTotal(),
            page.getRecords().stream().map(row -> new Reference("PERFORMANCE", row.getId())).toList());
    }

    /** Portfolio-wide saved interval analyses, not causal attribution to the selected adoption/configuration. */
    @Override
    public PageResult<StrategyAnalysisReference> analyses(
        Scope scope, LocalDate fromDate, LocalDate toDate, int pageNo, int pageSize) {
        owned(scope);
        Page<PortfolioPerformanceReport> page =
            reports.selectPage(new Page<>(pageNo, pageSize),
                new QueryWrapper<PortfolioPerformanceReport>()
                    .select("id", "from_date", "to_date").eq("portfolio_id", scope.executionObjectId())
                    .eq(fromDate != null, "from_date", fromDate).eq(toDate != null, "to_date", toDate)
                    .orderByDesc("created_at", "id"));
        return new PageResult<>(pageNo, pageSize, page.getTotal(), page.getRecords().stream().map(row ->
            new StrategyAnalysisReference("PORTFOLIO_ANALYSIS", row.getId(),
                row.getFromDate(), row.getToDate(), "PORTFOLIO_INTERVAL_NOT_SINGLE_DECISION")).toList());
    }

    /** Every requested id is checked against the original adoption, rather than the latest reference page. */
    @Override
    public JsonNode original(Scope scope, Reference reference) {
        PortfolioAdoption adoption = owned(scope);
        String id = reference.id();
        switch (reference.kind()) {
            case "PORTFOLIO_ANALYSIS":
                ObjectNode saved = (ObjectNode) analyses.getObject().get(scope.executionObjectId(), id);
                saved.put("attribution", "PORTFOLIO_INTERVAL_NOT_SINGLE_DECISION");
                return saved;
            case "RESULT":
                if (id.equals(adoption.getId())) {
                    return json.valueToTree(adoption);
                }
                break;
            case "INVESTMENT_STATE":
                if (id.equals(adoption.getStateId())) {
                    return strategy.state(scope.executionObjectId(), id);
                }
                break;
            case "CONFIGURATION":
                if (id.equals(adoption.getConfigurationId())) {
                    PortfolioConfiguration configuration = configurations.selectById(id);
                    if (configuration == null || !scope.executionObjectId().equals(configuration.getPortfolioId())) {
                        break;
                    }
                    ObjectNode node = json.createObjectNode();
                    node.set("configuration", json.valueToTree(configuration));
                    ArrayNode rows = node.putArray("members");
                    for (PortfolioConfigurationMember member : members.members(id)) {
                        ObjectNode row = json.valueToTree(member);
                        row.put("weightRatio", member.getWeightRatio().toPlainString());
                        rows.add(row);
                    }
                    return node;
                }
                break;
            case "PERFORMANCE":
                PortfolioSnapshot snapshot = snapshots.selectById(id);
                if (snapshot != null && scope.executionObjectId().equals(snapshot.getPortfolioId())
                    && snapshot.getConfigurationId().equals(adoption.getConfigurationId())) {
                    return json.valueToTree(valuation.get(scope.executionObjectId(), id));
                }
                break;
            default:
                break;
        }
        throw new BusinessException(40901, "组合记录与策略决策不匹配");
    }

    /** Latest saved P NAV and weights, never a live valuation or a fabricated decision-time state. */
    @Override
    public JsonNode projection(Scope scope, int pageNo, int pageSize) {
        owned(scope);
        PortfolioValuationStateView saved = valuation.state(scope.executionObjectId(), 1, 1);
        ObjectNode node = json.createObjectNode().put("comparable", false);
        node.set("valuation", json.valueToTree(saved));
        // Show the newest original revision, including invalidation; never silently substitute an older good day.
        PortfolioSnapshotView latest = saved.history().records().isEmpty()
            ? null : saved.history().records().get(0);
        if (latest == null) {
            return node.put("reason", "尚未生成组合快照");
        }
        node.put("asOf", latest.tradeDate().toString()).put("revision", latest.revision()).put("snapshotId", latest.id());
        JsonNode result = json.valueToTree(latest.result());
        ObjectNode weights = node.putObject("weights");
        for (JsonNode member : result.path("members")) {
            weights.set(member.path("assetCode").asText(), member.path("currentWeight"));
        }
        try {
            BigDecimal nav = new BigDecimal(result.path("netValue").asText());
            node.put("cashWeight", new BigDecimal(result.path("cashValue").asText())
                .divide(nav, 18, RoundingMode.HALF_EVEN).toPlainString());
            node.put("comparable", latest.valid());
        } catch (ArithmeticException | NumberFormatException missing) {
            node.put("reason", "快照缺少完整占比依据");
        }
        return node;
    }

    /** Checks original owner scope before resolving an opaque reference. */
    private PortfolioAdoption owned(Scope scope) {
        // Validate ownership without loading unrelated snapshot/reference discovery pages.
        PortfolioAdoption adoption = adoptions.selectOne(new QueryWrapper<PortfolioAdoption>().eq("decision_id", scope.decisionId()));
        if (adoption == null) {
            throw new BusinessException(40401, "暂无组合采用记录");
        }
        if (!environment().equals(scope.environment()) || !scope.instanceId().equals(adoption.getInstanceId())
            || !scope.executionObjectId().equals(adoption.getPortfolioId())
            || !scope.environmentAttemptId().equals(adoption.getAttemptId())) {
            throw new BusinessException(40901, "组合执行反馈关联信息不匹配");
        }
        return adoption;
    }

}
