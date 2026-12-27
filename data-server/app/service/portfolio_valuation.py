"""P-04 日级理论估值：可信数据适配与 Decimal 无状态算法。"""

from datetime import date
from decimal import Decimal, InvalidOperation, ROUND_HALF_EVEN, localcontext
from typing import Any

import pandas as pd

from app.schemas.portfolio_valuation import (
    ValuationPlan, ValuationPosition, ValuationResult,
)


ONE = Decimal("1")
ZERO = Decimal("0")
QUANTUM = Decimal("0.000000000000000001")


def number(value: Any, label: str, *, positive: bool = False) -> Decimal:
    """来源缺失、布尔、非有限数不能参与计算或被补零。"""
    try:
        if value is None or isinstance(value, bool):
            raise ValueError(label)
        result = Decimal(str(value))
        if not result.is_finite() or result < ZERO or positive and result <= ZERO:
            raise ValueError(label)
        return result
    except (InvalidOperation, ValueError, TypeError) as failure:
        raise ValueError(f"P-04 invalid/missing {label}: {value}") from failure


def normalized(value: Decimal) -> str:
    """计算 34 位精度；快照固定 18 位小数、银行家舍入。"""
    return format(value.quantize(QUANTUM, rounding=ROUND_HALF_EVEN), "f")


def source_date(value: Any) -> date:
    """只接受来源日期，兼容 Dataset DATE 与 Tushare YYYYMMDD。"""
    if value is None or pd.isna(value):
        raise ValueError("missing source date")
    text = str(value)[:10]
    if len(text) == 8 and text.isdigit():
        text = f"{text[:4]}-{text[4:6]}-{text[6:]}"
    return date.fromisoformat(text)


def clean_records(frame: pd.DataFrame) -> list[dict[str, Any]]:
    """保留原字段，消除 pandas NaN/NaT 并把数值转为十进制文本。"""
    result = []
    for row in frame.to_dict(orient="records"):
        result.append({
            key: None if pd.isna(value) else str(value)
            for key, value in row.items()
        })
    return result


def day_events(
    frame: pd.DataFrame, code: str, trade_date: date,
) -> list[dict[str, Any]]:
    """实施事件按身份去重；同身份不同内容必须先消除来源更正冲突。"""
    required = {"ts_code", "end_date", "ex_date", "div_proc", "cash_div_tax", "stk_div"}
    if not required.issubset(frame.columns) or len(frame) >= 2000:
        raise ValueError(f"BD-11 {code} {trade_date}: schema/coverage incomplete")
    events: dict[tuple, dict] = {}
    for row in clean_records(frame):
        if row["ts_code"] != code:
            raise ValueError(f"BD-11 {code}: mismatched ts_code")
        if row["div_proc"] != "实施" or row["ex_date"] is None:
            continue
        if source_date(row["ex_date"]) != trade_date:
            continue
        if not row.get("imp_ann_date") or source_date(row["imp_ann_date"]) > trade_date:
            raise ValueError(f"BD-11 {code} {trade_date}: implementation visibility missing")
        key = (code, source_date(row["end_date"]), trade_date)
        if key in events and events[key] != row:
            raise ValueError(f"BD-11 {code} {trade_date}: conflicting event revision")
        events[key] = row
    # 同一除权日多事件的参考价处理未定义，拒绝猜测顺序或累计口径。
    if len(events) > 1:
        raise ValueError(f"BD-11 {code} {trade_date}: ambiguous multiple events")
    return list(events.values())


def calculate_day(
    plan: ValuationPlan,
    quotes: dict[str, dict[str, Any]],
    events: dict[str, list[dict[str, Any]]],
    evidence: dict[str, Any],
) -> ValuationResult:
    """权益→完整新配置→正常日收益；相同输入不读取时钟或业务状态。"""
    with localcontext() as context:
        context.prec = 34
        context.rounding = ROUND_HALF_EVEN
        return _calculate_day(plan, quotes, events, evidence)


