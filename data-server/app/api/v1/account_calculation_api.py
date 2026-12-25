"""H账户计算HTTP入口，只提供纯计算，不提交账务状态。"""

from fastapi import APIRouter, HTTPException

from app.schemas.account_calculation import (
    CorporateActionPlan,
    CorporateActionResult,
    AccountMarketPlan,
    AccountMarketResult,
    RebalancePlan,
    RebalanceResult,
    TradePlan,
    TradeResult,
)
from app.service.account_calculation import apply_corporate_action, evaluate_trade
from app.service.account_market import AccountMarketService


router = APIRouter(prefix="/research/accounting", tags=["H-03/04/05"])


@router.post("/trade/evaluate", response_model=TradeResult)
def evaluate_trade_api(plan: TradePlan) -> TradeResult:
    """非法余额、数量、费用及超卖请求返回422。"""
    try:
        return evaluate_trade(plan)
    except (ValueError, ArithmeticError) as failure:
        raise HTTPException(status_code=422, detail=str(failure)) from failure


@router.post("/corporate-action/evaluate", response_model=CorporateActionResult)
def corporate_action_api(plan: CorporateActionPlan) -> CorporateActionResult:
    """只计算已由Java核验身份、来源及时点的事件。"""
    try:
        return apply_corporate_action(plan)
    except (ValueError, ArithmeticError) as failure:
        raise HTTPException(status_code=422, detail=str(failure)) from failure


@router.post("/market/evaluate", response_model=AccountMarketResult)
async def account_market_api(plan: AccountMarketPlan) -> AccountMarketResult:
    """按时点可见BD-11及有界股票日线求有效价格。"""
    try:
        return await AccountMarketService().evaluate(plan)
    except (ValueError, ArithmeticError) as failure:
        raise HTTPException(status_code=422, detail=str(failure)) from failure


@router.post("/rebalance/evaluate", response_model=RebalanceResult)
def account_rebalance_api(plan: RebalancePlan):
    """H-09 exact Decimal sizing; source visibility and all persistence remain with H."""
    from app.service.account_calculation import evaluate_rebalance
    try:
        return evaluate_rebalance(plan)
    except (ValueError, ArithmeticError) as failure:
        raise HTTPException(status_code=422, detail=str(failure)) from failure
