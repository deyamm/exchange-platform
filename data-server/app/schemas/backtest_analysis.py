"""B正式分析只消费已保存H事实，不接受数据源或执行入口。"""

from typing import Any, Literal

from pydantic import Field

from app.schemas.account_returns import (
    AccountReturnPlan,
    AccountReturnResult,
    ReturnModel,
)


class AnalysisOrder(ReturnModel):
    """原委托及成交计算，未成交委托没有成交计算。"""

    id: str
    asset_code: str
    asset_name: str
    side: Literal["BUY", "SELL"]
    status: Literal["PENDING", "FILLED", "CANCELLED", "REJECTED"]
    effective_date: str
    quantity: str
    reference_price: str | None
    fee: str
    reserved_cash: str
    diagnostic: str | None
    submitted_at: str
    processed_at: str | None
    calculation: dict[str, Any] | None


class AnalysisRules(ReturnModel):
    """日无风险收益仅来自部署显式配置；None不是零。"""

    annual_trading_days: Literal[252]
    standard_deviation: Literal["SAMPLE"]
    minimum_returns: Literal[2]
    risk_free_config_id: str | None
    risk_free_daily: str | None
    execution: dict[str, Any]


class BacktestAnalysisPlan(ReturnModel):
    """任务、B尝试、H账户/收益及计算身份分别保留。"""

    schema_version: Literal[1]
    task_id: str
    attempt_id: str
    account_id: str
    return_id: str
    rules: AnalysisRules
    returns_input: AccountReturnPlan
    returns_result: AccountReturnResult
    orders: list[AnalysisOrder] = Field(max_length=20000)
    ledger: list[dict[str, Any]] = Field(max_length=20000)


class BacktestAnalysisResult(ReturnModel):
    """原指标/逐日曲线/统计及有界查询行全部为持久结果。"""

    schema_version: Literal[1] = 1
    calculation_version: Literal["b-analysis-v1"] = "b-analysis-v1"
    task_id: str
    attempt_id: str
    account_id: str
    return_id: str
    metrics: dict[str, Any]
    points: list[dict[str, Any]]
    benchmark: dict[str, Any]
    statistics: dict[str, Any]
    fills: list[dict[str, Any]]
    positions: list[dict[str, Any]]
    rules: AnalysisRules
