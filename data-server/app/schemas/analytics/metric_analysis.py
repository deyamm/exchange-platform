"""Internal V2 contract. Physical bindings are only supplied by analytics Java."""

from datetime import datetime
from typing import Any, Literal, List, Dict, Optional
from pydantic import BaseModel, ConfigDict, Field, model_validator
from pydantic.alias_generators import to_camel


# 内部协议统一使用 camelCase，拒绝未声明字段以免计划被静默解释为另一含义。
class InternalModel(BaseModel):
    model_config = ConfigDict(alias_generator=to_camel, populate_by_name=True, extra="forbid")


# 单个逻辑指标到物理列的绑定，以及允许收窄的字段级时间能力。
class AnalysisMetric(InternalModel):
    metric_code: str
    physical_column: str
    output_unit: str
    capabilities: Dict[str, Any] = Field(default_factory=dict)


# Java 从 Dataset 元数据解析出的单表读取计划，禁止由前端提供物理定位。
class AnalysisBinding(InternalModel):
    dataset_code: str
    storage_type: str
    data_source_code: str
    schema_name: str
    table_name: str
    target_code_column: str
    data_time_column: str
    temporal: Dict[str, Any] = Field(default_factory=dict)
    metrics: List[AnalysisMetric] = Field(min_length=1, max_length=200)


# 显式交易日历的物理定位与市场范围。
class AnalysisCalendar(InternalModel):
    schema_name: str
    table_name: str
    date_column: str
    open_column: str
    market_column: str
    market_code: str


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
    target_codes: List[str] = Field(min_length=1, max_length=200)
    effective_as_of_time: datetime
    timezone: Literal["Asia/Shanghai"] = "Asia/Shanghai"
    bindings: List[AnalysisBinding] = Field(min_length=1, max_length=100)
    expressions: List[Dict[str, Any]] = Field(default_factory=list, max_length=200)
    condition_groups: List[Dict[str, Any]] = Field(default_factory=list, max_length=100)
    group_operator: Literal["AND", "OR"] = "AND"
    detail_level: Literal["SUMMARY", "FULL"] = "SUMMARY"
    calendar: Optional[AnalysisCalendar] = None
    end_period: Optional[str] = None
