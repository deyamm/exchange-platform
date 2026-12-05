from datetime import date, datetime, time
import calendar
from typing import Any, Optional
from zoneinfo import ZoneInfo
from app.core.common.enum import QuarterType

time_zone = ZoneInfo("Asia/Shanghai")


def get_current_datetime() -> datetime:
    """获取当前日期时间，时区为上海"""
    return datetime.now(time_zone)


def get_first_day_of_month(date: date) -> date:
    """获取指定日期所在月份的第一天"""
    return date.replace(day=1)


def get_last_day_of_month(date: date) -> date:
    """获取指定日期所在月份的最后一天"""
    return date.replace(day=calendar.monthrange(date.year, date.month)[1])


async def get_latest_trade_date(trade_date: str | None) -> date:
    """从公共主数据日历解析最近已就绪的交易日期。"""
    from app.service.analytics.trade_calendar_service import TradeCalendarService

    now = (
        datetime.combine(to_date(trade_date), time(18), tzinfo=time_zone)
        if trade_date
        else get_current_datetime()
    )
    return await TradeCalendarService().latest(now)


async def get_previous_trade_date(trade_date: date | str) -> date:
    """读取公共主数据中的 pretrade_date，不按星期回退。"""
    from app.service.analytics.trade_calendar_service import TradeCalendarService

    return await TradeCalendarService().previous(to_date(trade_date))


def current_market_status() -> str:
    """使用当前请求已加载的日历事实确定市场状态。"""
    from app.service.analytics.trade_calendar_service import market_status

    return market_status(get_current_datetime())


async def resolve_trade_date(trade_date: date | str | None = None) -> date:
    """显式日期保持原义；未指定日期时读取公共主数据日历。"""
    from app.service.analytics.trade_calendar_service import TradeCalendarService

    latest = await TradeCalendarService().latest(get_current_datetime())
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
