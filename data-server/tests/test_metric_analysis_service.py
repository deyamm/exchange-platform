"""Contract and reader tests with fixture connections, no application settings/DB."""

import asyncio
from datetime import date, timedelta
from decimal import Decimal
import os
import unittest
from unittest.mock import patch

from pydantic import ValidationError
from app.schemas.analytics.metric_analysis import (
    MetricAnalysisQuery,
    TemporalMetadata,
)
from app.service.analytics.metric_analysis_service import (
    MetricAnalysisService,
    history_sql,
)
from app.service.analytics.expression_evaluator import (
    VERSION,
    digest,
    expression_key,
    visible_time,
)


def request(**changes):
    value = dict(
        schemaVersion=2,
        executionId="execution",
        planHash="hash",
        targetType="STOCK",
        targetCodes=["A", "B"],
        effectiveAsOfTime="2026-12-03T18:00:00",
        timezone="Asia/Shanghai",
        bindings=[
            dict(
                datasetCode="daily",
                storageType="MYSQL",
                dataSourceCode="exchange",
                schemaName="type_exchange_data",
                tableName="daily",
                targetCodeColumn="symbol",
                dataTimeColumn="trade_date",
                temporal=dict(
                    periodColumn="trade_date",
                    availableTimeColumn="trade_date",
                    sourceUnit="DAY",
                    sourceInterval=1,
                    financial=False,
                    availableDateOnly=True,
                    dailyClose=True,
                ),
                readRange=dict(
                    startInclusive="2026-11-01",
                    endExclusive="2026-12-04",
                    fallbackRanges=[
                        dict(startInclusive="2025-11-01", endExclusive="2026-12-04")
                    ],
                ),
                metrics=[
                    dict(
                        metricCode="CLOSE",
                        physicalColumn="close",
                        outputUnit="PRICE",
                        capabilities=dict(
                            dataType="NUMBER",
                            semanticType="PRICE",
                            methods=["NONE", "AVG"],
                            geometricModes=["VALUE"],
                            periods=[
                                dict(unit="TRADE_DAY", bases=["CALENDAR", "TRADE_BAR"])
                            ],
                            outputUnit="PRICE",
                        ),
                    )
                ],
            )
        ],
        expressions=[
            dict(id="close", metricCode="CLOSE", aggregation=dict(method="NONE"))
        ],
    )
    value.update(changes)
    value["planHash"] = digest(
        {k: v for k, v in value.items() if k not in {"planHash", "targetCodes"}}
    )
    return MetricAnalysisQuery(**value)


class Rows:
    def __init__(self, rows):
        self.rows = rows

    def mappings(self):
        return self

    def all(self):
        return self.rows


class Engine:
    def __init__(self, rows):
        self.rows, self.calls = rows, []

    def connect(self):
        return self

    async def __aenter__(self):
        return self

    async def __aexit__(self, *args):
        pass

    async def execute(self, sql, params):
        self.calls.append((str(sql), params))
        codes = {value for name, value in params.items() if name.startswith("target_")}
        return Rows(
            [
                row
                for row in self.rows
                if row["target_code"] in codes
                and params["start_inclusive"]
                <= date.fromisoformat(row["period_key"])
                < params["end_exclusive"]
            ]
        )


