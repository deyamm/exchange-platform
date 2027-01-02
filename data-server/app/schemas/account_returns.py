"""H-07资金/日终事实输入，精确数值均通过十进制文本交换。"""

from datetime import date
from typing import Any, Literal

from pydantic import BaseModel, ConfigDict, Field
from pydantic.alias_generators import to_camel


class ReturnModel(BaseModel):
    """内部可信协议拒绝未知字段，不绑定浏览器物理数据输入。"""

    model_config = ConfigDict(
        alias_generator=to_camel, populate_by_name=True, extra="forbid"
    )


class ReturnEvent(ReturnModel):
    """version来自原事件保存的响应，不依赖随机ID或同毫秒排序。"""

    id: str
    version: int = Field(gt=0)
    event_type: str
    cash_delta: str
    frozen_delta: str
    cash_before: str
    cash_after: str
    shares_before: str
    shares_after: str
    segment: int = Field(ge=0)
    calculation: dict[str, Any] | None


class ReturnHolding(ReturnModel):
    """包括零数量持仓的累计已实现和费用，不能由当前持仓替代。"""

    asset_code: str
    quantity: str
    average_cost: str
    realized_pnl: str
    fees: str


class ReturnPosition(ReturnModel):
    """只消费H-06原逐行市值，并核对数量与原估值价格。"""

    asset_code: str
    quantity: str
    price: str
    market_value: str


class ReturnSnapshot(ReturnModel):
    """一个交易日的最新原版及其独立有效性。"""

    trade_date: date
    snapshot_id: str
    status: Literal["VALID", "INVALIDATED"]
    account_version: int = Field(ge=0)
    ledger_count: int = Field(ge=0)
    cash: str
    frozen: str
    market_value: str
    total_assets: str
    shares: str
    segment: int = Field(ge=0)
    holdings: list[ReturnHolding] = Field(max_length=2000)
    positions: list[ReturnPosition] = Field(max_length=2000)


class ReturnBenchmark(ReturnModel):
    """读取计划仅由Java的M绑定适配生成；口径须来自可信来源行。"""

    status: Literal["NOT_CONFIGURED", "READY", "UNAVAILABLE"]
    code: str | None = None
    name: str | None = None
    diagnostic: str | None = None
    reads: list[dict[str, Any]] = Field(default_factory=list, max_length=25000)


class ReturnOrigin(ReturnModel):
    """历史初始资金账务身份，保留首日开头资金/份额，不冒充日终快照。"""

    event_id: str
    version: int = Field(gt=0)
    capital: str
    shares: str
    segment: int = Field(gt=0)
    business_time: str


class AccountReturnPlan(ReturnModel):
    """有界闭市包含首日收益的区间，缺交易日不会静默跳过。"""

    schema_version: Literal[1]
    start_date: date
    end_date: date
    dates: list[date] = Field(min_length=1, max_length=25000)
    snapshots: list[ReturnSnapshot] = Field(max_length=25000)
    events: list[ReturnEvent] = Field(max_length=20000)
    benchmark: ReturnBenchmark
    origin: ReturnOrigin | None = None
    baseline: ReturnSnapshot | None = None
    baseline_date: date | None = None
    historical: bool = False

    @property
    def benchmark_dates(self) -> list[date]:
        """比较与账户收益共用首日前交易日。"""
        return ([self.baseline_date] if self.baseline_date else []) + self.dates


class AccountReturnResult(ReturnModel):
    """净值、收益及比较为输入的确定性结果，异常不填零。"""

    schema_version: Literal[1] = 1
    calculation_version: Literal["h-returns-v1"] = "h-returns-v1"
    start_date: date
    end_date: date
    points: list[dict[str, Any]]
    summary: dict[str, Any]
    benchmark: dict[str, Any]
