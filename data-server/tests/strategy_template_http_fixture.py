"""S集成装配：真实生产路由/检查器，目录副本与响应故障显式隔离。"""

import asyncio
import json
import os
from pathlib import Path

from fastapi import FastAPI
from fastapi.exceptions import RequestValidationError
from starlette.responses import JSONResponse

from app.api.v1.strategy_implementation_api import router
from app.service import strategy_implementation as implementation


DIRECTORY = Path(os.environ["S02_FIXTURE_DIRECTORY"])
for key, original in list(implementation.CATALOG.items()):
    implementation.CATALOG[key] = DIRECTORY / original.name
app = FastAPI()
app.include_router(router, prefix="/api/v1")
from app.api.v1.strategy_runner_api import router as runner_router
app.include_router(runner_router, prefix="/api/v1")


@app.exception_handler(RequestValidationError)
async def contract_error(request, failure):
    """Retain field paths for isolated cross-language failures without copying plans or source bytes."""
    errors = [{key: error[key] for key in ("loc", "msg", "type")} for error in failure.errors()]
    (DIRECTORY / "contract-errors.json").write_text(json.dumps(errors))
    return JSONResponse({"detail": errors}, status_code=422)


@app.middleware("http")
async def fault_boundary(request, call_next):
    """只有显式control.json模式故障注入；正常场景完整走生产检查。"""
    control = DIRECTORY / "control.json"
    mode = json.loads(control.read_text()).get("mode") if control.exists() else None
    if request.url.path.endswith("/backtest-analysis/evaluate") and mode == "fail-analysis":
        return JSONResponse({"detail": "injected analysis failure"}, status_code=503)
    if request.url.path.endswith("/backtest-analysis/evaluate") and mode in {"tamper-analysis", "hold-analysis"}:
        response = await call_next(request)
        body = b"".join([chunk async for chunk in response.body_iterator])
        result = json.loads(body)
        if mode == "tamper-analysis":
            result["attemptId"] = "wrong-attempt"
        else:
            (DIRECTORY / "analysis-entered").write_text("computed")
            for _ in range(1000):
                if (DIRECTORY / "analysis-release").exists():
                    break
                await asyncio.sleep(0.02)
        return JSONResponse(result, status_code=response.status_code)
    if request.url.path.endswith("/trade/evaluate") and mode == "reject-h-sale":
        body = await request.json()
        if body.get("side") == "SELL":
            return JSONResponse({"detail": "injected sale rejection"}, status_code=422)
    if request.url.path.endswith("/parameters/check") and mode == "slow-parameters":
        (DIRECTORY / "parameter-entered").write_text("entered")
        await asyncio.sleep(0.5)
    if request.url.path.endswith("/strategy-runner/evaluate") and mode in {"hold-runner-result", "hold-runner-after-two"}:
        # Compute with the production Runner, then hold only transport for deterministic lease/cancel races.
        response = await call_next(request)
        body = b"".join([chunk async for chunk in response.body_iterator])
        if mode == "hold-runner-after-two":
            counter = DIRECTORY / "runner-call-count"
            count = int(counter.read_text()) + 1 if counter.exists() else 1
            counter.write_text(str(count))
            if count <= 2:
                return JSONResponse(json.loads(body), status_code=response.status_code)
        (DIRECTORY / "runner-original-result.json").write_bytes(body)
        (DIRECTORY / "runner-entered").write_text("computed")
        for _ in range(1500):
            if (DIRECTORY / "runner-release").exists():
                break
            await asyncio.sleep(0.02)
        return JSONResponse(json.loads(body), status_code=response.status_code)
    if request.url.path.endswith("/strategy-runner/evaluate") and mode == "oversized-runner-result":
        # Only transport evidence is enlarged; the production algorithm still computes the configuration/state.
        response = await call_next(request)
        body = b"".join([chunk async for chunk in response.body_iterator])
        result = json.loads(body)
        result["evidence"]["oversizedFixture"] = "x" * (12 * 1024 * 1024)
        return JSONResponse(result, status_code=response.status_code)
    if request.url.path.endswith("/inspect") and mode and mode != "slow-parameters":
        if mode == "timeout":
            await asyncio.sleep(2)
            return JSONResponse({"detail": "injected timeout"}, status_code=504)
        response = await call_next(request)
        body = b"".join([chunk async for chunk in response.body_iterator])
        result = json.loads(body)
        if mode == "identity":
            result["implementationCode"] = "wrong-identity"
        elif mode == "digest":
            result["digest"] = "0" * 64
        elif mode == "declaration":
            result["declaration"]["name"] = "wrong-definition"
        elif mode == "status":
            result["declarationStatus"] = "EXECUTABLE"
        elif mode == "checker":
            result["checkerVersion"] = "unknown-checker"
        return JSONResponse(result, status_code=response.status_code)
    return await call_next(request)


from app.api.v1.account_cash_flow_api import router as cash_router
from app.api.v1.account_calculation_api import router as account_router
from app.api.v1 import account_calculation_api
from app.service.account_market import AccountMarketService
import pandas as pd


class HistoryMarketProvider:
    """Only external vendor facts are fixtures; Dataset reads and H market logic remain production."""
    async def dividend(self, **kwargs):
        source = DIRECTORY / "h-events.json"
        rows = json.loads(source.read_text()) if source.exists() else []
        rows = [row for row in rows if row["ts_code"] == kwargs["ts_code"]]
        return pd.DataFrame(rows, columns=["ts_code", "end_date", "ex_date", "div_proc", "cash_div_tax", "stk_div", "stk_bo_rate", "stk_co_rate", "imp_ann_date"])

    async def suspend_d(self, **kwargs):
        return pd.DataFrame([], columns=["ts_code", "trade_date", "suspend_type"])


account_calculation_api.AccountMarketService = lambda: AccountMarketService(provider=HistoryMarketProvider())
app.include_router(cash_router, prefix="/api/v1")
app.include_router(account_router, prefix="/api/v1")

from app.api.v1.account_returns_api import router as returns_router
app.include_router(returns_router, prefix="/api/v1")

from app.api.v1.account_analysis_api import router as account_analysis_router
app.include_router(account_analysis_router, prefix="/api/v1")

from app.api.v1.backtest_analysis_api import router as analysis_router
app.include_router(analysis_router, prefix="/api/v1")

# P core/reader stay production; only the external supplier is the same explicit fixture as H.
from app.api.v1 import portfolio_valuation_api
from app.service.portfolio_valuation import PortfolioValuationService
portfolio_valuation_api.PortfolioValuationService = lambda: PortfolioValuationService(provider=HistoryMarketProvider())
app.include_router(portfolio_valuation_api.router, prefix="/api/v1")

# D8 S tracking creates original P reports through the real production calculation route.
from app.api.v1.portfolio_performance_api import router as performance_router
app.include_router(performance_router, prefix="/api/v1")
