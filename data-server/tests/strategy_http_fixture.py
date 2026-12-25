"""S集成装配：真实生产路由/检查器，目录副本与响应故障显式隔离。"""

import asyncio
import json
import os
from pathlib import Path

from fastapi import FastAPI
from starlette.responses import JSONResponse

from app.api.v1.strategy_implementation_api import router
from app.service import strategy_implementation as implementation


DIRECTORY = Path(os.environ["S04_FIXTURE_DIRECTORY"])
implementation.CATALOG.clear()
implementation.CATALOG.update({
    ("builtin-selection", "1.0.0"): DIRECTORY / "v1.json",
    ("builtin-selection", "2.0.0"): DIRECTORY / "v2.json",
})
app = FastAPI()
app.include_router(router, prefix="/api/v1")


@app.middleware("http")
async def fault_boundary(request, call_next):
    """只有显式control.json模式故障注入；正常场景完整走生产检查。"""
    control = DIRECTORY / "control.json"
    mode = json.loads(control.read_text()).get("mode") if control.exists() else None
    if request.url.path.endswith("/candidate-checks") and mode and mode.startswith("candidate-"):
        response = await call_next(request)
        body = b"".join([chunk async for chunk in response.body_iterator])
        result = json.loads(body)
        if mode == "candidate-identity":
            result["checkId"] = "0" * 32
        elif mode == "candidate-output":
            result["sampleResult"]["output"]["candidates"] = ["UNKNOWN"]
        elif mode == "candidate-policy":
            result["environment"]["limits"]["concurrency"] = 999
        elif mode == "candidate-declaration-after-first":
            # First template recheck stays original; the next isolated actual-values check drifts.
            state = json.loads(control.read_text())
            state["calls"] = state.get("calls", 0) + 1
            control.write_text(json.dumps(state))
            if state["calls"] > 1:
                result["declaration"]["environments"] = ["HISTORICAL_BACKTEST"]
        return JSONResponse(result, status_code=response.status_code)
    if request.url.path.endswith("/inspect") and mode:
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