class ServiceTest(unittest.TestCase):
    def test_range_fallback_only_reloads_sparse_targets_and_reuses_compilation(self):
        binding = request().bindings[0].model_dump(by_alias=True, exclude_none=True)
        binding["temporal"].update(dailyClose=False, availableDateOnly=False)
        binding["metrics"][0]["capabilities"].update(
            periods=[dict(unit="DAY", bases=["CALENDAR"])], inputScale="10000"
        )
        binding["readRange"] = dict(
            startInclusive="2026-11-18",
            endExclusive="2026-12-04",
            fallbackRanges=[
                dict(startInclusive="2026-11-01", endExclusive="2026-12-04")
            ],
        )
        expression = dict(
            id="close",
            metricCode="CLOSE",
            aggregation=dict(
                method="AVG", window=dict(length=20, unit="DAY", basis="CALENDAR")
            ),
        )
        query = request(
            bindings=[binding],
            expressions=[],
            conditionGroups=[
                dict(
                    conditions=[
                        dict(
                            id="c",
                            left=expression,
                            operator="GT",
                            right=dict(kind="CONSTANT", value="100000"),
                            observation=dict(
                                mode="ALL",
                                window=dict(length=2, unit="DAY", basis="CALENDAR"),
                            ),
                        )
                    ]
                )
            ],
        )
        rows = [
            dict(
                target_code=code,
                period_key=str(
                    query.effective_as_of_time.date() - timedelta(days=rank - 1)
                ),
                source_time=str(
                    query.effective_as_of_time.date() - timedelta(days=rank - 1)
                ),
                source_version="1",
                metric_0=Decimal(rank),
            )
            for code in query.target_codes
            for rank in range(1, 26)
        ]
        engine = Engine(rows)
        with patch(
            "app.service.analytics.metric_analysis_service.get_engine_by_schema",
            return_value=engine,
        ), patch(
            "app.service.analytics.expression_evaluator.expression_key",
            wraps=expression_key,
        ) as keys, patch(
            "app.service.analytics.expression_evaluator.visible_time",
            wraps=visible_time,
        ) as times:
            result = asyncio.run(MetricAnalysisService().evaluate(query))
        self.assertEqual(
            [params["start_inclusive"] for _, params in engine.calls],
            [date(2026, 11, 18), date(2026, 11, 1)],
        )
        self.assertEqual(keys.call_count, 1)
        self.assertEqual(
            sum(isinstance(c.args[0], str) for c in times.call_args_list), 2 * (16 + 25)
        )
        for target in result["targets"]:
            self.assertEqual(target["groupTruth"], "TRUE")
            self.assertEqual(
                target["expressionValues"]["close"]["value"],
                "105000.000000000000000000",
            )
            self.assertEqual(len(target["observationPoints"]["c"]), 2)
            self.assertNotIn("metadata", target)

    def test_internal_schema_rejects_versions_and_unknown_fields(self):
        for change in [
            dict(schemaVersion=1),
            dict(timezone="UTC"),
            dict(script="danger"),
        ]:
            with self.assertRaises(ValidationError):
                request(**change)

    def test_reader_uses_explicit_ranges_and_visibility_without_window_ranking(self):
        q = request()
        q.bindings[0].temporal = TemporalMetadata(
            periodColumn="report_date",
            availableTimeColumn="announcement",
            availableDateOnly=True,
            versionColumn="revision",
            sourceUnit="YEAR",
            sourceInterval=1,
            financial=True,
            dailyClose=False,
        )
        sql, params = history_sql(
            q.bindings[0],
            ["A' OR 1=1"],
            q.effective_as_of_time,
            q.bindings[0].read_range,
        )
        q.bindings[0].read_range.available_before = date(2026, 12, 3)
        sql, params = history_sql(
            q.bindings[0],
            ["A' OR 1=1"],
            q.effective_as_of_time,
            q.bindings[0].read_range,
        )
        self.assertIn("`report_date` >= :start_inclusive", sql)
        self.assertIn("`report_date` < :end_exclusive", sql)
        self.assertNotIn("DENSE_RANK", sql)
        self.assertNotIn("input_rank", sql)
        self.assertIn("`announcement` < :available_before", sql)
        self.assertEqual(params["available_before"], date(2026, 12, 3))
        self.assertNotIn("A' OR", sql)
        self.assertEqual(params["target_0"], "A' OR 1=1")
        q.bindings[0].table_name = "daily; DROP TABLE daily"
        with self.assertRaises(ValueError):
            history_sql(
                q.bindings[0], ["A"], q.effective_as_of_time, q.bindings[0].read_range
            )

    def test_reader_rejects_unknown_schema(self):
        q = request()
        q.bindings[0].schema_name = "unregistered"
        with self.assertRaisesRegex(ValueError, "unsupported data schema"):
            history_sql(
                q.bindings[0], ["A"], q.effective_as_of_time, q.bindings[0].read_range
            )

    def test_decimal_results_identity_and_missing_target_preserved(self):
        engine = Engine(
            [
                dict(
                    target_code="A",
                    period_key="2026-12-02",
                    source_time="2026-12-02",
                    source_version="1",
                    metric_0=Decimal("100.123456789012345678"),
                )
            ]
        )
        with patch.dict(
            os.environ, {"ANALYTICS_SOURCE_TYPE_EXCHANGE_DATA": "exchange"}
        ), patch(
            "app.service.analytics.metric_analysis_service.get_engine_by_schema",
            return_value=engine,
        ):
            result = asyncio.run(MetricAnalysisService().evaluate(request()))
        self.assertEqual(result["executionId"], "execution")
        self.assertEqual(result["planHash"], request().plan_hash)
        self.assertEqual(result["calculationVersion"], VERSION)
        first, missing = result["targets"]
        self.assertEqual(
            first["expressionValues"]["close"]["value"], "100.123456789012345678"
        )
        self.assertEqual(missing["expressionValues"]["close"]["status"], "MISSING")
        self.assertIsNone(missing["expressionValues"]["close"]["value"])
        self.assertEqual(
            result["metadata"]["expressions"]["close"]["dataType"], "NUMBER"
        )
        self.assertEqual(set(result["metadata"]["metrics"]), {"CLOSE"})
        self.assertNotIn("evidence", first)
        self.assertNotIn("targetType", first)
        self.assertTrue(result["complete"])
        self.assertFalse(result["truncated"])

    def test_full_limits_explicit_rejection_and_dependency_mismatch(self):
        engine = Engine(
            [
                dict(
                    target_code="A",
                    period_key="2026-12-02",
                    source_time="2026-12-02",
                    source_version="1",
                    metric_0=1,
                )
            ]
        )
        with patch.dict(
            os.environ, {"ANALYTICS_SOURCE_TYPE_EXCHANGE_DATA": "exchange"}
        ), patch(
            "app.service.analytics.metric_analysis_service.get_engine_by_schema",
            return_value=engine,
        ), patch(
            "app.service.analytics.metric_analysis_service.MAX_RESPONSE_POINTS", 0
        ):
            with self.assertRaisesRegex(ValueError, "FULL"):
                asyncio.run(
                    MetricAnalysisService().evaluate(request(detailLevel="FULL"))
                )
        with self.assertRaisesRegex(ValueError, "dependencies"):
            q = request()
            q.bindings[0].metrics[0].metric_code = "OTHER"
            asyncio.run(MetricAnalysisService().evaluate(q))

    def test_fallback_only_queries_the_target_without_a_latest_value(self):
        engine = Engine(
            [
                dict(
                    target_code=code,
                    period_key=period,
                    source_time=period,
                    source_version="1",
                    metric_0=Decimal("4"),
                )
                for code, period in [("A", "2026-12-02"), ("B", "2026-02-02")]
            ]
        )
        with patch(
            "app.service.analytics.metric_analysis_service.get_engine_by_schema",
            return_value=engine,
        ):
            result = asyncio.run(MetricAnalysisService().evaluate(request()))
        self.assertEqual(len(engine.calls), 2)
        self.assertEqual(engine.calls[1][1]["target_0"], "B")
        self.assertNotIn("target_1", engine.calls[1][1])
        self.assertTrue(
            all(
                row["expressionValues"]["close"]["status"] == "VALID"
                for row in result["targets"]
            )
        )

    def test_strict_window_gap_is_missing_and_does_not_search_older_rows(self):
        binding = request().bindings[0].model_dump(by_alias=True, exclude_none=True)
        binding["temporal"].update(dailyClose=False, availableDateOnly=False)
        binding["metrics"][0]["capabilities"]["periods"] = [
            dict(unit="DAY", bases=["CALENDAR"])
        ]
        expression = dict(
            id="close",
            metricCode="CLOSE",
            aggregation=dict(
                method="AVG", window=dict(length=3, unit="DAY", basis="CALENDAR")
            ),
        )
        query = request(bindings=[binding], expressions=[expression], targetCodes=["A"])
        engine = Engine(
            [
                dict(
                    target_code="A",
                    period_key="2026-12-03",
                    source_time="2026-12-03",
                    source_version="1",
                    metric_0="4",
                )
            ]
        )
        with patch(
            "app.service.analytics.metric_analysis_service.get_engine_by_schema",
            return_value=engine,
        ):
            result = asyncio.run(MetricAnalysisService().evaluate(query))
        self.assertEqual(len(engine.calls), 1)
        self.assertEqual(
            result["targets"][0]["expressionValues"]["close"]["status"], "MISSING"
        )
        self.assertNotIn(
            "missingReason", result["targets"][0]["expressionValues"]["close"]
        )

    def test_exhausted_raw_range_cannot_satisfy_is_null(self):
        raw = dict(id="close", metricCode="CLOSE", aggregation=dict(method="NONE"))
        query = request(
            expressions=[],
            targetCodes=["A"],
            conditionGroups=[
                dict(conditions=[dict(id="null", left=raw, operator="IS_NULL")])
            ],
        )
        engine = Engine([])
        with patch(
            "app.service.analytics.metric_analysis_service.get_engine_by_schema",
            return_value=engine,
        ):
            result = asyncio.run(MetricAnalysisService().evaluate(query))
        target = result["targets"][0]
        self.assertEqual(target["groupTruth"], "UNKNOWN")
        self.assertEqual(
            target["expressionValues"]["close"]["missingReason"], "READ_RANGE_EXHAUSTED"
        )
        self.assertFalse(target["expressionValues"]["close"]["inputComplete"])

    def test_trade_bar_fallback_finds_older_valid_inputs_without_skipping_observation_gaps(
        self,
    ):
        binding = request().bindings[0].model_dump(by_alias=True, exclude_none=True)
        binding["readRange"] = dict(
            startInclusive="2026-12-01",
            endExclusive="2026-12-04",
            fallbackRanges=[
                dict(startInclusive="2026-11-01", endExclusive="2026-12-04")
            ],
        )
        expression = dict(
            id="close",
            metricCode="CLOSE",
            aggregation=dict(
                method="AVG", window=dict(length=3, unit="TRADE_DAY", basis="TRADE_BAR")
            ),
        )
        calendar = dict(
            typeCode="MARKET_TRADE_CAL",
            rows=[
                dict(
                    cal_date=str(date(2026, 11, 1) + timedelta(days=i)),
                    is_open=1,
                    pretrade_date=str(date(2026, 10, 31) + timedelta(days=i)),
                )
                for i in range(33)
            ],
        )
        query = request(
            bindings=[binding],
            expressions=[expression],
            targetCodes=["A"],
            calendar=calendar,
        )
        engine = Engine(
            [
                dict(
                    target_code="A",
                    period_key=period,
                    source_time=period,
                    source_version="1",
                    metric_0=value,
                )
                for period, value in [
                    ("2026-11-30", "3"),
                    ("2026-12-01", "6"),
                    ("2026-12-03", "9"),
                ]
            ]
        )
        with patch(
            "app.service.analytics.metric_analysis_service.get_engine_by_schema",
            return_value=engine,
        ):
            result = asyncio.run(MetricAnalysisService().evaluate(query))
        self.assertEqual(len(engine.calls), 2)
        self.assertEqual(
            Decimal(result["targets"][0]["expressionValues"]["close"]["value"]),
            Decimal("6"),
        )
        # ALL observations require the missing 12/02 bar even though AVG can use 11/30.
        observed = request(
            bindings=[binding],
            expressions=[],
            targetCodes=["A"],
            calendar=calendar,
            conditionGroups=[
                dict(
                    conditions=[
                        dict(
                            id="c",
                            left=expression,
                            operator="GT",
                            right=dict(kind="CONSTANT", value="0"),
                            observation=dict(
                                mode="ALL",
                                window=dict(
                                    length=2, unit="TRADE_DAY", basis="CALENDAR"
                                ),
                            ),
                        )
                    ]
                )
            ],
        )
        with patch(
            "app.service.analytics.metric_analysis_service.get_engine_by_schema",
            return_value=engine,
        ):
            result = asyncio.run(MetricAnalysisService().evaluate(observed))
        self.assertEqual(result["targets"][0]["groupTruth"], "UNKNOWN")

    def test_exhausted_display_warmup_preserves_complete_newer_points(self):
        binding = request().bindings[0].model_dump(by_alias=True, exclude_none=True)
        binding["readRange"] = dict(
            startInclusive="2026-12-01", endExclusive="2026-12-04"
        )
        expression = dict(
            id="close",
            metricCode="CLOSE",
            displayLength=3,
            aggregation=dict(
                method="AVG", window=dict(length=3, unit="TRADE_DAY", basis="TRADE_BAR")
            ),
        )
        calendar = dict(
            typeCode="MARKET_TRADE_CAL",
            rows=[
                dict(
                    cal_date=str(date(2026, 12, 1) + timedelta(days=i)),
                    is_open=1,
                    pretrade_date=str(date(2026, 11, 30) + timedelta(days=i)),
                )
                for i in range(3)
            ],
        )
        engine = Engine(
            [
                dict(
                    target_code="A",
                    period_key=f"2026-12-0{i}",
                    source_time=f"2026-12-0{i}",
                    source_version="1",
                    metric_0=str(i * 3),
                )
                for i in range(1, 4)
            ]
        )
        query = request(
            bindings=[binding],
            expressions=[expression],
            targetCodes=["A"],
            calendar=calendar,
        )
        with patch(
            "app.service.analytics.metric_analysis_service.get_engine_by_schema",
            return_value=engine,
        ):
            result = asyncio.run(MetricAnalysisService().evaluate(query))
        value = result["targets"][0]["expressionValues"]["close"]
        self.assertEqual(value["status"], "VALID")
        self.assertEqual(Decimal(value["value"]), Decimal("6"))
        first, second, last = value["displayPoints"]
        self.assertEqual(first["missingReason"], "READ_RANGE_EXHAUSTED")
        self.assertEqual(second["missingReason"], "READ_RANGE_EXHAUSTED")
        self.assertIsNone(first["value"])
        self.assertEqual(last["status"], "VALID")

    def test_range_preserves_all_visible_report_revisions(self):
        binding = request().bindings[0].model_dump(by_alias=True, exclude_none=True)
        binding["temporal"].update(
            periodColumn="report_date",
            availableTimeColumn="announcement",
            dailyClose=False,
            availableDateOnly=True,
            financial=True,
            sourceUnit="QUARTER",
        )
        binding["readRange"] = dict(
            startInclusive="2023-03-31",
            endExclusive="2026-12-04",
            availableBefore="2026-12-03",
        )
        binding["metrics"][0]["capabilities"].update(
            financial=True,
            reportTypes=["Q1", "H1", "Q3", "ANNUAL"],
            periods=[dict(unit="YEAR", bases=["REPORT_PERIOD"])],
        )
        expression = dict(
            id="close",
            metricCode="CLOSE",
            aggregation=dict(method="NONE"),
            financial=dict(reportType="H1", valueMode="QUARTER"),
        )
        rows = [
            dict(
                target_code="A",
                period_key=period,
                source_time=available,
                source_version=version,
                metric_0=value,
            )
            for period, available, version, value in [
                ("2026-03-31", "2026-04-20", 1, "10"),
                ("2026-06-30", "2026-08-20", 1, "20"),
                ("2026-06-30", "2026-09-01", 2, "25"),
                ("2026-06-30", "2026-12-03", 3, "999"),
            ]
        ]
        engine = Engine(rows)
        query = request(bindings=[binding], expressions=[expression], targetCodes=["A"])
        with patch(
            "app.service.analytics.metric_analysis_service.get_engine_by_schema",
            return_value=engine,
        ):
            result = asyncio.run(MetricAnalysisService().evaluate(query))
        self.assertEqual(len(engine.calls), 1)
        self.assertEqual(
            Decimal(result["targets"][0]["expressionValues"]["close"]["value"]),
            Decimal("15"),
        )
        self.assertNotIn("DENSE_RANK", engine.calls[0][0])

    def test_range_contract_rejects_reversed_or_nonexpanding_fallbacks(self):
        for read_range in [
            dict(startInclusive="2026-12-04", endExclusive="2026-12-04"),
            dict(
                startInclusive="2026-11-01",
                endExclusive="2026-12-04",
                fallbackRanges=[
                    dict(startInclusive="2026-11-02", endExclusive="2026-12-04")
                ],
            ),
            dict(
                startInclusive="2026-11-01",
                endExclusive="2026-12-04",
                fallbackRanges=[
                    dict(startInclusive="2026-10-01", endExclusive="2026-12-05")
                ],
            ),
        ]:
            binding = request().bindings[0].model_dump(by_alias=True, exclude_none=True)
            binding["readRange"] = read_range
            with self.assertRaises(ValidationError):
                request(bindings=[binding])


if __name__ == "__main__":
    unittest.main()
