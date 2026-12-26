"""从H原账生成B正式绩效；Decimal精度60，金额到分、比率18位。"""

from decimal import Decimal, ROUND_HALF_EVEN, localcontext

from app.schemas.account_calculation import TradePlan
from app.schemas.backtest_analysis import BacktestAnalysisPlan, BacktestAnalysisResult
from app.service.account_calculation import evaluate_trade
from app.service.account_returns import calculate_returns, number, text


ONE = Decimal(1)
ZERO = Decimal(0)


def metric(value=None, reason=None):
    """不可用指标必须保留原因，合法零值仍为AVAILABLE。"""
    return dict(
        status="UNAVAILABLE" if value is None else "AVAILABLE",
        value=None if value is None else text(value),
        reason=reason,
    )


def deviation(samples):
    """样本标准差；调用方先保证至少两个有效日收益。"""
    mean = sum(samples, ZERO) / len(samples)
    return (
        sum(((value - mean) ** 2 for value in samples), ZERO) / (len(samples) - 1)
    ).sqrt()


def calculate_analysis(plan: BacktestAnalysisPlan) -> BacktestAnalysisResult:
    """重核H原输入/原输出，不查最新行情；INITIAL纳入第一笔日收益。"""
    with localcontext() as context:
        context.prec = 60
        context.rounding = ROUND_HALF_EVEN
        original = plan.returns_input
        saved = plan.returns_result
        if original.origin is None:
            raise ValueError("B analysis requires original INITIAL")
        verified = calculate_returns(original)
        if (
            saved.schema_version != verified.schema_version
            or saved.calculation_version != verified.calculation_version
            or saved.start_date != verified.start_date
            or saved.end_date != verified.end_date
            or saved.points != verified.points
            or saved.summary != verified.summary
            or saved.summary.get("status") != "AVAILABLE"
        ):
            raise ValueError("original H returns incomplete or inconsistent")
        if len(plan.ledger) != len(original.events) or {
            item.get("id") for item in plan.ledger
        } != {item.id for item in original.events}:
            raise ValueError("original ledger identity mismatch")
        ledger = {item["id"]: item for item in plan.ledger}
        for event in original.events:
            posting = ledger[event.id]
            if posting.get("eventType") != event.event_type or number(
                posting.get("cashDelta")
            ) != number(event.cash_delta):
                raise ValueError("original ledger content mismatch")
        if any(
            event.event_type in {"DEPOSIT", "WITHDRAW"} for event in original.events
        ):
            raise ValueError("historical account contains external cash flow")
        daily = [number(point["dailyReturn"]) for point in saved.points]
        if len(daily) != len(original.dates):
            raise ValueError("incomplete return samples")
        points = []
        peak = ONE
        maximum = ZERO
        # Initial NAV=1 is a real INITIAL baseline, not a fabricated preceding close.
        for source in saved.points:
            nav = number(source["nav"])
            peak = max(peak, nav)
            drawdown = ONE - nav / peak
            maximum = max(maximum, drawdown)
            points.append(
                dict(source, intervalReturn=text(nav - ONE), drawdown=text(drawdown))
            )
        end_nav = number(points[-1]["nav"])
        metrics = dict(
            cumulativeReturn=metric(end_nav - ONE),
            intervalReturn=metric(number(saved.summary["intervalReturn"])),
            maxDrawdown=metric(maximum),
        )
        if len(daily) < 2:
            for key in (
                "maxDrawdown",
                "annualizedReturn",
                "annualizedVolatility",
                "sharpe",
            ):
                metrics[key] = metric(
                    reason="至少需要两个有效日收益样本（含INITIAL至首日日终）"
                )
        else:
            exponent = Decimal(252) / len(daily)
            try:
                annual = end_nav**exponent - ONE
                # The public decimal contract has at most 38 integer digits.
                metrics["annualizedReturn"] = (
                    metric(annual)
                    if abs(annual) < Decimal("1e38")
                    else metric(reason="年化结果超出十进制契约范围")
                )
            except ArithmeticError:
                metrics["annualizedReturn"] = metric(reason="年化结果超出计算域")
            metrics["annualizedVolatility"] = metric(
                deviation(daily) * Decimal(252).sqrt()
            )
            rate = plan.rules.risk_free_daily
            identity = plan.rules.risk_free_config_id
            if rate is None or identity is None or not identity.strip():
                metrics["sharpe"] = metric(reason="缺少固化的无风险日收益配置BD-20")
            else:
                risk_free = number(rate)
                if risk_free <= -ONE:
                    raise ValueError("invalid configured daily risk-free return")
                excess = [value - risk_free for value in daily]
                sigma = deviation(excess)
                metrics["sharpe"] = (
                    metric(
                        sum(excess, ZERO) / len(excess) / sigma * Decimal(252).sqrt()
                    )
                    if sigma > 0
                    else metric(reason="日超额收益样本标准差为零")
                )
        benchmark = verify_benchmark(plan, points)
        fills, statistics = trade_statistics(plan, points[-1])
        positions = []
        for snapshot in original.snapshots:
            holdings = {item.asset_code: item for item in snapshot.holdings}
            for position in snapshot.positions:
                holding = holdings[position.asset_code]
                cost = number(position.quantity) * number(holding.average_cost)
                market = number(position.market_value)
                positions.append(
                    dict(
                        tradeDate=snapshot.trade_date.isoformat(),
                        snapshotId=snapshot.snapshot_id,
                        assetCode=position.asset_code,
                        quantity=position.quantity,
                        price=position.price,
                        averageCost=holding.average_cost,
                        marketValue=position.market_value,
                        weight=text(market / number(snapshot.total_assets)),
                        realizedPnl=holding.realized_pnl,
                        unrealizedPnl=text(market - Decimal(text(cost, 2)), 2),
                    )
                )
        if len(positions) > 100000:
            raise ValueError("position row resource limit exceeded")
        return BacktestAnalysisResult(
            task_id=plan.task_id,
            attempt_id=plan.attempt_id,
            account_id=plan.account_id,
            return_id=plan.return_id,
            metrics=metrics,
            points=points,
            benchmark=benchmark,
            statistics=statistics,
            fills=fills,
            positions=positions,
            rules=plan.rules,
        )


