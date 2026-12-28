package com.exchange.platform.data.client;

import java.util.List;
import java.util.Map;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestHeader;

import com.exchange.platform.data.client.dto.TaskExecuteResult;
import com.exchange.platform.data.client.dto.TaskRunExecuteRequest;
import com.exchange.platform.data.client.dto.TaskTemplateSync;
import com.exchange.platform.data.client.dto.DatasetMetricValueQuery;
import com.exchange.platform.data.client.dto.DatasetRowsQuery;
import com.exchange.platform.data.client.dto.DatasetRow;
import com.exchange.platform.data.client.dto.MetricValue;

/**
 * data-service-client 最小 OpenFeign 客户端。
 * 业务服务直接注入该接口即可请求 FastAPI 任务处理接口。
 */
@FeignClient(
    name = "${task-handler.service-name:task-handler}",
    contextId = "dataServiceClient",
    url = "${task-handler.base-url:http://localhost:8000}",
    path = "/api/v1"
)
public interface DataServiceClient {

    /** P账户分析仅消费H所属原事实投影；无账务写入或行情读取。 */
    @PostMapping("/research/account-analysis/evaluate")
    com.fasterxml.jackson.databind.JsonNode evaluateAccountAnalysis(@RequestBody com.fasterxml.jackson.databind.JsonNode plan);

    /** B-04/05原事实纯计算，不读取当前市场或提交业务状态。 */
    @PostMapping("/research/backtest-analysis/evaluate")
    com.fasterxml.jackson.databind.JsonNode evaluateBacktestAnalysis(
            @RequestBody com.fasterxml.jackson.databind.JsonNode plan);


    /** S-05 trusted fixed-version computation; Python cannot commit S/P/H business facts. */
    @PostMapping("/research/strategy-runner/evaluate")
    com.exchange.platform.data.client.dto.StrategyRunnerResult evaluateStrategy(
            @RequestBody com.exchange.platform.data.client.dto.StrategyRunnerPlan plan);

    /** Explicit D5 build uses the same endpoint/DTO, with a server-owned scoped capability. */
    @PostMapping("/research/strategy-runner/evaluate")
    com.exchange.platform.data.client.dto.StrategyRunnerResult evaluateCustomStrategy(
            @RequestHeader("X-Strategy-Check-Key") String capability,
            @RequestBody com.exchange.platform.data.client.dto.StrategyRunnerPlan plan);

    /** S-04只返回受信部署目录中的固定实现身份，不自动登记。 */
    @GetMapping("/research/strategy-implementations/builtins")
    List<com.exchange.platform.data.client.dto.StrategyImplementationBuiltin> getStrategyBuiltins();

    /** S-04静态声明及原字节检查，无策略执行或业务库写入。 */
    @PostMapping("/research/strategy-implementations/inspect")
    com.exchange.platform.data.client.dto.StrategyImplementationInspectionResult inspectStrategyImplementation(
            @RequestBody com.exchange.platform.data.client.dto.StrategyImplementationInspection request);

    /** S-03 controlled full validation of retained immutable declaration; no artifact execution. */
    @PostMapping("/research/strategy-implementations/parameters/check")
    com.fasterxml.jackson.databind.JsonNode checkStrategyParameters(@RequestBody com.fasterxml.jackson.databind.JsonNode request);

    /** H-07消费原资金及日终快照，Python纯计算不提交账务状态。 */
    @PostMapping("/research/account-returns/evaluate")
    com.exchange.platform.data.client.dto.AccountReturnResult evaluateAccountReturns(
            @RequestBody com.exchange.platform.data.client.dto.AccountReturnPlan plan);
    /** 计算H外部现金流份额；纯计算失败不提交账户事实。 */
    @PostMapping("/research/account-cash-flow/evaluate")
    com.exchange.platform.data.client.dto.AccountCashFlowResult evaluateAccountCashFlow(
        @RequestBody com.exchange.platform.data.client.dto.AccountCashFlowPlan plan);

