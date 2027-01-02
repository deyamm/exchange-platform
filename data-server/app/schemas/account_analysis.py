"""D8账户来源分析：H原事实及不可变原收益，不接受页面数值。"""

from typing import Any, Literal
from pydantic import Field
from app.schemas.account_returns import ReturnModel, AccountReturnPlan, AccountReturnResult


class AccountMovement(ReturnModel):
    """资金事件的原标的归属；现金增量已含费用。"""

    event_id: str
    version: int = Field(gt=0)
    event_type: Literal["SETTLEMENT", "TRADE_PROCEEDS", "DIVIDEND"]
    asset_code: str
    cash_delta: str
    fee: str
    reference_id: str


class AccountAnalysisPlan(ReturnModel):
    """P仅传H只读投影；每日原快照保留来源证据与独立修订状态。"""

    schema_version: Literal[1] = 1
    account_id: str = Field(max_length=64)
    currency: str
    return_id: str | None
    source_status: Literal["CURRENT", "STALE"]
    source_diagnostic: str | None = None
    return_plan: AccountReturnPlan
    return_result: AccountReturnResult
    snapshots: list[dict[str, Any]] = Field(max_length=366)
    movements: list[AccountMovement] = Field(max_length=20000)
    risk_free_config_id: str | None = None
    risk_free_daily: str | None = None
