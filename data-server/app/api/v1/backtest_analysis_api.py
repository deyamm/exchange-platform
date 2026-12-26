"""B原事实纯计算HTTP边界，无行情调用或持久化副作用。"""

from fastapi import APIRouter, HTTPException

from app.schemas.backtest_analysis import BacktestAnalysisPlan, BacktestAnalysisResult
from app.service.backtest_analysis import calculate_analysis


router = APIRouter(prefix="/research/backtest-analysis", tags=["B-04", "B-05"])


@router.post("/evaluate", response_model=BacktestAnalysisResult)
async def evaluate(plan: BacktestAnalysisPlan) -> BacktestAnalysisResult:
    """失败返回422，不把不完整原账包装成正式结果。"""
    try:
        return calculate_analysis(plan)
    except (ValueError, ArithmeticError, KeyError, TypeError) as failure:
        raise HTTPException(
            status_code=422, detail="原绩效或成交账务输入不一致"
        ) from failure
