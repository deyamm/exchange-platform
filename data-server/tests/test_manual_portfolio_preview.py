"""严格行业适配独立验证；真实SQL/HTTP另由研究域隔离集成覆盖。"""

import copy
from datetime import date
import unittest
from unittest.mock import AsyncMock

from pydantic import ValidationError

from app.service.investment.manual_preview import ManualPreviewRequest, preview_manual
from tests.test_portfolio_weights import request


def industry_rows():
    """实际SW三级成员及完整父级链，不利用范围来源假定行业。"""
    tree = [dict(index_code="801010.SI", level="L1", industry_code="I1", parent_code="0", src="SW", is_pub=1),
            dict(index_code="801011.SI", level="L2", industry_code="I2", parent_code="I1", src="SW", is_pub=1)]
    rows = [dict(stock_code=f"00000{i}.SZ", index_code="801012.SI", level="L3", industry_code="I3",
                 parent_code="I2", src="SW", is_pub=1, trade_date=date(2026, 1, 1)) for i in range(1, 5)]
    return rows, tree


class ManualPreviewTest(unittest.IsolatedAsyncioTestCase):
    """不触碰真实库，验证投资适配拒绝展示兜底和错误归属。"""

    def setUp(self):
        self.payload = request()
        for selected in self.payload["selected"]:
            selected.pop("industry", None)
        self.rows, self.tree = industry_rows()
        for selected, row in zip(self.payload["selected"], self.rows):
            row["stock_code"] = selected["code"]

    async def calculate(self):
        repository = AsyncMock()
        repository.get_stock_sw_industry_memberships_by_codes.return_value = self.rows
        repository.get_sw_industry_level_rows.return_value = self.tree
        return await preview_manual(ManualPreviewRequest.model_validate(self.payload), repository)

    async def test_actual_tree_and_golden(self):
        before = copy.deepcopy(self.payload)
        value = await self.calculate()
        self.assertEqual(value["result"]["status"], "SUCCESS")
        self.assertEqual([item["weight"] for item in value["result"]["targets"]], ["0.200000000000000000"] * 4)
        self.assertEqual(value["result"]["targets"][0]["industry"]["code"], "801010.SI")
        self.assertEqual(len(value["industryEvidence"]["members"][0]["industryChain"]), 3)
        self.assertEqual(before, self.payload)

    async def test_suffixless_alias_is_not_accepted(self):
        self.rows[0]["stock_code"] = "000001"
        value = await self.calculate()
        self.assertEqual(value["result"]["status"], "CONSTRAINT_FAILED")
        self.assertEqual(value["industryEvidence"]["members"][0]["status"], "MISSING_MEMBERSHIP")

    async def test_ambiguous_latest_is_not_first_row(self):
        self.rows.append(dict(self.rows[0], index_code="801013.SI"))
        value = await self.calculate()
        self.assertEqual(value["industryEvidence"]["members"][0]["status"], "AMBIGUOUS_MEMBERSHIP")
        self.assertEqual(value["result"]["status"], "CONSTRAINT_FAILED")

    async def test_latest_membership_only(self):
        self.rows.append(dict(self.rows[0], trade_date=date(2025, 1, 1), parent_code="missing"))
        self.assertEqual((await self.calculate())["result"]["status"], "SUCCESS")

    async def test_future_membership_is_not_current(self):
        self.rows[0]["trade_date"] = date(9999, 1, 1)
        self.assertEqual((await self.calculate())["industryEvidence"]["members"][0]["status"], "FUTURE_MEMBERSHIP")

    async def test_missing_or_unpublished_parent(self):
        self.tree[0]["is_pub"] = 0
        value = await self.calculate()
        self.assertEqual(value["result"]["status"], "CONSTRAINT_FAILED")
        self.assertEqual(value["industryEvidence"]["members"][0]["status"], "MISSING_OR_AMBIGUOUS_PARENT")

    async def test_other_publisher_is_not_sw(self):
        self.rows[0]["src"] = "OTHER"
        self.assertEqual((await self.calculate())["result"]["status"], "CONSTRAINT_FAILED")

    async def test_cash_only_no_source_reads(self):
        self.payload.update(exposure="0", allowedScope=[], selected=[])
        self.payload["constraints"].update(assetTypes=["CASH"], stock=dict(target="0", min="0", max="0"),
                                           cash=dict(target="1", min="1", max="1"), maxHoldings=0)
        repository = AsyncMock()
        value = await preview_manual(ManualPreviewRequest.model_validate(self.payload), repository)
        self.assertEqual(value["result"]["status"], "SUCCESS")
        repository.get_sw_industry_level_rows.assert_not_called()
        repository.get_stock_sw_industry_memberships_by_codes.assert_not_called()

    def test_caller_cannot_supply_industry_or_future_mode(self):
        self.payload["selected"][0]["industry"] = dict(publisherCode="SW", level=1, code="801010.SI")
        with self.assertRaises(ValidationError):
            ManualPreviewRequest.model_validate(self.payload)
        self.payload["selected"][0].pop("industry")
        self.payload["mode"] = "SCORE"
        with self.assertRaises(ValidationError):
            ManualPreviewRequest.model_validate(self.payload)

    def test_float_rejected_at_protocol_boundary(self):
        self.payload["exposure"] = 0.8
        with self.assertRaises(ValidationError):
            ManualPreviewRequest.model_validate(self.payload)


if __name__ == "__main__":
    unittest.main()
