"""日常账户实际资产结构、原收益及实际现金归因；Decimal60/HALF_EVEN。"""

import json
from decimal import Decimal, ROUND_HALF_EVEN, localcontext
from types import SimpleNamespace
from app.schemas.account_analysis import AccountAnalysisPlan
from app.service.account_returns import calculate_returns, number, text
from app.service.investment_performance import metric, risk_metrics
from app.service.backtest_analysis import verify_benchmark

ZERO = Decimal(0)
ONE = Decimal(1)


def calculate_account_analysis(plan: AccountAnalysisPlan) -> dict:
    """重核原H输入/结果，基准沿已保存原比较，不重新读取行情。"""
    with localcontext() as context:
        context.prec = 60
        context.rounding = ROUND_HALF_EVEN
        return _calculate(plan)


def _calculate(plan):
    original, saved = plan.return_plan, plan.return_result
    if original.historical:
        raise ValueError("日常账户分析不接受历史账户")
    verified = calculate_returns(original)
    if (saved.points != verified.points or saved.summary != verified.summary
            or saved.schema_version != verified.schema_version
            or saved.calculation_version != verified.calculation_version
            or saved.start_date != original.start_date or saved.end_date != original.end_date
            or saved.benchmark.get("code") != original.benchmark.code):
        raise ValueError("H original return content mismatch")
    verify_benchmark(SimpleNamespace(returns_input=original, returns_result=saved), saved.points)
    snapshots = {row["id"]: row for row in plan.snapshots}
    if len(snapshots) != len(plan.snapshots) or set(snapshots) != {s.snapshot_id for s in original.snapshots}:
        raise ValueError("H snapshot reference mismatch")
    for source in original.snapshots:
        row = snapshots[source.snapshot_id]
        if (row.get("tradeDate") != source.trade_date.isoformat()
                or row.get("accountVersion") != source.account_version
                or number(row.get("totalAssets")) != number(source.total_assets)
                or number(row.get("cash")) != number(source.cash)
                or len({p["assetCode"] for p in row["positions"]}) != len(row["positions"])
                or {p["assetCode"]: p["marketValue"] for p in row["positions"]}
                    != {p.asset_code: p.market_value for p in source.positions}):
            raise ValueError("H snapshot facts mismatch")
    result = dict(schemaVersion=1, calculationVersion="account-analysis-v1", source="ACCOUNT",
                  accountId=plan.account_id, returnId=plan.return_id, currency=plan.currency,
                  fromDate=original.start_date.isoformat(), toDate=original.end_date.isoformat(),
                  sourceStatus=plan.source_status, sourceDiagnostic=plan.source_diagnostic,
                  points=saved.points, summary=saved.summary, benchmark=saved.benchmark,
                  rules=dict(annualization=252, feeTreatment="INCLUDED_IN_MOVEMENT_ONCE",
                             performanceBasis="H_SAVED_ACTUAL_NAV", contributionBasis="END_MINUS_BEGIN_PLUS_NET_INVESTMENT_CASH",
                             riskFreeConfigId=plan.risk_free_config_id, riskFreeDaily=plan.risk_free_daily))
    valid = saved.summary.get("status") == "AVAILABLE"
    initial_nav = saved.summary.get("baselineNav")
    points, daily, peak, maximum = [], [], number(initial_nav) if initial_nav else None, ZERO
    for point in saved.points:
        value = dict(point, drawdown=None)
        if point.get("nav") is not None:
            nav = number(point["nav"])
            peak = max(peak, nav) if peak is not None else nav
            value["drawdown"] = text(ONE - nav / peak)
            maximum = max(maximum, ONE - nav / peak)
            if point.get("dailyReturn") is not None:
                daily.append(number(point["dailyReturn"]))
        else:
            peak = None
        points.append(value)
    result["points"] = points
    metrics = {"intervalReturn": metric(number(saved.summary["intervalReturn"])) if valid
               else metric(reason="账户收益区间不完整")}
    if valid:
        metrics.update(risk_metrics(daily, ONE + number(saved.summary["intervalReturn"]),
                                    plan.risk_free_daily, plan.risk_free_config_id))
        metrics["maxDrawdown"] = metric(maximum)
    else:
        for key in ("maxDrawdown", "annualizedReturn", "annualizedVolatility", "sharpe"):
            metrics[key] = metric(reason="账户收益区间不完整")
    result["metrics"] = metrics
    endpoint = original.snapshots[-1] if original.snapshots and original.snapshots[-1].trade_date == original.end_date else None
    checked = {point["tradeDate"]: point["status"] for point in saved.points}
    if endpoint is not None and checked.get(endpoint.trade_date.isoformat()) not in {"VALID", "SEGMENT_ENDED"}:
        result["structure"] = dict(status="UNAVAILABLE", reason="期末日终的账务或份额未通过核对", members=[], distributions={})
    else:
        result["structure"] = structure(endpoint, snapshots)
    result["contributions"] = contributions(plan, valid)
    # 行情加权表现与账户实际收益分列；不把含交易/外部现金流的市值比当行情收益。
    result["componentMarketPerformance"] = market_performance(original, snapshots, checked)
    return result


