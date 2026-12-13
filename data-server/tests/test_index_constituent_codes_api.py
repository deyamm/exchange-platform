import unittest
from datetime import date
from decimal import Decimal
from types import SimpleNamespace
from unittest.mock import AsyncMock

from fastapi import FastAPI
from fastapi.testclient import TestClient

from app.api.deps import get_index_service
from app.api.v1.analytics.analytics_api import router
from app.service.analytics.index_service import IndexService


class IndexConstituentCodesApiTest(unittest.TestCase):
    def setUp(self):
        self.conn = SimpleNamespace(execute=AsyncMock(return_value=[]))
        service = IndexService(self.conn, None, None, None)
        app = FastAPI()
        app.include_router(router, prefix="/api/v1/data-analytics")
        app.dependency_overrides[get_index_service] = lambda: service
        self.client = TestClient(app)

    def test_returns_full_stock_code_list_from_basic_repo(self):
        codes = [f"{i:06d}.SZ" for i in range(1, 251)]
        self.conn.execute.return_value = [
            SimpleNamespace(_mapping={
                "index_code": "801010.SI", "stock_code": code,
                "trade_date": date(2026, 12, 10), "weight": Decimal("0.4"),
            }) for code in codes
        ]
        response = self.client.get("/api/v1/data-analytics/index-constituent-codes", params={
            "indexCode": "801010.SI", "publisherCode": "SW", "level": 1,
        })
        self.assertEqual(response.status_code, 200, response.text)
        self.assertEqual(response.json(), codes)
        sql, params = self.conn.execute.call_args.args
        self.assertIn("type_basic_data.index_constituent_data", str(sql))
        self.assertEqual(params, {"index_code": "801010.SI"})

    def test_empty_index_returns_empty_list_with_default_parameters(self):
        response = self.client.get("/api/v1/data-analytics/index-constituent-codes", params={"indexCode": "801020.SI"})
        self.assertEqual(response.status_code, 200, response.text)
        self.assertEqual(response.json(), [])
        self.conn.execute.assert_awaited_once()

    def test_non_industry_index_returns_constituents_without_industry_dimensions(self):
        self.conn.execute.return_value = [
            SimpleNamespace(_mapping={"index_code": "000300.SH", "stock_code": code})
            for code in ("000001.SZ", "000002.SZ")
        ]
        response = self.client.get("/api/v1/data-analytics/index-constituent-codes", params={"indexCode": "000300.SH"})
        self.assertEqual(response.status_code, 200, response.text)
        self.assertEqual(response.json(), ["000001.SZ", "000002.SZ"])
        self.assertEqual(self.conn.execute.call_args.args[1], {"index_code": "000300.SH"})


if __name__ == "__main__":
    unittest.main()
