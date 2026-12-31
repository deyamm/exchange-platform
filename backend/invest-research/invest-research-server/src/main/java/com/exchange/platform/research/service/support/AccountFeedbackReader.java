package com.exchange.platform.research.service.support;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.research.api.response.AccountPortfolioView.Detail;
import com.exchange.platform.research.api.response.AccountPortfolioView.Position;
import com.exchange.platform.research.api.response.AccountReturnView;
import com.exchange.platform.research.api.response.StrategyAnalysisReference;
import com.exchange.platform.research.api.response.StrategyFeedbackView.Reference;
import com.exchange.platform.research.entity.AccountExecution;
import com.exchange.platform.research.entity.AccountOrder;
import com.exchange.platform.research.entity.DailyStrategyBinding;
import com.exchange.platform.research.entity.HistoricalBinding;
import com.exchange.platform.research.entity.PortfolioPerformanceReport;
import com.exchange.platform.research.mapper.AccountExecutionMapper;
import com.exchange.platform.research.mapper.AccountOrderMapper;
import com.exchange.platform.research.mapper.DailyStrategyBindingMapper;
import com.exchange.platform.research.mapper.PortfolioPerformanceReportMapper;
import com.exchange.platform.research.service.AccountPortfolioAnalysisService;
import com.exchange.platform.research.service.AccountPortfolioService;
import com.exchange.platform.research.service.AccountReturnService;
import com.exchange.platform.research.service.AccountService;
import com.exchange.platform.research.service.DailyInvestmentService;
import com.exchange.platform.research.service.HistoricalInvestmentService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/** H-owned read adapter: saved executions, orders, returns and current saved daily projection only. */
@Component
public class AccountFeedbackReader {
    private final AccountExecutionMapper executions;
    private final AccountOrderMapper orders;
    private final DailyStrategyBindingMapper dailyBindings;
    private final HistoricalAccountState history;
    private final DailyAccountStateReader daily;
    private final DailyInvestmentService dailyInvestments;
    private final HistoricalInvestmentService historicalInvestments;
    private final AccountReturnService returns;
    private final AccountPortfolioService portfolios;
    private final BacktestFeedbackReader backtests;
    private final ObjectMapper json;
    private final PortfolioPerformanceReportMapper reports;
    private final ObjectProvider<AccountPortfolioAnalysisService> analyses;

    /** Reuses H-owned original services and B read adapter, without a second asset ledger. */
    public AccountFeedbackReader(AccountExecutionMapper executions, AccountOrderMapper orders,
        DailyStrategyBindingMapper dailyBindings, HistoricalAccountState history, DailyAccountStateReader daily,
        DailyInvestmentService dailyInvestments, HistoricalInvestmentService historicalInvestments,
        AccountReturnService returns, AccountPortfolioService portfolios, BacktestFeedbackReader backtests, ObjectMapper json,
        PortfolioPerformanceReportMapper reports,
        ObjectProvider<AccountPortfolioAnalysisService> analyses) {
        this.executions = executions;
        this.orders = orders;
        this.dailyBindings = dailyBindings;
        this.history = history;
        this.daily = daily;
        this.dailyInvestments = dailyInvestments;
        this.historicalInvestments = historicalInvestments;
        this.returns = returns;
        this.portfolios = portfolios;
        this.backtests = backtests;
        this.json = json;
        this.reports = reports;
        this.analyses = analyses;
    }

    /** Performance belongs to the entire account/attempt interval, never solely to one decision. */
    public PageResult<Reference> results(StrategyFeedbackProvider.Scope scope, int pageNo, int pageSize) {
        guard(scope);
        if (!daily(scope)) {
            return backtests.results(scope, pageNo, pageSize);
        }
        PageResult<AccountReturnView> page = returns.page(scope.executionObjectId(), pageNo, pageSize);
        return new PageResult<>(pageNo, pageSize, page.total(),
            page.records().stream().map(row -> new Reference("PERFORMANCE", row.id())).toList());
    }

