"""Fixed trusted algorithms for S-05. No I/O, clock, code loading or business writes.

The complete source of this module is retained in each executable artifact. The
runner compares those bytes with this deployed module before calling functions.
Changing a rule therefore requires new implementation/template versions.
"""

from decimal import Decimal, localcontext, ROUND_DOWN

from app.service.analytics.expression_evaluator import compare, logic, number

QUANTUM = Decimal("0.000000000000000001")


class NoDecision(ValueError):
    """Unknown inputs or conflicting strategy rules cannot become a target."""


def decimal(value):
    """S weights are exact text with at most 18 fractional digits, never floats."""
    if not isinstance(value, str) or len(value) > 128:
        raise ValueError("decimal text required")
    parsed = number(value)
    if parsed.as_tuple().exponent < -18:
        raise ValueError("weight precision exceeds 18 fractional digits")
    return parsed


def text(value):
    """Serialize weights without exponent notation or binary conversion."""
    return format(value, "f")


def condition(items, code, metrics, empty="TRUE"):
    """Use A's three-valued comparisons and AND-before-OR semantics."""
    if not items:
        return empty
    run, runs = "TRUE", []
    for index, item in enumerate(items):
        value = metrics.get(code, {}).get(item["metric-code"])
        left = {"status": "MISSING" if value is None else "VALID", "value": value}
        right = {"status": "VALID", "value": item["threshold"]}
        truth = compare(left, right, {"GE": "GTE", "LE": "LTE"}.get(
            item["operator"], item["operator"]))
        if index and item["connector"] == "OR":
            runs.append(run)
            run = "TRUE"
        run = logic(run, truth, "AND")
    result = "FALSE"
    for run in [*runs, run]:
        result = logic(result, run, "OR")
    return result


def certain(truth):
    """An unknown stage must not silently narrow the universe or trigger trades."""
    if truth == "UNKNOWN":
        raise NoDecision("UNKNOWN_CONDITION")
    return truth == "TRUE"


def validate_weights(weights, universe):
    """Platform rules only; full implementations receive no stage constraints."""
    if not isinstance(weights, dict) or len(weights) > 10000:
        raise ValueError("invalid target weights")
    total = Decimal(0)
    for code, weight in weights.items():
        if code not in universe:
            raise ValueError("unknown or non-stock output identity:" + code)
        value = decimal(weight)
        if value < 0 or value > 1:
            raise ValueError("weight outside [0,1]")
        total += value
    if total > 1:
        raise ValueError("security weights exceed one")
    return total


def allocate(codes, exposure, method, metrics, basis=None, fixed=None):
    """Relative allocation conserves exposure; final target receives the tail."""
    exposure = decimal(exposure)
    if method == "FIXED":
        weights = {row["target-code"]: row["weight"] for row in fixed}
        if len(weights) != len(fixed) or set(weights) - set(codes):
            raise NoDecision("FIXED_TARGET_NOT_ELIGIBLE")
        if sum((decimal(w) for w in weights.values()), Decimal(0)) > exposure:
            raise NoDecision("FIXED_EXPOSURE_CONFLICT")
        return weights
    if not codes:
        if exposure == 0:
            return {}
        raise NoDecision("NO_ELIGIBLE_TARGETS")
    values = [Decimal(1) if method == "EQUAL" else metrics.get(code, {}).get(basis)
              for code in codes]
    if any(value is None for value in values):
        raise NoDecision("MISSING_ALLOCATION_BASIS")
    values = [number(value) for value in values]
    if any(value < 0 for value in values) or sum(values) <= 0:
        raise NoDecision("INVALID_ALLOCATION_BASIS")
    total, used, result = sum(values), Decimal(0), {}
    for index, (code, value) in enumerate(zip(codes, values)):
        weight = (exposure - used if index == len(codes) - 1 else
                  (exposure * value / total).quantize(QUANTUM, rounding=ROUND_DOWN))
        used += weight
        result[code] = text(weight)
    return result


def exit_targets(values, state, metrics):
    """Exit eligibility is based on actual holdings, never previous target weights."""
    exited = set()
    for code, holding in state["holdings"].items():
        if certain(condition(values["exit-conditions"], code, metrics, "FALSE")) or (
                holding["holdingDays"] >= values["max-hold-days"]):
            exited.add(code)
    return exited


def stage_constraints(weights, risk):
    """Do not auto-relax hard limits or implicitly normalize a conflict."""
    amounts = [decimal(w) for w in weights.values() if decimal(w) > 0]
    exposure = sum(amounts, Decimal(0))
    if (exposure < decimal(risk["min-exposure"])
            or exposure > decimal(risk["max-exposure"])
            or 1 - exposure < decimal(risk["min-cash-weight"])
            or len(amounts) > risk["max-targets"]
            or any(w > decimal(risk["max-target-weight"]) for w in amounts)):
        raise NoDecision("STAGE_HARD_CONSTRAINT_CONFLICT")


