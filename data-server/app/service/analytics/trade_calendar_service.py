"""通过统一主数据接口读取公共日历，不按星期推算交易日期。"""

from contextvars import ContextVar
from datetime import date, datetime, time, timedelta
from typing import Literal

import httpx
from pydantic import BaseModel, ConfigDict

_today: ContextVar[tuple[date, bool] | None] = ContextVar("master_calendar_today", default=None)


class TradeCalendarRow(BaseModel):
    """公共日历仅包含用户约定的三个业务字段。"""

    model_config = ConfigDict(extra="ignore")
    cal_date: date
    is_open: Literal[0, 1]
    pretrade_date: date


def validate_calendar(rows, as_of):
    """拒绝缺日、重复日、过期覆盖以及错误的前一交易日链。"""
    ordered = sorted(rows, key=lambda row: row.cal_date)
    if not ordered or ordered[-1].cal_date != as_of:
        raise ValueError("MARKET_TRADE_CAL coverage is incomplete or stale")
    previous = None
    last_open = None
    for row in ordered:
        if row.pretrade_date >= row.cal_date:
            raise ValueError("invalid pretrade_date")
        if previous is not None and row.cal_date != previous + timedelta(days=1):
            raise ValueError("MARKET_TRADE_CAL has duplicate or missing dates")
        if last_open is not None and row.pretrade_date != last_open:
            raise ValueError("MARKET_TRADE_CAL previous trading date chain is inconsistent")
        if row.is_open:
            last_open = row.cal_date
        previous = row.cal_date
    return [row.cal_date for row in ordered if row.is_open]


class TradeCalendarService:
    """复用主数据 search 接口，不增加日历专用服务端 API。"""

    async def row(self, target: date) -> TradeCalendarRow:
        """按日期读取已发布记录；日历缺失时明确失败。"""
        from app.core.config import settings

        async with httpx.AsyncClient(timeout=15) as client:
            response = await client.post(
                settings.ANALYTICS_BASE_URL.rstrip("/") + "/api/v1/analytics/master-data/search",
                json={
                    "typeCode": "MARKET_TRADE_CAL",
                    "equalsFilters": {"cal_date": target.isoformat()},
                    "pageNo": 1,
                    "pageSize": 1,
                },
            )
            response.raise_for_status()
            payload = response.json()
        if payload.get("code") not in (0, 200, "0", "200"):
            raise ValueError("MARKET_TRADE_CAL master data query failed")
        rows = (payload.get("data") or {}).get("records") or []
        if len(rows) != 1:
            raise ValueError("MARKET_TRADE_CAL does not cover " + target.isoformat())
        row = TradeCalendarRow.model_validate(rows[0])
        if row.cal_date != target or row.pretrade_date >= row.cal_date:
            raise ValueError("invalid MARKET_TRADE_CAL record")
        return row

    async def latest(self, now: datetime) -> date:
        """收盘数据在17:30就绪，休市日和盘中使用主数据的前一交易日。"""
        row = await self.row(now.date())
        _today.set((row.cal_date, bool(row.is_open)))
        return (
            row.cal_date
            if row.is_open and now.time().replace(tzinfo=None) >= time(17, 30)
            else row.pretrade_date
        )

    async def previous(self, target: date) -> date:
        """直接使用源日历的前一交易日字段。"""
        return (await self.row(target)).pretrade_date


def market_status(now: datetime) -> str:
    """状态使用请求内已读取的主数据事实；未加载时明确显示未知。"""
    state = _today.get()
    if state is None or state[0] != now.date():
        return "未知"
    if not state[1]:
        return "休市"
    current = now.time().replace(tzinfo=None)
    if time(9, 30) <= current <= time(11, 30) or time(13) <= current <= time(15):
        return "交易中"
    return "已收盘"