    /** Account analyses cover the entire original H interval, including other bindings and external flows. */
    public PageResult<StrategyAnalysisReference> analyses(
        StrategyFeedbackProvider.Scope scope, LocalDate fromDate, LocalDate toDate,
        int pageNo, int pageSize) {
        guard(scope);
        if (!daily(scope)) {
            return backtests.analyses(scope, fromDate, toDate, pageNo, pageSize);
        }
        Page<PortfolioPerformanceReport> page =
            reports.selectPage(new Page<>(pageNo, pageSize),
                new QueryWrapper<PortfolioPerformanceReport>()
                    .select("id", "from_date", "to_date").eq("portfolio_id", "ACCOUNT:" + scope.executionObjectId())
                    .eq(fromDate != null, "from_date", fromDate).eq(toDate != null, "to_date", toDate)
                    .orderByDesc("created_at", "id"));
        return new PageResult<>(pageNo, pageSize, page.getTotal(), page.getRecords().stream().map(row ->
            new StrategyAnalysisReference("ACCOUNT_ANALYSIS", row.getId(),
                row.getFromDate(), row.getToDate(), "ACCOUNT_INTERVAL_NOT_SINGLE_DECISION")).toList());
    }

    /** Binding and original execution must match all five scope fields, including an ended daily binding. */
    public JsonNode original(StrategyFeedbackProvider.Scope scope, Reference reference) {
        guard(scope);
        if (!daily(scope) && reference.kind().startsWith("BACKTEST_")) {
            return backtests.original(scope, reference);
        }
        if (daily(scope) && "ACCOUNT_ANALYSIS".equals(reference.kind())) {
            ObjectNode saved = (ObjectNode) analyses.getObject().get("ACCOUNT:" + scope.executionObjectId(), reference.id());
            saved.put("attribution", "ACCOUNT_INTERVAL_NOT_SINGLE_DECISION");
            return saved;
        }
        if (daily(scope) && "PERFORMANCE".equals(reference.kind())) {
            AccountReturnView saved = returns.get(scope.executionObjectId(), reference.id());
            ObjectNode node = json.valueToTree(saved);
            node.set("result", daily.parse(saved.resultJson()));
            node.set("input", daily.parse(saved.inputJson()));
            node.remove(List.of("resultJson", "inputJson"));
            node.put("attribution", "ACCOUNT_INTERVAL_NOT_SINGLE_DECISION");
            return node;
        }
        AccountExecution execution = executions.selectOne(new QueryWrapper<AccountExecution>().eq("decision_id", scope.decisionId()));
        if (execution == null || !scope.instanceId().equals(execution.getInstanceId())
            || !scope.executionObjectId().equals(execution.getAccountId())
            || !scope.environmentAttemptId().equals(execution.getAttemptId())) {
            throw conflict();
        }
        JsonNode result = daily.parse(execution.getResultJson());
        String kind = reference.kind();
        if (List.of("RESULT", "PLAN", "CONFIGURATION").contains(kind) && execution.getId().equals(reference.id())) {
            JsonNode saved = daily(scope) ? dailyInvestments.execution(scope.executionObjectId(), execution.getId())
                : historicalInvestments.execution(context(scope), scope.executionObjectId(), execution.getId());
            if ("PLAN".equals(kind) && saved.path("plan").isNull()
                || "CONFIGURATION".equals(kind) && saved.path("configuration").isNull()) {
                throw conflict();
            }
            return saved;
        }
        if ("INVESTMENT_STATE".equals(kind) && reference.id().equals(result.path("investmentStateId").asText())) {
            return result.path("actualState");
        }
        if ("ORDER".equals(kind) || "TRADE".equals(kind)) {
            boolean matched = false;
            for (JsonNode order : result.path("orders")) {
                if (reference.id().equals(order.path("orderId").asText())
                    && (!"TRADE".equals(kind) || "FILLED".equals(order.path("status").asText()))) {
                    matched = true;
                }
            }
            if (matched) {
                AccountOrder order = orders.selectById(reference.id());
                if (order == null || !scope.executionObjectId().equals(order.getAccountId())
                    || "TRADE".equals(kind) && !"FILLED".equals(order.getStatus())) {
                    throw conflict();
                }
                ObjectNode node = json.valueToTree(order);
                node.put("quantity", order.getQuantity().toPlainString());
                decimal(node, "referencePrice", order.getReferencePrice());
                decimal(node, "fee", order.getFee());
                decimal(node, "reservedCash", order.getReservedCash());
                node.set("preview", daily.parse(order.getPreviewJson()));
                node.set("result", daily.parse(order.getResultJson()));
                node.remove(List.of("previewJson", "resultJson", "payload"));
                return node;
            }
        }
        throw conflict();
    }