def verify_benchmark(plan, points):
    """只核验原比较；共同日期同起点，可选来源不可用不影响主指标。"""
    benchmark = plan.returns_result.benchmark
    if benchmark.get("code") != plan.returns_input.benchmark.code:
        raise ValueError("original benchmark identity mismatch")
    if benchmark.get("status") != "AVAILABLE":
        return benchmark
    pair = (benchmark.get("seriesType"), benchmark.get("returnBasis"))
    if pair not in {
        ("PRICE_INDEX", "PRICE_RETURN"),
        ("TOTAL_RETURN_INDEX", "TOTAL_RETURN"),
    }:
        raise ValueError("unknown original benchmark basis")
    rows = benchmark.get("points", [])
    days = benchmark.get("commonDates", [])
    by_date = {point["tradeDate"]: point for point in points}
    if (
        len(rows) < 2
        or [row["tradeDate"] for row in rows] != days
        or days != sorted(set(days))
        or not set(days).issubset(by_date)
    ):
        raise ValueError("invalid original benchmark dates")
    first = number(by_date[days[0]]["nav"])
    for row in rows:
        if (
            number(row["accountNav"])
            != number(text(number(by_date[row["tradeDate"]]["nav"]) / first))
            or number(row["benchmarkNav"]) <= 0
        ):
            raise ValueError("invalid original benchmark normalization")
    if number(rows[0]["benchmarkNav"]) != ONE:
        raise ValueError("benchmark must share initial origin")
    account = number(rows[-1]["accountNav"]) - ONE
    base = number(rows[-1]["benchmarkNav"]) - ONE
    if (
        number(benchmark["accountReturn"]) != account
        or number(benchmark["benchmarkReturn"]) != base
        or number(benchmark["excessReturn"]) != account - base
    ):
        raise ValueError("invalid original benchmark returns")
    return benchmark


