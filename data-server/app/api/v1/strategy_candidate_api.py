"""Authorized, disabled-by-default candidate checks and fixed development resources."""

import asyncio
import hmac
import json
import os
import threading

from fastapi import APIRouter, HTTPException, Request, Response
from pydantic import ValidationError

from app.schemas.strategy_candidate import CandidateInspection
from app.service.strategy_candidate import development_resource, inspect_candidate
from app.service.strategy_sandbox import _invalid_constant, _unique_object


router = APIRouter()


def authorize(request):
    """A dedicated personal-deployment capability is checked on Python even on direct-port calls."""
    configured = os.environ.get("STRATEGY_CHECK_KEY", "")
    presented = request.headers.get("x-strategy-check-key", "")
    if os.environ.get("STRATEGY_CHECK_ENABLED") != "true" or not 32 <= len(configured) <= 128:
        raise HTTPException(503, "候选检查未启用")
    if not hmac.compare_digest(presented.encode(), configured.encode()):
        raise HTTPException(403, "检查调用未授权")


@router.post("/candidate-checks")
async def check_candidate(request: Request):
    """Bound body before parsing and propagate disconnect/cancellation to the OS launcher."""
    authorize(request)
    body = bytearray()
    async for chunk in request.stream():
        body.extend(chunk)
        if len(body) > 196608:
            raise HTTPException(413, "检查请求超限")
    try:
        document = json.loads(body.decode("utf-8"), object_pairs_hook=_unique_object,
                              parse_constant=_invalid_constant)
        model = CandidateInspection.model_validate(document)
    except (ValidationError, ValueError, RecursionError):
        raise HTTPException(422, "候选检查协议非法") from None
    cancelled = threading.Event()
    task = asyncio.create_task(asyncio.to_thread(inspect_candidate, model, cancelled))
    try:
        while not task.done():
            await asyncio.wait({task}, timeout=0.05)
            if await request.is_disconnected():
                cancelled.set()
        return await task
    finally:
        cancelled.set()
        if not task.done():
            await asyncio.shield(task)


@router.get("/development-resources/{kind}")
def download_resource(kind: str, request: Request):
    """Only server-owned stage/complete names; authorization precedes file lookup."""
    authorize(request)
    try:
        content = development_resource(kind)
    except ValueError:
        raise HTTPException(404, "未知开发骨架") from None
    return Response(content, media_type="text/x-python", headers={
        "Content-Disposition": f'attachment; filename="{kind.lower()}_skeleton.py"',
        "X-Strategy-Framework": "strategy-custom-v1", "X-Strategy-SDK": "1.0.0",
    })