    /** Daily projections reuse G4's version/valuation guard; historical values remain explicitly saved history. */
    public JsonNode projection(StrategyFeedbackProvider.Scope scope, int pageNo, int pageSize) {
        guard(scope);
        ObjectNode node = json.createObjectNode().put("comparable", false);
        if (!daily(scope)) {
            node.set("savedBinding", json.valueToTree(history.binding(scope.executionObjectId(), false)));
            return node.put("reason", "历史环境只展示已保存的绑定状态，不推断当前市场或决策时点偏离");
        }
        Detail saved = portfolios.detail(scope.executionObjectId(), pageNo, pageSize);
        node.set("account", json.valueToTree(saved));
        node.put("asOf", saved.valuationDate());
        node.put("revision", saved.source().account().version());
        node.put("cashWeight", saved.currentCashWeight());
        ObjectNode weights = node.putObject("weights");
        for (Position row : saved.positions().records()) {
            weights.put(row.assetCode(), row.weight());
        }
        node.put("comparable", pageNo == 1 && saved.positions().records().size() == saved.positions().total()
            && saved.valuationDate() != null && saved.currentCashWeight() != null);
        node.put("reason", saved.diagnostic());
        return node;
    }

    /** Decimal originals remain text and a missing price/reserve stays null. */
    private void decimal(ObjectNode node, String name, BigDecimal value) {
        if (value == null) {
            node.putNull(name);
        } else {
            node.put(name, value.toPlainString());
        }
    }

    /** Reads original binding ownership without requiring an active strategy or creating new state. */
    private void guard(StrategyFeedbackProvider.Scope scope) {
        if (daily(scope)) {
            daily.account(scope.executionObjectId(), false);
            DailyStrategyBinding binding = dailyBindings.selectById(scope.environmentAttemptId());
            if (binding == null || !scope.executionObjectId().equals(binding.getAccountId())
                || !scope.instanceId().equals(binding.getInstanceId())) {
                throw conflict();
            }
        } else {
            HistoricalBinding binding = history.binding(scope.executionObjectId(), false);
            if (!"HISTORICAL_BACKTEST".equals(scope.environment())
                || !scope.instanceId().equals(binding.getInstanceId())
                || !scope.environmentAttemptId().equals(binding.getAttemptId())) {
                throw conflict();
            }
            history.account(history.context(binding), scope.executionObjectId(), false);
        }
    }

    /** Restores trusted historical time from the saved binding, never the current wall clock. */
    private AccountService.HistoricalContext context(StrategyFeedbackProvider.Scope scope) {
        return history.context(history.binding(scope.executionObjectId(), false));
    }

    /** Separates daily ownership and historical task/attempt identity. */
    private boolean daily(StrategyFeedbackProvider.Scope scope) {
        return "DAILY_ACCOUNT".equals(scope.environment());
    }
    /** Reports a provenance conflict rather than an empty original. */
    private BusinessException conflict() {
        return new BusinessException(40901, "账户记录与策略决策不匹配");
    }
}
