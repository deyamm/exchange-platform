import unittest
from datetime import date, timedelta
from decimal import Decimal
from app.service.analytics.expression_evaluator import (
    aggregate, Evaluator, validate_definition, logic, compare, expression_key,
)


def expression(code="CLOSE", method="NONE", length=1, unit="TRADE_DAY", basis="TRADE_BAR", **kwargs):
    agg = {"method": method, **kwargs}
    if method != "NONE":
        agg["window"] = dict(length=length, unit=unit, basis=basis)
    return dict(id=code+method+str(length), metricCode=code, aggregation=agg)


def condition(left, value, observation=None, right=None, operator="GT"):
    result = dict(id="c", left=left, operator=operator,
                  right=right or {"kind": "CONSTANT", "value": value})
    if observation:
        result["observation"] = {"mode": "ALL", "window": observation}
    return result


def source(rows, **caps):
    return dict(rows=rows, outputUnit="NUMBER", capabilities=dict(
        units=["TRADE_DAY", "WEEK", "MONTH", "QUARTER", "HALF_YEAR", "YEAR"],
        bases=["CALENDAR", "TRADE_BAR", "REPORT_PERIOD"],
        methods=["NONE", "AVG", "SUM", "MIN", "MAX", "GEO_AVG", "CGR"], **caps))


class FormulaTest(unittest.TestCase):
    def test_endpoint_cgr_intervals_and_annualization(self):
        agg = expression(method="CGR", length=3, unit="YEAR", basis="REPORT_PERIOD", rateBasis="PER_PERIOD")["aggregation"]
        self.assertEqual(aggregate([100, 110, 121, "133.1"], agg), ("0.100000000000000000", "VALID"))
        self.assertEqual(aggregate([100, 121, "133.1"], agg)[1], "MISSING")
        agg = expression(method="CGR", length=2, rateBasis="ANNUALIZED")["aggregation"]
        self.assertEqual(aggregate([100, -50, 121], agg, 2), ("0.210000000000000000", "VALID"))
        self.assertEqual(aggregate([0, 100, 121], agg, 2)[1], "INVALID_GROWTH_DOMAIN")
        self.assertEqual(aggregate([100, 110, -121], agg, 2)[1], "INVALID_GROWTH_DOMAIN")

    def test_geometric_modes_and_domains(self):
        agg = expression(method="GEO_AVG", length=2, geometricMode="VALUE")["aggregation"]
        self.assertEqual(aggregate([1, 4], agg), ("2.000000000000000000", "VALID"))
        self.assertEqual(aggregate([0, 4], agg)[1], "INVALID_GEOMETRIC_DOMAIN")
        agg["geometricMode"] = "GROWTH_FACTOR"
        value, status = aggregate(["0.2", "-0.1"], agg)
        self.assertEqual(status, "VALID")
        self.assertLess(abs(Decimal(value) - Decimal("0.039230484541326376")), Decimal("1e-18"))
        self.assertEqual(aggregate([-1, 1], agg)[1], "INVALID_GEOMETRIC_DOMAIN")

    def test_nonfinite_and_rounding(self):
        agg = {"method": "NONE"}
        self.assertEqual(aggregate(["NaN"], agg)[1], "INVALID_NUMERIC_VALUE")
        self.assertEqual(aggregate(["1.0000000000000000005"], agg)[0], "1.000000000000000000")

    def test_finite_model_validation(self):
        exp = expression()
        exp["aggregation"]["window"] = dict(length=1, unit="YEAR", basis="REPORT_PERIOD")
        with self.assertRaises(ValueError):
            validate_definition([exp], [], "AND")
        exp = expression()
        exp["expressionKey"] = expression_key(exp)
        validate_definition([exp], [], "AND")
        exp["metricCode"] = "changed"
        with self.assertRaises(ValueError):
            validate_definition([exp], [], "AND")


