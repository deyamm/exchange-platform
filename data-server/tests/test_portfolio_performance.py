"""P原净值表现与价值链接的独立预期及边界验证。"""

import copy
import unittest
from datetime import date, timedelta
from decimal import Decimal
from fastapi import FastAPI
from fastapi.testclient import TestClient
from pydantic import ValidationError
from app.api.v1.portfolio_performance_api import router
from app.schemas.portfolio_performance import PortfolioPerformancePlan
from app.service.portfolio_performance import calculate_performance
from tests.test_portfolio_structure import fixture


def original_plan():
    """输入经P-04正式纯估值产生，预期常量另行计算。"""
    rows = fixture()["observations"]
    for index, row in enumerate(rows):
        row.update(
            previousSnapshotId=None if index == 0 else "S1",
            current=True,
            assetType="STOCK",
        )
    return dict(
        portfolioId="P1",
        fromDate="2026-12-17",
        toDate="2026-12-18",
        observations=rows,
        expectedDates=["2026-12-17", "2026-12-18"],
        benchmark=dict(status="NOT_CONFIGURED"),
    )


def analyze(raw, benchmark=None):
    """执行正式模型及算法。"""
    return calculate_performance(
        PortfolioPerformancePlan.model_validate(raw), benchmark
    ).model_dump(mode="json", by_alias=True)


