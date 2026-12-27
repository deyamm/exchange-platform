"""P-04 独立预期：正式算例、自然漂移、权益守恒与原输入失败。"""

import unittest
from decimal import Decimal

import pandas as pd
from pydantic import ValidationError

from app.schemas.portfolio_valuation import ValuationPlan
from app.service.portfolio_valuation import calculate_day, day_events, number


def plan(members=None, previous=None, config="C1", day="2026-12-17", prior="2026-12-16", kind="STOCK"):
    """构造显式历史计划，不依赖当前日期或外部源。"""
    return ValuationPlan(
        tradeDate=day, previousDate=prior, configurationId=config, assetType=kind,
        members=members if members is not None else [
            {"assetCode": "A", "assetName": "甲", "weight": "0.5"},
            {"assetCode": "B", "assetName": "乙", "weight": "0.2"},
        ], previous=previous, reads=[],
    )


def quotes(a="10.1", b="20.1", previous_a="10", previous_b="20", reference_a=None):
    """价格为元/股，昨收与除权参考分别显式给定。"""
    return {
        "A": {"previousClose": previous_a, "reportedPreviousClose": reference_a or previous_a, "close": a},
        "B": {"previousClose": previous_b, "reportedPreviousClose": previous_b, "close": b},
    }


class PortfolioValuationTest(unittest.TestCase):
    """验证独立数值预期，非对实现文本的镜像断言。"""

    def test_formal_first_day_and_natural_drift(self):
        """50/20/30遇1%/0.5%应为1.006，次日沿漂移而非重置。"""
        first = calculate_day(plan(), quotes(), {"A": [], "B": []}, {})
        self.assertEqual(Decimal(first.net_value), Decimal("1.006"))
        self.assertEqual(Decimal(first.cash_value), Decimal("0.3"))
        self.assertGreater(Decimal(first.members[0].current_weight), Decimal("0.5"))
        second = calculate_day(
            plan(previous=first, day="2026-12-18", prior="2026-12-17"),
            quotes(a="10.201", b="20.2005", previous_a="10.1", previous_b="20.1"),
            {"A": [], "B": []}, {},
        )
        self.assertEqual(Decimal(second.net_value), Decimal("1.012055"))
        self.assertEqual(Decimal(second.members[0].begin_value), Decimal("0.505"))

    def test_formal_dividend_case(self):
        """原50/30/20分红后45/30/25，再涨2%/1%应为1.012。"""
        members = [
            {"assetCode": "A", "assetName": "甲", "weight": "0.5"},
            {"assetCode": "B", "assetName": "乙", "weight": "0.3"},
        ]
        first = calculate_day(plan(members), quotes(a="10", b="20"), {"A": [], "B": []}, {})
        result = calculate_day(
            plan(members, first, day="2026-12-18", prior="2026-12-17"),
            quotes(a="9.18", b="20.2", reference_a="9"),
            {"A": [{"cash_div_tax": "1", "stk_div": "0"}], "B": []}, {},
        )
        self.assertEqual(Decimal(result.net_value), Decimal("1.012"))
        self.assertEqual(Decimal(result.cash_value), Decimal("0.25"))
        self.assertEqual(Decimal(result.members[0].begin_value), Decimal("0.45"))

    def test_bonus_transfer_preserves_value_and_changes_units(self):
        """每股送0.1转增0.2只使用总stk_div=0.3，避免重复计份额。"""
        first = calculate_day(plan(), quotes(a="13", previous_a="13", b="20"), {"A": [], "B": []}, {})
        result = calculate_day(
            plan(previous=first, day="2026-12-18", prior="2026-12-17"),
            quotes(a="10", previous_a="13", b="20", reference_a="10"),
            {"A": [{"cash_div_tax": "0", "stk_div": "0.3", "stk_bo_rate": "0.1", "stk_co_rate": "0.2"}], "B": []}, {},
        )
        self.assertEqual(Decimal(result.net_value), Decimal("1"))
        self.assertEqual(Decimal(result.members[0].theoretical_units), Decimal("0.05"))

    def test_combined_cash_bonus_then_new_configuration(self):
        """先处理原资产权益，再完整调仓，保持前日净值连续。"""
        first = calculate_day(plan(), quotes(a="10", b="20"), {"A": [], "B": []}, {})
        new_members = [{"assetCode": "A", "assetName": "甲", "weight": "0.8"}]
        event = {"cash_div_tax": "1", "stk_div": "0.5"}
        result = calculate_day(
            plan(new_members, first, config="C2", day="2026-12-18", prior="2026-12-17"),
            quotes(a="6.12", reference_a="6"), {"A": [event], "B": []}, {},
        )
        self.assertEqual(Decimal(result.previous_net_value), Decimal("1"))
        self.assertEqual(Decimal(result.net_value), Decimal("1.016"))
        self.assertEqual(Decimal(result.cash_value), Decimal("0.2"))
        self.assertEqual(len(result.evidence["appliedEvents"]), 1)

    def test_first_publication_has_no_prior_dividend_entitlement(self):
        """首日按除息参考买入完整配置，但不领取原资产分红。"""
        result = calculate_day(plan(), quotes(a="9", reference_a="9", b="20"),
                               {"A": [{"cash_div_tax": "1", "stk_div": "0"}], "B": []}, {})
        self.assertEqual(Decimal(result.net_value), Decimal("1"))
        self.assertEqual(Decimal(result.cash_value), Decimal("0.3"))
        self.assertEqual(result.evidence["appliedEvents"], [])

    def test_zero_weight_members_count_for_equal_reference(self):
        """加权只持A，B虽零权重仍影响等权参考。"""
        members = [
            {"assetCode": "A", "assetName": "甲", "weight": "1"},
            {"assetCode": "B", "assetName": "乙", "weight": "0"},
        ]
        result = calculate_day(plan(members), quotes(a="11", b="18"), {"A": [], "B": []}, {})
        self.assertEqual(Decimal(result.net_value), Decimal("1.1"))
        self.assertEqual(Decimal(result.equal_net_value), Decimal("1"))
        self.assertEqual(len(result.members), 2)

    def test_all_cash_equal_reference_not_applicable_then_resumes(self):
        """移除成员从生效日计，历史结果不被重写，等权基准跨空档延续。"""
        first = calculate_day(plan(), quotes(), {"A": [], "B": []}, {})
        empty = calculate_day(
            plan([], first, config="C2", day="2026-12-18", prior="2026-12-17"),
            quotes(previous_a="10.1", previous_b="20.1"), {"A": [], "B": []}, {},
        )
        self.assertFalse(empty.equal_observation)
        self.assertIsNone(empty.equal_return)
        self.assertEqual(empty.equal_net_value, first.equal_net_value)
        self.assertEqual(empty.net_value, first.net_value)
        self.assertEqual(len(first.members), 2)

    def test_index_own_series_and_full_allocation(self):
        """指数只使用自身点位，不处理成分股权益。"""
        p = plan([{"assetCode": "A", "assetName": "指数", "weight": "1"}], kind="INDEX")
        result = calculate_day(p, quotes(a="10.2"), {"A": []}, {})
        self.assertEqual(Decimal(result.net_value), Decimal("1.02"))
        with self.assertRaises(ValueError):
            calculate_day(plan(kind="INDEX"), quotes(), {"A": [], "B": []}, {})

    def test_missing_prices_reference_and_predecessor_corrections_rejected(self):
        """缺失、非有限数、错误参考价和更正前序都不能当零收益。"""
        for value in (None, True, "NaN", "Infinity", "-1", "0"):
            with self.subTest(value=value), self.assertRaises(ValueError):
                number(value, "price", positive=True)
        with self.assertRaisesRegex(ValueError, "reference mismatch"):
            calculate_day(plan(), quotes(reference_a="9"), {"A": [], "B": []}, {})
        first = calculate_day(plan(), quotes(), {"A": [], "B": []}, {})
        with self.assertRaisesRegex(ValueError, "predecessor price changed"):
            calculate_day(plan(previous=first, day="2026-12-18", prior="2026-12-17"),
                          quotes(), {"A": [], "B": []}, {})

    def test_event_identity_dedup_conflict_and_coverage(self):
        """相同实施记录不重复入账，同身份冲突拒绝；缺schema或截断不当无事件。"""
        event = dict(ts_code="A", end_date="20251231", ex_date="20261217", div_proc="实施",
                     cash_div_tax="1", stk_div="0", imp_ann_date="20261215")
        self.assertEqual(len(day_events(pd.DataFrame([event, event]), "A", plan().trade_date)), 1)
        with self.assertRaisesRegex(ValueError, "conflicting"):
            day_events(pd.DataFrame([event, {**event, "cash_div_tax": "2"}]), "A", plan().trade_date)
        with self.assertRaisesRegex(ValueError, "coverage"):
            day_events(pd.DataFrame(), "A", plan().trade_date)
        with self.assertRaisesRegex(ValueError, "coverage"):
            day_events(pd.DataFrame([event] * 2000), "A", plan().trade_date)

    def test_schema_sequence_extra_fields_and_repeat_determinism(self):
        """原计划重复执行一致，模型拒绝错序及未声明字段。"""
        p = plan()
        self.assertEqual(calculate_day(p, quotes(), {"A": [], "B": []}, {}).model_dump(),
                         calculate_day(p, quotes(), {"A": [], "B": []}, {}).model_dump())
        with self.assertRaises(ValidationError):
            plan(day="2026-12-16")
        with self.assertRaises(ValidationError):
            ValuationPlan(**{**p.model_dump(), "sql": "not allowed"})


