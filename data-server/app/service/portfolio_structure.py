"""P原事实的结构、集中度和共同有效日相关性；不读当前行情/分类。"""

from decimal import Decimal, ROUND_HALF_EVEN, localcontext

from app.schemas.portfolio_structure import PortfolioStructurePlan, PortfolioStructureResult
from app.service.account_returns import number, text


ZERO = Decimal(0)
ONE = Decimal(1)
UNKNOWN = "UNKNOWN"


def metric(value=None, reason=None):
    """合法零保持可用，不可用值必须附原因。"""
    return {
        "status": "UNAVAILABLE" if value is None else "AVAILABLE",
        "value": None if value is None else text(value),
        "reason": reason,
    }


def ratio(numerator, denominator, reason):
    """正分母才参与归一化，不将空组合补成0%。"""
    return metric(numerator / denominator) if denominator > ZERO else metric(reason=reason)


def snapshot_returns(snapshot):
    """沿用P-04正常日收益（已处理权益），拒绝原快照重复或非有限值。"""
    result = {}
    for member in snapshot.result.members:
        if member.asset_code in result:
            raise ValueError("P-05 duplicate snapshot member")
        value = number(member.daily_return)
        if value < -ONE:
            raise ValueError("P-05 invalid original daily return")
        result[member.asset_code] = value
    return result


def correlations(plan, codes):
    """每对标的用交集样本；缺日/缺成员逐对披露，不悄悄缩样本。"""
    expected = plan.expected_dates
    samples = {item.result.trade_date: snapshot_returns(item) for item in plan.observations}
    missing = [day.isoformat() for day in expected if day not in samples]
    references = [
        {"snapshotId": item.snapshot_id, "revision": item.revision,
         "tradeDate": item.result.trade_date.isoformat(),
         "configurationId": item.result.configuration_id}
        for item in plan.observations
    ]
    reason = plan.calendar_diagnostic
    if len(codes) > 50:
        reason = "相关性最多支持50个基准日成员；请缩小组合后查询"
    elif len(codes) < 2:
        reason = reason or "至少需要两个非现金成员"
    result = dict(
        status="UNAVAILABLE" if reason else "AVAILABLE", reason=reason,
        expectedDates=[day.isoformat() for day in expected],
        missingSnapshotDates=missing, snapshots=references,
        seriesBasis="P-04_NORMAL_DAILY_RETURN", pairs=[],
    )
    if reason:
        return result
    expected_set = set(expected)
    if any(day not in expected_set for day in samples):
        raise ValueError("P-05 snapshot date is not a published trading day")
    for index, left in enumerate(codes):
        for right in codes[index + 1:]:
            common = [day for day in expected if left in samples.get(day, {})
                      and right in samples.get(day, {})]
            common_set = set(common)
            excluded = [day.isoformat() for day in expected if day not in common_set]
            unavailable = None
            coefficient = None
            if len(common) < 2:
                unavailable = "共同有效日收益样本少于2"
            else:
                xs = [samples[day][left] for day in common]
                ys = [samples[day][right] for day in common]
                xmean = sum(xs, ZERO) / len(xs)
                ymean = sum(ys, ZERO) / len(ys)
                xx = sum(((value - xmean) ** 2 for value in xs), ZERO)
                yy = sum(((value - ymean) ** 2 for value in ys), ZERO)
                if xx == ZERO or yy == ZERO:
                    unavailable = "至少一个序列方差为零"
                else:
                    xy = sum(((x - xmean) * (y - ymean)
                              for x, y in zip(xs, ys)), ZERO)
                    coefficient = max(-ONE, min(ONE, xy / (xx * yy).sqrt()))
            result["pairs"].append(dict(
                left=left, right=right, sampleCount=len(common),
                commonDates=[day.isoformat() for day in common], excludedDates=excluded,
                coverage="PARTIAL" if excluded else "COMPLETE",
                coefficient=metric(coefficient, unavailable),
            ))
    if all(pair["coefficient"]["status"] == "UNAVAILABLE" for pair in result["pairs"]):
        result.update(status="UNAVAILABLE", reason="所有标的对均缺少可计算样本；详见逐对原因")
    return result


def calculate_structure(plan: PortfolioStructurePlan) -> PortfolioStructureResult:
    """确定性Decimal60位计算，输出18位HALF_EVEN；不改变P配置/快照。"""
    with localcontext() as context:
        context.prec = 60
        context.rounding = ROUND_HALF_EVEN
        return _calculate_structure(plan)