    /** 计算H模拟全量成交，Python不提交账户状态。 */
    /** H-09 deterministic sizing, without account writes or source lookup. */
    @PostMapping("/research/accounting/rebalance/evaluate")
    com.exchange.platform.data.client.dto.AccountRebalanceResult evaluateAccountRebalance(
        @RequestBody com.exchange.platform.data.client.dto.AccountRebalancePlan plan);

    @PostMapping("/research/accounting/trade/evaluate")
    com.exchange.platform.data.client.dto.AccountTradeResult evaluateAccountTrade(
        @RequestBody com.exchange.platform.data.client.dto.AccountTradePlan plan);

    /** 计算H分红/送转，不包含独立拆股或数据库写入。 */
    @PostMapping("/research/accounting/corporate-action/evaluate")
    com.exchange.platform.data.client.dto.AccountActionResult evaluateAccountAction(
        @RequestBody com.exchange.platform.data.client.dto.AccountActionPlan plan);

    /** 读取H受控股票日线与BD-11事件并返回来源时点证据。 */
    @PostMapping("/research/accounting/market/evaluate")
    com.exchange.platform.data.client.dto.AccountMarketResult evaluateAccountMarket(
        @RequestBody com.exchange.platform.data.client.dto.AccountMarketPlan plan);

    /** 执行P所属受信日级计划；只读数据和纯计算，不在Python提交业务状态。 */
    @PostMapping("/research/portfolio-valuation/evaluate")
    com.exchange.platform.data.client.dto.PortfolioValuationResult evaluatePortfolio(
        @RequestBody com.exchange.platform.data.client.dto.PortfolioValuationPlan plan);

    /** Prepare P reference state without a current close; never creates a daily NAV fact. */
    @PostMapping("/research/portfolio-valuation/open")
    com.exchange.platform.data.client.dto.PortfolioValuationResult preparePortfolioOpen(
        @RequestBody com.exchange.platform.data.client.dto.PortfolioValuationPlan plan);

    /** P-05消费P原配置/日收益；纯统计不生成估值或持仓。 */
    @PostMapping("/research/portfolio-structure/evaluate")
    com.fasterxml.jackson.databind.JsonNode evaluatePortfolioStructure(
        @RequestBody com.exchange.platform.data.client.dto.PortfolioStructurePlan plan);

    /** P-06/07正式表现及理论贡献，无H业务状态。 */
    @PostMapping("/research/portfolio-performance/evaluate")
    com.fasterxml.jackson.databind.JsonNode evaluatePortfolioPerformance(
        @RequestBody com.exchange.platform.data.client.dto.PortfolioPerformancePlan plan);

    /** 读取指定指数当前全部成分股代码，不分页。 */
    @GetMapping("/data-analytics/index-constituent-codes")
    List<String> getIndexConstituentCodes(
        @RequestParam("indexCode") String indexCode,
        @RequestParam("publisherCode") String publisherCode,
        @RequestParam("level") Integer level
    );

    /** 将服务端编译的 V2 计划交给统一 Python 计算路径，返回值保留十进制字符串及证据。 */
    @PostMapping("/data-analytics/metric-analysis/evaluate")
    Map<String, Object> evaluateMetricAnalysis(@RequestBody Map<String, Object> plan);

    /**
     * POST /api/v1/data-analytics/metric-values/query
     *
     * 每次调用只读取一个 Dataset；分析服务负责将不同 Dataset 分组，避免跨 Dataset JOIN。
     */
    @PostMapping("/data-analytics/metric-values/query")
    List<MetricValue> queryDatasetMetricValues(@RequestBody DatasetMetricValueQuery query);

    /** 读取 Dataset 的标准 fieldCode 行；仅供主数据发布编排器使用。 */
    @PostMapping("/data-analytics/dataset-rows/query")
    List<DatasetRow> queryDatasetRows(@RequestBody DatasetRowsQuery query);

    /**
     * GET /api/v1/collection-task/task-templates/current?taskCode=xxx
     */
    @GetMapping("/collection-task/task-templates/current")
    List<TaskTemplateSync> fetchCurrentTaskTemplates(
        @RequestParam(value = "taskCode", required = false) String taskCode
    );

