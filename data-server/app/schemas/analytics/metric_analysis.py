"""Internal V2 contract. Physical bindings are only supplied by analytics Java."""

from datetime import date, datetime
from typing import Any, Literal, List, Dict, Optional
from pydantic import BaseModel, ConfigDict, Field, model_validator
from pydantic.alias_generators import to_camel


# 内部协议统一使用 camelCase，拒绝未声明字段以免计划被静默解释为另一含义。
class InternalModel(BaseModel):
    model_config = ConfigDict(
        alias_generator=to_camel, populate_by_name=True, extra="forbid"
    )


class PeriodOption(InternalModel):
    """服务端解析的合法时间轴。"""

    unit: Literal["DAY", "TRADE_DAY", "WEEK", "MONTH", "QUARTER", "HALF_YEAR", "YEAR"]
    bases: List[Literal["CALENDAR", "REPORT_PERIOD", "TRADE_BAR"]]


class DefaultPeriod(InternalModel):
    """来源默认时间轴，原值读取仍保留全部报告。"""

    unit: str
    basis: str


class MetricCapabilities(InternalModel):
    """类型策略的只读结果，不接受字段覆盖或尺度配置。"""

    metric_name: Optional[str] = None
    data_type: Literal["NUMBER", "DATE", "DATETIME", "TEXT", "BOOLEAN"]
    semantic_type: Optional[
        Literal["NUMBER", "PERCENT", "PRICE", "AMOUNT", "QUANTITY"]
    ] = None
    methods: List[Literal["NONE", "AVG", "SUM", "MIN", "MAX", "GEO_AVG", "CGR"]]
    geometric_modes: List[Literal["VALUE", "GROWTH_FACTOR"]]
    periods: List[PeriodOption]
    default_period: Optional[DefaultPeriod] = None
    output_unit: str
    input_scale: str = "1"
    display_unit: str = ""
    display_scale: str = "1"
    financial: bool = False
    report_types: List[Literal["Q1", "H1", "Q3", "ANNUAL"]] = Field(
        default_factory=list
    )


class TemporalMetadata(InternalModel):
    """Java 已校验的来源时间事实与列映射。"""

    period_column: str
    available_time_column: str
    version_column: Optional[str] = None
    source_unit: str
    source_interval: int = Field(ge=1)
    available_date_only: bool
    financial: bool
    daily_close: bool


class ReadRangeBounds(InternalModel):
    """A wider, already-resolved SQL range used when the initial input is sparse."""

    start_inclusive: date
    end_exclusive: date

    @model_validator(mode="after")
    def validate_bounds(self):
        """Reject an empty or reversed SQL range before opening a connection."""
        if self.start_inclusive >= self.end_exclusive:
            raise ValueError("read range must have startInclusive < endExclusive")
        return self


class ReadRange(ReadRangeBounds):
    """Java resolves all margins, readiness and fallback boundaries to SQL values."""

    fallback_ranges: List[ReadRangeBounds] = Field(default_factory=list, max_length=4)
    available_before: Optional[date] = None

    @model_validator(mode="after")
    def validate_fallbacks(self):
        """Fallbacks widen only the start; execution visibility never changes."""
        previous = self.start_inclusive
        for bounds in self.fallback_ranges:
            if (
                bounds.start_inclusive >= previous
                or bounds.end_exclusive != self.end_exclusive
            ):
                raise ValueError(
                    "fallback ranges must widen start and keep endExclusive"
                )
            previous = bounds.start_inclusive
        return self


# 单个逻辑指标到物理列的绑定，以及服务端生成的类型策略。
class AnalysisMetric(InternalModel):
    metric_code: str
    physical_column: str
    output_unit: str
    capabilities: MetricCapabilities


# Java 从 Dataset 元数据解析出的单表读取计划，禁止由前端提供物理定位。
class AnalysisBinding(InternalModel):
    dataset_code: str
    storage_type: str
    data_source_code: str
    schema_name: str
    table_name: str
    target_code_column: str
    data_time_column: str
    temporal: TemporalMetadata
    read_range: ReadRange
    metrics: List[AnalysisMetric] = Field(min_length=1, max_length=200)


class CalendarRow(BaseModel):
    """公共主数据日历的三个业务字段，保留源字段名称。"""

    model_config = ConfigDict(extra="forbid")
    cal_date: date
    is_open: Literal[0, 1]
    pretrade_date: date


class AnalysisCalendar(InternalModel):
    """统一主数据查询产生的日期快照，不再包含物理定位。"""

    type_code: Literal["MARKET_TRADE_CAL"]
    rows: List[CalendarRow] = Field(min_length=1, max_length=25000)


# V2 内部执行计划；同一计划可分批执行不同标的集合。
class MetricAnalysisQuery(InternalModel):
    # 在类型转换前校验原始计划摘要；标的批次不参与摘要，便于各批共享执行身份。
    @model_validator(mode="before")
    @classmethod
    def verify_plan_hash(cls, value):
        from app.service.analytics.expression_evaluator import digest

        if isinstance(value, dict) and value.get("planHash") != digest(
            {k: v for k, v in value.items() if k not in {"planHash", "targetCodes"}}
        ):
            raise ValueError("planHash mismatch")
        return value

    schema_version: Literal[2]
    execution_id: str
    plan_hash: str
    target_type: Literal["STOCK", "INDEX"]
    target_codes: List[str]
    effective_as_of_time: datetime
    timezone: Literal["Asia/Shanghai"] = "Asia/Shanghai"
    bindings: List[AnalysisBinding] = Field(min_length=1, max_length=100)
    expressions: List[Dict[str, Any]] = Field(default_factory=list, max_length=200)
    condition_groups: List[Dict[str, Any]] = Field(default_factory=list, max_length=100)
    group_operator: Literal["AND", "OR"] = "AND"
    detail_level: Literal["SUMMARY", "FULL", "AUTO"] = "AUTO"
    calendar: Optional[AnalysisCalendar] = None
