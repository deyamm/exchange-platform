"""收敛方案的业务边界：固定报告、当季差分、多期展示及行情取样。"""

import unittest
from datetime import date, timedelta
from decimal import Decimal

from app.service.analytics.expression_evaluator import Evaluator
from app.service.analytics.metric_analysis_service import needs_history


def finance(rows, semantic="AMOUNT", scale="1"):
    """按实际报告与公告日期建立同一指标的受控输入。"""
    return {
        "M": {
            "rows": [dict(periodKey=p, sourceTime=t, value=v) for p, t, v in rows],
            "outputUnit": "RATIO" if semantic == "PERCENT" else "CNY",
            "capabilities": dict(
                financial=True,
                dataType="NUMBER",
                semanticType=semantic,
                availableTimeColumn="ann_date",
                inputScale=scale,
                reportTypes=["Q1", "H1", "Q3", "ANNUAL"],
                methods=["NONE", "AVG", "SUM", "MIN", "MAX", "CGR"],
                periods=[dict(unit="YEAR", bases=["REPORT_PERIOD"])],
            ),
        }
    }


def expression(report="H1", mode="REPORTED", method="NONE", length=3, display=1):
    """财务观察步长始终是一年，与一年内的报告位置分别保存。"""
    aggregation = dict(method=method)
    if method != "NONE":
        aggregation["window"] = dict(length=length, unit="YEAR", basis="REPORT_PERIOD")
    if method == "CGR":
        aggregation["rateBasis"] = "ANNUALIZED"
    return dict(
        id="e",
        metricCode="M",
        financial=dict(reportType=report, valueMode=mode),
        aggregation=aggregation,
        displayLength=display,
    )


class FinancialReportTest(unittest.TestCase):
    def test_common_year_does_not_follow_early_or_missing_company_report(self):
        source = finance(
            [("2025-03-31", "2025-04-20", "10"), ("2026-03-31", "2026-04-20", "20")]
        )
        for at, expected in [
            ("2026-04-30T23:59:59", "10"),
            ("2026-05-01T00:00:00", "20"),
        ]:
            value = Evaluator(source, at).evaluate([expression("Q1")], [])[
                "expressionValues"
            ]["e"]
            self.assertEqual(Decimal(value["value"]), Decimal(expected))
        missing = Evaluator(
            finance([("2025-03-31", "2025-04-20", "10")]), "2026-05-01"
        ).evaluate([expression("Q1")], [])
        self.assertEqual(missing["expressionValues"]["e"]["status"], "MISSING")

    def test_quarter_conversion_applies_to_all_numeric_semantics(self):
        rows = [
            ("2025-03-31", "2025-04-20", "30"),
            ("2025-06-30", "2025-08-20", "80"),
            ("2025-09-30", "2025-10-20", "120"),
            ("2025-12-31", "2026-04-20", "180"),
        ]
        for semantic in ["NUMBER", "PERCENT", "PRICE", "AMOUNT", "QUANTITY"]:
            for report, expected in [
                ("Q1", 30),
                ("H1", 50),
                ("Q3", 40),
                ("ANNUAL", 60),
            ]:
                value = Evaluator(
                    finance(rows, semantic),
                    "2026-05-01" if report == "ANNUAL" else "2025-12-01",
                ).evaluate([expression(report, "QUARTER")], [], detail_level="AUTO")[
                    "expressionValues"
                ][
                    "e"
                ]
                self.assertEqual(Decimal(value["value"]), Decimal(expected))

    def test_missing_or_future_dependency_keeps_reported_value(self):
        source = finance(
            [("2025-06-30", "2025-08-20", "80"), ("2025-03-31", "2026-01-01", "30")]
        )
        evaluator = Evaluator(source, "2025-09-01")
        self.assertEqual(
            evaluator.evaluate([expression(mode="QUARTER")], [])["expressionValues"][
                "e"
            ]["status"],
            "MISSING",
        )
        self.assertEqual(
            Decimal(
                evaluator.evaluate([expression()], [])["expressionValues"]["e"]["value"]
            ),
            80,
        )

    def test_reported_and_quarter_series_do_not_share_cached_values(self):
        source = finance(
            [("2025-03-31", "2025-04-20", "30"), ("2025-06-30", "2025-08-20", "80")]
        )
        a = expression()
        b = dict(expression(mode="QUARTER"), id="q")
        values = Evaluator(source, "2025-09-01").evaluate([a, b], [])[
            "expressionValues"
        ]
        self.assertEqual(Decimal(values["e"]["value"]), 80)
        self.assertEqual(Decimal(values["q"]["value"]), 50)

    def test_rolling_average_display_and_extra_difference_inputs(self):
        rows = []
        for year, value in zip(range(2022, 2027), [10, 20, 30, 40, 50]):
            rows += [
                (f"{year}-03-31", f"{year}-04-20", "100"),
                (f"{year}-06-30", f"{year}-08-20", str(100 + value)),
            ]
        exp = expression(mode="QUARTER", method="AVG", display=3)
        result = Evaluator(finance(rows), "2026-09-01").evaluate(
            [exp], [], detail_level="AUTO"
        )
        points = result["expressionValues"]["e"]["displayPoints"]
        self.assertEqual([Decimal(p["value"]) for p in points], [20, 30, 40])
        self.assertEqual(
            [p["periodKey"] for p in points], ["2024-06-30", "2025-06-30", "2026-06-30"]
        )
        self.assertEqual(len(next(iter(result["inputSeries"].values()))["points"]), 5)
        self.assertEqual(
            len(
                next(iter(result["inputSeries"].values()))["points"][0]["reportInputs"]
            ),
            2,
        )

    def test_read_expansion_includes_prior_same_year_report(self):
        rows = [(f"{year}-06-30", f"{year}-08-20", "100") for year in range(2024, 2027)]
        self.assertTrue(
            needs_history(
                finance(rows),
                [expression(mode="QUARTER", method="AVG")],
                [],
                "2026-09-01",
                [],
            )
        )

    def test_financial_cgr_is_annual_and_missing_year_not_skipped(self):
        rows = [
            (f"{year}-06-30", f"{year}-08-20", str(100 * 2**i))
            for i, year in enumerate(range(2023, 2027))
        ]
        result = Evaluator(finance(rows), "2026-09-01").evaluate(
            [expression(method="CGR")], []
        )["expressionValues"]["e"]
        self.assertEqual(Decimal(result["value"]), 1)
        self.assertEqual(result["expectedCount"], 4)
        self.assertEqual(result["dayCountConvention"], "PERIODS_PER_YEAR_1")
        result = Evaluator(finance(rows[:1] + rows[2:]), "2026-09-01").evaluate(
            [expression(method="CGR")], []
        )["expressionValues"]["e"]
        self.assertEqual(result["status"], "MISSING")

    def test_units_normalized_once_before_difference(self):
        rows = [("2025-03-31", "2025-04-20", "2"), ("2025-06-30", "2025-08-20", "5")]
        value = Evaluator(finance(rows, scale="1000000"), "2025-09-01").evaluate(
            [expression(mode="QUARTER")], []
        )["expressionValues"]["e"]
        self.assertEqual(Decimal(value["value"]), 3000000)


