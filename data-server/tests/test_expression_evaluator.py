import unittest
from datetime import date, timedelta
from decimal import Decimal
from app.service.analytics.expression_evaluator import (
    aggregate,
    Evaluator,
    validate_definition,
    logic,
    compare,
    expression_key,
)


def expression(
    code="CLOSE", method="NONE", length=1, unit="TRADE_DAY", basis="TRADE_BAR", **kwargs
):
    agg = {"method": method, **kwargs}
    if method != "NONE":
        agg["window"] = dict(length=length, unit=unit, basis=basis)
    return dict(id=code + method + str(length), metricCode=code, aggregation=agg)


def condition(left, value, observation=None, right=None, operator="GT"):
    result = dict(
        id="c",
        left=left,
        operator=operator,
        right=right or {"kind": "CONSTANT", "value": value},
    )
    if observation:
        result["observation"] = {"mode": "ALL", "window": observation}
    return result


def source(rows, **caps):
    defaults = dict(
        dataType="NUMBER",
        semanticType="NUMBER",
        geometricModes=["VALUE"],
        periods=[
            dict(
                unit=unit,
                bases=(
                    ["CALENDAR", "TRADE_BAR"]
                    if unit == "TRADE_DAY"
                    else (
                        ["CALENDAR", "REPORT_PERIOD"]
                        if unit in {"QUARTER", "HALF_YEAR", "YEAR"}
                        else ["CALENDAR"]
                    )
                ),
            )
            for unit in ["TRADE_DAY", "WEEK", "MONTH", "QUARTER", "HALF_YEAR", "YEAR"]
        ],
        methods=["NONE", "AVG", "SUM", "MIN", "MAX", "GEO_AVG", "CGR"],
    )
    if caps.get("defaultPeriod", {}).get("basis") == "REPORT_PERIOD":
        caps.update(financial=True, reportTypes=["Q1", "H1", "Q3", "ANNUAL"])
    defaults.update(caps)
    return dict(rows=rows, outputUnit="NUMBER", capabilities=defaults)


class FormulaTest(unittest.TestCase):
    def test_endpoint_cgr_intervals_and_annualization(self):
        agg = expression(
            method="CGR",
            length=3,
            unit="YEAR",
            basis="REPORT_PERIOD",
            rateBasis="PER_PERIOD",
        )["aggregation"]
        self.assertEqual(
            aggregate([100, 110, 121, "133.1"], agg), ("0.100000000000000000", "VALID")
        )
        self.assertEqual(aggregate([100, 121, "133.1"], agg)[1], "MISSING")
        agg = expression(method="CGR", length=2, rateBasis="ANNUALIZED")["aggregation"]
        self.assertEqual(
            aggregate([100, -50, 121], agg, 2), ("0.210000000000000000", "VALID")
        )
        self.assertEqual(aggregate([0, 100, 121], agg, 2)[1], "INVALID_GROWTH_DOMAIN")
        self.assertEqual(
            aggregate([100, 110, -121], agg, 2)[1], "INVALID_GROWTH_DOMAIN"
        )

    def test_geometric_modes_and_domains(self):
        agg = expression(method="GEO_AVG", length=2, geometricMode="VALUE")[
            "aggregation"
        ]
        self.assertEqual(aggregate([1, 4], agg), ("2.000000000000000000", "VALID"))
        self.assertEqual(aggregate([0, 4], agg)[1], "INVALID_GEOMETRIC_DOMAIN")
        agg["geometricMode"] = "GROWTH_FACTOR"
        value, status = aggregate(["0.2", "-0.1"], agg)
        self.assertEqual(status, "VALID")
        self.assertLess(
            abs(Decimal(value) - Decimal("0.039230484541326376")), Decimal("1e-18")
        )
        self.assertEqual(aggregate([-1, 1], agg)[1], "INVALID_GEOMETRIC_DOMAIN")

    def test_nonfinite_and_rounding(self):
        agg = {"method": "NONE"}
        self.assertEqual(aggregate(["NaN"], agg)[1], "INVALID_NUMERIC_VALUE")
        self.assertEqual(
            aggregate(["1.0000000000000000005"], agg)[0], "1.000000000000000000"
        )

    def test_finite_model_validation(self):
        exp = expression()
        exp["aggregation"]["window"] = dict(
            length=1, unit="YEAR", basis="REPORT_PERIOD"
        )
        with self.assertRaises(ValueError):
            validate_definition([exp], [], "AND")
        exp = expression()
        exp["expressionKey"] = expression_key(exp)
        validate_definition([exp], [], "AND")
        exp["metricCode"] = "changed"
        with self.assertRaises(ValueError):
            validate_definition([exp], [], "AND")