def structure(snapshot, originals):
    """仅用H实际市值分母；无目标配置，因此不制造配置权重/偏离。"""
    if snapshot is None or snapshot.status != "VALID":
        return dict(status="UNAVAILABLE", reason="期末缺少有效日终记录", members=[], distributions={})
    total = number(snapshot.total_assets)
    positions = snapshot.positions
    names = {p["assetCode"]: p["assetName"] for p in originals[snapshot.snapshot_id]["positions"]}
    rows, groups = [], {key: {} for key in ("assetType", "market", "industry", "board")}
    for p in positions:
        market = {"SH": "SSE", "SZ": "SZSE", "BJ": "BSE"}.get(p.asset_code.rsplit(".", 1)[-1], "UNKNOWN")
        weight = metric(number(p.market_value) / total) if total > 0 else metric(reason="总资产非正")
        row = dict(assetCode=p.asset_code, assetName=names[p.asset_code], marketValue=p.market_value,
                   quantity=p.quantity, weight=weight, configuredWeight=None, deviation=None)
        rows.append(row)
        for key, label in (("assetType", "STOCK"), ("market", market), ("industry", "UNKNOWN"), ("board", "UNKNOWN")):
            bucket = groups[key].setdefault(label, [0, ZERO])
            bucket[0] += 1
            bucket[1] += number(p.market_value)
    distributions = {key: [dict(label=label, count=count, marketValue=text(value, 2),
                               countRatio=metric(Decimal(count) / len(rows)),
                               weight=metric(value / total) if total > 0 else metric(reason="总资产非正"))
                           for label, (count, value) in sorted(buckets.items())] for key, buckets in groups.items()}
    ranked = sorted(rows, key=lambda row: (-number(row["marketValue"]), row["assetCode"]))
    return dict(status="AVAILABLE", reason=None, snapshotId=snapshot.snapshot_id,
                revision=originals[snapshot.snapshot_id]["revision"], accountVersion=str(snapshot.account_version),
                tradeDate=snapshot.trade_date.isoformat(), totalAssets=snapshot.total_assets,
                cash=snapshot.cash, cashWeight=metric(number(snapshot.cash) / total) if total > 0 else metric(reason="总资产非正"),
                members=ranked, distributions=distributions, topN=5,
                topWeight=metric(sum((number(p["marketValue"]) for p in ranked[:5]), ZERO) / total)
                    if total > 0 and ranked else metric(reason="无有效证券集中度"),
                classificationDiagnostic="交易所按证券代码分类；缺少历史行业或板块数据时列为未分类")


def contributions(plan, valid):
    """实际标的贡献=期末市值-期初市值+期间成交/权益净现金。费用已在净现金中。"""
    if not valid:
        return dict(status="UNAVAILABLE", reason="账户收益区间不完整", members=[])
    first, last = plan.return_plan.baseline, plan.return_plan.snapshots[-1]
    begin_version = first.account_version if first else plan.return_plan.origin.version
    events = {e.id: e for e in plan.return_plan.events}
    movements = {m.event_id: m for m in plan.movements}
    if len(movements) != len(plan.movements):
        raise ValueError("duplicate movement event")
    expected = {e.id for e in events.values() if e.event_type in {"SETTLEMENT", "TRADE_PROCEEDS", "DIVIDEND"}}
    if set(movements) != expected:
        raise ValueError("investment movement coverage mismatch")
    begin = {p.asset_code: number(p.market_value) for p in first.positions} if first else {}
    end = {p.asset_code: number(p.market_value) for p in last.positions}
    cash, movement_fees, refs = {}, {}, {}
    for m in plan.movements:
        event = events[m.event_id]
        if (m.version != event.version or m.event_type != event.event_type
                or number(m.cash_delta) != number(event.cash_delta) or number(m.fee) < 0):
            raise ValueError("movement event content mismatch")
        if not begin_version < m.version <= last.account_version:
            continue
        cash[m.asset_code] = cash.get(m.asset_code, ZERO) + number(m.cash_delta)
        movement_fees[m.asset_code] = movement_fees.get(m.asset_code, ZERO) + number(m.fee)
        refs.setdefault(m.asset_code, []).append(m.event_id)
    # H零净回款卖出没有现金流水；费用必须由原持仓累计差取全，仍不再次扣除。
    begin_fees = {p.asset_code: number(p.fees) for p in first.holdings} if first else {}
    end_fees = {p.asset_code: number(p.fees) for p in last.holdings}
    fees = {code: end_fees.get(code, ZERO) - begin_fees.get(code, ZERO)
            for code in set(begin_fees) | set(end_fees)}
    if any(value < 0 or movement_fees.get(code, ZERO) > value for code, value in fees.items()):
        raise ValueError("original fee totals mismatch")
    rows = [dict(assetCode=code, beginValue=text(begin.get(code, ZERO), 2), endValue=text(end.get(code, ZERO), 2),
                 netInvestmentCash=text(cash.get(code, ZERO), 2), feesIncluded=text(fees.get(code, ZERO), 2),
                 contribution=text(end.get(code, ZERO) - begin.get(code, ZERO) + cash.get(code, ZERO), 2),
                 eventIds=refs.get(code, []), industry="UNKNOWN") for code in sorted(set(begin) | set(end) | set(cash) | {c for c, f in fees.items() if f != ZERO})]
    summed = sum((number(row["contribution"]) for row in rows), ZERO)
    actual = number(plan.return_result.summary["intervalInvestmentPnl"])
    difference = actual - summed
    return dict(status="AVAILABLE", reason=None, members=rows, contributionSum=text(summed, 2),
                investmentPnl=text(actual, 2), externalNetFlow=plan.return_result.summary["intervalNetFlow"],
                reconciliationDifference=text(difference, 2), reconciled=difference == ZERO,
                cashContribution="0.00", feesIncluded=text(sum(fees.values(), ZERO), 2),
                assetTypes=[dict(label="STOCK", contribution=text(summed, 2)), dict(label="CASH", contribution="0.00")],
                industries=[dict(label="UNKNOWN", contribution=text(summed, 2))] if rows else [],
                feeTreatment="费用已包含于成交净现金，未再次扣除；分红为标的内部价值转移，未另加收益")


