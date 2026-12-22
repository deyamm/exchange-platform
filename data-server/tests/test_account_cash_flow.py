"""H G1现金流份额的独立已知输入测试。"""

import unittest
from datetime import datetime, timezone

from app.schemas.account_cash_flow import CashFlowPlan
from app.service.account_cash_flow import evaluate_cash_flow


class AccountCashFlowTest(unittest.TestCase):
    """验证纯现金初始、外部现金流和净值段断点。"""

    def plan(self, cash, shares, segment, direction, amount):
        """以显式时点构造版本化纯现金计划。"""
        return CashFlowPlan(
            schemaVersion=1,
            valuationKind="CASH_ONLY",
            businessTime=datetime(2026, 12, 22, 9, 30, tzinfo=timezone.utc),
            cashBefore=cash,
            sharesBefore=shares,
            segment=segment,
            direction=direction,
            amount=amount,
        )

    def test_initial_zero_and_positive_cash_segment(self):
        """零初始资金不生成段，正初始资金以净值1创建等额份额。"""
        empty = evaluate_cash_flow(
            self.plan("0.00", "0.000000000000000000", 0, "INITIAL", "0.00")
        )
        self.assertEqual(
            (empty.cash_after, empty.shares_after, empty.segment, empty.nav_before),
            ("0.00", "0.000000000000000000", 0, None),
        )
        started = evaluate_cash_flow(
            self.plan("0.00", "0.000000000000000000", 0, "INITIAL", "1000.00")
        )
        self.assertEqual(
            (
                started.cash_after,
                started.shares_after,
                started.segment,
                started.nav_before,
            ),
            ("1000.00", "1000.000000000000000000", 1, "1.000000000000000000"),
        )

    def test_external_flows_do_not_change_unit_nav(self):
        """入金/出金按现金流前净值加减份额。"""
        deposit = evaluate_cash_flow(
            self.plan("1000.00", "1000.000000000000000000", 1, "DEPOSIT", "200.00")
        )
        self.assertEqual(
            (deposit.cash_after, deposit.shares_after, deposit.nav_before),
            ("1200.00", "1200.000000000000000000", "1.000000000000000000"),
        )
        withdrawal = evaluate_cash_flow(
            self.plan("1200.00", "1200.000000000000000000", 1, "WITHDRAW", "300.00")
        )
        self.assertEqual(
            (withdrawal.cash_after, withdrawal.shares_after),
            ("900.00", "900.000000000000000000"),
        )

    def test_full_withdrawal_breaks_segment_then_redeposit_starts_new_one(self):
        """份额/资产分母归零后不跨段连接收益。"""
        ended = evaluate_cash_flow(
            self.plan("100.00", "100.000000000000000000", 1, "WITHDRAW", "100.00")
        )
        self.assertTrue(ended.segment_ended)
        self.assertEqual(
            (ended.cash_after, ended.shares_after), ("0.00", "0.000000000000000000")
        )
        restarted = evaluate_cash_flow(
            self.plan("0.00", "0.000000000000000000", 1, "DEPOSIT", "50.00")
        )
        self.assertEqual(
            (restarted.segment, restarted.shares_after, restarted.nav_before),
            (2, "50.000000000000000000", "1.000000000000000000"),
        )

    def test_rejects_insufficient_cash_and_excess_precision(self):
        """服务不接受负现金或账务超精度。"""
        with self.assertRaises(ValueError):
            evaluate_cash_flow(
                self.plan("5.00", "5.000000000000000000", 1, "WITHDRAW", "5.01")
            )
        with self.assertRaises(ValueError):
            evaluate_cash_flow(
                self.plan("5.001", "5.000000000000000000", 1, "DEPOSIT", "1.00")
            )
        with self.assertRaises(ValueError):
            evaluate_cash_flow(
                self.plan("5.00", "5.000000000000000000", 1, "DEPOSIT", "Infinity")
            )


if __name__ == "__main__":
    unittest.main()
