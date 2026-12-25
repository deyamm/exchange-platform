"""H证券账务的确定性 Decimal 计算；数据读取和事务由边界服务负责。"""

import re
from decimal import Decimal, ROUND_HALF_EVEN, localcontext

from app.schemas.account_calculation import (
    CorporateActionPlan,
    CorporateActionResult,
    TradePlan,
    TradeResult,
)


MONEY = re.compile(r"(?:0|[1-9][0-9]{0,15})(?:\.[0-9]{1,2})?\Z")
QUANTITY = re.compile(r"[1-9][0-9]{0,11}\Z")
DECIMAL = re.compile(r"(?:0|[1-9][0-9]{0,19})(?:\.[0-9]{1,18})?\Z")
QUANTUM = Decimal("0.000000000000000001")
ZERO = Decimal("0")
ONE = Decimal("1")


def _money(value: str, field: str, *, positive: bool = False) -> Decimal:
    """严格限制CNY字段精度及有限非负值。"""
    if not MONEY.fullmatch(value):
        raise ValueError(f"invalid {field} precision")
    number = Decimal(value)
    if positive and number <= ZERO:
        raise ValueError(f"{field} must be positive")
    return number


def _quantity(value: str, field: str) -> Decimal:
    """现阶段按正整股核算；不施加未在任务中批准的市场手数/T+1限制。"""
    if not QUANTITY.fullmatch(value):
        raise ValueError(f"invalid {field}")
    return Decimal(value)


def _decimal(value: str, field: str) -> Decimal:
    """持仓可因送转产生小数，每股成本按18位精度滚存。"""
    if not DECIMAL.fullmatch(value):
        raise ValueError(f"invalid {field}")
    return Decimal(value)


def _text(value: Decimal) -> str:
    """统一以18位小数保存数量和每股成本。"""
    return format(value.quantize(QUANTUM, rounding=ROUND_HALF_EVEN), ".18f")


def _cash(value: Decimal) -> str:
    """统一以分保存人民币金额。"""
    return format(value.quantize(Decimal("0.01"), rounding=ROUND_HALF_EVEN), ".2f")


def evaluate_trade(plan: TradePlan) -> TradeResult:
    """计算全量买卖成交、移动平均成本、费用和已实现盈亏。"""
    quantity = _decimal(plan.quantity, "quantity")
    if quantity <= ZERO or plan.side == "BUY" and quantity != quantity.to_integral_value():
        raise ValueError("invalid quantity")
    price = _decimal(plan.price, "price")
    if price <= ZERO:
        raise ValueError("price must be positive")
    fee = _money(plan.fee, "fee")
    cash = _money(plan.cash_before, "cash")
    position = _decimal(plan.position_before, "position")
    available = _money(plan.available_before, "available")
    average_cost = _decimal(plan.average_cost_before, "average cost")
    with localcontext() as context:
        context.prec = 60
        context.rounding = ROUND_HALF_EVEN
        gross = Decimal(_cash(price * quantity))
        if plan.side == "BUY":
            total = gross + fee
            if total > available:
                raise ValueError("insufficient available cash")
            after = position + quantity
            average_after = (position * average_cost + total) / after
            delta = -total
            realized = ZERO
        else:
            if quantity > position:
                raise ValueError("insufficient shares")
            proceeds = gross - fee
            if proceeds < ZERO:
                raise ValueError("fee exceeds proceeds")
            after = position - quantity
            average_after = ZERO if after == ZERO else average_cost
            delta = proceeds
            realized = proceeds - quantity * average_cost
        cash_after = cash + delta
        if cash_after < ZERO:
            raise ValueError("negative cash")
        return TradeResult(
            gross_amount=_cash(gross),
            cash_delta=_cash(delta),
            position_after=_text(after),
            average_cost_after=_text(average_after),
            realized_pnl=_cash(realized),
        )


def apply_corporate_action(plan: CorporateActionPlan) -> CorporateActionResult:
    """应用现金分红与送转；独立拆股不属于本契约。"""
    position = _decimal(plan.position_before, "position")
    cost = _decimal(plan.average_cost_before, "average cost")
    close = _decimal(plan.previous_close, "previous close")
    dividend = _decimal(plan.cash_dividend_per_share, "cash dividend")
    bonus = _decimal(plan.stock_dividend_per_share, "stock dividend")
    with localcontext() as context:
        context.prec = 60
        context.rounding = ROUND_HALF_EVEN
        if dividend >= close:
            raise ValueError("nonpositive ex-right reference price")
        ratio = ONE + bonus
        cash_credit = position * dividend
        after = position * ratio
        average_after = cost / ratio if after > ZERO else ZERO
        reference = (close - dividend) / ratio
        return CorporateActionResult(
            cash_credit=_cash(cash_credit),
            position_after=_text(after),
            average_cost_after=_text(average_after),
            reference_price=_text(reference),
        )


def evaluate_rebalance(plan):
    """Sell first; integer buys use confirmed-proceeds budget and preserve any unsellable remainder."""
    from decimal import ROUND_FLOOR
    from app.schemas.account_calculation import RebalanceLine, RebalanceResult

    codes = set(plan.quantities) | set(plan.weights)
    if set(plan.prices) != codes or any(not re.fullmatch(r"[0-9]{6}\.(SH|SZ)", code) for code in codes):
        raise ValueError("incomplete stock price identities")
    cash = _money(plan.cash, "cash")
    fee = _money(plan.fee, "fee")
    with localcontext() as context:
        context.prec = 80
        quantities = {code: _decimal(plan.quantities.get(code, "0"), "quantity") for code in codes}
        weights = {code: _decimal(plan.weights.get(code, "0"), "weight") for code in codes}
        prices = {code: _decimal(plan.prices[code], "price") for code in codes}
        if sum(weights.values(), ZERO) > ONE or any(p <= ZERO for p in prices.values()):
            raise ValueError("invalid weight sum or price")
        assets = cash + sum((Decimal(_cash(quantities[c] * prices[c])) for c in codes), ZERO)
        targets = {c: (assets * weights[c] / prices[c]).to_integral_value(rounding=ROUND_FLOOR) for c in codes}
        lines = []
        for side in ("SELL", "BUY"):
            for code in sorted(codes):
                delta = targets[code] - quantities[code]
                if side == "SELL" and delta < ZERO:
                    quantity = -delta
                    proceeds = Decimal(_cash(quantity * prices[code])) - fee
                    if proceeds < ZERO:
                        raise ValueError("sale fee exceeds proceeds")
                    cash += proceeds
                elif side == "BUY" and delta > ZERO:
                    requested = delta.to_integral_value(rounding=ROUND_FLOOR)
                    affordable = max(ZERO, ((cash - fee) / prices[code]).to_integral_value(rounding=ROUND_FLOOR))
                    quantity = min(requested, affordable)
                    # Rounded settlement, rather than unrounded notional, must fit real cash.
                    while quantity > ZERO and Decimal(_cash(quantity * prices[code])) + fee > cash:
                        quantity -= ONE
                    if quantity > ZERO:
                        cash -= Decimal(_cash(quantity * prices[code])) + fee
                else:
                    continue
                reason = "TARGET_ROUNDING" if side == "SELL" or quantity == delta else "CASH_OR_FEE_LIMIT"
                lines.append(RebalanceLine(asset_code=code, side=side, quantity=_text(quantity),
                    target_quantity=_text(targets[code]), target_weight=_text(weights[code]), reason=reason))
        return RebalanceResult(total_assets=_cash(assets), cash_after=_cash(cash), lines=lines)
