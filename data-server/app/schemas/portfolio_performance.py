"""独立组合原快照表现/贡献；日期与版本有界，不接受页面数值。"""

from datetime import date
from typing import Any, Literal
from pydantic import Field, model_validator
from app.schemas.portfolio_valuation import PortfolioModel, ValuationResult
from app.schemas.account_returns import ReturnBenchmark


class PerformanceSnapshot(PortfolioModel):
    """原结果及原前序ID；类别来自该日原配置，行业缺历史版本为未知。"""

    snapshot_id: str
    revision: int = Field(ge=1)
    previous_snapshot_id: str | None
    current: bool
    asset_type: Literal["STOCK", "INDEX"]
    result: ValuationResult


class PortfolioPerformancePlan(PortfolioModel):
    """末端原ID选择固定旧链；默认只读当前有效链，不持久化副本。"""

    schema_version: Literal[1] = 1
    portfolio_id: str
    source: Literal["INDEPENDENT"] = "INDEPENDENT"
    from_date: date
    to_date: date
    end_snapshot_id: str | None = None
    observations: list[PerformanceSnapshot] = Field(max_length=3660)
    baseline: PerformanceSnapshot | None = None
    expected_dates: list[date] = Field(max_length=3660)
    calendar_diagnostic: str | None = None
    benchmark: ReturnBenchmark
    risk_free_config_id: str | None = None
    risk_free_daily: str | None = None

    @property
    def dates(self):
        """共享基准受控reader所需的明确日期序列。"""
        return self.expected_dates

    @property
    def benchmark_dates(self) -> list[date]:
        """比较包含首日，补读首日前交易日收盘。"""
        previous = self.observations[0].result.previous_date if self.observations else None
        return ([previous] if previous else []) + self.expected_dates

    @model_validator(mode="after")
    def validate_interval(self):
        """拒绝重复、错序、范围外、超资源及不匹配的固定末端。"""
        if (
            self.from_date > self.to_date
            or (self.to_date - self.from_date).days >= 3660
        ):
            raise ValueError("P-06 interval exceeds 3660 calendar days")
        dates = [item.result.trade_date for item in self.observations]
        if dates != sorted(set(dates)) or any(
            not self.from_date <= d <= self.to_date for d in dates
        ):
            raise ValueError("P-06 invalid snapshot dates")
        if self.expected_dates != sorted(set(self.expected_dates)) or any(
            not self.from_date <= d <= self.to_date for d in self.expected_dates
        ):
            raise ValueError("P-06 invalid calendar dates")
        ids = [item.snapshot_id for item in self.observations]
        if (
            len(ids) != len(set(ids))
            or sum(len(s.result.members) for s in self.observations) > 100000
        ):
            raise ValueError("P-06 identity/resource limit")
        if self.end_snapshot_id and (not ids or ids[-1] != self.end_snapshot_id):
            raise ValueError("P-06 end snapshot mismatch")
        if self.baseline and self.baseline.result.trade_date >= self.from_date:
            raise ValueError("P-06 invalid baseline date")
        return self


class PortfolioPerformanceResult(PortfolioModel):
    """18位比例、原引用、缺失及对账明细；不包含账户实际金额盈亏。"""

    schema_version: Literal[1] = 1
    calculation_version: Literal["p-performance-v1"] = "p-performance-v1"
    portfolio_id: str
    source: Literal["INDEPENDENT"] = "INDEPENDENT"
    from_date: date
    to_date: date
    end_snapshot_id: str | None
    rules: dict[str, Any]
    weighted: dict[str, Any]
    equal: dict[str, Any]
    points: list[dict[str, Any]]
    benchmark: dict[str, Any]
    contributions: dict[str, Any]
    diagnostics: list[str]
