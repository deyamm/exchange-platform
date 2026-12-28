"""独立组合表现与贡献内部入口。"""

from fastapi import APIRouter, HTTPException
from app.schemas.portfolio_performance import (
    PortfolioPerformancePlan,
    PortfolioPerformanceResult,
)
from app.service.portfolio_performance import evaluate_performance

router = APIRouter(prefix="/research/portfolio-performance", tags=["P-06", "P-07"])


@router.post("/evaluate", response_model=PortfolioPerformanceResult)
async def evaluate(plan: PortfolioPerformancePlan):
    """拒绝损坏原事实，不将异常包装成零。"""
    try:
        return await evaluate_performance(plan)
    except (ValueError, ArithmeticError) as failure:
        raise HTTPException(status_code=422, detail=str(failure)) from failure
