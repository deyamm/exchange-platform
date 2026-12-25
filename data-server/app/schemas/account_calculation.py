"""H证券成交与权益核算的版本化十进制契约。"""

from datetime import date, datetime
from typing import Literal

from pydantic import BaseModel, ConfigDict, Field
from pydantic.alias_generators import to_camel


class TradePlan(BaseModel):
    """调用方传入已核验报价及账前账户事实，Python不写业务状态。"""

    model_config = ConfigDict(alias_generator=to_camel, populate_by_name=True, extra="forbid")

    schema_version: Literal[1]
    side: Literal["BUY", "SELL"]
    quantity: str
    price: str
    fee: str = "0.00"
    cash_before: str
    position_before: str
    available_before: str
    average_cost_before: str


class TradeResult(BaseModel):
    """给Java事务校验并原子持久化的成交和持仓增量。"""

    model_config = ConfigDict(alias_generator=to_camel, populate_by_name=True, extra="forbid")

    schema_version: Literal[1] = 1
    calculation_version: Literal["h-accounting-v1"] = "h-accounting-v1"
    gross_amount: str
    cash_delta: str
    position_after: str
    average_cost_after: str
    realized_pnl: str


class CorporateActionPlan(BaseModel):
    """单个已实施且已通过可见时间校验的BD-11事件。"""

    model_config = ConfigDict(alias_generator=to_camel, populate_by_name=True, extra="forbid")

    schema_version: Literal[1]
    ex_date: date
    position_before: str
    average_cost_before: str
    previous_close: str
    cash_dividend_per_share: str
    stock_dividend_per_share: str


class CorporateActionResult(BaseModel):
    """公司行为处理后的现金、数量、成本和除权参考价。"""

    model_config = ConfigDict(alias_generator=to_camel, populate_by_name=True, extra="forbid")

    schema_version: Literal[1] = 1
    calculation_version: Literal["h-accounting-v1"] = "h-accounting-v1"
    cash_credit: str
    position_after: str
    average_cost_after: str
    reference_price: str


class AccountMarketPlan(BaseModel):
    """固定未复权日线绑定和有界日期读取，来源身份由Java编译。"""

    model_config = ConfigDict(alias_generator=to_camel, populate_by_name=True, extra="forbid")

    schema_version: Literal[1]
    asset_code: str
    effective_date: date
    visible_at: datetime
    purpose: Literal["REFERENCE", "VALUATION"]
    reads: list[dict]


class AccountMarketResult(BaseModel):
    """H价格结论保留实际来源日期、公司行为与停牌诊断。"""

    model_config = ConfigDict(alias_generator=to_camel, populate_by_name=True, extra="forbid")

    schema_version: Literal[1] = 1
    calculation_version: Literal["h-market-v1"] = "h-market-v1"
    asset_code: str
    effective_date: date
    source_date: date
    close: str
    reference_price: str
    suspended: bool
    events: list[dict]
    evidence: dict


class AccountEstimateResult(BaseModel):
    """供资金流前份额计算使用的现金加证券市值。"""

    model_config = ConfigDict(alias_generator=to_camel, populate_by_name=True, extra="forbid")

    schema_version: Literal[1] = 1
    calculation_version: Literal["h-accounting-v1"] = "h-accounting-v1"
    business_date: date
    cash: str
    securities_value: str
    total_assets: str
    complete: bool
    diagnostics: list[str] = Field(default_factory=list)


class RebalancePlan(BaseModel):
    """Post-action original facts; quantities are shares, weights are absolute ratios."""
    model_config = ConfigDict(alias_generator=to_camel, populate_by_name=True, extra="forbid")
    schema_version: Literal[1]
    cash: str
    fee: str
    quantities: dict[str, str] = Field(max_length=10000)
    weights: dict[str, str] = Field(max_length=10000)
    prices: dict[str, str] = Field(max_length=10000)


class RebalanceLine(BaseModel):
    model_config = ConfigDict(alias_generator=to_camel, populate_by_name=True, extra="forbid")
    asset_code: str
    side: Literal["BUY", "SELL"]
    quantity: str
    target_quantity: str
    target_weight: str
    reason: str


class RebalanceResult(BaseModel):
    model_config = ConfigDict(alias_generator=to_camel, populate_by_name=True, extra="forbid")
    schema_version: Literal[1] = 1
    calculation_version: Literal["h-rebalance-v1"] = "h-rebalance-v1"
    total_assets: str
    cash_after: str
    lines: list[RebalanceLine]
