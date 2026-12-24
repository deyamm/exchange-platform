"""S集成装配：真实生产路由/检查器，目录副本与响应故障显式隔离。"""

import asyncio
import json
import os
from pathlib import Path

from fastapi import FastAPI
from starlette.responses import JSONResponse

from app.api.v1.strategy_implementation_api import router
from app.service import strategy_implementation as implementation


DIRECTORY = Path(os.environ["S02_FIXTURE_DIRECTORY"])
for key, original in list(implementation.CATALOG.items()):
    implementation.CATALOG[key] = DIRECTORY / original.name
app = FastAPI()
app.include_router(router, prefix="/api/v1")


@app.middleware("http")
async def fault_boundary(request, call_next):
    """只有显式control.json模式故障注入；正常场景完整走生产检查。"""
    control = DIRECTORY / "control.json"
    mode = json.loads(control.read_text()).get("mode") if control.exists() else None
    if request.url.path.endswith("/parameters/check") and mode == "slow-parameters":
        (DIRECTORY / "parameter-entered").write_text("entered")
        await asyncio.sleep(0.5)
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
