"""JUnit专用：真实FastAPI/受控SQL读取，只有外部Tushare边界使用显式fixture。"""

import json
import os
from pathlib import Path

import pandas as pd
from fastapi import FastAPI

from app.core import providers


DIRECTORY = Path(os.environ["P04_FIXTURE_DIRECTORY"])
EVENT_COLUMNS = [
    "ts_code", "end_date", "ex_date", "div_proc", "cash_div_tax",
    "stk_div", "stk_bo_rate", "stk_co_rate", "imp_ann_date",
]


class FixtureProvider:
    """仅在本进程替换外部付费来源，不连接生产或声称真实供应商覆盖。"""

    async def dividend(self, ts_code=""):
        """从JUnit显式写入的原字段样本返回事件，可验证来源更正。"""
        with (DIRECTORY / "provider-calls.txt").open("a") as output:
            output.write(ts_code + "\n")
        events = json.loads((DIRECTORY / "events.json").read_text())
        return pd.DataFrame(
            [event for event in events if event["ts_code"] == ts_code],
            columns=EVENT_COLUMNS,
        )

    async def suspend_d(self, **kwargs):
        """缺失行情只能得到解释，不能由停牌fixture生成估值价。"""
        status = json.loads((DIRECTORY / "suspensions.json").read_text())
        return pd.DataFrame([item for item in status if item["ts_code"] == kwargs.get("ts_code")
                             and item["trade_date"] == kwargs.get("trade_date")],
                            columns=["ts_code", "trade_date", "suspend_type"])


providers.ts_provider = FixtureProvider()

# 只装载本次生产路由，避免注册采集任务及默认Redis生命周期。
from app.api.v1.portfolio_valuation_api import router  # noqa: E402
from app.api.v1.account_cash_flow_api import router as account_router  # noqa: E402
from app.api.v1.account_calculation_api import router as calculation_router  # noqa: E402
from app.api.v1.account_returns_api import router as returns_router  # noqa: E402
from app.api.v1.portfolio_structure_api import router as structure_router  # noqa: E402

app = FastAPI()
app.include_router(router, prefix="/api/v1")
app.include_router(account_router, prefix="/api/v1")
app.include_router(calculation_router, prefix="/api/v1")
app.include_router(returns_router, prefix="/api/v1")
app.include_router(structure_router, prefix="/api/v1")


@app.middleware("http")
async def account_failure_fixture(request, call_next):
    """仅测试时模拟份额服务不可用，生产纯计算路由保持真实。"""
    if (
        request.url.path.startswith("/api/v1/research/account-cash-flow/")
        and (DIRECTORY / "h-fail").exists()
    ):
        from fastapi.responses import JSONResponse
        return JSONResponse(status_code=503, content={"detail": "injected unavailable"})
    if (
        request.url.path.startswith("/api/v1/research/account-returns/")
        and (DIRECTORY / "h-returns-fail").exists()
    ):
        from fastapi.responses import JSONResponse
        return JSONResponse(status_code=503, content={"detail": "injected returns unavailable"})
    if (
        request.url.path.startswith("/api/v1/research/accounting/")
        and (DIRECTORY / "h-securities-fail").exists()
    ):
        from fastapi.responses import JSONResponse
        return JSONResponse(status_code=503, content={"detail": "injected securities calculation unavailable"})
    if request.url.path.startswith("/api/v1/research/portfolio-performance/") and (DIRECTORY / "p-performance-fail").exists():
        from fastapi.responses import JSONResponse
        return JSONResponse(status_code=503, content={"detail": "injected performance unavailable"})
    if request.url.path.startswith("/api/v1/research/account-analysis/") and (DIRECTORY / "h-analysis-fail").exists():
        from fastapi.responses import JSONResponse
        return JSONResponse(status_code=503, content={"detail": "injected account analysis unavailable"})
    return await call_next(request)

from app.api.v1.portfolio_performance_api import router as performance_router
app.include_router(performance_router, prefix="/api/v1")

from app.api.v1.account_analysis_api import router as account_analysis_router
app.include_router(account_analysis_router, prefix="/api/v1")
