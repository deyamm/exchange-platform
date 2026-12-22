"""H服务可信状态的纯计算HTTP入口，不提交任何账务事实。"""

from fastapi import APIRouter, HTTPException

from app.schemas.account_cash_flow import CashFlowPlan, CashFlowResult
from app.service.account_cash_flow import evaluate_cash_flow


router = APIRouter(prefix="/research/account-cash-flow", tags=["H-02"])


@router.post("/evaluate", response_model=CashFlowResult)
def evaluate(plan: CashFlowPlan) -> CashFlowResult:
    """无效估值/数值明确失败，禁止以零收益替代。"""
    try:
        return evaluate_cash_flow(plan)
    except (ValueError, ArithmeticError) as failure:
        raise HTTPException(status_code=422, detail=str(failure)) from failure
