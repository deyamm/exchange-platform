"""账户份额法收益、原账核对和可选基准；纯计算不取当前账户/行情。"""

import re
from bisect import bisect_right
from decimal import Decimal, ROUND_HALF_EVEN, localcontext
from datetime import datetime
from zoneinfo import ZoneInfo

from app.schemas.account_cash_flow import CashFlowPlan
from app.schemas.account_returns import AccountReturnPlan, AccountReturnResult
from app.schemas.analytics.dataset_rows import DatasetRowsQuery
from app.service.account_cash_flow import evaluate_cash_flow


DECIMAL = re.compile(r"-?(?:0|[1-9][0-9]{0,37})(?:\.[0-9]{1,18})?\Z")
FLOWS = {"INITIAL", "DEPOSIT", "WITHDRAW"}
EVENTS = FLOWS | {"RESERVE", "RELEASE", "SETTLEMENT", "TRADE_PROCEEDS", "DIVIDEND"}


def number(value: str) -> Decimal:
    """只接受有限十进制文本，禁止float中转及科学计数。"""
    if not isinstance(value, str) or not DECIMAL.fullmatch(value):
        raise ValueError("invalid H return decimal")
    return Decimal(value)


def text(value: Decimal, places: int = 18) -> str:
    """金额到分、净值和小数收益18位，HALF_EVEN。"""
    return format(value.quantize(Decimal(1).scaleb(-places)), f".{places}f")


def ledger_prefixes(events: list) -> tuple[list[int], list[dict]]:
    """复核原事件链和份额计划，生成可按原账户版本定位的前缀事实。"""
    versions = []
    prefixes = [dict(cash=Decimal(0), frozen=Decimal(0), shares=Decimal(0),
                     net=Decimal(0), dividends=Decimal(0), segment=0, error=None)]
    for event in sorted(events, key=lambda item: item.version):
        before = prefixes[-1]
        state = dict(before)
        try:
            if versions and event.version <= versions[-1]:
                raise ValueError("重复资金账务版本")
            if event.event_type not in EVENTS:
                raise ValueError("未知资金分类")
            cash_delta = number(event.cash_delta)
            frozen_delta = number(event.frozen_delta)
            if (number(event.cash_before) != before["cash"]
                    or number(event.shares_before) != before["shares"]
                    or number(event.cash_after) != before["cash"] + cash_delta):
                raise ValueError("原资金流水链不一致")
            if event.event_type in FLOWS:
                if not event.calculation or "plan" not in event.calculation:
                    raise ValueError("原现金流前估值依据缺失")
                plan = CashFlowPlan.model_validate(event.calculation["plan"])
                result = evaluate_cash_flow(plan)
                signed = -number(plan.amount) if plan.direction == "WITHDRAW" else number(plan.amount)
                if (plan.direction != event.event_type or signed != cash_delta
                        or number(plan.cash_before) != before["cash"]
                        or number(plan.shares_before) != before["shares"]
                        or plan.segment != before["segment"]
                        or number(result.cash_after) != number(event.cash_after)
                        or number(result.shares_after) != number(event.shares_after)
                        or result.segment != event.segment or frozen_delta != 0):
                    raise ValueError("原份额/现金流估值未核对")
                state["net"] += signed
            elif (number(event.shares_after) != before["shares"]
                    or event.segment != before["segment"]):
                raise ValueError("投资/冻结流水错误调整份额")
            if event.event_type == "DIVIDEND":
                state["dividends"] += cash_delta
            state.update(cash=number(event.cash_after), shares=number(event.shares_after),
                         frozen=before["frozen"] + frozen_delta, segment=event.segment)
            if state["cash"] < 0 or not 0 <= state["frozen"] <= state["cash"]:
                raise ValueError("原现金/冻结范围无效")
        except (ValueError, ArithmeticError) as failure:
            state["error"] = str(failure)
        versions.append(event.version)
        prefixes.append(state)
    return versions, prefixes


