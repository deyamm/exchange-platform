"""P-06/P-07原净值链分析；Decimal价值链接，不重取成员行情或估值。"""

from collections import defaultdict
from decimal import Decimal, ROUND_HALF_EVEN, localcontext
from app.schemas.portfolio_performance import (
    PortfolioPerformancePlan,
    PortfolioPerformanceResult,
)
from app.service.account_returns import (
    number,
    text,
    normalize_comparison,
    read_benchmark,
)
from app.service.investment_performance import metric, risk_metrics

ONE = Decimal(1)
ZERO = Decimal(0)
TOLERANCE = Decimal("0.000000000000001")
HALF_QUANTUM = Decimal("0.0000000000000000005")


def product_rounding_bound(left: Decimal, right: Decimal) -> Decimal:
    """18位原字段乘积的传播误差上界；保留实际对账差，不按净值放宽固定常数。"""
    return HALF_QUANTUM * (abs(left) + abs(right) + ONE) + HALF_QUANTUM ** 2


def verify_day(row):
    """复核原成分价值及日收益；舍入差留对账，不改写原值。"""
    result = row.result
    nav, previous, cash, equal = map(
        number,
        (
            result.net_value,
            result.previous_net_value,
            result.cash_value,
            result.equal_net_value,
        ),
    )
    codes = [p.asset_code for p in result.members]
    if (
        len(codes) != len(set(codes))
        or len(codes) > 500
        or previous <= 0
        or nav <= 0
        or equal <= 0
        or cash < 0
    ):
        raise ValueError("P-06 invalid original NAV/identity")
    if result.previous_date >= result.trade_date:
        raise ValueError("P-06 invalid original previous date")
    if sum((number(p.end_value) for p in result.members), cash) != nav:
        raise ValueError("P-06 original end values do not reconcile")
    if abs(number(result.daily_return) - (nav / previous - ONE)) > TOLERANCE:
        raise ValueError("P-06 original daily return mismatch")
    for member in result.members:
        begin, end, rate = map(
            number, (member.begin_value, member.end_value, member.daily_return)
        )
        if (
            min(begin, end) < 0
            or rate < -ONE
            or abs(end - begin * (ONE + rate)) > product_rounding_bound(begin, ONE + rate)
        ):
            raise ValueError("P-07 invalid original component values")
    if (
        sum((number(p.begin_value) for p in result.members), ZERO)
        > previous + TOLERANCE
    ):
        raise ValueError("P-07 original opening values exceed NAV")
    if result.equal_observation != bool(result.members) or result.equal_observation != (
        result.equal_return is not None
    ):
        raise ValueError("P-06 invalid equal observation")
    if (
        result.members
        and abs(
            number(result.equal_return)
            - sum((number(p.daily_return) for p in result.members), ZERO)
            / len(result.members)
        )
        > TOLERANCE
    ):
        raise ValueError("P-06 original equal return mismatch")


def summarize(values, daily, complete, risk_id, risk_daily):
    """累计相对原1.0；区间含首日收益，原前收为起点。"""
    reason = "区间缺日/原前序不连续/日历不可用或无有效样本"
    metrics = {
        name: metric(reason=reason)
        for name in (
            "intervalReturn",
            "maxDrawdown",
            "annualizedReturn",
            "annualizedVolatility",
            "sharpe",
        )
    }
    metrics["cumulativeReturn"] = (
        metric(values[-1] - ONE) if values else metric(reason="无原净值")
    )
    if complete:
        metrics["intervalReturn"] = metric(values[-1] / values[0] - ONE)
        peak = values[0]
        maximum = ZERO
        for value in values[1:]:
            peak = max(peak, value)
            maximum = max(maximum, ONE - value / peak)
        metrics["maxDrawdown"] = metric(maximum)
        metrics.update(risk_metrics(daily, values[-1] / values[0], risk_daily, risk_id))
    return dict(
        status="AVAILABLE" if complete else "UNAVAILABLE",
        validSamples=len(daily),
        metrics=metrics,
        diagnostic=None if complete else reason,
    )


