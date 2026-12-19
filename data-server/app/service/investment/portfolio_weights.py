"""Pure five-mode allocation and hard constraints, using exact decimal ratios.

No database, clock, market reader, application startup or P/S/H state is read.
Finite output uses 18 decimal places; exact fractions remain in the evidence.
"""

from collections import defaultdict
from fractions import Fraction

from pydantic import ValidationError

from app.schemas.portfolio_weights import (
    IndustryWeight, RuleCheck, TargetWeight, WeightRequest, WeightResult,
)

SCALE = 10 ** 18


def _decimal_text(value: Fraction) -> str:
    """Format an exactly representable 18-place fraction without global context."""
    ticks = value * SCALE
    if ticks.denominator != 1:
        raise ValueError("value is not representable at output precision")
    whole, fractional = divmod(ticks.numerator, SCALE)
    return f"{whole}.{fractional:018d}"


def _check(checks: list[RuleCheck], rule: str, subject: str, passed: bool,
           actual: object, expected: object) -> None:
    checks.append(RuleCheck(rule=rule, subject=subject, passed=passed,
                            actual=str(actual), expected=str(expected)))


def _has_failures(checks: list[RuleCheck]) -> bool:
    return any(not check.passed for check in checks)


def _validate_input(request: WeightRequest) -> list[RuleCheck]:
    """Validate complete identities, configuration structure and allocation basis."""
    checks: list[RuleCheck] = []
    c = request.constraints
    for label, band in (("stock", c.stock), ("cash", c.cash)):
        _check(checks, "BAND", label, band.min <= band.target <= band.max,
               f"{band.min}/{band.target}/{band.max}", "min <= target <= max")
    _check(checks, "ASSET_TYPES", "constraints", len(set(c.asset_types)) == len(c.asset_types),
           c.asset_types, "unique asset types")
    _check(checks, "TARGET_SUM", "constraints",
           Fraction(c.stock.target) + Fraction(c.cash.target) == 1,
           f"{c.stock.target}+{c.cash.target}", "1")
    _check(checks, "CASH_CONFIG", "constraints", c.cash.target >= c.min_cash_weight,
           c.cash.target, f">= {c.min_cash_weight}")
    _check(checks, "COUNT_CONFIG", "constraints", c.min_holdings <= c.max_holdings,
           f"{c.min_holdings}/{c.max_holdings}", "minHoldings <= maxHoldings")
    allowed = [stock.code for stock in request.allowed_scope]
    selected = [stock.code for stock in request.selected]
    _check(checks, "DUPLICATE_SCOPE", "allowedScope", len(allowed) == len(set(allowed)),
           len(allowed), "unique STOCK/code identities")
    _check(checks, "DUPLICATE_SELECTION", "selected", len(selected) == len(set(selected)),
           len(selected), "unique STOCK/code identities")
    _check(checks, "SCOPE_CONFIG", "constraints", c.stock.max == 0 or bool(allowed),
           len(allowed), "nonempty allowedScope when stock.max > 0")
    for asset, band in (("STOCK", c.stock), ("CASH", c.cash)):
        if asset not in c.asset_types:
            _check(checks, "DISALLOWED_ASSET_CONFIG", asset, band.max == 0, band.max, "0")
    if "STOCK" not in c.asset_types:
        _check(checks, "CASH_ONLY_CONFIG", "constraints",
               not allowed and not selected and c.min_holdings == c.max_holdings == 0,
               f"{len(allowed)}/{len(selected)}/{c.min_holdings}/{c.max_holdings}",
               "empty stock scope/selection and zero holding limits")
    allowed_set = set(allowed)
    for stock in sorted(request.selected, key=lambda item: item.code):
        _check(checks, "ALLOWED_SCOPE", stock.code, stock.code in allowed_set,
               stock.code, "member of allowedScope after exclusions")
        _check(checks, "BASIS_MODE", stock.code,
               (stock.basis is None) if request.mode == "EQUAL" else (stock.basis is not None),
               stock.basis, "absent for EQUAL; explicit nonnegative basis for other modes")
    if not selected:
        _check(checks, "EMPTY_SELECTION", "selected", request.exposure == 0,
               request.exposure, "empty selection requires zero exposure")
    elif request.mode != "EQUAL":
        total = sum((Fraction(stock.basis) for stock in request.selected if stock.basis is not None), Fraction())
        _check(checks, "BASIS_TOTAL", "selected", total > 0, total, "> 0")
    return checks


def _hard_constraints(request: WeightRequest, weights: list[Fraction],
                      stage: str) -> list[RuleCheck]:
    checks: list[RuleCheck] = []
    c = request.constraints
    total = sum(weights, Fraction())
    cash = 1 - total
    _check(checks, "EXPOSURE", stage, total == Fraction(request.exposure), total, request.exposure)
    _check(checks, "TOTAL_FUNDS", stage, 0 <= total <= 1, total, "0 <= stock <= 1")
    _check(checks, "STOCK_BAND", stage, Fraction(c.stock.min) <= total <= Fraction(c.stock.max),
           total, f"[{c.stock.min},{c.stock.max}]")
    _check(checks, "CASH_BAND", stage, Fraction(c.cash.min) <= cash <= Fraction(c.cash.max),
           cash, f"[{c.cash.min},{c.cash.max}]")
    _check(checks, "MIN_CASH", stage, cash >= Fraction(c.min_cash_weight), cash, f">= {c.min_cash_weight}")
    count = sum(weight > 0 for weight in weights)
    _check(checks, "HOLDING_COUNT", stage, c.min_holdings <= count <= c.max_holdings,
           count, f"[{c.min_holdings},{c.max_holdings}] (positive stock weights only)")
    industries: dict[str, Fraction] = defaultdict(Fraction)
    for stock, weight in zip(request.selected, weights):
        _check(checks, "SINGLE_WEIGHT", f"{stage}:{stock.code}",
               0 <= weight <= Fraction(c.max_single_weight), weight, f"[0,{c.max_single_weight}]")
        if weight > 0:
            _check(checks, "INDUSTRY_REQUIRED", f"{stage}:{stock.code}", stock.industry is not None,
                   stock.industry.code if stock.industry else "missing", "actual SW/1 industry")
            if stock.industry is not None:
                industries[stock.industry.code] += weight
    for code, weight in sorted(industries.items()):
        _check(checks, "INDUSTRY_WEIGHT", f"{stage}:{code}", weight <= Fraction(c.max_industry_weight),
               weight, f"<= {c.max_industry_weight}")
    return checks