def market_performance(plan, originals, checked):
    """同原行情证据的正常日收益，相关性仅按共同日期；不使用市值涨跌替代行情。"""
    series = {}
    for snapshot in plan.snapshots:
        if snapshot.status != "VALID" or checked.get(snapshot.trade_date.isoformat()) not in {"VALID", "SEGMENT_ENDED"}:
            continue
        for row in originals[snapshot.snapshot_id]["positions"]:
            evidence = json.loads(row["evidenceJson"], parse_float=Decimal)
            quotes = evidence.get("evidence", {}).get("datasetRows", [])
            quote = next((q.get("fields", {}) for q in quotes if q.get("date") == snapshot.trade_date.isoformat()), {})
            if quote.get("close") is None or quote.get("pre_close") is None:
                continue
            # pre_close来自H市场适配已按权益核验的正常参考；原数值沿文本解析。
            close, previous = Decimal(str(quote["close"])), Decimal(str(quote["pre_close"]))
            if previous > 0 and close > 0:
                series.setdefault(row["assetCode"], {})[snapshot.trade_date.isoformat()] = close / previous - ONE
    codes = sorted(series)
    pairs = []
    for i, left in enumerate(codes if len(codes) <= 50 else []):
        for right in codes[i + 1:]:
            common = sorted(series[left].keys() & series[right].keys())
            value = None
            reason = "共同有效收益样本少于2"
            if len(common) >= 2:
                xs, ys = [series[left][d] for d in common], [series[right][d] for d in common]
                xm, ym = sum(xs, ZERO) / len(xs), sum(ys, ZERO) / len(ys)
                xx, yy = sum(((x - xm) ** 2 for x in xs), ZERO), sum(((y - ym) ** 2 for y in ys), ZERO)
                reason = "零方差序列"
                if xx > 0 and yy > 0:
                    value = max(-ONE, min(ONE, sum(((x - xm) * (y - ym) for x, y in zip(xs, ys)), ZERO) / (xx * yy).sqrt()))
                    reason = None
            pairs.append(dict(left=left, right=right, commonDates=common, sampleCount=len(common), coefficient=metric(value, reason)))
    weighted = []
    for snapshot in plan.snapshots:
        day = snapshot.trade_date.isoformat()
        total = number(snapshot.total_assets)
        if total <= 0 or snapshot.status != "VALID" or checked.get(day) != "VALID":
            continue
        values = [(p, series.get(p.asset_code, {}).get(day)) for p in snapshot.positions]
        available = bool(values) and all(r is not None for _, r in values)
        value = sum((number(p.market_value) / total * r for p, r in values), ZERO) if available else None
        weighted.append(dict(tradeDate=day, value=metric(value, None if available else "行情样本不足")))
    return dict(basis="H_ORIGINAL_MARKET_EVIDENCE_END_VALUE_WEIGHTS", diagnostic="日终资产权重的成分行情展示，非账户实际收益；缺证据不补造", daily=weighted,
                correlation=dict(pairs=pairs, status="AVAILABLE" if pairs else "UNAVAILABLE",
                                 reason=None if pairs else "股票超过50只，暂不计算相关性" if len(codes) > 50 else "有行情数据的股票不足两只"))
