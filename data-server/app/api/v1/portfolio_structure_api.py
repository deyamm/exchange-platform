"""P-05结构只读计算，无业务数据库写入。"""

from fastapi import APIRouter, HTTPException

from app.schemas.portfolio_structure import PortfolioStructurePlan, PortfolioStructureResult
from app.service.portfolio_structure import calculate_structure


router = APIRouter(prefix="/research/portfolio-structure", tags=["P-05"])


@router.post("/evaluate", response_model=PortfolioStructureResult)
async def evaluate(plan: PortfolioStructurePlan):
    """必要原事实损坏以422拒绝，不把计算失败包装为零。"""
    try:
        return calculate_structure(plan)
    except (ValueError, ArithmeticError) as failure:
        raise HTTPException(status_code=422, detail=str(failure)) from failure