    /**
     * POST /api/v1/collection-task/task-runs/execute
     */
    @PostMapping("/collection-task/task-runs/execute")
    TaskExecuteResult executeTaskRunByServer(@RequestBody TaskRunExecuteRequest executeRequest);

    /**
     * GET /api/v1/data-analytics/market-overview?tradeDate=xxx
     */
    @GetMapping("/data-analytics/market-overview")
    Map<String, Object> getMarketOverview(
        @RequestParam(value = "tradeDate", required = false) String tradeDate
    );

    /**
     * GET /api/v1/data-analytics/stock-detail?fullSymbol=xxx&tradeDate=xxx
     *
     * 标的详情首屏轻量数据：标的基础信息、最新行情、指标卡与各模块摘要。
     */
    @GetMapping("/data-analytics/stock-detail")
    Map<String, Object> getTargetDetailShell(
        @RequestParam(value = "fullSymbol") String fullSymbol,
        @RequestParam(value = "tradeDate", required = false) String tradeDate
    );

    /**
     * GET /api/v1/data-analytics/stock-detail/overview?fullSymbol=xxx&tradeDate=xxx
     *
     * 标的综合概览：综合观点、风险等级、估值状态、理由与建议。
     */
    @GetMapping("/data-analytics/stock-detail/overview")
    Map<String, Object> getTargetOverviewDetail(
        @RequestParam(value = "fullSymbol") String fullSymbol,
        @RequestParam(value = "tradeDate", required = false) String tradeDate
    );

    /**
     * GET /api/v1/data-analytics/stock-detail/quote?fullSymbol=xxx&tradeDate=xxx&rangeCode=xxx&adjustType=xxx
     *
     * 行情详情：K 线、技术指标图表、技术分析与区间表现。
     */
    @GetMapping("/data-analytics/stock-detail/quote")
    Map<String, Object> getTargetQuoteDetail(
        @RequestParam(value = "fullSymbol") String fullSymbol,
        @RequestParam(value = "tradeDate", required = false) String tradeDate,
        @RequestParam(value = "rangeCode", required = false) String rangeCode,
        @RequestParam(value = "adjustType", required = false, defaultValue = "NONE") String adjustType,
        @RequestParam(value = "benchmarkCode", required = false) String benchmarkCode,
        @RequestParam(value = "industryCode", required = false) String industryCode
    );

    /**
     * GET /api/v1/data-analytics/stock-detail/valuation-summary?fullSymbol=xxx&tradeDate=xxx
     *
     * 估值摘要：PE/PB/PS/股息率与总市值。
     */
    @GetMapping("/data-analytics/stock-detail/valuation-summary")
    Map<String, Object> getTargetValuationSummary(
        @RequestParam(value = "fullSymbol") String fullSymbol,
        @RequestParam(value = "tradeDate", required = false) String tradeDate,
        @RequestParam(value = "rangeCode", required = false) String rangeCode
    );

    /**
     * GET /api/v1/data-analytics/stock-detail/valuation-channel?fullSymbol=xxx&metricCode=xxx
     *
     * 估值通道：收盘价与 5 条估值通道线。
     */
    @GetMapping("/data-analytics/stock-detail/valuation-channel")
    Map<String, Object> getTargetValuationChannel(
        @RequestParam(value = "fullSymbol") String fullSymbol,
        @RequestParam(value = "tradeDate", required = false) String tradeDate,
        @RequestParam(value = "metricCode", required = false, defaultValue = "PE_TTM") String metricCode,
        @RequestParam(value = "rangeCode", required = false) String rangeCode
    );

    /**
     * GET /api/v1/data-analytics/stock-detail/valuation-trend?fullSymbol=xxx&metricCode=xxx
     *
     * 估值走势：股票估值、行业平均/中位数与 30/70 分位。
     */
    @GetMapping("/data-analytics/stock-detail/valuation-trend")
    Map<String, Object> getTargetValuationTrend(
        @RequestParam(value = "fullSymbol") String fullSymbol,
        @RequestParam(value = "tradeDate", required = false) String tradeDate,
        @RequestParam(value = "metricCode", required = false, defaultValue = "PE_TTM") String metricCode,
        @RequestParam(value = "rangeCode", required = false) String rangeCode
    );