def calculate_performance(
    plan: PortfolioPerformancePlan, benchmark=None
) -> PortfolioPerformanceResult:
    """原链的缺口不桥接；旧原ID可重读，分类只用当时原配置。"""
    with localcontext() as context:
        context.prec = 60
        context.rounding = ROUND_HALF_EVEN
        rows = plan.observations
        expected = plan.expected_dates
        actual = [r.result.trade_date for r in rows]
        complete = (
            bool(rows)
            and bool(expected)
            and actual == expected
            and not plan.calendar_diagnostic
        )
        previous = plan.baseline
        weighted, equal, daily, equal_daily = [], [], [], []
        points, day_rows = [], []
        totals, industries, categories = (
            defaultdict(lambda: ZERO),
            defaultdict(lambda: ZERO),
            defaultdict(lambda: ZERO),
        )
        first = rows[0].result if rows else None
        base = number(first.previous_net_value) if first else None
        equal_base = number(previous.result.equal_net_value) if previous else ONE
        if previous:
            verify_day(previous)
        peak = base
        equal_peak = equal_base
        equal_complete = complete
        for row in rows:
            verify_day(row)
            result = row.result
            linked = (
                row.previous_snapshot_id == (previous.snapshot_id if previous else None)
                and (
                    result.previous_date == previous.result.trade_date
                    if previous
                    else number(result.previous_net_value) == ONE
                )
                and (
                    number(result.previous_net_value)
                    == number(previous.result.net_value)
                    if previous
                    else True
                )
            )
            complete = complete and linked
            old_equal = number(previous.result.equal_net_value) if previous else ONE
            target_equal = (
                old_equal * (ONE + number(result.equal_return))
                if result.equal_return is not None
                else old_equal
            )
            if (
                linked
                and abs(target_equal - number(result.equal_net_value))
                > product_rounding_bound(old_equal, ONE + number(result.equal_return or "0"))
            ):
                raise ValueError("P-06 original equal chain mismatch")
            equal_complete = equal_complete and linked and result.equal_observation
            nav = number(result.net_value)
            equal_nav = number(result.equal_net_value)
            if not weighted:
                weighted.append(base)
                equal.append(equal_base)
            weighted.append(nav)
            equal.append(equal_nav)
            daily.append(number(result.daily_return))
            if result.equal_return is not None:
                equal_daily.append(number(result.equal_return))
            peak = max(peak, nav)
            equal_peak = max(equal_peak, equal_nav)
            point = dict(
                tradeDate=result.trade_date.isoformat(),
                snapshotId=row.snapshot_id,
                revision=row.revision,
                current=row.current,
                configurationId=result.configuration_id,
                previousSnapshotId=row.previous_snapshot_id,
                previousDate=result.previous_date.isoformat(),
                previousNetValue=result.previous_net_value,
                nav=result.net_value,
                dailyReturn=result.daily_return,
                equalNav=result.equal_net_value,
                equalReturn=result.equal_return,
                equalObservation=result.equal_observation,
                drawdown=text(ONE - nav / peak),
                equalDrawdown=text(ONE - equal_nav / equal_peak),
                linked=linked,
            )
            points.append(point)
            components = []
            total = ZERO
            for member in result.members:
                change = number(member.begin_value) * number(member.daily_return)
                contribution = change / base
                totals[member.asset_code] += contribution
                industries["UNKNOWN"] += contribution
                categories[row.asset_type] += contribution
                total += change
                components.append(
                    dict(
                        assetCode=member.asset_code,
                        assetName=member.asset_name,
                        beginValue=member.begin_value,
                        endValue=member.end_value,
                        dailyReturn=member.daily_return,
                        industry="UNKNOWN",
                        assetType=row.asset_type,
                        dailyContribution=text(
                            change / number(result.previous_net_value)
                        ),
                        linkedContribution=text(contribution),
                    )
                )
            day_rows.append(
                dict(
                    tradeDate=point["tradeDate"],
                    snapshotId=row.snapshot_id,
                    revision=row.revision,
                    configurationId=result.configuration_id,
                    components=components,
                    cashContribution=text(ZERO),
                    contribution=text(total / number(result.previous_net_value)),
                    netChange=text(nav - number(result.previous_net_value)),
                    difference=text(nav - number(result.previous_net_value) - total),
                )
            )
            previous = row
        weighted_summary = summarize(
            weighted, daily, complete, plan.risk_free_config_id, plan.risk_free_daily
        )
        equal_summary = summarize(
            equal,
            equal_daily,
            equal_complete and complete,
            plan.risk_free_config_id,
            plan.risk_free_daily,
        )
        comparison = dict(
            status=plan.benchmark.status,
            code=plan.benchmark.code,
            name=plan.benchmark.name,
            diagnostic=plan.benchmark.diagnostic,
            seriesType=None,
            returnBasis=None,
            commonDates=[],
            excludedDates=[],
            points=[],
            accountReturn=None,
            benchmarkReturn=None,
            excessReturn=None,
        )
        if plan.benchmark.status == "READY":
            if not complete or not benchmark or benchmark.get("status") != "READY":
                comparison.update(
                    status=(
                        (benchmark or {}).get("status", "UNAVAILABLE")
                        if complete
                        else "UNAVAILABLE"
                    ),
                    diagnostic=(benchmark or {}).get(
                        "diagnostic", "原组合区间或基准行情不可用"
                    ),
                )
            else:
                comparison.update(
                    seriesType=benchmark["seriesType"],
                    returnBasis=benchmark["returnBasis"],
                )
                comparison["commonDates"] = [
                    point["tradeDate"]
                    for point in points
                    if point["tradeDate"] in benchmark["values"]
                ]
                normalize_comparison(points, benchmark, comparison,
                                     baseline_date=first.previous_date.isoformat() if first else None,
                                     baseline_nav=text(base) if base is not None else None)
                comparison["excludedDates"] = [
                    d.isoformat()
                    for d in expected
                    if d.isoformat() not in comparison["commonDates"]
                ]
        comparison["evidence"] = (benchmark or {}).get("evidence", [])
        comparison["portfolioReturn"] = comparison.pop("accountReturn")
        for point in comparison["points"]:
            point["portfolioNav"] = point.pop("accountNav")
        if not complete:
            for point in points:
                point["drawdown"] = None
                point["equalDrawdown"] = None
        if not equal_daily:
            equal_summary["metrics"]["cumulativeReturn"] = metric(
                reason="无等权有效成员观察"
            )
        contribution_sum = sum(totals.values(), ZERO)
        contribution = dict(
            status="AVAILABLE" if complete else "UNAVAILABLE",
            days=day_rows,
            members=[
                dict(assetCode=k, contribution=text(v))
                for k, v in sorted(totals.items())
            ],
            industries=[
                dict(label=k, contribution=text(v))
                for k, v in sorted(industries.items())
            ],
            assetTypes=[
                dict(label=k, contribution=text(v))
                for k, v in sorted(categories.items())
            ],
            cashContribution=text(ZERO),
            sum=(
                metric(contribution_sum)
                if complete
                else metric(reason="不完整区间不能链接贡献")
            ),
            intervalReturn=weighted_summary["metrics"]["intervalReturn"],
            difference=(
                metric(weighted[-1] / base - ONE - contribution_sum)
                if complete
                else metric(reason="区间不完整")
            ),
        )
        return PortfolioPerformanceResult(
            portfolio_id=plan.portfolio_id,
            from_date=plan.from_date,
            to_date=plan.to_date,
            end_snapshot_id=plan.end_snapshot_id,
            weighted=weighted_summary,
            equal=equal_summary,
            points=points,
            benchmark=comparison,
            contributions=contribution,
            rules=dict(
                intervalBasis="PREVIOUS_CLOSE_TO_END_CLOSE",
                initialNetValue="1.000000000000000000",
                baselineDate=first.previous_date.isoformat() if first else None,
                baselineSnapshotId=plan.baseline.snapshot_id if plan.baseline else None,
                baselineNetValue=first.previous_net_value if first else None,
                baselineEqualNetValue=text(equal_base) if first else None,
                expectedDates=[d.isoformat() for d in expected],
                missingDates=[d.isoformat() for d in expected if d not in actual],
                annualTradingDays=252,
                riskFreeConfigId=plan.risk_free_config_id,
                riskFreeDaily=plan.risk_free_daily,
                classificationBasis="P_ORIGINAL_ASSET_TYPE; INDUSTRY_UNKNOWN_NO_HISTORICAL_VERSION",
                curvePolicy="ALL_POINTS_NO_DOWNSAMPLING; MAX_3660_CALENDAR_DAYS",
                fees="NO_ADDITIONAL_FEE; DIVIDENDS_NOT_COUNTED_TWICE",
            ),
            diagnostics=[
                text
                for text in [
                    plan.calendar_diagnostic,
                    (
                        None
                        if complete
                        else "原区间不完整，收益/风险/区间贡献不可用；不桥接缺日"
                    ),
                    (
                        None
                        if equal_complete and complete
                        else "等权缺成员观察或原序列不完整，不将全现金期记为等权零收益"
                    ),
                    "行业无历史分类版本，按UNKNOWN单列；理论价值单位不是实际金额盈亏",
                    "账户与基准区间均包含首日收益",
                ]
                if text
            ],
        )


async def evaluate_performance(plan):
    """基准读取复用H已有受控BD-09适配，核心计算无外部副作用。"""
    try:
        benchmark = await read_benchmark(plan)
    except Exception:
        # Optional benchmark failure must not discard verified P original facts.
        benchmark = dict(status="UNAVAILABLE", diagnostic="可选基准读取服务不可用")
    return calculate_performance(plan, benchmark)
