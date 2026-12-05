"""公共主数据日历的协议、节假日与完整性回归。"""

import unittest
from datetime import date, datetime
from unittest.mock import AsyncMock, patch

import httpx

from app.service.analytics.trade_calendar_service import (
    TradeCalendarRow, TradeCalendarService, validate_calendar, market_status,
)


def row(day, opened, previous):
    """创建三个字段的日历记录。"""
    return TradeCalendarRow(cal_date=day, is_open=opened, pretrade_date=previous)


class TradeCalendarTest(unittest.IsolatedAsyncioTestCase):
    async def test_holiday_and_pretrade_date_replace_weekday_guess(self):
        service = TradeCalendarService()
        holiday = row("2026-10-01", 0, "2026-09-30")
        with patch.object(service, "row", AsyncMock(return_value=holiday)):
            self.assertEqual(await service.latest(datetime(2026, 10, 1, 18)), date(2026, 9, 30))
            self.assertEqual(await service.previous(date(2026, 10, 1)), date(2026, 9, 30))
            self.assertEqual(market_status(datetime(2026, 10, 1, 10)), "休市")
        with patch.object(service, "row", AsyncMock(return_value=row("2026-09-30", 1, "2026-09-29"))):
            self.assertEqual(await service.latest(datetime(2026, 9, 30, 17, 29)), date(2026, 9, 29))
            self.assertEqual(await service.latest(datetime(2026, 9, 30, 17, 30)), date(2026, 9, 30))

    async def test_client_uses_unified_search_with_only_calendar_date_filter(self):
        response = httpx.Response(200, request=httpx.Request("POST", "http://fixture"), json={
            "code": 0, "data": {"records": [{"cal_date": "2026-10-01", "is_open": 0,
                                              "pretrade_date": "2026-09-30"}]}})
        with patch("httpx.AsyncClient") as client:
            post = AsyncMock(return_value=response)
            client.return_value.__aenter__.return_value.post = post
            actual = await TradeCalendarService().row(date(2026, 10, 1))
            self.assertEqual(actual.is_open, 0)
            args = post.call_args
            self.assertTrue(args.args[0].endswith("/api/v1/analytics/master-data/search"))
            self.assertEqual(args.kwargs["json"]["typeCode"], "MARKET_TRADE_CAL")
            self.assertEqual(args.kwargs["json"]["equalsFilters"], {"cal_date": "2026-10-01"})

    async def test_snapshot_rejects_missing_duplicate_and_bad_previous_chain(self):
        valid = [row("2026-09-30", 1, "2026-09-29"), row("2026-10-01", 0, "2026-09-30"),
                 row("2026-10-02", 0, "2026-09-30")]
        self.assertEqual(validate_calendar(valid, date(2026, 10, 2)), [date(2026, 9, 30)])
        for rows in [valid[:1] + valid[2:], valid + valid[2:],
                     valid[:2] + [row("2026-10-02", 0, "2026-10-01")], []]:
            with self.assertRaises(ValueError):
                validate_calendar(rows, date(2026, 10, 2))

    async def test_missing_published_day_fails_without_weekday_fallback(self):
        response = httpx.Response(200, request=httpx.Request("POST", "http://fixture"),
                                  json={"code": 0, "data": {"records": []}})
        with patch("httpx.AsyncClient") as client:
            client.return_value.__aenter__.return_value.post = AsyncMock(return_value=response)
            with self.assertRaisesRegex(ValueError, "does not cover"):
                await TradeCalendarService().row(date(2026, 10, 1))
