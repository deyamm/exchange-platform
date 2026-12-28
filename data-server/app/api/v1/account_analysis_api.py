"""账户分析纯计算，不读写业务库或补取行情。"""

from fastapi import APIRouter, HTTPException
from app.schemas.account_analysis import AccountAnalysisPlan
from app.service.account_analysis import calculate_account_analysis

router = APIRouter(prefix="/research/account-analysis", tags=["P-05", "P-06", "P-07"])


@router.post("/evaluate")
async def evaluate(plan: AccountAnalysisPlan):
    """原事实损坏明确失败，不回填零值。"""
    try:
        return calculate_account_analysis(plan)
    except (ValueError, ArithmeticError, KeyError) as failure:
        raise HTTPException(status_code=422, detail=str(failure)) from failure