class MarketSamplingTest(unittest.TestCase):
    def market(self, at="2026-05-06T17:30:00", rows=None):
        start, end = date(2025, 1, 1), date(2026, 5, 31)
        calendar = [
            start + timedelta(days=i)
            for i in range((end - start).days + 1)
            if (start + timedelta(days=i)).weekday() < 5
        ]
        source = {
            "M": dict(
                rows=[
                    dict(periodKey=p, sourceTime=p, value=v)
                    for p, v in (
                        rows
                        or [
                            ("2026-03-31", "10"),
                            ("2026-04-30", "20"),
                            ("2026-05-06", "30"),
                        ]
                    )
                ],
                outputUnit="CNY",
                capabilities=dict(
                    dataType="NUMBER",
                    semanticType="PRICE",
                    dailyClose=True,
                    sourceUnit="DAY",
                    methods=["NONE", "AVG", "CGR"],
                    periods=[
                        dict(unit="MONTH", bases=["CALENDAR"]),
                        dict(unit="TRADE_DAY", bases=["CALENDAR", "TRADE_BAR"]),
                    ],
                ),
            )
        }
        return Evaluator(source, at, calendar, calendar_end=end)

    def test_current_price_with_previous_months_and_raw_complete_month(self):
        exp = dict(
            id="e",
            metricCode="M",
            aggregation=dict(
                method="AVG", window=dict(length=3, unit="MONTH", basis="CALENDAR")
            ),
        )
        evaluator = self.market()
        value = evaluator.evaluate([exp], [])["expressionValues"]["e"]
        self.assertEqual(Decimal(value["value"]), 20)
        self.assertTrue(value["partial"])
        self.assertEqual(value["actualDataTime"], "2026-05-06")
        raw = dict(
            id="r",
            metricCode="M",
            samplePeriod=dict(unit="MONTH", basis="CALENDAR"),
            aggregation=dict(method="NONE"),
        )
        self.assertEqual(
            Decimal(evaluator.evaluate([raw], [])["expressionValues"]["r"]["value"]), 20
        )

    def test_calendar_period_finishes_on_last_planned_trade_day(self):
        exp = dict(
            id="e",
            metricCode="M",
            samplePeriod=dict(unit="MONTH", basis="CALENDAR"),
            aggregation=dict(method="NONE"),
        )
        rows = [("2026-04-30", "20"), ("2026-05-29", "40")]
        before = self.market("2026-05-29T17:29:59", rows).evaluate([exp], [])[
            "expressionValues"
        ]["e"]
        after = self.market("2026-05-29T17:30:00", rows).evaluate([exp], [])[
            "expressionValues"
        ]["e"]
        self.assertEqual(before["periodKey"], "2026-04-30")
        self.assertEqual(after["periodKey"], "2026-05-31")
        self.assertEqual(Decimal(after["value"]), 40)

    def test_daily_aggregation_skips_missing_but_observation_does_not(self):
        exp = dict(
            id="e",
            metricCode="M",
            aggregation=dict(
                method="AVG", window=dict(length=2, unit="TRADE_DAY", basis="TRADE_BAR")
            ),
        )
        evaluator = self.market(rows=[("2026-05-04", "10"), ("2026-05-05", "20")])
        self.assertEqual(
            Decimal(evaluator.evaluate([exp], [])["expressionValues"]["e"]["value"]), 15
        )
        condition = dict(
            id="c",
            left=exp,
            operator="GT",
            right=dict(kind="CONSTANT", value="0"),
            observation=dict(
                mode="ALL", window=dict(length=1, unit="TRADE_DAY", basis="CALENDAR")
            ),
        )
        self.assertEqual(
            evaluator.evaluate([], [dict(conditions=[condition])])["groupTruth"],
            "UNKNOWN",
        )


