"""Internal trusted research-to-Python compute endpoint; no public state input."""

import asyncio
import json
import os
import threading

from fastapi import APIRouter, HTTPException, Request
from pydantic import ValidationError
from sqlalchemy.exc import SQLAlchemyError

from app.schemas.strategy_runner import StrategyRunnerPlan
from app.service.strategy_runner import StrategyRunner
from app.service.strategy_custom_runner import StrategyCustomRunner, uses_current_build
from app.service.strategy_sandbox import _unique_object, _invalid_constant
from app.api.v1.strategy_candidate_api import authorize

router = APIRouter(prefix="/research/strategy-runner", tags=["S-05 internal"])


@router.post("/evaluate")
async def evaluate(request: Request):
    """Keep legacy build unchanged; new build is separately gated and cancellation-aware."""
    body = bytearray()
    async for chunk in request.stream():
        body.extend(chunk)
        if len(body) > 12 * 1024 * 1024:
            raise HTTPException(413, "策略执行计划超限")
    try:
        document = json.loads(body.decode("utf-8"), object_pairs_hook=_unique_object, parse_constant=_invalid_constant)
        if not isinstance(document, dict) or type(document.get("schemaVersion")) is not int:
            raise ValueError("schemaVersion")
        plan = StrategyRunnerPlan.model_validate(document)
    except (ValidationError, ValueError, RecursionError):
        raise HTTPException(422, "策略执行协议非法") from None
    current = uses_current_build(plan)
    if current:
        if os.environ.get("STRATEGY_RUNNER_CUSTOM_ENABLED") != "true":
            raise HTTPException(503, "自定义策略运行未启用")
        authorize(request)
    cancelled = threading.Event()
    runner = StrategyCustomRunner(cancel=cancelled) if current else StrategyRunner()
    task = asyncio.create_task(runner.evaluate(plan))
    try:
        async with asyncio.timeout(120):
            while not task.done():
                await asyncio.wait({task}, timeout=0.05)
                if await request.is_disconnected():
                    cancelled.set()
            return await task
    except TimeoutError as failure:
        raise HTTPException(504, "策略计算或受控数据读取超时") from failure
    except SQLAlchemyError as failure:
        raise HTTPException(503, "策略受控数据来源不可用") from failure
    finally:
        cancelled.set()
        if not task.done():
            task.cancel()
            try:
                await task
            except asyncio.CancelledError:
                pass
