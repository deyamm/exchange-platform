"""P-05独立预期：数量/现金、交叉分类、稳定集中及皮尔逊边界。"""

import copy
import unittest
from decimal import Decimal

from fastapi.testclient import TestClient
from fastapi import FastAPI
from pydantic import ValidationError

from app.api.v1.portfolio_structure_api import router
from app.schemas.portfolio_structure import PortfolioStructurePlan
from app.service.portfolio_structure import calculate_structure
from tests.test_portfolio_valuation import plan, quotes
from app.service.portfolio_valuation import calculate_day


def fixture():
    """独立构造原P两日收益，不从结构实现取得预期值。"""
    first = calculate_day(plan(), quotes(), {"A": [], "B": []}, {})
    second = calculate_day(
        plan(previous=first, day="2026-12-18", prior="2026-12-17"),
        quotes(a="10.302", b="20.301", previous_a="10.1", previous_b="20.1"),
        {"A": [], "B": []}, {},
    )
    snapshots = [dict(snapshotId=f"S{index}", revision=1,
                      result=result.model_dump(mode="json", by_alias=True))
                 for index, result in enumerate([first, second], 1)]
    return dict(
        portfolioId="P1", asOfDate="2026-12-18", fromDate="2026-12-17", toDate="2026-12-18",
        configurationId="C1", effectiveDate="2026-12-17", assetType="STOCK",
        members=[dict(assetCode="A", assetName="甲", weight="0.5"),
                 dict(assetCode="B", assetName="乙", weight="0.2")],
        snapshot=snapshots[-1], observations=snapshots,
        expectedDates=["2026-12-17", "2026-12-18"],
        classifications=[dict(assetCode=code, basisDate="2026-12-18", evidence="原日期分类fixture",
                              market="SSE", industry="I1", boards=["X", "Y", "X"])
                         for code in ["A", "B"]],
    )


def evaluate(value):
    """通过正式schema执行纯计算，保持输入对象不变。"""
    return calculate_structure(PortfolioStructurePlan.model_validate(value)).model_dump(by_alias=True)