def snapshot_point(snapshot, versions: list[int], prefixes: list[dict]) -> dict:
    """核对主/明细、账本水位及盈亏构成；非正分母保留资产并断段。"""
    point = dict(tradeDate=snapshot.trade_date.isoformat(), snapshotId=snapshot.snapshot_id,
                 segment=snapshot.segment, status=snapshot.status, diagnostic=None,
                 nav=None, segmentReturn=None, dailyReturn=None, block=None)
    if snapshot.status != "VALID":
        point["diagnostic"] = "原快照待复核，未用于收益"
        return point
    try:
        count = bisect_right(versions, snapshot.account_version)
        state = prefixes[count]
        if count != snapshot.ledger_count or state["error"]:
            raise ValueError(state["error"] or "原资金水位数量不一致")
        cash, frozen, shares = map(number, (snapshot.cash, snapshot.frozen, snapshot.shares))
        market, assets = map(number, (snapshot.market_value, snapshot.total_assets))
        if (cash != state["cash"] or frozen != state["frozen"]
                or shares != state["shares"] or snapshot.segment != state["segment"]
                or assets != cash + market):
            raise ValueError("原快照与资金/份额未核对")
        holdings = {item.asset_code: item for item in snapshot.holdings}
        positions = {item.asset_code: item for item in snapshot.positions}
        if (len(holdings) != len(snapshot.holdings) or len(positions) != len(snapshot.positions)
                or {code for code, item in holdings.items() if number(item.quantity) > 0} != set(positions)):
            raise ValueError("原持仓/估值明细不完整")
        total_market = Decimal(0)
        cost = Decimal(0)
        realized = Decimal(0)
        fees = Decimal(0)
        for code, holding in holdings.items():
            quantity = number(holding.quantity)
            average = number(holding.average_cost)
            if quantity < 0 or average < 0 or number(holding.fees) < 0:
                raise ValueError("原持仓/成本无效")
            cost += Decimal(text(quantity * average, 2))
            realized += number(holding.realized_pnl)
            fees += number(holding.fees)
            if quantity > 0:
                position = positions[code]
                if (number(position.quantity) != quantity or number(position.price) <= 0
                        or number(position.market_value) != Decimal(text(quantity * number(position.price), 2))):
                    raise ValueError("原证券数量/估值未核对")
                total_market += number(position.market_value)
        if total_market != market:
            raise ValueError("原证券市值汇总未核对")
        investment = assets - state["net"]
        unrealized = market - cost
        difference = investment - realized - unrealized - state["dividends"]
        point.update(cash=text(cash, 2), frozen=text(frozen, 2), marketValue=text(market, 2),
                     totalAssets=text(assets, 2), shares=text(shares),
                     netContributions=text(state["net"], 2), investmentPnl=text(investment, 2),
                     realizedPnl=text(realized, 2), unrealizedPnl=text(unrealized, 2),
                     dividends=text(state["dividends"], 2), fees=text(fees, 2),
                     reconciliationDifference=text(difference, 2))
        if difference != 0:
            point["diagnostic"] = "盈亏构成存在差异（含原成本/成交舍入），差额已单列；未重复扣费"
        if assets <= 0 or shares <= 0 or snapshot.segment <= 0:
            point.update(status="SEGMENT_ENDED", diagnostic="资产或份额非正，结束有效净值段")
        else:
            nav = assets / shares
            if Decimal(text(nav)) <= 0:
                point.update(status="INCONSISTENT", diagnostic="净值低于支持精度，不能生成有效收益")
            else:
                point.update(nav=text(nav), segmentReturn=text(nav - 1))
    except (ValueError, ArithmeticError) as failure:
        point.update(status="INCONSISTENT", diagnostic=str(failure))
    return point