class PortfolioPerformanceTest(unittest.TestCase):
    """独立组合不构造任何账户账务对象。"""

    def test_large_original_nav_accepts_propagated_rounding_but_rejects_corruption(self):
        """原P-04的18位收益舍入随期初放大；不可误拒绝，也不可放过原值篡改。"""
        from app.service.portfolio_valuation import calculate_day
        from tests.test_portfolio_valuation import plan, quotes

        for weight in ("1", "0"):
            with self.subTest(weight=weight):
                members = [dict(assetCode="A", assetName="甲", weight=weight)]
                first = calculate_day(plan(members=members), quotes(a="3000", previous_a="0.75"), {"A": []}, {})
                second = calculate_day(plan(members=members, previous=first, day="2026-12-18", prior="2026-12-17"),
                                       quotes(a="4000", previous_a="3000"), {"A": []}, {})
                raw = original_plan()
                raw["observations"] = [dict(snapshotId=f"S{i}", previousSnapshotId=None if i == 1 else "S1",
                    revision=1, current=True, assetType="STOCK", result=row.model_dump(mode="json", by_alias=True))
                    for i, row in enumerate((first, second), 1)]
                result = analyze(raw)
                self.assertEqual(result["equal"]["status"], "AVAILABLE")
                self.assertEqual(result["points"][-1]["equalNav"], "5333.333333333333333333")
                damaged = copy.deepcopy(raw)
                damaged["observations"][-1]["result"]["equalNetValue"] = "5333.333333333333343333"
                with self.assertRaisesRegex(ValueError, "equal chain"):
                    analyze(damaged)
                if weight == "1":
                    damaged = copy.deepcopy(raw)
                    last = damaged["observations"][-1]["result"]
                    last["members"][0]["endValue"] = "5333.333333333333343333"
                    last["netValue"] = last["members"][0]["endValue"]
                    with self.assertRaisesRegex(ValueError, "component values"):
                        analyze(damaged)

    def test_value_linked_reconciliation_and_equal(self):
        r = analyze(original_plan())
        self.assertEqual(
            r["weighted"]["metrics"]["intervalReturn"]["value"], "0.018110000000000000"
        )
        self.assertEqual(
            r["equal"]["metrics"]["intervalReturn"]["value"], "0.022612500000000000"
        )
        self.assertEqual(r["contributions"]["sum"]["value"], "0.018110000000000000")
        self.assertEqual(
            r["contributions"]["difference"]["value"], "0.000000000000000000"
        )
        self.assertEqual(
            [m["contribution"] for m in r["contributions"]["members"]],
            ["0.015100000000000000", "0.003010000000000000"],
        )
        self.assertEqual(r["contributions"]["industries"][0]["label"], "UNKNOWN")
        self.assertEqual(r["weighted"]["metrics"]["sharpe"]["status"], "UNAVAILABLE")

    def test_subinterval_original_previous_close(self):
        p = original_plan()
        p["baseline"] = p["observations"].pop(0)
        p.update(fromDate="2026-12-18", expectedDates=["2026-12-18"])
        r = analyze(p)
        self.assertEqual(r["rules"]["baselineSnapshotId"], "S1")
        self.assertEqual(
            r["weighted"]["metrics"]["intervalReturn"]["value"], "0.012037773359840954"
        )
        self.assertEqual(
            r["weighted"]["metrics"]["cumulativeReturn"]["value"],
            "0.018110000000000000",
        )
        self.assertEqual(
            r["weighted"]["metrics"]["annualizedReturn"]["status"], "UNAVAILABLE"
        )

    def test_missing_calendar_snapshot_and_broken_chain(self):
        for kind in ["calendar", "snapshot", "link"]:
            p = original_plan()
            if kind == "calendar":
                p["calendarDiagnostic"] = "日历不可用"
            elif kind == "snapshot":
                p["observations"].pop()
            else:
                p["observations"][1]["previousSnapshotId"] = "WRONG"
            with self.subTest(kind=kind):
                r = analyze(p)
                self.assertEqual(r["weighted"]["status"], "UNAVAILABLE")
                self.assertEqual(r["contributions"]["sum"]["status"], "UNAVAILABLE")

    def test_empty_and_one_sample(self):
        p = original_plan()
        p["observations"] = []
        self.assertEqual(
            analyze(p)["weighted"]["metrics"]["cumulativeReturn"]["status"],
            "UNAVAILABLE",
        )
        p = original_plan()
        p["observations"].pop()
        p.update(toDate=p["fromDate"], expectedDates=[p["fromDate"]])
        self.assertEqual(
            analyze(p)["weighted"]["metrics"]["maxDrawdown"]["status"], "UNAVAILABLE"
        )

    def test_zero_weight_observers_and_cash(self):
        p = original_plan()
        for row in p["observations"]:
            row["result"].update(
                previousNetValue="1",
                netValue="1",
                dailyReturn="0",
                cashValue="1",
                cashWeight="1",
            )
            for m in row["result"]["members"]:
                m.update(
                    beginValue="0",
                    endValue="0",
                    configuredWeight="0",
                    currentWeight="0",
                )
        r = analyze(p)
        self.assertEqual(
            r["weighted"]["metrics"]["intervalReturn"]["value"], "0.000000000000000000"
        )
        self.assertEqual(
            r["equal"]["metrics"]["intervalReturn"]["value"], "0.022612500000000000"
        )
        p["observations"][1]["result"].update(
            members=[],
            equalNetValue=p["observations"][0]["result"]["equalNetValue"],
            equalReturn=None,
            equalObservation=False,
        )
        r = analyze(p)
        self.assertEqual(r["weighted"]["status"], "AVAILABLE")
        self.assertEqual(r["equal"]["status"], "UNAVAILABLE")

    def test_benchmark_common_origin_missing_and_unknown_basis(self):
        p = original_plan()
        p["benchmark"] = dict(status="READY", code="000300.SH")
        b = dict(
            status="READY",
            seriesType="PRICE_INDEX",
            returnBasis="PRICE_RETURN",
            values={"2026-12-16": "100", "2026-12-17": "101", "2026-12-18": "103"},
            evidence=[{"source": "original"}],
        )
        r = analyze(p, b)["benchmark"]
        self.assertEqual(r["portfolioReturn"], "0.018110000000000000")
        self.assertEqual(r["benchmarkReturn"], "0.030000000000000000")
        self.assertEqual(r["excessReturn"], "-0.011890000000000000")
        self.assertEqual(r["evidence"], b["evidence"])
        del b["values"]["2026-12-17"]
        self.assertEqual(analyze(p, b)["benchmark"]["status"], "UNAVAILABLE")
        self.assertEqual(
            analyze(p, dict(status="BASIS_UNKNOWN", diagnostic="口径未知"))[
                "benchmark"
            ]["status"],
            "BASIS_UNKNOWN",
        )

    def test_old_revision_and_determinism(self):
        p = original_plan()
        p["endSnapshotId"] = "S2"
        p["observations"][1].update(current=False, revision=2)
        before = copy.deepcopy(p)
        r = analyze(p)
        self.assertFalse(r["points"][1]["current"])
        self.assertEqual(r, analyze(p))
        self.assertEqual(p, before)

    def test_corrupt_original_values_reject(self):
        for field, value in [
            ("previousNetValue", "0"),
            ("netValue", "-1"),
            ("cashValue", "9"),
            ("dailyReturn", "NaN"),
        ]:
            p = original_plan()
            p["observations"][0]["result"][field] = value
            with self.subTest(field=field), self.assertRaises(
                (ValueError, ArithmeticError)
            ):
                analyze(p)

    def test_input_dates_identity_limits(self):
        for kind in ["dates", "snapshot", "limit", "extra"]:
            p = original_plan()
            if kind == "dates":
                p["expectedDates"].reverse()
            elif kind == "snapshot":
                p["observations"].append(p["observations"][0])
            elif kind == "limit":
                p["fromDate"] = "2000-01-01"
            else:
                p["accountId"] = "H-forbidden"
            with self.subTest(kind=kind), self.assertRaises(ValidationError):
                analyze(p)

    def test_long_curve_preserves_peak_and_drawdown(self):
        p = original_plan()
        template = p["observations"][0]
        p.update(observations=[], expectedDates=[])
        start = date(2020, 1, 1)
        previous = Decimal(1)
        for index in range(400):
            day = start + timedelta(days=index)
            row = copy.deepcopy(template)
            nav = (
                Decimal("1.25")
                if index == 188
                else Decimal(".75") if index == 189 else Decimal(1)
            )
            rate = f"{nav / previous - 1:.18f}"
            row.update(
                snapshotId=f"S{index}",
                previousSnapshotId=f"S{index-1}" if index else None,
            )
            member = row["result"]["members"][0]
            member.update(beginValue=str(previous), endValue=str(nav), dailyReturn=rate)
            row["result"].update(
                tradeDate=day.isoformat(),
                previousDate=(day - timedelta(days=1)).isoformat(),
                members=[member],
                previousNetValue=str(previous),
                netValue=str(nav),
                dailyReturn=rate,
                cashValue="0",
                equalNetValue=str(nav),
                equalReturn=rate,
                equalObservation=True,
            )
            p["observations"].append(row)
            p["expectedDates"].append(day.isoformat())
            previous = nav
        p.update(fromDate=start.isoformat(), toDate=day.isoformat())
        r = analyze(p)
        self.assertEqual(len(r["points"]), 400)
        self.assertEqual(r["points"][188]["nav"], "1.25")
        self.assertEqual(
            r["weighted"]["metrics"]["maxDrawdown"]["value"], "0.400000000000000000"
        )

    def test_configured_risk_free(self):
        p = original_plan()
        p.update(riskFreeConfigId="BD20-1", riskFreeDaily="0")
        self.assertEqual(
            analyze(p)["weighted"]["metrics"]["sharpe"]["status"], "AVAILABLE"
        )

    def test_http_protocol(self):
        app = FastAPI()
        app.include_router(router)
        with TestClient(app) as client:
            self.assertEqual(
                client.post(
                    "/research/portfolio-performance/evaluate", json=original_plan()
                ).status_code,
                200,
            )
            p = original_plan()
            p["sql"] = "forbidden"
            self.assertEqual(
                client.post(
                    "/research/portfolio-performance/evaluate", json=p
                ).status_code,
                422,
            )
