"""Minimal test-owned ASGI assembly for the unmodified production Runner endpoint."""

from fastapi import FastAPI

from app.api.v1.strategy_runner_api import router


app = FastAPI()
app.include_router(router)
