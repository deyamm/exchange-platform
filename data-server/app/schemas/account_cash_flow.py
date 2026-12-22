"""H G1可信纯现金份额协议，金额与份额始终为十进制文本。"""

from datetime import datetime
from typing import Literal

from pydantic import AwareDatetime, BaseModel, ConfigDict, Field
from pydantic.alias_generators import to_camel


class CashFlowPlan(BaseModel):
    """调用者提供事件发生前可信资产状态；G1只接受纯现金估值。"""

    model_config = ConfigDict(
        alias_generator=to_camel, populate_by_name=True, extra="forbid"
    )
    schema_version: Literal[1]
    valuation_kind: Literal["CASH_ONLY", "SECURITIES"]
    business_time: AwareDatetime
    cash_before: str
    securities_value: str = "0.00"
    shares_before: str
    segment: int = Field(ge=0, le=2147483646)
    direction: Literal["INITIAL", "DEPOSIT", "WITHDRAW"]
    amount: str


class CashFlowResult(BaseModel):
    """原净值段结束后不把后续重新入金无依据连乘。"""

    model_config = ConfigDict(
        alias_generator=to_camel, populate_by_name=True, extra="forbid"
    )
    schema_version: Literal[1] = 1
    calculation_version: Literal["h-cash-flow-v1"] = "h-cash-flow-v1"
    business_time: datetime
    cash_after: str
    shares_after: str
    nav_before: str | None
    segment: int
    segment_ended: bool
