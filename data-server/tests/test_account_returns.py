"""H-07独立原账算例，不以待测收益函数构造预期。"""

import copy
import unittest
from types import SimpleNamespace

from fastapi import FastAPI
from fastapi.testclient import TestClient
from pydantic import ValidationError

from app.api.v1.account_returns_api import router
from app.schemas.account_returns import AccountReturnPlan
from app.service.account_returns import calculate_returns, read_benchmark


DATES = ["2026-12-17", "2026-12-18", "2026-12-22"]


def flow(version, kind, cash, shares, amount, after, after_shares, *, securities="0.00", segment=1, before_segment=1):
    """构造给定原份额的现金流事件，原计划由独立已知算例指定。"""
    delta = ("-" if kind == "WITHDRAW" else "") + amount
    return dict(id=str(version), version=version, eventType=kind, cashDelta=delta,
                frozenDelta="0.00", cashBefore=cash, cashAfter=after,
                sharesBefore=shares, sharesAfter=after_shares, segment=segment,
                calculation={"plan": dict(schemaVersion=1,
                    valuationKind="SECURITIES" if securities != "0.00" else "CASH_ONLY",
                    businessTime="2026-12-17T08:00:00+08:00", cashBefore=cash,
                    securitiesValue=securities, sharesBefore=shares, segment=before_segment,
                    direction=kind, amount=amount)})


def event(version, kind, cash, after, delta, frozen_delta="0.00"):
    """投资及冻结流水不改变资金份额。"""
    return dict(id=str(version), version=version, eventType=kind, cashDelta=delta,
                frozenDelta=frozen_delta, cashBefore=cash, cashAfter=after,
                sharesBefore="1000", sharesAfter="1000", segment=1, calculation=None)


def snapshot(day, version=3, count=3, cash="900.00", market="110.00", assets="1010.00", shares="1000", segment=1):
    """独立1000初始、10股成本10/收盘11的日终原值。"""
    return dict(tradeDate=day, snapshotId="S-" + day, status="VALID", accountVersion=version,
                ledgerCount=count, cash=cash, frozen="0.00", marketValue=market, totalAssets=assets,
                shares=shares, segment=segment,
                holdings=[dict(assetCode="600000.SH", quantity="10", averageCost="10", realizedPnl="0.00", fees="0.00")],
                positions=[dict(assetCode="600000.SH", quantity="10", price="11", marketValue=market)])


def base():
    """事件故意乱序且version可稀疏，禁止按随机ID猜水位。"""
    events = [flow(1, "INITIAL", "0.00", "0", "1000.00", "1000.00", "1000", before_segment=0),
              event(2, "RESERVE", "1000.00", "1000.00", "0.00", "100.00"),
              event(3, "SETTLEMENT", "1000.00", "900.00", "-100.00", "-100.00")]
    return dict(schemaVersion=1, startDate=DATES[0], endDate=DATES[0], dates=DATES[:1],
                snapshots=[snapshot(DATES[0])], events=list(reversed(events)),
                benchmark=dict(status="NOT_CONFIGURED", diagnostic="未配置基准"),
                baselineDate="2026-12-16",
                origin=dict(eventId="1", version=1, capital="1000.00", shares="1000", segment=1,
                            businessTime="2026-12-17T08:00:00+08:00"))


def calculate(plan, benchmark=None):
    """通过实际Pydantic契约进入纯计算。"""
    return calculate_returns(AccountReturnPlan.model_validate(plan), benchmark)


