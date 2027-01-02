"""B正式指标的独立账务算例及HTTP边界。"""

import unittest
from decimal import Decimal
from fastapi import FastAPI
from fastapi.testclient import TestClient
from app.api.v1.backtest_analysis_api import router
from app.schemas.backtest_analysis import BacktestAnalysisPlan
from app.service.backtest_analysis import calculate_analysis
from tests.test_account_returns import base, calculate, DATES, snapshot, event


def order(identity, side, quantity, price, cash, position, cost, expected, fee="0.00"):
    """指定原成交及独立期望，不调用待测函数构造预期。"""
    gross, delta, after, average, pnl = expected
    return dict(
        id=identity,
        assetCode="600000.SH",
        assetName="股票",
        side=side,
        status="FILLED",
        effectiveDate=DATES[0],
        quantity=quantity,
        referencePrice=price,
        fee=fee,
        reservedCash="0.00",
        diagnostic=None,
        submittedAt="2026-12-17T09:15:00",
        processedAt="2026-12-17T09:15:00",
        calculation=dict(
            plan=dict(
                schemaVersion=1,
                side=side,
                quantity=quantity,
                price=price,
                fee=fee,
                cashBefore=cash,
                positionBefore=position,
                availableBefore=cash,
                averageCostBefore=cost,
            ),
            result=dict(
                schemaVersion=1,
                calculationVersion="h-accounting-v1",
                grossAmount=gross,
                cashDelta=delta,
                positionAfter=after,
                averageCostAfter=average,
                realizedPnl=pnl,
            ),
        ),
    )


def plan(prices=("11", "9.9"), cash=False):
    """1000初始、10股@10；首日1010，次日999。现金场景为1000恒定。"""
    original = base()
    original["historical"] = True
    original.update(endDate=DATES[len(prices) - 1], dates=DATES[: len(prices)])
    original["origin"] = dict(
        eventId="1",
        version=1,
        capital="1000.00",
        shares="1000",
        segment=1,
        businessTime="2026-12-17T08:00:00+08:00",
    )
    original["snapshots"] = []
    for day, price in zip(original["dates"], prices):
        market = str(Decimal(price) * 10)
        row = snapshot(day, market=market, assets=str(Decimal(900) + Decimal(market)))
        row["positions"][0]["price"] = price
        if cash:
            row.update(
                accountVersion=1,
                ledgerCount=1,
                cash="1000.00",
                marketValue="0.00",
                totalAssets="1000.00",
                holdings=[],
                positions=[],
            )
        original["snapshots"].append(row)
    orders = [
        order(
            "buy",
            "BUY",
            "10",
            "10",
            "1000.00",
            "0",
            "0",
            (
                "100.00",
                "-100.00",
                "10.000000000000000000",
                "10.000000000000000000",
                "0.00",
            ),
        )
    ]
    ledger = [
        dict(id="1", relatedId=None, eventType="INITIAL", cashDelta="1000.00"),
        dict(id="2", relatedId="buy", eventType="RESERVE", cashDelta="0.00"),
        dict(id="3", relatedId="buy", eventType="SETTLEMENT", cashDelta="-100.00"),
    ]
    if cash:
        original["events"] = original["events"][-1:]
        orders, ledger = [], ledger[:1]
    return dict(
        schemaVersion=1,
        taskId="task",
        attemptId="attempt",
        accountId="account",
        returnId="return",
        rules=dict(
            annualTradingDays=252,
            standardDeviation="SAMPLE",
            minimumReturns=2,
            riskFreeConfigId=None,
            riskFreeDaily=None,
            execution={},
        ),
        returnsInput=original,
        returnsResult=calculate(original).model_dump(mode="json", by_alias=True),
        orders=orders,
        ledger=ledger,
    )


def run(value):
    """真实模型与生产算法入口。"""
    return calculate_analysis(BacktestAnalysisPlan.model_validate(value))


