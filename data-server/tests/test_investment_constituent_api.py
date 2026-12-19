"""投资当前成分出口的严格身份和行业维度契约；旧出口另有回归。"""
import unittest
from types import SimpleNamespace
from unittest.mock import AsyncMock
from fastapi import FastAPI
from fastapi.testclient import TestClient
from app.api.deps import get_index_service
from app.api.v1.analytics.analytics_api import router
from app.service.analytics.index_service import IndexService


class InvestmentConstituentApiTest(unittest.TestCase):
    """HTTP层使用实际路由和服务，来源repository以固定数据隔离。"""

    def setUp(self):
        self.service = IndexService(None, None, None, None)
        self.service.basic_repo = SimpleNamespace(
            get_index_basic_detail=AsyncMock(return_value={"full_symbol": "801010.SI"}),
            get_sw_industry_level_rows=AsyncMock(return_value=[{"index_code": "801010.SI", "level": "L1"}]),
            get_index_components=AsyncMock(return_value=[{"stock_code": "600000.SH"}]),
        )
        app = FastAPI()
        app.include_router(router, prefix="/api/v1/data-analytics")
        app.dependency_overrides[get_index_service] = lambda: self.service
        self.client = TestClient(app)

    def request(self, **changes):
        params = dict(indexCode="801010.SI", publisherCode="SW", level=1)
        params.update(changes)
        return self.client.get("/api/v1/data-analytics/investment-constituent-codes", params=params)

    def test_strict_industry_returns_full_deduplicated_members(self):
        self.service.basic_repo.get_index_components.return_value = [
            {"stock_code": f"{i:06d}.SZ"} for i in range(260)
        ] + [{"stock_code": "000000.SZ"}]
        response = self.request()
        self.assertEqual(response.status_code, 200, response.text)
        self.assertEqual(len(response.json()), 260)
        self.assertEqual(response.json()[-1], "000259.SZ")

    def test_does_not_accept_index_alias_as_identity(self):
        self.service.basic_repo.get_index_basic_detail.return_value = {"full_symbol": "OTHER.SI"}
        self.assertEqual(self.request().status_code, 400)

    def test_source_level_must_match_requested_level(self):
        self.service.basic_repo.get_sw_industry_level_rows.return_value = [{"index_code": "801010.SI", "level": "L2"}]
        self.assertEqual(self.request().status_code, 400)
        self.assertEqual(self.request(publisherCode="EM").status_code, 400)

    def test_empty_and_malformed_members_fail(self):
        for rows in ([], [{"stock_code": None}]):
            self.service.basic_repo.get_index_components.return_value = rows
            self.assertEqual(self.request().status_code, 400)

    def test_ordinary_index_does_not_require_industry_table(self):
        response = self.client.get("/api/v1/data-analytics/investment-constituent-codes", params={"indexCode": "801010.SI"})
        self.assertEqual(response.status_code, 200, response.text)
        self.service.basic_repo.get_sw_industry_level_rows.assert_not_awaited()

    def test_missing_identity_is_http_validation_failure(self):
        response = self.client.get("/api/v1/data-analytics/investment-constituent-codes")
        self.assertEqual(response.status_code, 422)


if __name__ == "__main__":
    unittest.main()