    /**
     * GET /api/v1/data-analytics/stock-detail/dividend-trend?fullSymbol=xxx&tradeDate=xxx
     *
     * 分红走势：股票分红 TTM、行业平均与中位数分红率。
     */
    @GetMapping("/data-analytics/stock-detail/dividend-trend")
    Map<String, Object> getTargetDividendTrend(
        @RequestParam(value = "fullSymbol") String fullSymbol,
        @RequestParam(value = "tradeDate", required = false) String tradeDate,
        @RequestParam(value = "rangeCode", required = false) String rangeCode
    );

    /**
     * GET /api/v1/data-analytics/stock-detail/financial?fullSymbol=xxx&historyLimit=xxx
     *
     * 财务详情：财务摘要、三大报表与财务指标明细。
     */
    @GetMapping("/data-analytics/stock-detail/financial")
    Map<String, Object> getTargetFinancialDetail(
        @RequestParam(value = "fullSymbol") String fullSymbol,
        @RequestParam(value = "historyLimit", required = false) Integer historyLimit
    );

    /**
     * GET /api/v1/data-analytics/stock-detail/capital-flow?fullSymbol=xxx&tradeDate=xxx
     *
     * 资金流向：资金流摘要、历史明细与价格联动序列。
     */
    @GetMapping("/data-analytics/stock-detail/capital-flow")
    Map<String, Object> getTargetCapitalFlowDetail(
        @RequestParam(value = "fullSymbol") String fullSymbol,
        @RequestParam(value = "tradeDate", required = false) String tradeDate,
        @RequestParam(value = "rangeCode", required = false) String rangeCode,
        @RequestParam(value = "includeQuoteRows", required = false, defaultValue = "true") boolean includeQuoteRows
    );

    /**
     * GET /api/v1/data-analytics/stock-detail/industry?fullSymbol=xxx&tradeDate=xxx
     *
     * 行业详情：申万行业归属、所属指数、同业对比或指数成分。
     */
    @GetMapping("/data-analytics/stock-detail/industry")
    Map<String, Object> getTargetIndustryDetail(
        @RequestParam(value = "fullSymbol") String fullSymbol,
        @RequestParam(value = "tradeDate", required = false) String tradeDate
    );

    /**
     * GET /api/v1/data-analytics/index-detail?fullSymbol=xxx
     */
    @GetMapping("/data-analytics/index-detail")
    Map<String, Object> getIndexDetail(
        @RequestParam(value = "fullSymbol") String fullSymbol,
        @RequestParam(value = "tradeDate", required = false) String tradeDate
    );

    /**
     * GET /api/v1/data-analytics/index-detail/market?fullSymbol=xxx&tradeDate=xxx&historyLimit=xxx
     */
    @GetMapping("/data-analytics/index-detail/market")
    Map<String, Object> getIndexDetailMarket(
        @RequestParam(value = "fullSymbol") String fullSymbol,
        @RequestParam(value = "tradeDate", required = false) String tradeDate,
        @RequestParam(value = "rangeCode", required = false) String rangeCode
    );

    /**
     * GET /api/v1/data-analytics/index-detail/constituents?fullSymbol=xxx&tradeDate=xxx
     */
    @GetMapping("/data-analytics/index-detail/constituents")
    Map<String, Object> getIndexConstituents(
        @RequestParam(value = "fullSymbol") String fullSymbol,
        @RequestParam(value = "tradeDate", required = false) String tradeDate
    );

    /**
     * GET /api/v1/data-analytics/index-detail/constituent-page?fullSymbol=xxx&tradeDate=xxx&page=xxx&pageSize=xxx
     */
    @GetMapping("/data-analytics/index-detail/constituent-page")
    List<Map<String, Object>> getIndexConstituentPage(
        @RequestParam(value = "fullSymbol") String fullSymbol,
        @RequestParam(value = "tradeDate", required = false) String tradeDate,
        @RequestParam(value = "page", required = false, defaultValue = "1") int page,
        @RequestParam(value = "pageSize", required = false, defaultValue = "10") int pageSize
    );
}