def calculate_returns(plan: AccountReturnPlan, benchmark: dict | None = None) -> AccountReturnResult:
    """区间端点均为日终；任何缺失/失效/段变化都不能被收益比值桥接。"""
    limit = 24900 if plan.historical else 365
    if (plan.start_date > plan.end_date or (plan.end_date - plan.start_date).days > limit
            or plan.dates != sorted(set(plan.dates))
            or plan.dates[0] != plan.start_date or plan.dates[-1] != plan.end_date):
        raise ValueError("invalid H return dates")
    if not plan.historical and (len(plan.dates) > 366 or len(plan.snapshots) > 366 or len(plan.benchmark.reads) > 367):
        raise ValueError("daily H return exceeds 366 dates")
    origin = plan.origin
    if origin is not None:
        events = sorted(plan.events, key=lambda item: item.version)
        opening = next((item for item in events if item.id == origin.event_id and item.version == origin.version), None)
        if (opening is None or opening.event_type not in {"INITIAL", "DEPOSIT"}
                or opening.segment != origin.segment or number(opening.shares_before) != 0
                or number(opening.cash_before) != 0
                or number(opening.cash_after) != number(origin.capital)
                or number(opening.shares_after) != number(origin.shares)
                or number(origin.capital) <= 0 or number(origin.capital) != number(origin.shares)
                or plan.historical and (opening.event_type != "INITIAL" or any(
                    item.event_type in {"DEPOSIT", "WITHDRAW"} for item in events))
                or sum(item.event_type == "INITIAL" for item in events) != 1
                or not opening.calculation or "plan" not in opening.calculation):
            raise ValueError("invalid segment origin")
        instant = datetime.fromisoformat(origin.business_time.replace("Z", "+00:00"))
        event_time = CashFlowPlan.model_validate(opening.calculation["plan"]).business_time
        if (instant.tzinfo is None or event_time.tzinfo is None or instant != event_time
                or instant.astimezone(ZoneInfo("Asia/Shanghai")).date() > plan.start_date):
            raise ValueError("historical origin time mismatch")
    by_date = {item.trade_date: item for item in plan.snapshots}
    if len(by_date) != len(plan.snapshots) or not set(by_date).issubset(plan.dates):
        raise ValueError("duplicate/unexpected H return snapshot")
    with localcontext() as context:
        context.prec = 60
        context.rounding = ROUND_HALF_EVEN
        versions, prefixes = ledger_prefixes(plan.events)
        if plan.baseline is not None and (plan.baseline_date != plan.baseline.trade_date
                or plan.baseline.trade_date >= plan.start_date or origin is not None):
            raise ValueError("invalid return baseline")
        baseline = snapshot_point(plan.baseline, versions, prefixes) if plan.baseline else None
        if baseline is not None and baseline.get("nav") is None:
            baseline = None
        points = []
        previous = baseline
        block = 1 if baseline is not None else 0
        for day in plan.dates:
            point = snapshot_point(by_date[day], versions, prefixes) if day in by_date else dict(
                tradeDate=day.isoformat(), snapshotId=None, segment=None, status="MISSING",
                diagnostic="缺少原日终快照", nav=None, segmentReturn=None, dailyReturn=None, block=None)
            if point["nav"] is not None:
                if previous is None or previous["segment"] != point["segment"]:
                    block += 1
                    if not points and origin is not None and point["segment"] == origin.segment:
                        point["dailyReturn"] = text(number(point["nav"]) - 1)
                else:
                    point["dailyReturn"] = text(number(point["nav"]) / number(previous["nav"]) - 1)
                point["block"] = block
                previous = point
            else:
                previous = None
            points.append(point)
        complete = (baseline is not None or origin is not None) and all(
            point["nav"] is not None and point["dailyReturn"] is not None and point["block"] == 1 for point in points)
        first, last = baseline, points[-1]
        baseline_nav = baseline["nav"] if baseline else ("1.000000000000000000" if origin else None)
        summary = dict(status="AVAILABLE" if complete else "UNAVAILABLE", intervalReturn=None,
                       intervalNetFlow=None, intervalInvestmentPnl=None, currentSegmentReturn=last["segmentReturn"],
                       baselineNav=baseline_nav,
                       baselineDate=plan.baseline_date.isoformat() if plan.baseline_date else None,
                       baselineSnapshotId=plan.baseline.snapshot_id if plan.baseline else None,
                       validSamples=sum(point["dailyReturn"] is not None for point in points),
                       diagnostic=None if complete else "区间含缺失、失效或净值段断点，不能连接计算区间收益")
        if origin is not None:
            complete = complete and all(point["segment"] == origin.segment for point in points)
            summary.update(status="AVAILABLE" if complete else "UNAVAILABLE", origin=origin.model_dump(mode="json", by_alias=True),
                           intervalBasis="INITIAL_TO_END_CLOSE")
        if complete:
            starting_net = number(first["netContributions"]) if first else prefixes[bisect_right(versions, origin.version)]["net"]
            starting_assets = number(first["totalAssets"]) if first else number(origin.capital)
            flow = number(last["netContributions"]) - starting_net
            summary.update(intervalReturn=text(number(last["nav"]) / number(baseline_nav) - 1),
                           intervalNetFlow=text(flow, 2), intervalInvestmentPnl=text(
                               number(last["totalAssets"]) - starting_assets - flow, 2))
        comparison = compare_benchmark(plan, points, benchmark, baseline_nav)
        return AccountReturnResult(start_date=plan.start_date, end_date=plan.end_date,
                                   points=points, summary=summary, benchmark=comparison)


def compare_benchmark(plan: AccountReturnPlan, points: list[dict], benchmark: dict | None, baseline_nav: str | None) -> dict:
    """仅同一连续账户段的共同日期同起点比较，超额为两个区间收益之差。"""
    result = dict(status=plan.benchmark.status, code=plan.benchmark.code, name=plan.benchmark.name,
                  diagnostic=plan.benchmark.diagnostic, seriesType=None, returnBasis=None,
                  commonDates=[], points=[], accountReturn=None, benchmarkReturn=None, excessReturn=None)
    if plan.benchmark.status != "READY":
        return result
    if not benchmark or benchmark.get("status") != "READY":
        result.update(status=(benchmark or {}).get("status", "UNAVAILABLE"),
                      diagnostic=(benchmark or {}).get("diagnostic", "基准行情不可用"))
        return result
    result.update(seriesType=benchmark["seriesType"], returnBasis=benchmark["returnBasis"])
    # Missing benchmark dates reduce the common sample; account gaps never become a comparison bridge.
    valid = [point for point in points if point["nav"] is not None]
    if len(valid) != len(points) or len({point["block"] for point in valid}) != 1:
        result.update(status="UNAVAILABLE", diagnostic="账户区间含断点，基准不能跨断点比较")
        return result
    return normalize_comparison(valid, benchmark, result,
                                baseline_date=plan.baseline_date.isoformat() if plan.baseline_date else None,
                                baseline_nav=baseline_nav)


