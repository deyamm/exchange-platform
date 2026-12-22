"""账户现金流份额纯计算，不访问账户库、供应商或当前时钟。"""

import re
from decimal import Decimal, ROUND_HALF_EVEN, localcontext

from app.schemas.account_cash_flow import CashFlowPlan, CashFlowResult


MONEY = re.compile(r"(?:0|[1-9][0-9]{0,15})(?:\.[0-9]{1,2})?\Z")
SHARES = re.compile(r"(?:0|[1-9][0-9]{0,19})(?:\.[0-9]{1,18})?\Z")
MAX_CASH = Decimal("9999999999999999.99")
QUANTUM = Decimal("0.000000000000000001")


def evaluate_cash_flow(plan: CashFlowPlan) -> CashFlowResult:
    """按事件前资产/份额定价；现金0和份额0为有效段断点。"""
    if not MONEY.fullmatch(plan.cash_before) or not MONEY.fullmatch(plan.amount):
        raise ValueError("invalid money precision")
    if not SHARES.fullmatch(plan.shares_before):
        raise ValueError("invalid shares precision")
    with localcontext() as context:
        context.prec = 60
        context.rounding = ROUND_HALF_EVEN
        cash = Decimal(plan.cash_before)
        securities = Decimal(plan.securities_value)
        shares = Decimal(plan.shares_before)
        amount = Decimal(plan.amount)
        if not MONEY.fullmatch(plan.securities_value) or securities < 0:
            raise ValueError("invalid securities valuation")
        if plan.valuation_kind == "CASH_ONLY" and securities != 0:
            raise ValueError("cash-only valuation has securities")
        assets = cash + securities
        if plan.direction == "INITIAL" and (
            cash != 0 or shares != 0 or plan.segment != 0
        ):
            raise ValueError("initial state must be empty")
        if plan.direction != "INITIAL" and amount <= 0:
            raise ValueError("cash flow must be positive")
        if (assets == 0) != (shares == 0) or (shares > 0 and plan.segment <= 0):
            raise ValueError("cash-only valuation is inconsistent")
        signed = -amount if plan.direction == "WITHDRAW" else amount
        after = cash + signed
        if after < 0 or after > MAX_CASH:
            raise ValueError("cash outside supported range")
        assets_after = assets + signed
        if assets_after < 0:
            raise ValueError("negative total assets")
        segment = plan.segment
        nav = assets / shares if shares > 0 else None
        if nav is None:
            if signed < 0:
                raise ValueError("no active valuation segment")
            after_shares = after
            if after > 0:
                segment += 1
                nav = Decimal(1)
        else:
            after_shares = shares + signed / nav
            if assets_after == 0:
                after_shares = Decimal(0)
        if after_shares < 0 or after_shares >= Decimal("1e20"):
            raise ValueError("shares outside supported range")
        rounded = after_shares.quantize(QUANTUM)
        if assets_after > 0 and rounded <= 0:
            raise ValueError("positive assets require positive shares")
        return CashFlowResult(
            business_time=plan.business_time,
            cash_after=format(after, ".2f"),
            shares_after=format(rounded, ".18f"),
            nav_before=(
                format(nav.quantize(QUANTUM), ".18f") if nav is not None else None
            ),
            segment=segment,
            segment_ended=assets_after == 0 and plan.segment > 0,
        )
