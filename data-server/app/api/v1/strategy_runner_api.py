"""Internal trusted research-to-Python compute endpoint; no public state input."""

from fastapi import APIRouter, HTTPException

from app.schemas.strategy_runner import StrategyRunnerPlan
from app.service.strategy_runner import StrategyRunner

router = APIRouter(prefix="/research/strategy-runner", tags=["S-05 internal"])


@router.post("/evaluate")
async def evaluate(plan: StrategyRunnerPlan):
    """Execute the fixed plan without persisting instances, decisions or assets."""
    import asyncio
    from sqlalchemy.exc import SQLAlchemyError

    try:
        return await asyncio.wait_for(StrategyRunner().evaluate(plan), timeout=120)
    except asyncio.TimeoutError as failure:
        raise HTTPException(504, "策略计算或受控数据读取超时") from failure
    except SQLAlchemyError as failure:
        raise HTTPException(503, "策略受控数据来源不可用") from failure