class PortfolioOpeningReferenceTest(unittest.IsolatedAsyncioTestCase):
    """Opening uses prior closes and visible actions, never current-day prices or a saved close fact."""

    async def opening(self, previous=None, config="C1", events=None, missing=False, late_read=False):
        """Inject reader/provider only, retain production validation and Decimal calculation."""
        from app.schemas.analytics.dataset_rows import DatasetRowsQuery, DatasetRow
        from app.service.portfolio_valuation import PortfolioValuationService
        p = plan(previous=previous, config=config, day="2026-12-18", prior="2026-12-17")
        requested = []
        fields = ["full_symbol", "trade_date", "close", "pre_close"]
        reads = [DatasetRowsQuery(
            targetType="STOCK", datasetCode="DS_STOCK_DAILY_PRICE", storageType="MYSQL",
            dataSourceCode="fixture", schemaName="fixture", tableName="prices",
            targetCodeColumn="full_symbol", dataTimeColumn="trade_date", fieldCodes=fields,
            physicalColumns={field: field for field in fields}, assetCodes=[code],
            filters={"trade_date": "2026-12-17"}, pageNo=1, pageSize=2,
        ) for code in ("A", "B")]
        if late_read:
            reads.append(reads[0].model_copy(update={"filters": {"trade_date": "2026-12-18"}}))
        p = p.model_copy(update={"reads": reads})

        class Reader:
            async def query_rows(self, read):
                requested.append(read.filters["trade_date"])
                code = read.asset_codes[0]
                values = [] if missing else [dict(full_symbol=code, trade_date="2026-12-17", close="10" if code == "A" else "20", pre_close="10")]
                return [DatasetRow(fields=row) for row in values]

        class Provider:
            async def dividend(self, **kwargs):
                values = [row for row in (events or []) if row["ts_code"] == kwargs["ts_code"]]
                return pd.DataFrame(values, columns=["ts_code", "end_date", "ex_date", "div_proc", "cash_div_tax", "stk_div", "imp_ann_date"])

            async def suspend_d(self, **kwargs):
                return pd.DataFrame([])

        result = await PortfolioValuationService(Reader(), Provider()).evaluate(p, opening=True)
        self.assertEqual(set(requested), {"2026-12-17"})
        self.assertEqual(result.evidence["phase"], "OPEN_REFERENCE")
        return result

    async def test_initial_and_continued_reference_without_current_close(self):
        self.assertEqual(Decimal((await self.opening()).net_value), Decimal("1"))
        prior = calculate_day(plan(), quotes(a="10", b="20"), {"A": [], "B": []}, {})
        opened = await self.opening(previous=prior)
        self.assertEqual(opened.net_value, prior.net_value)
        self.assertEqual(Decimal(opened.members[0].current_weight), Decimal("0.5"))
        self.assertEqual(Decimal(opened.daily_return), Decimal("0"))

    async def test_visible_cash_bonus_before_allocation(self):
        prior = calculate_day(plan(), quotes(a="10", b="20"), {"A": [], "B": []}, {})
        event = dict(ts_code="A", end_date="20251231", ex_date="20261218", div_proc="实施",
                     cash_div_tax="1", stk_div="0.5", imp_ann_date="20261217")
        opened = await self.opening(previous=prior, events=[event])
        self.assertEqual(Decimal(opened.net_value), Decimal("1"))
        self.assertEqual(Decimal(opened.cash_value), Decimal("0.35"))
        self.assertEqual(Decimal(opened.members[0].end_value), Decimal("0.45"))
        self.assertEqual(Decimal(opened.members[0].theoretical_units), Decimal("0.075"))
        allocated = await self.opening(previous=prior, config="C2", events=[event])
        self.assertEqual(Decimal(allocated.cash_value), Decimal("0.3"))
        self.assertEqual(Decimal(allocated.members[0].end_value), Decimal("0.5"))

    async def test_same_day_future_and_missing_visibility_refuse(self):
        for announced in ("20261218", "20261219", None):
            event = dict(ts_code="A", end_date="20251231", ex_date="20261218", div_proc="实施",
                         cash_div_tax="1", stk_div="0", imp_ann_date=announced)
            with self.subTest(announced=announced), self.assertRaisesRegex(ValueError, "visibility"):
                await self.opening(events=[event])

    async def test_missing_prior_close_and_current_day_read_refuse(self):
        with self.assertRaisesRegex(ValueError, "expected one close"):
            await self.opening(missing=True)
        with self.assertRaisesRegex(ValueError, "unexpected/duplicate read"):
            await self.opening(late_read=True)


if __name__ == "__main__":
    unittest.main()