class EvaluationTest(unittest.TestCase):
    def test_direct_dict_metadata_references_and_summary_indexes(self):
        exp = dict(id="e", metricCode="CLOSE", aggregation=dict(method="NONE"),
                   samplePeriod=dict(unit="DAY", basis="CALENDAR"))
        c = condition(exp, "5", dict(length=3, unit="DAY", basis="CALENDAR"), operator="LT")
        data = {"CLOSE": source([
            dict(periodKey="2026-12-05", value="6"),
            dict(periodKey="2026-12-06", value="4"),
            dict(periodKey="2026-12-07", value="3"),
        ], periods=[dict(unit="DAY", bases=["CALENDAR"])])}
        evaluator = Evaluator(data, "2026-12-07T20:21:50")
        full = evaluator.evaluate([], [dict(conditions=[c])], detail_level="FULL")
        # Reusing the evaluator must not expose mutations in cached values.
        again = evaluator.evaluate([], [dict(conditions=[c])], detail_level="AUTO")
        self.assertEqual(full, again)
        summary = Evaluator(data, "2026-12-07T20:21:50").evaluate([], [dict(conditions=[c])])
        self.assertEqual(full["inputFingerprint"], summary["inputFingerprint"])
        self.assertEqual(full["conditionResults"]["c"]["inputFingerprint"], summary["conditionResults"]["c"]["inputFingerprint"])
        self.assertEqual(full["conditionResults"]["c"]["lastPointIndex"], 2)
        self.assertEqual(summary["conditionResults"]["c"]["lastPointIndex"], 1)
        self.assertEqual(summary["conditionResults"]["c"]["failurePointIndex"], 0)
        self.assertEqual(Decimal(summary["observationPoints"]["c"][0]["leftValue"]["value"]), 6)
        self.assertEqual(summary["observationPoints"]["c"][1]["leftValueRef"], "e")
        self.assertEqual(full["metadata"]["conditions"]["c"]["rightConstant"]["value"], "5")
        self.assertNotIn("rightValue", full["observationPoints"]["c"][0])
        self.assertNotIn("financial", full["metadata"]["expressions"]["e"])
        self.assertNotIn("rateBasis", full["metadata"]["expressions"]["e"])
        self.assertNotIn("dayCountConvention", full["expressionValues"]["e"])
        self.assertNotIn("dataType", full["expressionValues"]["e"])
        self.assertNotIn("inputSeries", summary)

    def test_missing_zero_and_false_remain_explicit_in_direct_dict(self):
        for raw, kind in ((None, "NUMBER"), ("0", "NUMBER"), (False, "BOOLEAN")):
            exp = dict(id="e", metricCode="CLOSE", aggregation=dict(method="NONE"),
                       samplePeriod=dict(unit="DAY", basis="CALENDAR"))
            c = condition(exp, "5" if kind == "NUMBER" else False, operator="EQ")
            result = Evaluator({"CLOSE": source([dict(periodKey="2026-12-07", value=raw)],
                dataType=kind, periods=[dict(unit="DAY", bases=["CALENDAR"])])}, "2026-12-07").evaluate([], [dict(conditions=[c])])
            value = result["expressionValues"]["e"]
            if raw is not None and kind == "NUMBER":
                self.assertEqual(Decimal(value["value"]), Decimal(raw))
            else:
                self.assertEqual(value["value"], raw)
            self.assertEqual(value["status"], "MISSING" if raw is None else "VALID")
            self.assertFalse(value["partial"])
            self.assertEqual(result["observationPoints"]["c"][0]["leftValueRef"], "e")
            if raw is None:
                self.assertEqual(result["conditionResults"]["c"]["lastPointIndex"], result["conditionResults"]["c"]["failurePointIndex"])

    def test_full_series_keep_daily_and_calendar_samples_distinct(self):
        rows = [
            dict(periodKey="2025-12-30", value="10"),
            dict(periodKey="2025-12-31", value="20"),
        ]
        raw = expression()
        annual = dict(
            expression(), id="annual", samplePeriod=dict(unit="YEAR", basis="CALENDAR")
        )
        result = Evaluator(
            {"CLOSE": source(rows)},
            "2026-01-02",
            [date(2025, 12, 30), date(2025, 12, 31)],
        ).evaluate([raw, annual], [], detail_level="FULL")
        a, b = [result["expressionValues"][e["id"]]["seriesId"] for e in [raw, annual]]
        self.assertNotEqual(a, b)
        self.assertEqual(
            result["inputSeries"][b]["points"][0]["sourcePeriodKey"], "2025-12-31"
        )
        self.assertEqual(result["inputSeries"][a]["points"][0]["value"], "20")

    def test_revision_order_is_numeric_and_availability_precedes_deduplication(self):
        rows = [
            dict(
                periodKey="2025-12-31",
                sourceTime="2026-03-01",
                sourceVersion=v,
                value=v,
            )
            for v in ["2", "10"]
        ]
        rows.append(
            dict(
                periodKey="2025-12-31",
                sourceTime="2027-01-01",
                sourceVersion="11",
                value="999",
            )
        )
        result = Evaluator({"CLOSE": source(rows)}, "2026-12-03").evaluate(
            [expression()], []
        )
        self.assertEqual(
            result["expressionValues"][expression()["id"]]["value"],
            "10.000000000000000000",
        )

    def test_financial_three_year_average_and_continuous_yoy_are_different(self):
        rows = [
            dict(periodKey=f"{y}-12-31", value=v, sourceTime=f"{y+1}-03-01")
            for y, v in zip([2022, 2023, 2024], ["21", "19", "23"])
        ]
        data = {
            "ROE": source(
                rows,
                defaultPeriod=dict(unit="YEAR", basis="REPORT_PERIOD"),
                availableTimeColumn="ann",
            )
        }
        avg = expression("ROE", "AVG", 3, "YEAR", "REPORT_PERIOD")
        result = Evaluator(data, "2026-01-01").evaluate(
            [], [{"conditions": [condition(avg, "15")]}]
        )
        self.assertEqual(result["groupTruth"], "TRUE")
        c = condition(
            expression("ROE"), "20", dict(length=3, unit="YEAR", basis="REPORT_PERIOD")
        )
        result = Evaluator(data, "2026-01-01").evaluate([], [{"conditions": [c]}])
        self.assertEqual(result["groupTruth"], "FALSE")
        self.assertEqual(result["conditionResults"]["c"]["matchedCount"], 2)

    def test_financial_direct_value_uses_common_annual_report_without_calendar(self):
        exp = expression("ROE")
        data = {
            "ROE": source(
                [
                    dict(periodKey="2025-12-31", value=10),
                    dict(periodKey="2026-09-30", value=20),
                ],
                defaultPeriod=dict(unit="YEAR", basis="REPORT_PERIOD"),
                availableTimeColumn="ann_date",
            )
        }
        c = condition(exp, "15")
        result = Evaluator(data, "2026-12-03T18:00:00").evaluate(
            [], [{"conditions": [c]}]
        )
        self.assertEqual(result["groupTruth"], "FALSE")
        self.assertEqual(
            result["expressionValues"][exp["id"]]["periodKey"], "2025-12-31"
        )
        c["operator"], c["right"] = "IS_NULL", None
        result = Evaluator({"ROE": source([])}, "2026-12-03").evaluate(
            [], [{"conditions": [c]}]
        )
        self.assertEqual(result["groupTruth"], "TRUE")

    def test_group_precedence_all_truth_assignments(self):
        # Independent boolean oracle retained from former Java implementation.
        scenarios = [
            ("OR", "AND", "OR", "AND"),
            ("AND", "OR", "AND", "OR"),
            ("AND",) * 4,
            ("OR",) * 4,
        ]
        for links in scenarios:
            for bits in range(128):
                b = [bool(bits & (1 << i)) for i in range(7)]
                expected = {
                    ("OR", "AND", "OR", "AND"): b[0] or b[1] and b[2] or b[3] and b[4],
                    ("AND", "OR", "AND", "OR"): b[0] and b[1] or b[2] and b[3] or b[4],
                    ("AND",) * 4: all(b[:5]),
                    ("OR",) * 4: any(b[:5]),
                }[links]
                data, cs = {}, []
                for i in range(7):
                    code = "M" + str(i)
                    data[code] = source(
                        [dict(periodKey="2026-01-01", value=1)] if b[i] else []
                    )
                    c = dict(
                        id="c" + str(i), left=expression(code), operator="IS_NOT_NULL"
                    )
                    if i < 4:
                        c["nextOperator"] = links[i]
                    if i == 5:
                        c["nextOperator"] = "OR"
                    cs.append(c)
                for outer in ["AND", "OR"]:
                    result = Evaluator(data, "2026-12-03").evaluate(
                        [], [{"conditions": cs[:5]}, {"conditions": cs[5:]}], outer
                    )
                    matched = (
                        expected and (b[5] or b[6])
                        if outer == "AND"
                        else expected or b[5] or b[6]
                    )
                    self.assertEqual(
                        result["groupTruth"], "TRUE" if matched else "FALSE"
                    )

    def setUp(self):
        self.dates = [date(2026, 1, 1) + timedelta(days=i) for i in range(120)]
        # Fixture is an explicit market calendar; remove both weekends and one holiday.
        self.calendar = [
            d for d in self.dates if d.weekday() < 5 and d != date(2026, 2, 17)
        ]
        self.rows = [
            dict(periodKey=d.isoformat(), value=str(100 + i))
            for i, d in enumerate(self.calendar)
        ]

    def run_condition(self, c, data=None, detail="FULL"):
        return Evaluator(
            data or {"CLOSE": source(self.rows)}, "2026-05-01T18:00:00", self.calendar
        ).evaluate([], [{"conditions": [c]}], detail_level=detail)

    def test_daily_ma_alignment_and_full_warmup(self):
        left = expression()
        right = expression(method="AVG", length=60)
        # Need 89 actual bars for 30 comparisons; extend explicit fixture.
        dates = [date(2025, 10, 1) + timedelta(days=i) for i in range(200)]
        cal = [d for d in dates if d.weekday() < 5]
        rows = [
            dict(
                periodKey=d.isoformat(),
                value=str(100 + i + (500 if i >= len(cal) - 10 else 0)),
            )
            for i, d in enumerate(cal)
        ]
        c = condition(
            left,
            None,
            dict(length=30, unit="TRADE_DAY", basis="CALENDAR"),
            {"kind": "METRIC", "expression": right},
        )
        result = Evaluator(
            {"CLOSE": source(rows)}, "2026-04-19T18:00:00", cal
        ).evaluate([], [{"conditions": [c]}], detail_level="FULL")
        self.assertEqual(result["groupTruth"], "TRUE")
        self.assertEqual(
            len(
                result["inputSeries"][
                    result["expressionValues"][right["id"]]["seriesId"]
                ]["points"]
            ),
            89,
        )
        self.assertEqual(len(result["observationPoints"]["c"]), 30)
        self.assertTrue(
            any(
                Decimal(p["leftValue"]["value"])
                < Decimal(result["expressionValues"][right["id"]]["value"])
                for p in result["observationPoints"]["c"]
            )
        )

    def test_missing_observation_dominates_false_and_holidays_are_excluded(self):
        c = condition(
            expression(), "10000", dict(length=3, unit="TRADE_DAY", basis="CALENDAR")
        )
        rows = self.rows[:-2] + self.rows[-1:]
        result = self.run_condition(c, {"CLOSE": source(rows)})
        self.assertEqual(result["groupTruth"], "UNKNOWN")
        self.assertEqual(result["conditionResults"]["c"]["expectedCount"], 3)
        self.assertEqual(len(result["observationPoints"]["c"]), 3)

    def test_report_annual_average_and_cgr_coverage(self):
        rows = [
            dict(periodKey=f"{year}-12-31", sourceTime=f"{year+1}-03-01", value=value)
            for year, value in zip(range(2021, 2025), [100, 110, 121, "133.1"])
        ]
        rows += [
            dict(periodKey="2025-06-30", sourceTime="2025-08-01", value=999),
            dict(periodKey="2024-12-31", sourceTime="2027-01-01", value=999),
        ]
        exp = expression(
            "PROFIT", "CGR", 3, "YEAR", "REPORT_PERIOD", rateBasis="PER_PERIOD"
        )
        data = {
            "PROFIT": source(
                rows,
                defaultPeriod=dict(unit="QUARTER", basis="REPORT_PERIOD"),
                availableTimeColumn="ann_date",
            )
        }
        result = Evaluator(data, "2026-01-01T00:00:00").evaluate([exp], [])
        self.assertEqual(
            result["expressionValues"][exp["id"]]["value"], "0.100000000000000000"
        )
        data["PROFIT"]["rows"] = [r for r in rows if r["periodKey"] != "2022-12-31"]
        result = Evaluator(data, "2026-01-01T00:00:00").evaluate([exp], [])
        self.assertEqual(result["expressionValues"][exp["id"]]["status"], "MISSING")

    def test_old_continuous_financial_quarter_axis_is_rejected(self):
        data = {"PROFIT": source([], availableTimeColumn="ann_date")}
        total = expression("PROFIT", "SUM", 3, "QUARTER", "REPORT_PERIOD")
        with self.assertRaisesRegex(ValueError, "annual report selection"):
            Evaluator(data, "2026-01-01").evaluate([total], [])

    def test_percent_growth_factor_uses_normalized_values_and_constants(self):
        rows = [
            dict(periodKey="2024-12-31", value="0.2"),
            dict(periodKey="2025-12-31", value="-0.1"),
        ]
        data = {
            "RATE": source(
                rows,
                sourceUnit="YEAR",
                semanticType="PERCENT",
                geometricModes=["VALUE", "GROWTH_FACTOR"],
                availableTimeColumn="ann",
            )
        }
        exp = expression(
            "RATE", "GEO_AVG", 2, "YEAR", "CALENDAR", geometricMode="GROWTH_FACTOR"
        )
        c = condition(exp, "0.03")
        result = Evaluator(data, "2026-01-01").evaluate([], [{"conditions": [c]}])
        self.assertEqual(result["groupTruth"], "TRUE")
        self.assertEqual(
            result["expressionValues"][exp["id"]]["value"], "0.039230484541326376"
        )

    def test_daily_readiness_and_actual_calendar_year_annualization(self):
        rows = [
            dict(periodKey="2026-12-02", value="100"),
            dict(periodKey="2026-12-03", value="110"),
        ]
        data = {"CLOSE": source(rows, dailyClose=True, availableDateOnly=True)}
        early = Evaluator(data, "2026-12-03T17:29:00").evaluate([expression()], [])
        ready = Evaluator(data, "2026-12-03T17:30:00").evaluate([expression()], [])
        self.assertEqual(
            early["expressionValues"][expression()["id"]]["value"],
            "100.000000000000000000",
        )
        self.assertEqual(
            ready["expressionValues"][expression()["id"]]["value"],
            "110.000000000000000000",
        )
        calendar = [date(2025, 1, 2), date(2025, 1, 3), date(2026, 12, 2)]
        evaluator = Evaluator(data, "2026-12-03", calendar, calendar_start="2025-01-01")
        self.assertEqual(evaluator.trading_periods_per_year(), 2)
        self.assertIsNone(
            Evaluator(data, "2026-12-03", calendar).trading_periods_per_year()
        )

    def test_non_numeric_raw_preserves_type_and_text_identity(self):
        for kind, value in [("TEXT", "001"), ("BOOLEAN", True), ("DATE", "2025-12-31")]:
            data = {
                "X": source(
                    [dict(periodKey="2025-12-31", value=value)],
                    dataType=kind,
                    semanticType=None,
                )
            }
            result = Evaluator(data, "2026-01-01").evaluate([expression("X")], [])
            self.assertEqual(
                result["expressionValues"][expression("X")["id"]]["value"], value
            )
        self.assertEqual(
            compare(
                dict(status="VALID", value="001", dataType="TEXT"),
                dict(status="VALID", value="1", dataType="TEXT"),
                "EQ",
            ),
            "FALSE",
        )

    def test_three_valued_logic_and_null_domain(self):
        self.assertEqual(logic("FALSE", "UNKNOWN", "AND"), "FALSE")
        self.assertEqual(logic("TRUE", "UNKNOWN", "OR"), "TRUE")
        bad = {"status": "INVALID_GROWTH_DOMAIN", "value": None}
        self.assertEqual(compare(bad, None, "IS_NULL"), "UNKNOWN")
        self.assertEqual(
            compare(
                {"status": "MISSING", "value": None},
                {"status": "VALID", "value": 1},
                "NE",
            ),
            "UNKNOWN",
        )

    def test_real_calendar_required_and_summary_same_truth(self):
        exp = expression(method="AVG", length=3)
        with self.assertRaises(ValueError):
            Evaluator({"CLOSE": source(self.rows)}, "2026-05-01T18:00:00").evaluate(
                [exp], []
            )
        c = condition(
            expression(), "0", dict(length=3, unit="TRADE_DAY", basis="CALENDAR")
        )
        full = self.run_condition(c)
        summary = self.run_condition(c, detail="SUMMARY")
        for field in ("truth", "expectedCount", "validCount", "matchedCount", "inputFingerprint"):
            self.assertEqual(full["conditionResults"]["c"][field], summary["conditionResults"]["c"][field])
        for result in (full, summary):
            proof = result["conditionResults"]["c"]
            self.assertLess(proof["lastPointIndex"], len(result["observationPoints"]["c"]))
        self.assertNotIn("inputSeries", summary)


if __name__ == "__main__":
    unittest.main()