def _calculate_day(
    plan: ValuationPlan,
    quotes: dict[str, dict[str, Any]],
    events: dict[str, list[dict[str, Any]]],
    evidence: dict[str, Any],
) -> ValuationResult:
    """仅在明确的 Decimal 上下文内执行，不调用外部服务。"""
    previous = plan.previous
    nav = ONE if previous is None else number(previous.net_value, "previous NAV", positive=True)
    cash = ZERO if previous is None else number(previous.cash_value, "previous cash")
    prior = {} if previous is None else {p.asset_code: p for p in previous.members}
    weights = {m.asset_code: number(m.weight, "weight") for m in plan.members}
    total = sum(weights.values(), ZERO)
    if total > ONE or plan.asset_type == "INDEX" and total != ONE:
        raise ValueError("P-04: invalid complete configuration weights")
    if previous and sum((number(p.end_value, "prior value") for p in prior.values()), cash) != nav:
        raise ValueError("P-04: previous snapshot value does not reconcile")

    references: dict[str, Decimal] = {}
    starts: dict[str, Decimal] = {}
    applied = []
    for code in dict.fromkeys([*prior, *weights]):
        quote = quotes.get(code, {})
        price = number(quote.get("previousClose"), f"BD-08/09 {code} {plan.previous_date} close", positive=True)
        if code in prior and price != number(prior[code].close, "snapshot close", positive=True):
            raise ValueError(f"P-04 {code}: predecessor price changed; revise predecessor first")
        code_events = events.get(code)
        if code_events is None or plan.asset_type == "INDEX" and code_events:
            raise ValueError(f"BD-11 {code}: missing/invalid event coverage")
        dividend = ZERO
        bonus = ZERO
        for event in code_events:
            dividend += number(event.get("cash_div_tax"), f"BD-11 {code} cash_div_tax")
            bonus += number(event.get("stk_div"), f"BD-11 {code} stk_div")
        if dividend >= price:
            raise ValueError(f"BD-10 {code}: nonpositive ex-right reference")
        reference = (price - dividend) / (ONE + bonus)
        references[code] = reference
        # 用来源除权昨收交叉检查遗漏权益；只允许报价最小分币舍入差。
        if code in weights:
            reported = number(quote.get("reportedPreviousClose"), f"BD-08/09 {code} pre_close", positive=True)
            if abs(reported - reference) > Decimal("0.00500001"):
                raise ValueError(f"BD-10/11 {code}: reference mismatch; inspect missing/corrected event")
        if code in prior:
            old_value = number(prior[code].end_value, "prior value")
            transferred = old_value / price * dividend
            starts[code] = old_value - transferred
            cash += transferred
            applied.extend({**event, "appliedToExisting": True} for event in code_events)

    changed = previous is None or previous.configuration_id != plan.configuration_id
    if not changed and set(prior) != set(weights):
        raise ValueError("P-04: same configuration has different members")
    if changed:
        starts = {code: nav * weight for code, weight in weights.items()}
        cash = nav - sum(starts.values(), ZERO)

    positions = []
    returns = []
    for member in plan.members:
        code = member.asset_code
        close = number(quotes[code].get("close"), f"BD-08/09 {code} {plan.trade_date} close", positive=True)
        reference = references[code]
        daily_return = close / reference - ONE
        end_value = starts[code] * (ONE + daily_return)
        returns.append(daily_return)
        positions.append(ValuationPosition(
            asset_code=code, asset_name=member.asset_name,
            configured_weight=normalized(weights[code]), begin_value=normalized(starts[code]),
            end_value=normalized(end_value), current_weight="0", daily_return=normalized(daily_return),
            previous_close=normalized(number(quotes[code]["previousClose"], "previous close")),
            reference_price=normalized(reference), close=normalized(close),
            theoretical_units=normalized(starts[code] / reference),
        ))
    # 汇总使用将要持久化的精确成分，避免下日读取产生尾差对账失败。
    cash = Decimal(normalized(cash))
    result_nav = sum((Decimal(p.end_value) for p in positions), cash)
    if result_nav <= ZERO:
        raise ValueError("P-04: nonpositive NAV")
    for position in positions:
        position.current_weight = normalized(Decimal(position.end_value) / result_nav)
    equal_previous = ONE if previous is None else number(previous.equal_net_value, "equal NAV", positive=True)
    equal_return = sum(returns, ZERO) / len(returns) if returns else None
    equal_nav = equal_previous if equal_return is None else equal_previous * (ONE + equal_return)
    return ValuationResult(
        trade_date=plan.trade_date, previous_date=plan.previous_date,
        configuration_id=plan.configuration_id, previous_net_value=normalized(nav),
        net_value=normalized(result_nav), daily_return=normalized(result_nav / nav - ONE),
        cash_value=normalized(cash), cash_weight=normalized(cash / result_nav),
        equal_net_value=normalized(equal_nav),
        equal_return=None if equal_return is None else normalized(equal_return),
        equal_observation=equal_return is not None, members=positions,
        evidence={**evidence, "events": events, "appliedEvents": applied, "quotes": quotes},
    )