class BacktestAnalysisTest(unittest.TestCase):
    """已知算例、分母、原点、成本、原读比较与非法输入。"""

    def test_cash_zero_and_empty_sells(self):
        result = run(plan(cash=True))
        for key in (
            "cumulativeReturn",
            "intervalReturn",
            "annualizedReturn",
            "maxDrawdown",
            "annualizedVolatility",
        ):
            self.assertEqual(result.metrics[key]["value"], "0.000000000000000000")
        self.assertIn("无风险", result.metrics["sharpe"]["reason"])
        self.assertEqual(result.statistics["fillCount"], 0)
        self.assertIsNone(result.statistics["winRate"]["value"])
        self.assertIsNone(result.statistics["profitLossRatio"]["value"])
        self.assertEqual(result.benchmark["status"], "NOT_CONFIGURED")

    def test_initial_drawdown_252_and_sample_std(self):
        result = run(plan())
        self.assertEqual(
            result.metrics["cumulativeReturn"]["value"], "-0.001000000000000000"
        )
        self.assertEqual(result.metrics["maxDrawdown"]["value"], "0.010891089108910891")
        self.assertEqual(result.points[0]["dailyReturn"], "0.010000000000000000")
        self.assertEqual(
            result.metrics["annualizedReturn"]["value"], "-0.118440730255684845"
        )
        self.assertEqual(
            result.metrics["annualizedVolatility"]["value"], "0.234501893646327217"
        )
        self.assertEqual(result.statistics["grossAmount"], "100.00")
        self.assertEqual(result.statistics["unrealizedPnl"], "-1.00")
        single = run(plan(("9",)))
        self.assertEqual(single.points[0]["drawdown"], "0.010000000000000000")
        self.assertIsNone(single.metrics["maxDrawdown"]["value"])
        self.assertIsNone(single.metrics["annualizedReturn"]["value"])
        self.assertIsNone(single.metrics["annualizedVolatility"]["value"])

    def test_configured_risk_free_and_zero_variance(self):
        value = plan()
        value["rules"].update(riskFreeConfigId="BD20-fixed", riskFreeDaily="0.0001")
        result = run(value)
        self.assertEqual(result.metrics["sharpe"]["status"], "AVAILABLE")
        value = plan(cash=True)
        value["rules"].update(riskFreeConfigId="BD20-fixed", riskFreeDaily="0.0001")
        self.assertIn("为零", run(value).metrics["sharpe"]["reason"])

    def test_incomplete_inconsistent_nonpositive_inputs_refused(self):
        for mutate in (
            lambda p: p["returnsInput"].pop("origin"),
            lambda p: p["returnsInput"]["snapshots"].pop(),
            lambda p: p["returnsInput"]["snapshots"][0].update(status="INVALIDATED"),
            lambda p: p["returnsInput"]["snapshots"][0].update(totalAssets="0.00"),
            lambda p: p["returnsResult"]["points"][0].update(nav="1.01"),
            lambda p: p["orders"][0]["calculation"]["result"].update(
                realizedPnl="99.00"
            ),
            lambda p: p["ledger"][2].update(cashDelta="-99.00"),
        ):
            value = plan()
            mutate(value)
            with self.assertRaises((ValueError, TypeError)):
                run(value)

    def test_original_benchmark_same_start_or_explicit_unavailable(self):
        value = plan()
        value["returnsInput"]["benchmark"].update(status="READY", code="000300.SH")
        value["returnsResult"]["benchmark"] = dict(
            status="AVAILABLE",
            code="000300.SH",
            seriesType="PRICE_INDEX",
            returnBasis="PRICE_RETURN",
            commonDates=DATES[:2],
            baselineDate="2026-12-16",
            accountReturn="-0.001000000000000000",
            benchmarkReturn="0.020000000000000000",
            excessReturn="-0.021000000000000000",
            points=[
                dict(
                    tradeDate=DATES[0],
                    accountNav="1.010000000000000000",
                    benchmarkNav="1.000000000000000000",
                ),
                dict(
                    tradeDate=DATES[1],
                    accountNav="0.999000000000000000",
                    benchmarkNav="1.020000000000000000",
                ),
            ],
        )
        self.assertEqual(run(value).benchmark, value["returnsResult"]["benchmark"])
        value["returnsResult"]["benchmark"]["returnBasis"] = "UNKNOWN"
        with self.assertRaises(ValueError):
            run(value)
        value["returnsResult"]["benchmark"] = dict(
            status="BASIS_UNKNOWN", code="000300.SH", diagnostic="未确认"
        )
        self.assertEqual(run(value).benchmark["status"], "BASIS_UNKNOWN")

    def test_actual_sales_average_cost_fee_remainder_and_ratio(self):
        value = plan(("11",))
        value["orders"] += [
            order(
                "s1",
                "SELL",
                "2",
                "12",
                "900.00",
                "10",
                "10",
                (
                    "24.00",
                    "23.00",
                    "8.000000000000000000",
                    "10.000000000000000000",
                    "3.00",
                ),
                "1.00",
            ),
            order(
                "s2",
                "SELL",
                "3",
                "9",
                "923.00",
                "8",
                "10",
                (
                    "27.00",
                    "26.00",
                    "5.000000000000000000",
                    "10.000000000000000000",
                    "-4.00",
                ),
                "1.00",
            ),
        ]
        original = value["returnsInput"]
        original["events"] += [
            event(4, "TRADE_PROCEEDS", "900.00", "923.00", "23.00"),
            event(5, "TRADE_PROCEEDS", "923.00", "949.00", "26.00"),
        ]
        row = original["snapshots"][0]
        row.update(
            accountVersion=5,
            ledgerCount=5,
            cash="949.00",
            marketValue="55.00",
            totalAssets="1004.00",
        )
        row["holdings"][0].update(quantity="5", realizedPnl="-1.00", fees="2.00")
        row["positions"][0].update(quantity="5", marketValue="55.00")
        value["returnsResult"] = calculate(original).model_dump(
            mode="json", by_alias=True
        )
        value["ledger"] += [
            dict(id="4", relatedId="s1", eventType="TRADE_PROCEEDS", cashDelta="23.00"),
            dict(id="5", relatedId="s2", eventType="TRADE_PROCEEDS", cashDelta="26.00"),
        ]
        result = run(value)
        self.assertEqual(result.statistics["fillCount"], 3)
        self.assertEqual(result.statistics["grossAmount"], "151.00")
        self.assertEqual(result.statistics["realizedPnl"], "-1.00")
        self.assertEqual(result.statistics["unrealizedPnl"], "5.00")
        self.assertEqual(result.statistics["winRate"]["value"], "0.500000000000000000")
        self.assertEqual(
            result.statistics["profitLossRatio"]["value"], "0.750000000000000000"
        )

    def test_http_contract(self):
        app = FastAPI()
        app.include_router(router)
        with TestClient(app) as client:
            path = "/research/backtest-analysis/evaluate"
            self.assertEqual(client.post(path, json=plan(cash=True)).status_code, 200)
            value = plan(cash=True)
            value["latestPrice"] = "123"
            self.assertEqual(client.post(path, json=value).status_code, 422)
            value = plan(cash=True)
            value["returnsResult"]["summary"]["status"] = "UNAVAILABLE"
            self.assertEqual(client.post(path, json=value).status_code, 422)
