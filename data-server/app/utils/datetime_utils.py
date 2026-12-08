from contextvars import ContextVar
from datetime import date, datetime, time, timedelta
import calendar
from typing import Any, Optional

import httpx
from app.core.common.enum import QuarterType
from app.core.config import settings

_today: ContextVar[tuple[date, bool] | None] = ContextVar("master_calendar_today", default=None)


def get_current_datetime() -> datetime:
    """获取当前日期时间，时区为上海"""
    return datetime.now(settings.TIMEZONE)


def get_first_day_of_month(date: date) -> date:
    """获取指定日期所在月份的第一天"""
    return date.replace(day=1)


def get_last_day_of_month(date: date) -> date:
    """获取指定日期所在月份的最后一天"""
    return date.replace(day=calendar.monthrange(date.year, date.month)[1])


async def get_trade_calendar_row(target: date) -> dict[str, Any]:
    """按日期读取已发布记录；日历缺失时明确失败。"""
    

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
    row = rows[0]
    if row['cal_date'] != target or row['pretrade_date'] >= row['cal_date']:
        raise ValueError("invalid MARKET_TRADE_CAL record")
    return row


async def get_previous_trade_date(trade_date: date | str) -> date:
    """读取公共主数据中的 pretrade_date，不按星期回退。"""
    trade_cal_row = await get_trade_calendar_row(to_date(trade_date))
    return trade_cal_row['pretrade_date']


def current_market_status() -> str:
    """使用当前请求已加载的日历事实确定市场状态。"""
    now = get_current_datetime()
    state = _today.get()
    if state is None or state[0] != now.date():
        return "未知"
    if not state[1]:
        return "休市"
    current = now.time().replace(tzinfo=None)
    if time(9, 30) <= current <= time(11, 30) or time(13) <= current <= time(15):
        return "交易中"
    return "已收盘"


async def resolve_trade_date(trade_date: date | str | None = None) -> date:
    """显式日期保持原义；未指定日期时读取公共主数据日历。"""

    now = (
        datetime.combine(to_date(trade_date), time(18), tzinfo=settings.TIMEZONE)
        if trade_date else get_current_datetime()
    )
    trade_cal_row = await get_trade_calendar_row(now.date())
    _today.set((trade_cal_row['cal_date'], bool(trade_cal_row['is_open'])))
    latest = (
        trade_cal_row['cal_date'] 
        if trade_cal_row['is_open'] and now.time().replace(tzinfo=None) >= time(17, 30) 
        else trade_cal_row['pretrade_date']
    )
    if trade_date is not None and str(trade_date).strip():
        return to_date(trade_date)
    return latest


def resolve_quarter_type(end_date: date) -> Optional[QuarterType]:
    """根据报告期截止日期解析自然季度。"""
    return QuarterType.from_date(end_date)


def to_date(value: Any) -> date:
    if isinstance(value, datetime):
        return value.date()

    if isinstance(value, date):
        return value

    if not isinstance(value, str):
        raise TypeError(
            f"Unsupported date type: {type(value).__name__}"
        )

    text = value.strip()
    if not text:
        raise ValueError("Date string is empty")

    formats = (
        "%Y-%m-%d",
        "%Y/%m/%d",
        "%Y%m%d",
        "%Y.%m.%d",
        "%Y-%m-%d %H:%M:%S",
        "%Y/%m/%d %H:%M:%S",
        "%Y-%m-%dT%H:%M:%S",
    )

    for fmt in formats:
        try:
            return datetime.strptime(text, fmt).date()
        except ValueError:
            continue

    raise ValueError(f"Unsupported date format: {value!r}")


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