def trade_statistics(plan, last):
    """每次实际卖出是已实现样本；剩余未售数量不进入胜率和盈亏比。"""
    fills = []
    sales = []
    amount = ZERO
    fees = ZERO
    ids = set()
    ledger = plan.ledger
    for order in plan.orders:
        if order.id in ids:
            raise ValueError("duplicate original order")
        ids.add(order.id)
        if order.status != "FILLED":
            if order.calculation is not None:
                raise ValueError("unfilled order has fill calculation")
            continue
        calculation = order.calculation or {}
        trade = TradePlan.model_validate(calculation.get("plan"))
        result = evaluate_trade(trade).model_dump(mode="json", by_alias=True)
        if (
            result != calculation.get("result")
            or trade.side != order.side
            or number(trade.quantity) != number(order.quantity)
            or number(trade.fee) != number(order.fee)
        ):
            raise ValueError("original H fill mismatch")
        # A fill must have its actual cash posting, including fee-only/zero-net sales.
        entries = [
            event
            for event in ledger
            if event.get("relatedId") in {order.id, order.id + "-F"}
            and event.get("eventType")
            == ("SETTLEMENT" if order.side == "BUY" else "TRADE_PROCEEDS")
        ]
        delta = number(result["cashDelta"])
        if (delta != 0 and len(entries) != 1) or (
            entries and (len(entries) != 1 or number(entries[0]["cashDelta"]) != delta)
        ):
            raise ValueError("fill cash posting mismatch")
        pnl = number(result["realizedPnl"])
        if order.side == "SELL":
            sales.append(pnl)
        amount += number(result["grossAmount"])
        fees += number(order.fee)
        fills.append(
            dict(
                orderId=order.id,
                tradeDate=order.effective_date,
                assetCode=order.asset_code,
                side=order.side,
                quantity=order.quantity,
                price=trade.price,
                fee=order.fee,
                grossAmount=result["grossAmount"],
                cashDelta=result["cashDelta"],
                averageCostBefore=trade.average_cost_before,
                realizedPnl=result["realizedPnl"],
                positionBefore=trade.position_before,
                positionAfter=result["positionAfter"],
            )
        )
    realized = sum(sales, ZERO)
    if realized != number(last["realizedPnl"]) or fees != number(last["fees"]):
        raise ValueError("fill totals do not reconcile with original closing holdings")
    winners = [value for value in sales if value > ZERO]
    losers = [value for value in sales if value < ZERO]
    statistics = dict(
        fillCount=len(fills),
        sellSampleCount=len(sales),
        winningSellCount=len(winners),
        losingSellCount=len(losers),
        flatSellCount=len(sales) - len(winners) - len(losers),
        grossAmount=text(amount, 2),
        fees=text(fees, 2),
        realizedPnl=text(realized, 2),
        unrealizedPnl=last["unrealizedPnl"],
        dividends=last["dividends"],
        investmentPnl=last["investmentPnl"],
        reconciliationDifference=last["reconciliationDifference"],
        winRate=(
            metric(Decimal(len(winners)) / len(sales))
            if sales
            else metric(reason="无已实现卖出成交样本")
        ),
        profitLossRatio=(
            metric(
                (sum(winners, ZERO) / len(winners)) / (-sum(losers, ZERO) / len(losers))
            )
            if winners and losers
            else metric(reason="缺少盈利或亏损卖出样本，有效分母不可用")
        ),
        sampleBasis="ACTUAL_SELL_FILLS_AVERAGE_COST_NET_OF_FEES",
    )
    return fills, statistics