class EvaluationTest(unittest.TestCase):
    def test_full_series_keep_daily_and_calendar_samples_distinct(self):
        rows = [dict(periodKey='2025-12-30', value='10'), dict(periodKey='2025-12-31', value='20')]
        raw = expression()
        annual = dict(expression(), id='annual', samplePeriod=dict(unit='YEAR', basis='CALENDAR'))
        result = Evaluator({'CLOSE': source(rows)}, '2026-01-02',
                           [date(2025,12,30), date(2025,12,31)]).evaluate([raw,annual], [], detail_level='FULL')
        a, b = [result['expressionValues'][e['id']]['seriesId'] for e in [raw,annual]]
        self.assertNotEqual(a,b)
        self.assertEqual(result['inputSeries'][b]['points'][0]['sourcePeriodKey'],'2025-12-31')
        self.assertEqual(result['inputSeries'][a]['points'][0]['value'],'20')

    def test_revision_order_is_numeric_and_availability_precedes_deduplication(self):
        rows = [dict(periodKey='2025-12-31',sourceTime='2026-03-01',sourceVersion=v,value=v) for v in ['2','10']]
        rows.append(dict(periodKey='2025-12-31',sourceTime='2027-01-01',sourceVersion='11',value='999'))
        result = Evaluator({'CLOSE':source(rows)}, '2026-12-03').evaluate([expression()],[])
        self.assertEqual(result['expressionValues'][expression()['id']]['value'],'10.000000000000000000')

    def test_financial_three_year_average_and_continuous_yoy_are_different(self):
        rows = [dict(periodKey=f'{y}-12-31',value=v,sourceTime=f'{y+1}-03-01')
                for y,v in zip([2022,2023,2024],['21','19','23'])]
        data = {'ROE':source(rows,defaultUnit='YEAR',defaultBasis='REPORT_PERIOD',availableTimeColumn='ann')}
        avg = expression('ROE','AVG',3,'YEAR','REPORT_PERIOD')
        result = Evaluator(data,'2026-01-01').evaluate([], [{'conditions':[condition(avg,'15')]}])
        self.assertEqual(result['groupTruth'],'TRUE')
        c = condition(expression('ROE'),'20',dict(length=3,unit='YEAR',basis='REPORT_PERIOD'))
        result = Evaluator(data,'2026-01-01').evaluate([], [{'conditions':[c]}])
        self.assertEqual(result['groupTruth'],'FALSE')
        self.assertEqual(result['conditionResults']['c']['matchedCount'],2)

    def test_plain_none_comparison_needs_no_calendar_and_keeps_latest_report(self):
        exp = expression('ROE')
        data = {'ROE': source([dict(periodKey='2025-12-31',value=10), dict(periodKey='2026-09-30', value=20)],
                    defaultUnit='YEAR', defaultBasis='REPORT_PERIOD',availableTimeColumn='ann_date')}
        c = condition(exp, '15')
        result = Evaluator(data, '2026-12-03T18:00:00').evaluate([], [{'conditions':[c]}])
        self.assertEqual(result['groupTruth'], 'TRUE')
        self.assertEqual(result['expressionValues'][exp['id']]['periodKey'],'2026-09-30')
        c['operator'], c['right'] = 'IS_NULL', None
        result = Evaluator({'ROE': source([])}, '2026-12-03').evaluate([], [{'conditions':[c]}])
        self.assertEqual(result['groupTruth'], 'TRUE')

    def test_group_precedence_all_truth_assignments(self):
        # Independent boolean oracle retained from former Java implementation.
        scenarios = [('OR','AND','OR','AND'),('AND','OR','AND','OR'),('AND',)*4,('OR',)*4]
        for links in scenarios:
            for bits in range(128):
                b = [bool(bits & (1 << i)) for i in range(7)]
                expected = {( 'OR','AND','OR','AND'): b[0] or b[1] and b[2] or b[3] and b[4],
                    ('AND','OR','AND','OR'): b[0] and b[1] or b[2] and b[3] or b[4],
                    ('AND',)*4: all(b[:5]), ('OR',)*4: any(b[:5])}[links]
                data, cs = {}, []
                for i in range(7):
                    code = 'M'+str(i)
                    data[code] = source([dict(periodKey='2026-01-01',value=1)] if b[i] else [])
                    c = dict(id='c'+str(i),left=expression(code),operator='IS_NOT_NULL')
                    if i < 4: c['nextOperator'] = links[i]
                    if i == 5: c['nextOperator'] = 'OR'
                    cs.append(c)
                for outer in ['AND','OR']:
                    result = Evaluator(data,'2026-12-03').evaluate([], [{'conditions':cs[:5]},{'conditions':cs[5:]}],outer)
                    matched = expected and (b[5] or b[6]) if outer == 'AND' else expected or b[5] or b[6]
                    self.assertEqual(result['groupTruth'], 'TRUE' if matched else 'FALSE')

    def setUp(self):
        self.dates = [date(2026, 1, 1) + timedelta(days=i) for i in range(120)]
        # Fixture is an explicit market calendar; remove both weekends and one holiday.
        self.calendar = [d for d in self.dates if d.weekday() < 5 and d != date(2026, 2, 17)]
        self.rows = [dict(periodKey=d.isoformat(), value=str(100+i)) for i, d in enumerate(self.calendar)]

    def run_condition(self, c, data=None, detail="FULL"):
        return Evaluator(data or {"CLOSE": source(self.rows)}, "2026-05-01T18:00:00", self.calendar).evaluate(
            [], [{"conditions": [c]}], detail_level=detail)

    def test_daily_ma_alignment_and_full_warmup(self):
        left = expression()
        right = expression(method="AVG", length=60)
        # Need 89 actual bars for 30 comparisons; extend explicit fixture.
        dates = [date(2025, 10, 1) + timedelta(days=i) for i in range(200)]
        cal = [d for d in dates if d.weekday() < 5]
        rows = [dict(periodKey=d.isoformat(), value=str(100+i+(500 if i >= len(cal)-10 else 0))) for i, d in enumerate(cal)]
        c = condition(left, None, dict(length=30, unit="TRADE_DAY", basis="CALENDAR"),
                      {"kind": "METRIC", "expression": right})
        result = Evaluator({"CLOSE": source(rows)}, "2026-04-19T18:00:00", cal).evaluate([], [{"conditions": [c]}], detail_level="FULL")
        self.assertEqual(result["groupTruth"], "TRUE")
        self.assertEqual(len(result["inputSeries"][result["expressionValues"][right["id"]]["seriesId"]]["points"]), 89)
        self.assertEqual(len(result["observationPoints"]["c"]), 30)
        self.assertTrue(any(Decimal(p["leftValue"]["value"]) < Decimal(result["expressionValues"][right["id"]]["value"])
                            for p in result["observationPoints"]["c"]))

    def test_missing_observation_dominates_false_and_holidays_are_excluded(self):
        c = condition(expression(), "10000", dict(length=3, unit="TRADE_DAY", basis="CALENDAR"))
        rows = self.rows[:-2] + self.rows[-1:]
        result = self.run_condition(c, {"CLOSE": source(rows)})
        self.assertEqual(result["groupTruth"], "UNKNOWN")
        self.assertEqual(result["conditionResults"]["c"]["expectedCount"], 3)
        self.assertEqual(len(result["observationPoints"]["c"]), 3)

    def test_report_annual_average_and_cgr_coverage(self):
        rows = [dict(periodKey=f"{year}-12-31", sourceTime=f"{year+1}-03-01", value=value)
                for year, value in zip(range(2021, 2025), [100, -20, 121, "133.1"])]
        rows += [dict(periodKey="2025-06-30", sourceTime="2025-08-01", value=999),
                 dict(periodKey="2024-12-31", sourceTime="2027-01-01", value=999)]
        exp = expression("PROFIT", "CGR", 3, "YEAR", "REPORT_PERIOD", rateBasis="PER_PERIOD")
        data = {"PROFIT": source(rows, defaultUnit="QUARTER", defaultBasis="REPORT_PERIOD", availableTimeColumn="ann_date")}
        result = Evaluator(data, "2026-01-01T00:00:00").evaluate([exp], [])
        self.assertEqual(result["expressionValues"][exp["id"]]["value"], "0.100000000000000000")
        data["PROFIT"]["rows"] = [r for r in rows if r["periodKey"] != "2022-12-31"]
        result = Evaluator(data, "2026-01-01T00:00:00").evaluate([exp], [])
        self.assertEqual(result["expressionValues"][exp["id"]]["status"], "MISSING")

    def test_cumulative_flow_cannot_sum_or_compute_quarterly_cgr(self):
        data = {"PROFIT": source([], valueBasis="CUMULATIVE_FLOW", availableTimeColumn="ann_date")}
        for method in ["SUM", "CGR"]:
            kwargs = {"rateBasis": "PER_PERIOD"} if method == "CGR" else {}
            exp = expression("PROFIT", method, 3, "QUARTER", "REPORT_PERIOD", **kwargs)
            with self.assertRaises(ValueError):
                Evaluator(data, "2026-01-01T00:00:00").evaluate([exp], [])

    def test_three_valued_logic_and_null_domain(self):
        self.assertEqual(logic("FALSE", "UNKNOWN", "AND"), "FALSE")
        self.assertEqual(logic("TRUE", "UNKNOWN", "OR"), "TRUE")
        bad = {"status": "INVALID_GROWTH_DOMAIN", "value": None}
        self.assertEqual(compare(bad, None, "IS_NULL"), "UNKNOWN")
        self.assertEqual(compare({"status": "MISSING", "value": None}, {"status": "VALID", "value": 1}, "NE"), "UNKNOWN")

    def test_real_calendar_required_and_summary_same_truth(self):
        exp = expression(method="AVG", length=3)
        with self.assertRaises(ValueError):
            Evaluator({"CLOSE": source(self.rows)}, "2026-05-01T18:00:00").evaluate([exp], [])
        c = condition(expression(), "0", dict(length=3, unit="TRADE_DAY", basis="CALENDAR"))
        full = self.run_condition(c)
        summary = self.run_condition(c, detail="SUMMARY")
        self.assertEqual(full["conditionResults"], summary["conditionResults"])
        self.assertNotIn("inputSeries", summary)


if __name__ == "__main__":
    unittest.main()
