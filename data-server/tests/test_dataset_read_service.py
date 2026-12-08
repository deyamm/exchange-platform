"""Execute both Dataset read paths against an isolated SQL fixture."""
from datetime import datetime
import sqlite3
import unittest
from unittest.mock import patch

from fastapi import FastAPI
from fastapi.testclient import TestClient

from app.api.v1.analytics.analytics_api import router
from app.schemas.analytics.dataset_rows import DatasetRowsQuery
from app.schemas.analytics.metric_value import DatasetMetricValueQuery
from app.service.analytics.dataset_read_service import DatasetReadService


class SqlFixture:
    """Adapt a real SQLite connection to the async engine's read interface."""

    def __init__(self):
        self.db = sqlite3.connect(":memory:", detect_types=sqlite3.PARSE_DECLTYPES)
        self.db.row_factory = sqlite3.Row
        self.db.execute("ATTACH DATABASE ':memory:' AS type_exchange_data")
        self.db.execute("""CREATE TABLE type_exchange_data.daily (
            symbol TEXT, trade_date TIMESTAMP, close NUMERIC, volume NUMERIC
        )""")
        self.db.executemany("INSERT INTO type_exchange_data.daily VALUES (?, ?, ?, ?)", [
            ("A", "2026-12-01 00:00:00", 10, 100),
            ("A", "2026-12-02 00:00:00", 0, None),
            ("A", "2026-12-04 00:00:00", 99, 300),
            ("B", "2026-12-02 00:00:00", 20, 200),
        ])
        self.calls = []

    def connect(self):
        return self

    async def __aenter__(self):
        return self

    async def __aexit__(self, *args):
        pass

    async def execute(self, sql, params):
        self.calls.append((str(sql), params))
        self.rows = self.db.execute(str(sql), params).fetchall()
        return self

    def mappings(self):
        return self

    def all(self):
        return self.rows


def metric_query(**changes):
    body = dict(
        targetType="STOCK", datasetCode="daily", storageType="MYSQL",
        dataSourceCode="exchange", schemaName="type_exchange_data", tableName="daily",
        targetCodeColumn="symbol", dataTimeColumn="trade_date", targetCodes=["B", "A", "C"],
        metrics=[dict(metricCode="CLOSE", fieldCode="price", physicalColumn="close"),
                 dict(metricCode="VOLUME", fieldCode="quantity", physicalColumn="volume")],
        asOfTime="2026-12-03T18:00:00",
    )
    return DatasetMetricValueQuery(**(body | changes))


def rows_query(**changes):
    body = dict(
        targetType="STOCK", datasetCode="daily", storageType="MYSQL",
        dataSourceCode="exchange", schemaName="type_exchange_data", tableName="daily",
        targetCodeColumn="symbol", dataTimeColumn="trade_date",
        fieldCodes=["asset", "price"], physicalColumns=dict(asset="symbol", price="close"),
    )
    return DatasetRowsQuery(**(body | changes))