def _calculate_structure(plan):
    """配置与日终分母分开，现金独立，不将原舍入权重强求合计为1。"""
    configured = {item.asset_code: number(item.weight) for item in plan.members}
    if any(value < ZERO for value in configured.values()) or sum(configured.values(), ZERO) > ONE:
        raise ValueError("P-05 invalid original configured weights")
    configured_total = sum(configured.values(), ZERO)
    if plan.asset_type == "INDEX" and configured_total != ONE:
        raise ValueError("P-05 index configuration must total 1")
    original = plan.snapshot.result if plan.snapshot else None
    if original and (len({item.asset_code for item in original.members}) != len(original.members)
                     or any(number(item.configured_weight) != configured[item.asset_code]
                            for item in original.members)):
        raise ValueError("P-05 original snapshot configuration mismatch")
    current = {} if original is None else {
        item.asset_code: number(item.end_value) for item in original.members
    }
    cash = None if original is None else number(original.cash_value)
    nav = None if original is None else number(original.net_value)
    securities = sum(current.values(), ZERO)
    if original and (nav <= ZERO or cash < ZERO or any(value < ZERO for value in current.values())
                     or securities + cash != nav):
        raise ValueError("P-05 original snapshot values do not reconcile")
    config_denominator = ONE if plan.weight_basis == "TOTAL" else configured_total
    current_denominator = nav if plan.weight_basis == "TOTAL" else securities
    current_reason = "指定日期没有同配置有效原快照" if original is None else "证券价值分母为零"
    classes = {item.asset_code: item for item in plan.classifications}
    rows = []
    grouped = {dimension: {} for dimension in ("assetType", "market", "industry", "board")}
    for item in plan.members:
        code = item.asset_code
        classification = classes.get(code)
        market = classification.market if classification else None
        industry = classification.industry if classification else None
        boards = classification.boards if classification else None
        groups = dict(assetType=[plan.asset_type], market=[market or UNKNOWN],
                      industry=[industry or UNKNOWN], board=sorted(set(boards or [UNKNOWN])))
        config_weight = ratio(configured[code], config_denominator, "证券配置权重分母为零")
        current_weight = metric(reason=current_reason) if original is None else ratio(
            current[code], current_denominator, current_reason,
        )
        deviation = metric(reason="配置或当前权重不可用")
        if config_weight["value"] is not None and current_weight["value"] is not None:
            deviation = metric(current[code] / current_denominator - configured[code] / config_denominator)
        rows.append(dict(assetCode=code, assetName=item.asset_name, **groups,
                         configuredWeight=config_weight, currentWeight=current_weight,
                         deviation=deviation, classificationEvidence=(
                             classification.evidence if classification else "历史分类依据未覆盖")))
        for dimension, labels in groups.items():
            for label in labels:
                bucket = grouped[dimension].setdefault(label, {"codes": set(), "configured": ZERO, "current": ZERO})
                bucket["codes"].add(code)
                bucket["configured"] += configured[code]
                bucket["current"] += current.get(code, ZERO)
    distributions = {}
    for dimension, buckets in grouped.items():
        distributions[dimension] = [dict(
            label=label, count=len(bucket["codes"]),
            countRatio=ratio(Decimal(len(bucket["codes"])), Decimal(len(rows)), "无非现金成员"),
            configuredWeight=ratio(bucket["configured"], config_denominator, "证券配置权重分母为零"),
            currentWeight=metric(reason=current_reason) if original is None else ratio(
                bucket["current"], current_denominator, current_reason),
            coverage="UNKNOWN" if label == UNKNOWN else "AVAILABLE",
        ) for label, bucket in sorted(buckets.items())]
    # 排序直接用原精确价值；显示舍入不能改变并列顺序或排名。
    ranked = sorted(rows, key=lambda row: (-current[row["assetCode"]], row["assetCode"])) if original else []
    top = ranked[:plan.top_n]
    top_value = sum((current[row["assetCode"]] for row in top), ZERO)
    concentration_available = original is not None and securities > ZERO and current_denominator > ZERO
    concentration_reason = "无非现金成员" if not rows else (
        "证券价值为零，无有效证券集中度" if original is not None and securities == ZERO else current_reason
    )
    concentration = dict(
        status="AVAILABLE" if concentration_available else "UNAVAILABLE",
        reason=None if concentration_available else concentration_reason,
        topN=plan.top_n, rankedMembers=ranked,
        topWeight=(
            metric(top_value / current_denominator) if concentration_available
            else metric(reason=concentration_reason)
        ),
        industries=sorted(distributions["industry"], key=lambda row: (
            -(number(row["currentWeight"]["value"]) if row["currentWeight"]["value"] else ZERO), row["label"])),
    )
    diagnostics = ["行业和板块仅使用带日期证据的归属；UNKNOWN表示历史依据未覆盖，不能解释为未属于任何分类。"]
    if original is None:
        diagnostics.append(current_reason)
    return PortfolioStructureResult(
        portfolio_id=plan.portfolio_id, as_of_date=plan.as_of_date,
        from_date=plan.from_date, to_date=plan.to_date,
        configuration_id=plan.configuration_id, effective_date=plan.effective_date,
        snapshot_id=plan.snapshot.snapshot_id if plan.snapshot else None,
        snapshot_revision=plan.snapshot.revision if plan.snapshot else None,
        weight_basis=plan.weight_basis, members=rows, distributions=distributions,
        cash=dict(configuredWeight=text(ONE - configured_total),
                  currentWeight=(
                      metric(reason=current_reason) if original is None
                      else ratio(cash, nav, current_reason)
                  ),
                  basis="TOTAL", includedInSecurityCount=False),
        concentration=concentration,
        correlation=correlations(plan, sorted(configured)), diagnostics=diagnostics,
        rules=dict(countDenominator=len(rows), cashCounted=False,
                   configuredDenominator=text(config_denominator),
                   currentDenominator=None if current_denominator is None else text(current_denominator),
                   weights="DECIMAL_RATIO_18_HALF_EVEN", correlation="PEARSON_PAIRWISE_COMMON_DATES_MIN_2",
                   boardOverlap=True, marketBasis="FROZEN_IDENTITY_SUFFIX_OR_DATED_EVIDENCE"),
    )