class PortfolioValuationService:
    """既有 reader/provider 的首个 P 消费者；不自建行情表或外部连接。"""

    def __init__(self, reader=None, provider=None):
        """允许测试注入数据边界；生产始终复用既有受控组件。"""
        if reader is None:
            from app.service.analytics.dataset_read_service import DatasetReadService
            reader = DatasetReadService()
        if provider is None:
            from app.core.providers import ts_provider
            provider = ts_provider
        self.reader = reader
        self.provider = provider

    async def evaluate(self, plan: ValuationPlan, *, opening: bool = False) -> ValuationResult:
        """逐个唯一键读取，双行上限检测重复，无多页同日排序歧义。"""
        prior_codes = [] if plan.previous is None else [p.asset_code for p in plan.previous.members]
        current_codes = [m.asset_code for m in plan.members]
        codes = list(dict.fromkeys([*prior_codes, *current_codes]))
        expected = {(code, plan.previous_date) for code in codes}
        if not opening:
            expected.update((code, plan.trade_date) for code in current_codes)
        rows = {}
        dataset = "DS_STOCK_DAILY_PRICE" if plan.asset_type == "STOCK" else "DS_INDEX_DAILY_PRICE"
        reported_field = "pre_close" if plan.asset_type == "STOCK" else "previousClose"
        required_fields = {"full_symbol", "trade_date", "close", reported_field}
        for read in plan.reads:
            if (read.dataset_code != dataset or read.target_type != plan.asset_type
                    or set(read.field_codes) != required_fields or len(read.asset_codes) != 1
                    or set(read.filters) != {"trade_date"} or read.page_no != 1 or read.page_size != 2
                    or read.from_time is not None or read.to_time is not None):
                raise ValueError("P-04: invalid bounded Dataset plan")
            if (read.target_code_column != read.physical_columns.get("full_symbol")
                    or read.data_time_column != read.physical_columns.get("trade_date")):
                raise ValueError("P-04: inconsistent Dataset identity/time binding")
            key = (read.asset_codes[0], source_date(read.filters["trade_date"]))
            if key not in expected or key in rows:
                raise ValueError("P-04: unexpected/duplicate read")
            values = await self.reader.query_rows(read)
            if len(values) != 1:
                suspension = []
                if plan.asset_type == "STOCK":
                    suspension = clean_records(await self.provider.suspend_d(
                        ts_code=key[0], trade_date=key[1].strftime("%Y%m%d"),
                    ))
                raise ValueError(f"BD-08/09 {dataset} {key}: expected one close row, got {len(values)}; suspension={suspension}")
            row = values[0].fields
            if row.get("full_symbol") != key[0] or source_date(row.get("trade_date")) != key[1]:
                raise ValueError(f"BD-08/09 {key}: wrong row identity")
            rows[key] = row
        if set(rows) != expected:
            raise ValueError("P-04: incomplete Dataset read plan")
        quotes = {}
        events = {}
        coverage = {}
        for code in codes:
            quotes[code] = {"previousClose": str(rows[(code, plan.previous_date)]["close"])}
            if code in current_codes and not opening:
                current = rows[(code, plan.trade_date)]
                quotes[code].update(close=str(current["close"]), reportedPreviousClose=str(current[reported_field]))
            if plan.asset_type == "STOCK":
                frame = await self.provider.dividend(ts_code=code)
                events[code] = day_events(frame, code, plan.trade_date)
                coverage[code] = {"source": "ts_provider.dividend", "rows": len(frame), "queryComplete": True}
            else:
                events[code] = []
            if opening:
                # A reference projection is an explicit state preparation, never a daily return
                # or a persisted NAV snapshot. No current-day close is requested or invented.
                if any(source_date(event["imp_ann_date"]) >= plan.trade_date for event in events[code]):
                    raise ValueError(f"BD-11 {code}: opening event visibility cannot be proven")
                price = number(quotes[code]["previousClose"], "previous close", positive=True)
                cash = sum((number(event["cash_div_tax"], "cash dividend") for event in events[code]), ZERO)
                bonus = sum((number(event["stk_div"], "share dividend") for event in events[code]), ZERO)
                with localcontext() as context:
                    context.prec = 34
                    reference = (price - cash) / (ONE + bonus)
                quotes[code].update(close=str(reference), reportedPreviousClose=str(reference))
        raw_rows = [{
            "assetCode": code, "dataDate": date.isoformat(),
            "fields": {key: None if value is None else str(value) for key, value in row.items()},
        } for (code, date), row in rows.items()]
        return calculate_day(plan, quotes, events, {
            "dividendCoverage": coverage, "datasetCode": dataset, "datasetRows": raw_rows,
            "phase": "OPEN_REFERENCE" if opening else "CLOSE",
        })