if __name__ == "__main__":
    unittest.main()


class AdditionalBoundaryTest(unittest.TestCase):
    """覆盖固定年份边界与无法直接差分的输入，防止界面能力与引擎不一致。"""

    def test_all_report_boundaries(self):
        cases = [
            ("Q1", "2026-04-30T23:59:59", 2025),
            ("Q1", "2026-05-01", 2026),
            ("H1", "2026-08-31T23:59:59", 2025),
            ("H1", "2026-09-01", 2026),
            ("Q3", "2026-10-31T23:59:59", 2025),
            ("Q3", "2026-11-01", 2026),
            ("ANNUAL", "2026-04-30T23:59:59", 2024),
            ("ANNUAL", "2026-05-01", 2025),
        ]
        for report, at, year in cases:
            result = Evaluator(finance([]), at).evaluate([expression(report)], [])
            self.assertEqual(
                int(result["expressionValues"]["e"]["periodKey"][:4]), year
            )

    def test_non_numeric_financial_quarter_reports_calculation_failure(self):
        source = finance([("2025-06-30", "2025-08-20", "text")])
        source["M"]["capabilities"]["dataType"] = "TEXT"
        result = Evaluator(source, "2025-09-01").evaluate(
            [expression(mode="QUARTER")], []
        )
        self.assertEqual(
            result["expressionValues"]["e"]["status"], "INVALID_NUMERIC_VALUE"
        )

    def test_financial_growth_rejects_negative_intermediate_report(self):
        rows = [
            (f"{year}-06-30", f"{year}-08-20", str(value))
            for year, value in zip(range(2023, 2027), [100, -10, 121, 133.1])
        ]
        result = Evaluator(finance(rows), "2026-09-01").evaluate(
            [expression(method="CGR")], []
        )
        self.assertEqual(
            result["expressionValues"]["e"]["status"], "INVALID_GROWTH_DOMAIN"
        )

    def test_failed_unit_conversion_does_not_use_unscaled_value(self):
        source = finance(
            [("2025-06-30", "2025-08-20", "1000000000")], scale="1000000000"
        )
        result = Evaluator(source, "2025-09-01").evaluate([expression()], [])
        self.assertEqual(
            result["expressionValues"]["e"]["status"], "INVALID_NUMERIC_VALUE"
        )

    def test_incomplete_month_without_data_uses_previous_complete_month_once(self):
        evaluator = MarketSamplingTest().market(
            rows=[("2026-03-31", "10"), ("2026-04-30", "20")]
        )
        exp = dict(
            id="m",
            metricCode="M",
            aggregation=dict(
                method="AVG", window=dict(length=2, unit="MONTH", basis="CALENDAR")
            ),
        )
        result = evaluator.evaluate([exp], [])["expressionValues"]["m"]
        self.assertEqual(Decimal(result["value"]), 15)
        self.assertEqual(result["periodKey"], "2026-04-30")
        self.assertFalse(result["partial"])