def normalize_comparison(valid: list[dict], benchmark: dict, result: dict, *,
                         baseline_date: str | None, baseline_nav: str | None) -> dict:
    """首日前交易日为共同起点；行情缺失时不缩短用户所选区间。"""
    values = benchmark["values"]
    if (not baseline_date or baseline_nav is None or baseline_date not in values
            or not valid or any(point["tradeDate"] not in values for point in valid)):
        result.update(status="UNAVAILABLE", diagnostic="缺少区间起点或区间内的基准行情")
        return result
    initial_nav = number(baseline_nav)
    initial_price = number(values[baseline_date])
    normalized = [dict(tradeDate=point["tradeDate"],
                       accountNav=text(number(point["nav"]) / initial_nav),
                       benchmarkNav=text(number(values[point["tradeDate"]]) / initial_price))
                  for point in valid]
    account_return = number(normalized[-1]["accountNav"]) - 1
    benchmark_return = number(normalized[-1]["benchmarkNav"]) - 1
    result.update(status="AVAILABLE", baselineDate=baseline_date, baselineNav=baseline_nav,
                  commonDates=[point["tradeDate"] for point in valid], points=normalized,
                  accountReturn=text(account_return), benchmarkReturn=text(benchmark_return),
                  excessReturn=text(account_return - benchmark_return), diagnostic=None)
    return result


async def read_benchmark(plan: AccountReturnPlan, reader=None) -> dict | None:
    """复用Dataset受控读取，未知口径、重复、错误身份和非法价均不伪报比较。"""
    if plan.benchmark.status != "READY":
        return None
    if reader is None:
        from app.service.analytics.dataset_read_service import DatasetReadService
        reader = DatasetReadService()
    values = {}
    basis = set()
    evidence = []
    try:
        reads = plan.benchmark.reads
        if len(reads) != len(plan.benchmark_dates):
            raise ValueError("基准日期读取计划不完整")
        for day, raw in zip(plan.benchmark_dates, reads):
            query = DatasetRowsQuery.model_validate(raw)
            fields = set(query.field_codes)
            if (query.dataset_code != "DS_INDEX_DAILY_PRICE" or query.target_type != "INDEX"
                    or query.asset_codes != [plan.benchmark.code]
                    or query.filters != {"trade_date": day.isoformat()}
                    or query.page_no != 1 or query.page_size != 2
                    or not {"full_symbol", "trade_date", "close"}.issubset(fields)
                    or fields - {"full_symbol", "trade_date", "close", "series_type", "return_basis"}
                    or query.from_time is not None or query.to_time is not None
                    or query.target_code_column != query.physical_columns.get("full_symbol")
                    or query.data_time_column != query.physical_columns.get("trade_date")):
                raise ValueError("基准受控绑定不合法")
            rows = await reader.query_rows(query)
            if len(rows) > 1:
                raise ValueError("基准每日唯一键重复")
            if not rows:
                continue
            row = rows[0].fields
            if (row.get("full_symbol") != plan.benchmark.code
                    or str(row.get("trade_date")) != day.isoformat()):
                raise ValueError("基准来源身份或日期不匹配")
            close = number(str(row.get("close")))
            if close <= 0:
                raise ValueError("基准价格非正")
            evidence.append(dict(tradeDate=day.isoformat(), fields=row))
            pair = (row.get("series_type"), row.get("return_basis"))
            if pair not in {("PRICE_INDEX", "PRICE_RETURN"), ("TOTAL_RETURN_INDEX", "TOTAL_RETURN")}:
                return dict(status="BASIS_UNKNOWN", diagnostic="基准seriesType/returnBasis未确认，比较不可用", evidence=evidence)
            basis.add(pair)
            values[day.isoformat()] = format(close, "f")
        if len(basis) > 1:
            raise ValueError("基准收益口径在区间中不一致")
        if not basis:
            raise ValueError("缺少基准行情")
        series_type, return_basis = next(iter(basis))
        return dict(status="READY", seriesType=series_type, returnBasis=return_basis,
                    values=values, evidence=evidence)
    except (ValueError, ArithmeticError):
        return dict(status="UNAVAILABLE", diagnostic="基准来源/行情校验失败，比较不可用", evidence=evidence)