class AccountReturnsTest(unittest.TestCase):
    """资产/盈亏、原份额、区间端点和异常断段规则。"""

    def test_historical_initial_origin_includes_first_day_return(self):
        """同一个1000→1010原账，日常和历史首日均为+1%。"""
        plan = base()
        plan["origin"] = dict(eventId="1", version=1, capital="1000.00", shares="1000", segment=1,
                              businessTime="2026-12-17T08:00:00+08:00")
        result = calculate(plan)
        self.assertEqual(result.points[0]["dailyReturn"], "0.010000000000000000")
        self.assertEqual(result.summary["intervalReturn"], "0.010000000000000000")
        self.assertEqual(result.summary["intervalInvestmentPnl"], "10.00")
        self.assertEqual(result.summary["intervalBasis"], "INITIAL_TO_END_CLOSE")
        plan["origin"]["capital"] = "999.00"
        with self.assertRaises(ValueError):
            calculate(plan)
        plan["origin"]["capital"] = "1000.00"
        initial = next(item for item in plan["events"] if item["eventType"] == "INITIAL")
        initial["calculation"] = None
        with self.assertRaises(ValueError):
            calculate(plan)

    def test_historical_401_day_original_sequence_no_truncation(self):
        """跨366/370边界的原份额连续400次收益，终点与首日均保留。"""
        from datetime import date, timedelta
        plan = base()
        days = [(date(2024, 1, 1) + timedelta(days=n)).isoformat() for n in range(401)]
        plan.update(historical=True, baselineDate="2023-12-29", startDate=days[0], endDate=days[-1], dates=days,
                    snapshots=[snapshot(day) for day in days])
        plan["origin"] = dict(eventId="1", version=1, capital="1000.00", shares="1000", segment=1,
                              businessTime="2024-01-01T01:14:00Z")
        next(item for item in plan["events"] if item["eventType"] == "INITIAL")["calculation"]["plan"]["businessTime"] = "2024-01-01T01:14:00Z"
        result = calculate(plan)
        self.assertEqual(len(result.points), 401)
        self.assertEqual(result.points[-1]["tradeDate"], days[-1])
        self.assertEqual(result.summary["intervalReturn"], "0.010000000000000000")
        self.assertEqual(result.points[0]["dailyReturn"], "0.010000000000000000")
        self.assertEqual(result.points[370]["dailyReturn"], "0.000000000000000000")
        plan["snapshots"].pop(370)
        result = calculate(plan)
        self.assertEqual(result.points[370]["status"], "MISSING")
        self.assertEqual(result.summary["status"], "UNAVAILABLE")
        plan.pop("origin")
        plan["historical"] = False
        with self.assertRaises(ValueError):
            calculate(plan)

    def test_original_assets_shares_and_one_percent_return(self):
        """900+110=1010，净值1.01，盈亏10，不选基准可独立使用。"""
        result = calculate(base())
        point = result.points[0]
        self.assertEqual(point["nav"], "1.010000000000000000")
        self.assertEqual(point["segmentReturn"], "0.010000000000000000")
        self.assertEqual((point["investmentPnl"], point["unrealizedPnl"], point["reconciliationDifference"]), ("10.00", "10.00", "0.00"))
        self.assertEqual(result.summary["intervalReturn"], "0.010000000000000000")
        self.assertEqual(result.benchmark["status"], "NOT_CONFIGURED")

    def test_deposit_and_withdraw_do_not_create_investment_return(self):
        """101入金增100份，出金反向，净值1.01/利润10均不变。"""
        plan = base()
        plan.update(endDate=DATES[2], dates=DATES)
        plan["events"] += [flow(8, "DEPOSIT", "900.00", "1000", "101.00", "1001.00", "1100", securities="110.00"),
                           flow(12, "WITHDRAW", "1001.00", "1100", "101.00", "900.00", "1000", securities="110.00")]
        plan["snapshots"] += [snapshot(DATES[1], 8, 4, cash="1001.00", assets="1111.00", shares="1100"), snapshot(DATES[2], 12, 5)]
        result = calculate(plan)
        self.assertEqual([point["nav"] for point in result.points], ["1.010000000000000000"] * 3)
        self.assertEqual([point["investmentPnl"] for point in result.points], ["10.00"] * 3)
        self.assertEqual((result.summary["intervalNetFlow"], result.summary["intervalInvestmentPnl"], result.summary["intervalReturn"]), ("0.00", "10.00", "0.010000000000000000"))
        plan.update(endDate=DATES[1], dates=DATES[:2], snapshots=plan["snapshots"][:2])
        self.assertEqual(calculate(plan).summary["intervalNetFlow"], "101.00")

    def test_dividend_is_internal_investment_cash(self):
        """分红10抵证券跌价10，利润仍10，不列为外部入金。"""
        plan = base()
        plan["events"].append(event(4, "DIVIDEND", "900.00", "910.00", "10.00"))
        row = snapshot(DATES[0], 4, 4, cash="910.00", market="100.00")
        row["positions"][0]["price"] = "10"
        plan["snapshots"] = [row]
        point = calculate(plan).points[0]
        self.assertEqual((point["investmentPnl"], point["dividends"], point["unrealizedPnl"], point["netContributions"]), ("10.00", "10.00", "0.00", "1000.00"))

    def test_fees_and_liquidation_are_not_double_deducted(self):
        """买入费1后利润9，卖出120另收1后利润18，零仓仍保留已实现。"""
        plan = base()
        plan["events"] = [plan["events"][-1], event(2, "RESERVE", "1000.00", "1000.00", "0.00", "101.00"),
                          event(3, "SETTLEMENT", "1000.00", "899.00", "-101.00", "-101.00")]
        row = plan["snapshots"][0]
        row.update(cash="899.00", totalAssets="1009.00")
        row["holdings"][0].update(averageCost="10.1", fees="1.00")
        point = calculate(plan).points[0]
        self.assertEqual((point["investmentPnl"], point["fees"], point["unrealizedPnl"]), ("9.00", "1.00", "9.00"))
        plan["events"].append(event(4, "TRADE_PROCEEDS", "899.00", "1018.00", "119.00"))
        row.update(accountVersion=4, ledgerCount=4, cash="1018.00", marketValue="0.00", totalAssets="1018.00", positions=[])
        row["holdings"][0].update(quantity="0", averageCost="0", realizedPnl="18.00", fees="2.00")
        point = calculate(plan).points[0]
        self.assertEqual((point["realizedPnl"], point["investmentPnl"], point["reconciliationDifference"]), ("18.00", "18.00", "0.00"))

    def test_frozen_cash_does_not_reduce_assets_or_shares(self):
        """未成交冻结100，现金与资产仍1000，净值仍1。"""
        plan = base()
        plan["events"] = plan["events"][1:]
        row = snapshot(DATES[0], 2, 2, cash="1000.00", market="0.00", assets="1000.00")
        row.update(frozen="100.00", holdings=[], positions=[])
        plan["snapshots"] = [row]
        self.assertEqual(calculate(plan).points[0]["nav"], "1.000000000000000000")

    def test_missing_invalidated_and_inconsistent_facts_break_the_curve(self):
        """异常日不补零，下一有效日不跨缺口计算日收益。"""
        for status in ("MISSING", "INVALIDATED", "INCONSISTENT"):
            with self.subTest(status=status):
                plan = base()
                plan.update(endDate=DATES[2], dates=DATES)
                middle = snapshot(DATES[1])
                if status == "INVALIDATED":
                    middle["status"] = status
                elif status == "INCONSISTENT":
                    middle["ledgerCount"] = 2
                if status != "MISSING":
                    plan["snapshots"].append(middle)
                plan["snapshots"].append(snapshot(DATES[2]))
                result = calculate(plan)
                self.assertEqual(result.points[1]["status"], status)
                self.assertEqual(result.points[2]["block"], 2)
                self.assertIsNone(result.points[2]["dailyReturn"])
                self.assertIsNone(result.summary["intervalReturn"])

    def test_full_withdrawal_and_redeposit_start_a_separate_segment(self):
        """全出金净值不可用，重新入金50建新段1.0。"""
        plan = base()
        plan.update(endDate=DATES[2], dates=DATES)
        plan["events"] = [plan["events"][-1], flow(2, "WITHDRAW", "1000.00", "1000", "1000.00", "0.00", "0"),
                          flow(3, "DEPOSIT", "0.00", "0", "50.00", "50.00", "50", segment=2)]
        plan["snapshots"] = []
        for day, version, cash, shares, segment in zip(DATES, [1, 2, 3], ["1000.00", "0.00", "50.00"], ["1000", "0", "50"], [1, 1, 2]):
            row = snapshot(day, version, version, cash=cash, market="0.00", assets=cash, shares=shares, segment=segment)
            row.update(holdings=[], positions=[])
            plan["snapshots"].append(row)
        result = calculate(plan)
        self.assertEqual(result.points[1]["status"], "SEGMENT_ENDED")
        self.assertIsNone(result.points[1]["nav"])
        self.assertEqual(result.points[-1]["segment"], 2)
        self.assertIsNone(result.summary["intervalReturn"])
        self.assertIsNone(result.points[-1]["dailyReturn"])

    def test_tampered_original_share_and_position_are_not_valid_nav(self):
        """缺估值、错现金/份额、错股数均明确未核对。"""
        for field in ("calculation", "quantity", "cashDelta", "sharesAfter"):
            plan = base()
            plan["origin"] = None
            if field == "quantity":
                plan["snapshots"][0]["positions"][0]["quantity"] = "11"
            else:
                plan["events"][-1][field] = None if field == "calculation" else "999"
            self.assertEqual(calculate(plan).points[0]["status"], "INCONSISTENT")

    def test_schema_dates_and_actual_http_contract(self):
        """拒绝浮点/重复日期/额外字段，实际FastAPI路由返回Decimal文本。"""
        plan = base()
        plan["events"][0]["cashAfter"] = 900.0
        with self.assertRaises(ValidationError):
            calculate(plan)
        plan = base()
        plan["dates"].append(DATES[0])
        with self.assertRaises(ValueError):
            calculate(plan)
        app = FastAPI()
        app.include_router(router)
        client = TestClient(app)
        self.assertEqual(client.post("/research/account-returns/evaluate", json={**base(), "owner": "forged"}).status_code, 422)
        response = client.post("/research/account-returns/evaluate", json=base())
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.json()["points"][0]["nav"], "1.010000000000000000")

    def test_benchmark_same_baseline_and_no_gap_bridge(self):
        """账户和基准都从首日前收盘起算，不缩短缺行情区间。"""
        plan = base()
        plan.update(endDate=DATES[2], dates=DATES)
        plan["snapshots"] += [snapshot(DATES[1]), snapshot(DATES[2], market="120.00", assets="1020.00")]
        plan["snapshots"][-1]["positions"][0]["price"] = "12"
        plan["benchmark"] = dict(status="READY", code="000300.SH", name="沪深300")
        benchmark = dict(status="READY", seriesType="PRICE_INDEX", returnBasis="PRICE_RETURN",
                         values={"2026-12-16": "100", DATES[0]: "101", DATES[1]: "102", DATES[2]: "103"})
        result = calculate(plan, benchmark).benchmark
        self.assertEqual(result["commonDates"], DATES)
        self.assertEqual(result["points"][0]["accountNav"], "1.010000000000000000")
        self.assertEqual(result["benchmarkReturn"], "0.030000000000000000")
        self.assertEqual(result["accountReturn"], "0.020000000000000000")
        self.assertEqual(result["excessReturn"], "-0.010000000000000000")
        del benchmark["values"][DATES[1]]
        self.assertEqual(calculate(plan, benchmark).benchmark["status"], "UNAVAILABLE")

    def test_preceding_close_includes_first_day_and_missing_baseline_is_unavailable(self):
        """存续账户只选一天也有1%；缺前收不能用净值1补齐。"""
        plan = base()
        plan["origin"] = None
        prior = snapshot("2026-12-16", 1, 1, cash="1000.00", market="0.00", assets="1000.00")
        prior.update(holdings=[], positions=[])
        plan["baseline"] = prior
        result = calculate(plan)
        self.assertEqual(result.points[0]["dailyReturn"], "0.010000000000000000")
        self.assertEqual(result.summary["intervalReturn"], "0.010000000000000000")
        self.assertEqual(result.summary["intervalInvestmentPnl"], "10.00")
        plan["baseline"] = None
        self.assertEqual(calculate(plan).summary["status"], "UNAVAILABLE")
        plan["baseline"] = dict(prior, status="INVALIDATED")
        self.assertEqual(calculate(plan).summary["status"], "UNAVAILABLE")

    def test_empty_account_and_new_segment_have_real_opening_event(self):
        """零资产日不伪造净值；随后入金建立新段，可计入首日收益。"""
        plan = base()
        plan["origin"] = None
        zero = flow(1, "INITIAL", "0.00", "0", "0.00", "0.00", "0", segment=0, before_segment=0)
        plan["events"] = [zero]
        empty = snapshot(DATES[0], 1, 1, cash="0.00", market="0.00", assets="0.00", shares="0", segment=0)
        empty.update(holdings=[], positions=[])
        plan["snapshots"] = [empty]
        result = calculate(plan)
        self.assertEqual(result.points[0]["status"], "SEGMENT_ENDED")
        self.assertIsNone(result.summary["intervalReturn"])
        plan["events"] += [flow(2, "DEPOSIT", "0.00", "0", "1000.00", "1000.00", "1000", before_segment=0),
                           event(3, "RESERVE", "1000.00", "1000.00", "0.00", "100.00"),
                           event(4, "SETTLEMENT", "1000.00", "900.00", "-100.00", "-100.00")]
        plan["snapshots"] = [snapshot(DATES[0], 4, 4)]
        plan["origin"] = dict(eventId="2", version=2, capital="1000.00", shares="1000", segment=1,
                              businessTime="2026-12-17T08:00:00+08:00")
        self.assertEqual(calculate(plan).summary["intervalReturn"], "0.010000000000000000")


