"""Internal S-05 contract. Only trusted research adapters supply this plan."""

from datetime import date, datetime
from typing import Literal

from pydantic import Field, StrictInt, StrictStr, model_validator

from app.schemas.analytics.metric_analysis import InternalModel, AnalysisCalendar, MetricAnalysisQuery
from app.schemas.strategy_implementation import ImplementationInspection


class RunnerEvent(InternalModel):
    instance_id: StrictStr = Field(min_length=1, max_length=100)
    execution_object_id: StrictStr = Field(min_length=1, max_length=100)
    environment: Literal["INDEPENDENT_PORTFOLIO", "DAILY_ACCOUNT", "HISTORICAL_BACKTEST"]
    version_id: StrictStr = Field(min_length=1, max_length=100)
    event_id: StrictStr = Field(min_length=1, max_length=100)
    attempt_id: StrictStr = Field(min_length=1, max_length=100)
    event_type: Literal["DECISION", "EXIT_RISK"]
    logical_time: datetime
    actual_time: datetime
    state_revision: StrictInt = Field(ge=0)

    @model_validator(mode="after")
    def local_clock(self):
        if (self.logical_time.tzinfo is not None or self.actual_time.tzinfo is not None
                or self.actual_time < self.logical_time):
            raise ValueError("Shanghai local logical/actual time required")
        return self


class InvestmentHolding(InternalModel):
    weight: StrictStr
    holding_days: StrictInt = Field(ge=0)
    quantity: StrictStr | None = None
    cost: StrictStr | None = None


class InvestmentState(InternalModel):
    execution_object_id: StrictStr
    as_of: datetime
    revision: StrictInt = Field(ge=0)
    net_value: StrictStr
    cash_weight: StrictStr
    holdings: dict[str, InvestmentHolding] = Field(max_length=10000)
    available_amount: StrictStr | None = None


class RunnerAsset(InternalModel):
    asset_code: StrictStr = Field(pattern=r"^[0-9]{6}\.(SH|SZ|BJ)$")
    exchange_code: Literal["SSE", "SZSE", "BSE"]
    currency_code: Literal["CNY"]
    list_date: date
    delist_date: date | None = None


class SourceCoverage(InternalModel):
    """Server-owned coverage assertion, not a client-supplied success flag.

    No production coverage is assumed. Deployment must identify the independently
    checked source interval and revision policy; isolated seeds name their evidence.
    """
    source: StrictStr
    start: date
    through: date
    watermark: datetime
    evidence_id: StrictStr = Field(min_length=1, max_length=200)
    definition_hash: StrictStr = Field(pattern=r"^[a-f0-9]{64}$")
    revision_policy: Literal["IMMUTABLE", "VISIBLE_REVISIONS"]


class RunnerIndex(InternalModel):
    asset_code: StrictStr
    publisher_code: StrictStr
    launch_date: date
    end_date: date | None = None


class RunnerVersion(InternalModel):
    version_id: StrictStr
    snapshot: dict
    artifacts: dict[str, ImplementationInspection]


class StrategyRunnerPlan(InternalModel):
    schema_version: Literal[1]
    calculation_version: Literal["strategy-runner-v1"]
    execution_id: StrictStr
    plan_hash: StrictStr = Field(pattern=r"^[a-f0-9]{64}$")
    event: RunnerEvent
    investment_state: InvestmentState
    prior_state: dict = Field(default_factory=dict)
    versions: dict[str, RunnerVersion] = Field(min_length=1, max_length=513)
    assets: list[RunnerAsset] = Field(max_length=10000)
    reference_assets: list[RunnerIndex] = Field(default_factory=list, max_length=200)
    calendar: AnalysisCalendar
    coverage: list[SourceCoverage] = Field(min_length=1, max_length=202)
    metric_plans: list[MetricAnalysisQuery] = Field(default_factory=list, max_length=1000)
    suspension_required: bool

    @model_validator(mode="before")
    @classmethod
    def check_hash(cls, value):
        from app.service.analytics.expression_evaluator import digest

        if isinstance(value, dict) and value.get("planHash") != digest(
                {key: item for key, item in value.items() if key != "planHash"}):
            raise ValueError("runner planHash mismatch")
        return value
