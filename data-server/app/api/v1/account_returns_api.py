"""H-07可信原输入计算入口，无账户账务写入副作用。"""

from fastapi import APIRouter, HTTPException

from app.schemas.account_returns import AccountReturnPlan, AccountReturnResult
from app.service.account_returns import calculate_returns, read_benchmark


router = APIRouter(prefix="/research/account-returns", tags=["H-07"])


@router.post("/evaluate", response_model=AccountReturnResult)
async def evaluate(plan: AccountReturnPlan) -> AccountReturnResult:
    """基准失败仅降级比较，账户原收益由精确纯计算独立生成。"""
    try:
        try:
            benchmark = await read_benchmark(plan)
        except Exception:
            # The optional data dependency cannot hide valid account results.
            benchmark = dict(status="UNAVAILABLE", diagnostic="基准读取服务暂不可用")
        result = calculate_returns(plan, benchmark)
        if benchmark is not None:
            result.benchmark["sourceEvidence"] = benchmark.get("evidence", [])
        return result
    except (ValueError, ArithmeticError) as failure:
        raise HTTPException(status_code=422, detail=str(failure)) from failure