class BenchmarkReaderTest(unittest.IsolatedAsyncioTestCase):
    """读取边界只替换Dataset reader，无外部付费调用。"""

    async def test_known_unknown_duplicate_missing_and_bad_binding(self):
        """只有已确认口径成功；缺行、错绑定/身份和非法价格均有诊断。"""
        plan = base()
        plan["baselineDate"] = None
        read = dict(targetType="INDEX", datasetCode="DS_INDEX_DAILY_PRICE", storageType="MYSQL",
                    dataSourceCode="fixture", schemaName="fixture", tableName="prices", targetCodeColumn="code", dataTimeColumn="date",
                    fieldCodes=["full_symbol", "trade_date", "close", "series_type", "return_basis"],
                    physicalColumns=dict(full_symbol="code", trade_date="date", close="price", series_type="series", return_basis="basis"),
                    filters={"trade_date": DATES[0]}, assetCodes=["000300.SH"], pageNo=1, pageSize=2)
        plan["benchmark"] = dict(status="READY", code="000300.SH", name="沪深300", reads=[read])
        original = dict(full_symbol="000300.SH", trade_date=DATES[0], close="100", series_type="PRICE_INDEX", return_basis="PRICE_RETURN")
        for case in ("known", "unknown", "duplicate", "missing", "zero", "identity", "binding"):
            row = dict(original)
            current = copy.deepcopy(plan)
            if case == "unknown":
                row.pop("return_basis")
            if case == "zero":
                row["close"] = "0"
            if case == "identity":
                row["full_symbol"] = "OTHER"
            if case == "binding":
                current["benchmark"]["reads"][0]["datasetCode"] = "UNTRUSTED"

            class Reader:
                """原逻辑字段由独立样本指定。"""

                async def query_rows(self, query):
                    """显式生成完整唯一行、重复键或缺行。"""
                    if case == "missing":
                        return []
                    return [SimpleNamespace(fields=row)] * (2 if case == "duplicate" else 1)

            result = await read_benchmark(AccountReturnPlan.model_validate(current), Reader())
            expected = "READY" if case == "known" else "BASIS_UNKNOWN" if case == "unknown" else "UNAVAILABLE"
            self.assertEqual(result["status"], expected, case)
