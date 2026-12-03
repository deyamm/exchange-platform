"""Internal V2 contract. Physical bindings are only supplied by analytics Java."""
from datetime import datetime
from typing import Any, Literal, List, Dict, Optional
from pydantic import BaseModel, ConfigDict, Field, model_validator
from pydantic.alias_generators import to_camel


class InternalModel(BaseModel):
    model_config = ConfigDict(alias_generator=to_camel, populate_by_name=True, extra="forbid")


class AnalysisMetric(InternalModel):
    metric_code: str
    physical_column: str
    output_unit: str
    capabilities: Dict[str, Any] = Field(default_factory=dict)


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


class AnalysisCalendar(InternalModel):
    schema_name: str
    table_name: str
    date_column: str
    open_column: str
    market_column: str
    market_code: str


class MetricAnalysisQuery(InternalModel):
    @model_validator(mode='before')
    @classmethod
    def verify_plan_hash(cls, value):
        from app.service.analytics.expression_evaluator import digest
        if isinstance(value, dict) and value.get('planHash') != digest({
                k: v for k, v in value.items() if k not in {'planHash', 'targetCodes'}}):
            raise ValueError('planHash mismatch')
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
