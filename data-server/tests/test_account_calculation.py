"""H成交与公司行为计算已知答案测试。"""

import unittest
from datetime import date
from decimal import Decimal

from app.schemas.account_calculation import CorporateActionPlan, TradePlan
from app.service.account_calculation import apply_corporate_action, evaluate_trade


class AccountCalculationTest(unittest.TestCase):
    """验证全量成交、费用、移动平均和权益价值守恒。"""

    def test_buy_uses_average_cost_and_fee(self):
        result = evaluate_trade(TradePlan(
            schemaVersion=1, side="BUY", quantity="10", price="10.00", fee="1.00",
            cashBefore="200.00", positionBefore="10", availableBefore="200.00",
            averageCostBefore="8.00",
        ))
        self.assertEqual(result.cash_delta, "-101.00")
        self.assertEqual(result.position_after, "20.000000000000000000")
        self.assertEqual(result.average_cost_after, "9.050000000000000000")

    def test_sell_records_realized_profit_and_rejects_oversell(self):
        result = evaluate_trade(TradePlan(
            schemaVersion=1, side="SELL", quantity="5", price="12.00", fee="1.00",
            cashBefore="100.00", positionBefore="10", availableBefore="100.00",
            averageCostBefore="8.00",
        ))
        self.assertEqual(result.cash_delta, "59.00")
        self.assertEqual(result.position_after, "5.000000000000000000")
        self.assertEqual(result.realized_pnl, "19.00")
        with self.assertRaisesRegex(ValueError, "insufficient shares"):
            evaluate_trade(TradePlan(
                schemaVersion=1, side="SELL", quantity="11", price="12.00", fee="0.00",
                cashBefore="100.00", positionBefore="10", availableBefore="100.00",
                averageCostBefore="8.00",
            ))

    def test_buy_rejects_insufficient_funds_and_bad_precision(self):
        values = dict(schemaVersion=1, side="BUY", quantity="10", price="10.00", fee="0.00",
                      cashBefore="99.00", positionBefore="0", availableBefore="99.00",
                      averageCostBefore="0.00")
        with self.assertRaisesRegex(ValueError, "insufficient available cash"):
            evaluate_trade(TradePlan(**values))
        with self.assertRaises(ValueError):
            evaluate_trade(TradePlan(**{**values, "quantity": "1.5"}))

    def test_dividend_and_bonus_preserve_ex_right_value(self):
        result = apply_corporate_action(CorporateActionPlan(
            schemaVersion=1, exDate=date(2026, 12, 22), positionBefore="10",
            averageCostBefore="8.00", previousClose="10.00",
            cashDividendPerShare="1.00", stockDividendPerShare="0.50",
        ))
        self.assertEqual(result.cash_credit, "10.00")
        self.assertEqual(result.position_after, "15.000000000000000000")
        self.assertEqual(result.average_cost_after, "5.333333333333333333")
        self.assertEqual(result.reference_price, "6.000000000000000000")
        self.assertEqual(Decimal(result.cash_credit) + Decimal(result.position_after) * Decimal(result.reference_price), Decimal("100.00"))

    def test_rejects_nonpositive_reference_price(self):
        with self.assertRaisesRegex(ValueError, "nonpositive ex-right"):
            apply_corporate_action(CorporateActionPlan(
                schemaVersion=1, exDate=date(2026, 12, 22), positionBefore="10",
                averageCostBefore="8.00", previousClose="1.00",
                cashDividendPerShare="1.00", stockDividendPerShare="0.00",
            ))


if __name__ == "__main__":
    unittest.main()


class RebalanceTest(unittest.TestCase):
    def plan(self, **changes):
        from app.schemas.account_calculation import RebalancePlan
        values = dict(schemaVersion=1, cash="200.00", fee="0.00", quantities={"000001.SZ": "40", "000002.SZ": "40"},
                      weights={"000001.SZ": "0.4", "000002.SZ": "0.4"}, prices={"000001.SZ": "20", "000002.SZ": "10"})
        values.update(changes)
        return RebalancePlan(**values)

    def test_sell_before_buy_and_exact_cash(self):
        from app.service.account_calculation import evaluate_rebalance
        result = evaluate_rebalance(self.plan())
        self.assertEqual([line.side for line in result.lines], ["SELL", "BUY"])
        self.assertEqual([line.quantity for line in result.lines], ["12.000000000000000000", "16.000000000000000000"])
        self.assertEqual(result.total_assets, "1400.00")
        self.assertEqual(result.cash_after, "280.00")

    def test_cash_and_fee_limit_zero_quantity_are_explicit(self):
        from app.service.account_calculation import evaluate_rebalance
        result = evaluate_rebalance(self.plan(cash="10.00", fee="1.00", quantities={}, weights={"000001.SZ": "1"}, prices={"000001.SZ": "10"}))
        self.assertEqual(result.lines[0].quantity, "0.000000000000000000")
        self.assertEqual(result.lines[0].reason, "CASH_OR_FEE_LIMIT")
        self.assertEqual(result.cash_after, "10.00")

    def test_all_cash_liquidates_fractional_bonus(self):
        from app.service.account_calculation import evaluate_rebalance
        result = evaluate_rebalance(self.plan(cash="0.00", quantities={"000001.SZ": "10.5"}, weights={}, prices={"000001.SZ": "10"}))
        self.assertEqual(result.lines[0].quantity, "10.500000000000000000")
        self.assertEqual(result.cash_after, "105.00")

    def test_price_identity_missing_or_invalid_is_not_zero_assets(self):
        from app.service.account_calculation import evaluate_rebalance
        for changes in (dict(prices={}), dict(prices={"000001.SZ": "0", "000002.SZ": "10"}),
                        dict(weights={"000001.SZ": "1", "000002.SZ": "1"}), dict(cash="NaN")):
            with self.subTest(changes=changes), self.assertRaises(ValueError):
                evaluate_rebalance(self.plan(**changes))

    def test_rounding_respects_settlement_not_unrounded_notional(self):
        from app.service.account_calculation import evaluate_rebalance
        result = evaluate_rebalance(self.plan(cash="0.01", quantities={}, weights={"000001.SZ": "1"}, prices={"000001.SZ": "0.006"}))
        self.assertEqual(result.cash_after, "0.00")
        self.assertEqual(result.lines[0].quantity, "1.000000000000000000")
