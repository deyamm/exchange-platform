"""研究组合手工计算出口，不持有组合、预览或确认状态。"""

from decimal import Decimal
from fastapi import APIRouter, Depends, HTTPException
from fastapi.encoders import jsonable_encoder
from sqlalchemy.exc import SQLAlchemyError
from sqlalchemy.ext.asyncio import AsyncConnection

from app.api.deps import get_basic_conn
from app.repository.basic_data_repo import BasicDataRepo
from app.service.investment.manual_preview import ManualPreviewRequest, preview_manual

router = APIRouter(prefix="/investment/portfolio-weights", tags=["portfolio-weights"])


@router.post("/manual")
async def manual(request: ManualPreviewRequest, conn: AsyncConnection = Depends(get_basic_conn)) -> dict:
    """受控服务请求：行业来自真实基础库，比例必须为十进制字符串。"""
    try:
        value = await preview_manual(request, BasicDataRepo(conn))
        return jsonable_encoder(value, custom_encoder={Decimal: str})
    except SQLAlchemyError as failure:
        raise HTTPException(status_code=503, detail="portfolio industry source unavailable") from failure
