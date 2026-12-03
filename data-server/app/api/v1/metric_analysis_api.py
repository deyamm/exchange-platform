"""Internal analysis route, isolated from market-detail application bootstrap."""

import asyncio
from fastapi import APIRouter, HTTPException
from app.schemas.analytics.metric_analysis import MetricAnalysisQuery
from app.service.analytics.metric_analysis_service import MetricAnalysisService

router = APIRouter()


# 内部分析入口将定义/输入错误映射为 422，将服务执行超时映射为 504。
@router.post("/metric-analysis/evaluate", summary="统一时间表达式与条件分析")
async def evaluate_metric_analysis(query: MetricAnalysisQuery):
    try:
        return await MetricAnalysisService().evaluate(query)
    except ValueError as exc:
        raise HTTPException(status_code=422, detail=str(exc)) from exc
    except asyncio.TimeoutError as exc:
        raise HTTPException(status_code=504, detail="analysis execution timed out") from exc
