"""BD-08/11/12 H参考价适配边界。"""

import unittest
from datetime import date, datetime

import pandas as pd

from app.schemas.analytics.dataset_rows import DatasetRow
from app.schemas.account_calculation import AccountMarketPlan
from app.service.account_market import AccountMarketService


def read(day: str) -> dict:
    """只构造生产Java允许的单股票、单交易日Dataset绑定。"""
    columns = {field: field for field in ("full_symbol", "trade_date", "close", "pre_close")}
    return {
        "targetType": "STOCK",
        "datasetCode": "DS_STOCK_DAILY_PRICE",
        "storageType": "MYSQL",
        "dataSourceCode": "FIXTURE",
        "schemaName": "type_exchange_data",
        "tableName": "price_stock",
        "targetCodeColumn": "full_symbol",
        "dataTimeColumn": "trade_date",
        "fieldCodes": list(columns),
        "physicalColumns": columns,
        "filters": {"trade_date": day},
        "assetCodes": ["600000.SH"],
        "pageNo": 1,
        "pageSize": 2,
    }


def event(*, cash="0", bonus="0", announced="20261216", end="20201231") -> dict:
    """来源原字段，不预改写为客户端比例或日期。"""
    return {
        "ts_code": "600000.SH",
        "end_date": end,
        "ex_date": "20261217",
        "div_proc": "实施",
        "cash_div_tax": cash,
        "stk_div": bonus,
        "stk_bo_rate": "0",
        "stk_co_rate": "0",
        "imp_ann_date": announced,
    }


class Reader:
    """保留精确重复数量，证明上限读取会拒绝歧义。"""

    def __init__(self, rows):
        self.rows = rows

    async def query_rows(self, query):
        day = query.filters["trade_date"]
        return [DatasetRow(fields=row) for row in self.rows.get(day, [])]


class Provider:
    """仅提供显式事件和停牌样本。"""

    def __init__(self, events=(), suspensions=()):
        self.events = list(events)
        self.suspensions = list(suspensions)

    async def dividend(self, **kwargs):
        return pd.DataFrame(self.events, columns=[
            "ts_code", "end_date", "ex_date", "div_proc", "cash_div_tax",
            "stk_div", "stk_bo_rate", "stk_co_rate", "imp_ann_date",
        ])

    async def suspend_d(self, **kwargs):
        rows = [row for row in self.suspensions if row["ts_code"] == kwargs["ts_code"]
                and row["trade_date"] == kwargs["trade_date"]]
        return pd.DataFrame(rows, columns=["ts_code", "trade_date", "suspend_type"])


class AccountMarketTest(unittest.IsolatedAsyncioTestCase):
    """拒绝未知数据，复算分红送转参考价并使用有据可查停牌价。"""

    def plan(self, reads=None):
        return AccountMarketPlan(
            schemaVersion=1,
            assetCode="600000.SH",
            effectiveDate=date(2026, 12, 17),
            visibleAt=datetime.fromisoformat("2026-12-17T16:00:00+08:00"),
            purpose="VALUATION",
            reads=reads or [read("2026-12-16"), read("2026-12-17")],
        )

    def row(self, day, close, pre_close):
        return {"full_symbol": "600000.SH", "trade_date": day, "close": close, "pre_close": pre_close}

    async def test_known_dividend_and_bonus_reconstruct_reported_reference(self):
        reader = Reader({
            "2026-12-16": [self.row("2026-12-16", "10", "10")],
            "2026-12-17": [self.row("2026-12-17", "8.5", "8.63636")],
        })
        service = AccountMarketService(reader, Provider([event(cash="0.5", bonus="0.1")]))
        result = await service.evaluate(self.plan())
        self.assertEqual(result.reference_price, "8.500000000000000000")
        self.assertEqual(result.source_date, date(2026, 12, 17))
        self.assertEqual(result.events[0]["stk_div"], "0.1")

    async def test_missing_new_price_requires_exact_suspension_evidence(self):
        reader = Reader({"2026-12-16": [self.row("2026-12-16", "10", "10")]})
        suspension = {"ts_code": "600000.SH", "trade_date": "20261217", "suspend_type": "S"}
        result = await AccountMarketService(reader, Provider(suspensions=[suspension])).evaluate(self.plan())
        self.assertTrue(result.suspended)
        self.assertEqual(result.source_date, date(2026, 12, 16))
        self.assertEqual(result.reference_price, "10.000000000000000000")

    async def test_missing_price_without_suspension_is_rejected(self):
        reader = Reader({"2026-12-16": [self.row("2026-12-16", "10", "10")]})
        with self.assertRaisesRegex(ValueError, "without suspension"):
            await AccountMarketService(reader, Provider()).evaluate(self.plan())

    async def test_duplicate_daily_rows_and_reference_mismatch_are_rejected(self):
        duplicate = self.row("2026-12-17", "8.5", "8.63636")
        rows = {
            "2026-12-16": [self.row("2026-12-16", "10", "10")],
            "2026-12-17": [duplicate, duplicate],
        }
        service = AccountMarketService(Reader(rows), Provider([event(cash="0.5", bonus="0.1")]))
        with self.assertRaisesRegex(ValueError, "duplicate H stock"):
            await service.evaluate(self.plan())
        rows["2026-12-17"] = [self.row("2026-12-17", "8.5", "9")]
        with self.assertRaisesRegex(ValueError, "reference mismatch"):
            await AccountMarketService(Reader(rows), Provider([event(cash="0.5", bonus="0.1")])).evaluate(self.plan())

    async def test_same_day_announcement_is_not_proven_visible_by_cutover(self):
        reader = Reader({
            "2026-12-16": [self.row("2026-12-16", "10", "10")],
            "2026-12-17": [self.row("2026-12-17", "10", "10")],
        })
        with self.assertRaisesRegex(ValueError, "not visible"):
            await AccountMarketService(reader, Provider([event(cash="0.5", announced="20261217")])).evaluate(self.plan())


if __name__ == "__main__":
    unittest.main()