class PortfolioStructureTest(unittest.TestCase):
    """验证业务公式与独立解析预期，不模拟核心数值实现。"""

    def test_count_cash_overlap_concentration_and_no_mutation(self):
        """2个证券为分母，现金30%；双板块可合计200%，重复标签不重复算。"""
        value = fixture()
        before = copy.deepcopy(value)
        result = evaluate(value)
        self.assertEqual(value, before)
        self.assertEqual(result["rules"]["countDenominator"], 2)
        self.assertFalse(result["cash"]["includedInSecurityCount"])
        self.assertEqual(Decimal(result["cash"]["configuredWeight"]), Decimal("0.3"))
        boards = result["distributions"]["board"]
        self.assertEqual([item["count"] for item in boards], [2, 2])
        self.assertEqual(sum(Decimal(item["countRatio"]["value"]) for item in boards), Decimal(2))
        self.assertEqual([item["assetCode"] for item in result["concentration"]["rankedMembers"]], ["A", "B"])
        self.assertEqual(Decimal(result["concentration"]["topWeight"]["value"]),
                         Decimal("0.705336358546718920"))
        self.assertEqual(result["correlation"]["pairs"][0]["coefficient"]["value"], "1.000000000000000000")

    def test_security_denominator_and_top_n(self):
        """证券分母配置0.7；Top1当前为0.5151/0.71811；现金仍总资产口径。"""
        value = fixture()
        value.update(weightBasis="SECURITIES", topN=1)
        result = evaluate(value)
        self.assertEqual(result["rules"]["configuredDenominator"], "0.700000000000000000")
        self.assertEqual(result["rules"]["currentDenominator"], "0.718110000000000000")
        self.assertEqual(result["concentration"]["topWeight"]["value"], "0.717299578059071730")
        self.assertEqual(result["cash"]["basis"], "TOTAL")
        self.assertEqual(result["distributions"]["industry"][0]["currentWeight"]["value"], "1.000000000000000000")

    def test_missing_snapshot_keeps_configuration_but_current_unavailable(self):
        """无同日快照不回退较早日期，不伪造当前0权重。"""
        value = fixture()
        value["snapshot"] = None
        result = evaluate(value)
        self.assertEqual(result["members"][0]["configuredWeight"]["value"], "0.500000000000000000")
        self.assertIsNone(result["members"][0]["currentWeight"]["value"])
        self.assertIsNone(result["members"][0]["deviation"]["value"])
        self.assertEqual(result["concentration"]["status"], "UNAVAILABLE")
        self.assertIsNone(result["snapshotId"])

    def test_missing_historical_classification_is_unknown(self):
        """缺历史分类单列，不能借当前分类/无归属填补。"""
        value = fixture()
        value["classifications"] = []
        result = evaluate(value)
        self.assertEqual(result["distributions"]["industry"][0]["label"], "UNKNOWN")
        self.assertEqual(result["distributions"]["industry"][0]["count"], 2)
        self.assertEqual(result["distributions"]["industry"][0]["coverage"], "UNKNOWN")

    def test_correlation_pairwise_missing_members_and_sample_dates(self):
        """缺快照与成员都逐对披露，只有共同样本时计算，少于2时不可用。"""
        value = fixture()
        value["fromDate"] = "2026-12-16"
        value["expectedDates"].insert(0, "2026-12-16")
        result = evaluate(value)
        pair = result["correlation"]["pairs"][0]
        self.assertEqual(pair["sampleCount"], 2)
        self.assertEqual(pair["coverage"], "PARTIAL")
        self.assertEqual(pair["excludedDates"], ["2026-12-16"])
        value["observations"][0]["result"]["members"] = value["observations"][0]["result"]["members"][:1]
        pair = evaluate(value)["correlation"]["pairs"][0]
        self.assertEqual(pair["sampleCount"], 1)
        self.assertEqual(pair["coefficient"]["status"], "UNAVAILABLE")
        self.assertEqual(pair["commonDates"], ["2026-12-18"])

    def test_zero_variance_and_negative_correlation(self):
        """零方差不是0相关；反向变化的独立数列为-1。"""
        value = fixture()
        value["observations"][1]["result"]["members"][0]["dailyReturn"] = "0.01"
        self.assertIn("方差为零", evaluate(value)["correlation"]["pairs"][0]["coefficient"]["reason"])
        value["observations"][1]["result"]["members"][0]["dailyReturn"] = "-0.01"
        self.assertEqual(evaluate(value)["correlation"]["pairs"][0]["coefficient"]["value"], "-1.000000000000000000")

    def test_zero_weight_members_remain_counted_and_stable_tie_sort(self):
        """零权重观察成员仍属数量/相关样本；并列按稳定编码。"""
        value = fixture()
        value["members"].reverse()
        value["snapshot"]["result"]["members"][0]["endValue"] = "0.359055"
        value["snapshot"]["result"]["members"][1]["endValue"] = "0.359055"
        value["snapshot"]["result"]["members"][1]["configuredWeight"] = "0"
        value["members"][0]["weight"] = "0"
        result = evaluate(value)
        self.assertEqual(result["rules"]["countDenominator"], 2)
        self.assertEqual([item["assetCode"] for item in result["concentration"]["rankedMembers"]], ["A", "B"])
        self.assertEqual(result["correlation"]["pairs"][0]["sampleCount"], 2)

    def test_empty_full_cash_and_zero_security_denominator(self):
        """全现金数量分母为零，集中度/相关性不可用，现金仍为100%。"""
        value = fixture()
        value.update(members=[], classifications=[], snapshot=None, weightBasis="SECURITIES")
        result = evaluate(value)
        self.assertEqual(result["cash"]["configuredWeight"], "1.000000000000000000")
        self.assertEqual(result["rules"]["countDenominator"], 0)
        self.assertEqual(result["concentration"]["status"], "UNAVAILABLE")
        self.assertEqual(result["correlation"]["status"], "UNAVAILABLE")
        value = fixture()
        for member in value["members"]:
            member["weight"] = "0"
        for member in value["snapshot"]["result"]["members"]:
            member.update(configuredWeight="0", endValue="0")
        value["snapshot"]["result"].update(cashValue="1", netValue="1")
        result = evaluate(value)
        self.assertEqual(result["rules"]["countDenominator"], 2)
        self.assertEqual(result["concentration"]["status"], "UNAVAILABLE")
        self.assertIsNone(result["concentration"]["topWeight"]["value"])

    def test_limits_and_dated_identity_validation(self):
        """区间、同日事实、重复成员/观测/分类及错日证据在协议层拒绝。"""
        for mutate in [
            lambda v: v.update(fromDate="2025-01-01"),
            lambda v: v.update(toDate="2026-12-19"),
            lambda v: v["snapshot"]["result"].update(configurationId="OTHER"),
            lambda v: v["members"].append(v["members"][0]),
            lambda v: v["observations"].append(v["observations"][0]),
            lambda v: v["classifications"][0].update(basisDate="2026-12-17"),
            lambda v: v.update(topN=0),
        ]:
            value = fixture()
            mutate(value)
            with self.subTest(value=value), self.assertRaises(ValidationError):
                evaluate(value)

    def test_corrupt_weights_values_and_nonfinite_returns_refused(self):
        """必要原事实非法时拒绝，不生成部分成功统计。"""
        for mutate in [
            lambda v: v["members"][0].update(weight="-0.5"),
            lambda v: v["snapshot"]["result"].update(netValue="0"),
            lambda v: v["snapshot"]["result"].update(cashValue="0.4"),
            lambda v: v["snapshot"]["result"]["members"][0].update(configuredWeight="0.9"),
            lambda v: v["observations"][0]["result"]["members"][0].update(dailyReturn="NaN"),
        ]:
            value = fixture()
            mutate(value)
            with self.subTest(value=value), self.assertRaises(ValueError):
                evaluate(value)

    def test_unavailable_calendar_and_large_member_set(self):
        """日历不可信或相关矩阵超限时结构仍完整，但相关性明确不可用。"""
        value = fixture()
        value.update(calendarDiagnostic="缺少交易日历", expectedDates=[])
        self.assertEqual(evaluate(value)["correlation"]["reason"], "缺少交易日历")
        value.update(calendarDiagnostic=None, snapshot=None, classifications=[])
        value["members"] = [dict(assetCode=f"X{i}", assetName="成员", weight="0") for i in range(51)]
        result = evaluate(value)
        self.assertEqual(result["rules"]["countDenominator"], 51)
        self.assertIn("50", result["correlation"]["reason"])

    def test_http_rejects_extra_fields_and_returns_decimal_strings(self):
        """实际FastAPI schema拒绝多余字段并返回正式版本/十进制文本。"""
        app = FastAPI()
        app.include_router(router)
        with TestClient(app) as client:
            response = client.post("/research/portfolio-structure/evaluate", json=fixture())
            self.assertEqual(response.status_code, 200)
            self.assertEqual(response.json()["calculationVersion"], "p-structure-v1")
            value = fixture()
            value["sql"] = "not allowed"
            self.assertEqual(client.post("/research/portfolio-structure/evaluate", json=value).status_code, 422)
