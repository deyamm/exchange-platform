"""Java 受信计划的同步只读计算接口。"""

from fastapi import APIRouter, HTTPException

from app.schemas.portfolio_valuation import ValuationPlan, ValuationResult
from app.service.portfolio_valuation import PortfolioValuationService


router = APIRouter(prefix="/research/portfolio-valuation", tags=["P-04"])


@router.post("/evaluate", response_model=ValuationResult)
async def evaluate(plan: ValuationPlan):
    """数据未就绪以 422 诊断返回，不返回零收益或部分成功。"""
    try:
        return await PortfolioValuationService().evaluate(plan)
    except ValueError as failure:
        raise HTTPException(status_code=422, detail=str(failure)) from failure