def stages(values, event, risk_due, universe, metrics, state):
    """Risk first; ordinary stages cannot buy back an exit in the same event."""
    selection, timing, position, risk = (values[key] for key in (
        "SELECTION", "TIMING", "POSITION", "EXIT_RISK"))
    current = {code: row["weight"] for code, row in state["holdings"].items()}
    exited = exit_targets(risk, state, metrics) if risk_due else set()
    evidence = {"EXIT_RISK": {"due": risk_due, "exited": sorted(exited)}}
    if event == "EXIT_RISK":
        weights = {code: weight for code, weight in current.items() if code not in exited}
        stage_constraints(weights, risk)
        return weights, evidence
    if decimal(position["target-exposure"]) == 0:
        stage_constraints({}, risk)
        return {}, dict(evidence, POSITION={"explicitZeroExposure": True})
    eligible = []
    for code, asset in sorted(universe.items()):
        if (asset["exchangeCode"] not in selection["markets"]
                or selection["universe"] and code not in selection["universe"]
                or code in selection["excluded-targets"] or code in exited):
            continue
        if not selection["include-suspended"]:
            if asset.get("suspended") is None:
                raise NoDecision("SUSPENSION_COVERAGE_MISSING:" + code)
            if asset["suspended"]:
                continue
        if (certain(condition(selection["admission-conditions"], code, metrics))
                and not certain(condition(selection["exclusion-conditions"], code, metrics, "FALSE"))
                and certain(condition(selection["filter-conditions"], code, metrics))):
            eligible.append(code)
    ranking = selection.get("ranking")
    if ranking:
        basis = ranking["metric-code"]
        if any(metrics.get(code, {}).get(basis) is None for code in eligible):
            raise NoDecision("MISSING_RANKING_INPUT")
        # Secondary identity order stays ascending for both directions.
        eligible.sort(key=lambda code: ((-1 if ranking["direction"] == "DESC" else 1)
                                       * number(metrics[code][basis]), code))
    candidates = eligible[:selection["max-candidates"]]
    evidence["SELECTION"] = {"eligibleCount": len(eligible), "candidates": candidates,
                             "explicitLimit": selection["max-candidates"]}
    allowed = []
    for code in candidates:
        reference = timing.get("market-reference", {}).get("target-code", code)
        if (certain(condition(timing["market-conditions"], reference, metrics))
                and certain(condition(timing["target-conditions"], code, metrics))):
            allowed.append(code)
    evidence["TIMING"] = {"entryAllowed": allowed, "lookbackDays": timing["lookback-days"]}
    # A negative entry signal preserves existing actual holdings, including ones
    # outside new-entry eligibility. Explicit exits always take precedence.
    retained = {code: weight for code, weight in current.items()
                if code not in exited and code not in allowed}
    remaining = decimal(position["target-exposure"]) - sum(
        (decimal(w) for w in retained.values()), Decimal(0))
    if remaining < 0:
        raise NoDecision("RETAINED_EXPOSURE_CONFLICT")
    weights = dict(retained)
    if allowed:
        weights.update(allocate(allowed, text(remaining), position["allocation-method"],
                                metrics, position.get("basis-metric"), position["fixed-weights"]))
    elif not retained and not exited and decimal(position["target-exposure"]) > 0:
        raise NoDecision("NO_ENTRY_SIGNAL")
    stage_constraints(weights, risk)
    evidence["POSITION"] = {"method": position["allocation-method"], "weights": weights}
    deviation = decimal(position["rebalance-deviation"])
    if not exited and deviation > 0 and all(
            abs(decimal(weights.get(code, "0")) - decimal(current.get(code, "0"))) < deviation
            for code in set(weights) | set(current)):
        stage_constraints(current, risk)
        return current, dict(evidence, belowDeviation=True)
    return weights, evidence


def complete(values, event, universe, metrics, state):
    """Minimal complete strategy: explicit universe, conditions and equal budget.

    Risk-only events check its own conditions on actual holdings. No standard
    selection/risk-template constraints are injected into complete decisions.
    """
    if event == "EXIT_RISK":
        weights = {code: row["weight"] for code, row in state["holdings"].items()
                   if certain(condition(values["decision-conditions"], code, metrics))}
        return weights, {"algorithm": "complete-v1", "event": event}
    codes = [code for code in values["universe"] if code in universe]
    if len(codes) != len(values["universe"]) or len(set(codes)) != len(codes):
        raise NoDecision("COMPLETE_UNIVERSE_UNAVAILABLE")
    codes = [code for code in codes if certain(condition(values["decision-conditions"], code, metrics))]
    weights = allocate(sorted(codes), values["target-exposure"], "EQUAL", metrics)
    return weights, {"algorithm": "complete-v1", "event": event, "selected": sorted(codes)}


def merge(values, children, state, metrics):
    """Budget-weighted sum without child accounts or hidden normalization."""
    weights = {}
    for reference, child in zip(values["children"], children):
        budget = decimal(reference["budget-weight"])
        for code, weight in child.items():
            weights[code] = weights.get(code, Decimal(0)) + budget * decimal(weight)
    exited = {code for code in set(weights) | set(state["holdings"])
              if certain(condition(values["exit-conditions"], code, metrics, "FALSE"))}
    for code in exited:
        weights.pop(code, None)
    for code in values["prohibited-targets"]:
        if code in weights:
            # Prohibit additions while allowing existing actual holdings to stay.
            weights[code] = min(weights[code], decimal(state["holdings"].get(code, {}).get("weight", "0")))
    if sum(weights.values(), Decimal(0)) > decimal(values["max-exposure"]):
        raise NoDecision("COMPOSITE_EXPOSURE_CONFLICT")
    # Products can have 36 fractional digits. Round down independently so a tail
    # can never breach a child budget; retain the remainder as explicit cash.
    return {code: text(weight.quantize(QUANTUM, rounding=ROUND_DOWN))
            for code, weight in sorted(weights.items()) if weight > 0}, {
                "algorithm": "composite-v1", "exited": sorted(exited)}


def calculate(function, *args):
    """All arithmetic, including sums and constraint checks, has explicit precision."""
    with localcontext() as context:
        context.prec = 256
        return function(*args)