def _quantize(weights: list[Fraction], exposure: Fraction) -> list[Fraction]:
    """Largest remainder, ties resolved by the already sorted stock identity.

    This only represents the formula at 18 places; it never reallocates to fit
    limits. Both the exact formula and this representation must pass constraints.
    """
    scaled = [weight * SCALE for weight in weights]
    ticks = [value.numerator // value.denominator for value in scaled]
    remaining = int(exposure * SCALE) - sum(ticks)
    order = sorted(range(len(weights)), key=lambda i: (-(scaled[i] - ticks[i]), i))
    for index in order[:remaining]:
        ticks[index] += 1
    return [Fraction(value, SCALE) for value in ticks]


def calculate_weights(payload: dict | WeightRequest) -> WeightResult:
    """Return complete theoretical weights and evidence, or explicit failure.

    Only SUCCESS may be consumed as a valid calculation. No result confirms a
    business target. Malformed input has no input snapshot/partial allocation;
    constraint failures retain the canonical input and computable target values.
    """
    try:
        # Revalidate models too: model_construct/model_copy must not bypass rules.
        raw = payload.model_dump(by_alias=True, warnings=False) if isinstance(payload, WeightRequest) else payload
        request = WeightRequest.model_validate(raw)
    except ValidationError as exc:
        checks = tuple(RuleCheck(rule="INPUT_SCHEMA", subject=".".join(map(str, error["loc"])),
                                 passed=False, actual=error["type"], expected=error["msg"])
                       for error in exc.errors(include_input=False, include_url=False))
        return WeightResult(status="INVALID_INPUT", input=None, checks=checks)
    # Canonical ordering makes equal remainders and failure evidence deterministic.
    request = request.model_copy(update={
        "selected": tuple(sorted(request.selected, key=lambda item: item.code)),
        "allowed_scope": tuple(sorted(request.allowed_scope, key=lambda item: item.code)),
    })
    checks = _validate_input(request)
    if _has_failures(checks):
        return WeightResult(status="INVALID_INPUT", input=request, checks=tuple(checks))
    basis = [Fraction(1) if request.mode == "EQUAL" else Fraction(stock.basis)
             for stock in request.selected]
    total_basis = sum(basis, Fraction())
    exact = basis if request.mode == "ABSOLUTE" else [
        Fraction(request.exposure) * value / total_basis for value in basis
    ]
    checks.extend(_hard_constraints(request, exact, "exact"))
    if _has_failures(checks):
        # Exact fractions are still returned; finite decimals need not exist.
        targets = tuple(TargetWeight(code=stock.code, weight=None, exact_numerator=str(weight.numerator),
                                     exact_denominator=str(weight.denominator), basis=str(stock.basis)
                                     if stock.basis is not None else "1", industry=stock.industry)
                        for stock, weight in zip(request.selected, exact))
        total = sum(exact, Fraction())
        return WeightResult(status="CONSTRAINT_FAILED", input=request, targets=targets,
                            exact_stock_weight=str(total), exact_cash_weight=str(1 - total), checks=tuple(checks))
    rounded = _quantize(exact, Fraction(request.exposure))
    for stock, before, after in zip(request.selected, exact, rounded):
        _check(checks, "PRECISION_POSITIVE", stock.code, not (before > 0 and after == 0),
               f"{before} -> {after}", "positive weight remains positive at 18 places")
    checks.extend(_hard_constraints(request, rounded, "output"))
    targets = tuple(TargetWeight(code=stock.code, weight=_decimal_text(weight),
                                 exact_numerator=str(original.numerator), exact_denominator=str(original.denominator),
                                 basis=str(stock.basis) if stock.basis is not None else "1", industry=stock.industry)
                    for stock, original, weight in zip(request.selected, exact, rounded))
    industries = {}
    for stock, weight in zip(request.selected, rounded):
        if weight > 0 and stock.industry is not None:
            identity, total = industries.get(stock.industry.code, (stock.industry, Fraction()))
            industries[stock.industry.code] = identity, total + weight
    return WeightResult(
        status="PRECISION_FAILED" if _has_failures(checks) else "SUCCESS", input=request,
        targets=targets, stock_weight=_decimal_text(Fraction(request.exposure)),
        cash_weight=_decimal_text(1 - Fraction(request.exposure)),
        exact_stock_weight=str(sum(exact, Fraction())), exact_cash_weight=str(1 - sum(exact, Fraction())),
        industry_weights=tuple(IndustryWeight(industry=identity, weight=_decimal_text(total))
                               for _, (identity, total) in sorted(industries.items())),
        checks=tuple(checks),
    )
