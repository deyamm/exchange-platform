"""P-04 内部日级估值协议；物理绑定仅由 Java 从 M 编译。"""

from datetime import date
from typing import Any, Literal

from pydantic import BaseModel, ConfigDict, Field, model_validator
from pydantic.alias_generators import to_camel

from app.schemas.analytics.dataset_rows import DatasetRowsQuery


class PortfolioModel(BaseModel):
    """新增内部契约拒绝静默丢字段。"""

    model_config = ConfigDict(
        alias_generator=to_camel, populate_by_name=True, extra="forbid"
    )


class ValuationMember(PortfolioModel):
    """冻结配置比例为 0～1 的十进制字符串，零权重保留身份。"""

    asset_code: str = Field(min_length=1, max_length=64)
    asset_name: str
    weight: str


class ValuationPosition(PortfolioModel):
    """日终原成分值及计算依据，价格单位随股票/指数分别为元/点。"""

    asset_code: str
    asset_name: str
    configured_weight: str
    begin_value: str
    end_value: str
    current_weight: str
    daily_return: str
    previous_close: str
    reference_price: str
    close: str
    theoretical_units: str


class ValuationResult(PortfolioModel):
    """归一净值、比例和原数据；不产生账户资金/持仓。"""

    schema_version: Literal[1] = 1
    calculation_version: Literal["p-theory-v1"] = "p-theory-v1"
    trade_date: date
    previous_date: date
    configuration_id: str
    previous_net_value: str
    net_value: str
    daily_return: str
    cash_value: str
    cash_weight: str
    equal_net_value: str
    equal_return: str | None
    equal_observation: bool
    members: list[ValuationPosition]
    evidence: dict[str, Any]


class ValuationPlan(PortfolioModel):
    """一日完整受信计划，前序只能来自 P 保存的有效原快照。"""

    schema_version: Literal[1] = 1
    trade_date: date
    previous_date: date
    configuration_id: str
    asset_type: Literal["STOCK", "INDEX"]
    members: list[ValuationMember] = Field(max_length=500)
    previous: ValuationResult | None
    reads: list[DatasetRowsQuery] = Field(max_length=2000)

    @model_validator(mode="after")
    def validate_sequence(self):
        """前序交易日由 Java 已发布日历决定，Python 再拒绝错序。"""
        if self.previous_date >= self.trade_date:
            raise ValueError("BD-01: previousDate must precede tradeDate")
        if self.previous and self.previous.trade_date != self.previous_date:
            raise ValueError("P-04: previous snapshot date mismatch")
        codes = [member.asset_code for member in self.members]
        if len(set(codes)) != len(codes):
            raise ValueError("P-04: duplicate configuration member")
        return self