class DatasetReadTest(unittest.IsolatedAsyncioTestCase):
    def setUp(self):
        self.engine = SqlFixture()
        self.patch = patch("app.service.analytics.dataset_read_service.get_engine_by_schema",
                           return_value=self.engine)
        self.resolve = self.patch.start()
        self.addCleanup(self.patch.stop)
        self.addCleanup(self.engine.db.close)
        self.service = DatasetReadService()

    async def test_latest_per_target_preserves_order_zero_null_and_missing(self):
        values = await self.service.query_dataset_values(metric_query())
        self.assertEqual([(v.target_code, v.metric_code, v.value) for v in values], [
            ("B", "CLOSE", 20), ("B", "VOLUME", 200),
            ("A", "CLOSE", 0), ("A", "VOLUME", None),
            ("C", "CLOSE", None), ("C", "VOLUME", None),
        ])
        self.assertEqual(values[2].data_time, "2026-12-02T00:00:00")
        self.assertIsNone(values[-1].data_time)
        self.resolve.assert_called_once_with("type_exchange_data")

    async def test_latest_without_cutoff_and_target_values_are_bound(self):
        values = await self.service.query_dataset_values(metric_query(asOfTime=None))
        self.assertEqual(values[2].value, 99)
        attack = "A' OR 1=1 --"
        values = await self.service.query_dataset_values(metric_query(targetCodes=[attack]))
        self.assertTrue(all(v.value is None for v in values))
        sql, params = self.engine.calls[-1]
        self.assertNotIn(attack, sql)
        self.assertEqual(params["target_code_0"], attack)

    async def test_rows_combine_asset_time_filter_order_and_pagination(self):
        rows = await self.service.query_rows(rows_query(
            assetCodes=["A"], **{"from": "2026-12-01", "to": "2026-12-03"},
            filters=dict(asset="A"), pageNo=2, pageSize=1,
        ))
        self.assertEqual([r.fields for r in rows], [dict(asset="A", price=10)])
        sql, params = self.engine.calls[-1]
        self.assertIn("ORDER BY source.`trade_date` DESC", sql)
        self.assertEqual((params["limit"], params["offset"]), (1, 1))
        self.assertEqual(params["from_time"], datetime(2026, 12, 1))
        self.assertEqual(params["filter_0"], "A")

    async def test_rows_order_override_fallback_and_page_cap(self):
        rows = await self.service.query_rows(rows_query(orderBy="close", pageSize=3000, pageNo=2))
        self.assertEqual(rows, [])
        sql, params = self.engine.calls[-1]
        self.assertIn("ORDER BY source.`close` DESC", sql)
        self.assertEqual((params["limit"], params["offset"]), (2000, 2000))
        rows = await self.service.query_rows(rows_query(
            dataTimeColumn=None, targetCodeColumn=None, fieldCodes=["close"],
            physicalColumns=dict(close="close"),
        ))
        self.assertEqual(rows[0].fields, dict(close=99))

    async def test_rows_keep_filter_values_bound(self):
        attack = "A' OR 1=1 --"
        rows = await self.service.query_rows(rows_query(assetCodes=[attack], filters=dict(asset=attack)))
        self.assertEqual(rows, [])
        sql, params = self.engine.calls[-1]
        self.assertNotIn(attack, sql)
        self.assertEqual(params["filter_0"], attack)
        self.assertEqual(params["asset_code_0"], attack)

    async def test_invalid_identifiers_rejected_by_both_read_paths(self):
        for read, query in [(self.service.query_dataset_values, metric_query),
                            (self.service.query_rows, rows_query)]:
            for change in [dict(schemaName="bad;schema"), dict(tableName="daily;DROP")]:
                with self.subTest(read=read.__name__, change=change):
                    with self.assertRaisesRegex(ValueError, "invalid SQL identifier"):
                        await read(query(**change))
        self.resolve.assert_not_called()

    async def test_query_validation_precedes_database_access(self):
        for changes in [dict(targetCodes=[" "]), dict(datasetCode=""),
                        dict(metrics=[dict(metricCode="M", fieldCode="x", physicalColumn="close")] * 2)]:
            with self.assertRaises(ValueError):
                await self.service.query_dataset_values(metric_query(**changes))
        for changes in [dict(pageNo=0), dict(pageSize=0), dict(physicalColumns={}),
                        dict(filters=dict(unknown=1)), dict(assetCodes=["A"], targetCodeColumn=None),
                        {"from": "2026-12-01", "dataTimeColumn": None},
                        {"to": "2026-12-03", "dataTimeColumn": None}]:
            with self.assertRaises(ValueError):
                await self.service.query_rows(rows_query(**changes))
        self.resolve.assert_not_called()


class DatasetReadHttpTest(unittest.TestCase):
    def test_existing_routes_use_shared_reader_and_preserve_contracts(self):
        app = FastAPI()
        app.include_router(router, prefix="/api/v1/data-analytics")
        with patch.object(DatasetReadService, "query_dataset_values", return_value=[]) as metric, \
                patch.object(DatasetReadService, "query_rows", return_value=[]) as rows, \
                TestClient(app) as client:
            for endpoint, query, read in [
                ("metric-values", metric_query(), metric),
                ("dataset-rows", rows_query(), rows),
            ]:
                body = query.model_dump(by_alias=True, mode="json")
                response = client.post(f"/api/v1/data-analytics/{endpoint}/query", json=body)
                self.assertEqual(response.status_code, 200, response.text)
                self.assertEqual(response.json(), [])
                read.assert_awaited_once_with(query)
                read.side_effect = ValueError("invalid SQL identifier")
                response = client.post(f"/api/v1/data-analytics/{endpoint}/query", json=body)
                self.assertEqual(response.status_code, 422)
                self.assertEqual(response.json(), dict(detail="invalid SQL identifier"))


if __name__ == "__main__":
    unittest.main()
