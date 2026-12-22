"""H日级参考价、可见公司行为与停牌有效旧价适配。"""

from decimal import Decimal, ROUND_HALF_EVEN, localcontext
from zoneinfo import ZoneInfo

from app.schemas.account_calculation import AccountMarketPlan, AccountMarketResult
from app.schemas.analytics.dataset_rows import DatasetRowsQuery
from app.service.portfolio_valuation import clean_records, day_events, number, source_date


class AccountMarketService:
    """读取H编译的受控Dataset行并复用既有Tushare Provider。"""

    def __init__(self, reader=None, provider=None):
        """生产复用既有reader/provider；测试只替换边界。"""
        if reader is None:
            from app.service.analytics.dataset_read_service import DatasetReadService
            reader = DatasetReadService()
        if provider is None:
            from app.core.providers import ts_provider
            provider = ts_provider
        self.reader = reader
        self.provider = provider

    async def suspension(self, code, date):
        """只有同股票、同日明确停牌才能使用旧价，缺字段不是无事件。"""
        frame = await self.provider.suspend_d(ts_code=code, trade_date=date.strftime("%Y%m%d"))
        required = {"ts_code", "trade_date", "suspend_type"}
        if not required.issubset(frame.columns) or len(frame) >= 5000:
            raise ValueError("BD-12 suspension schema/coverage missing")
        records = clean_records(frame)
        for row in records:
            if row["ts_code"] != code or source_date(row["trade_date"]) != date:
                raise ValueError("BD-12 suspension identity mismatch")
        types = {row["suspend_type"] for row in records}
        if types - {"S", "R"} or len(types) > 1:
            raise ValueError("BD-12 suspension state conflict")
        return types == {"S"}

    async def evaluate(self, plan: AccountMarketPlan) -> AccountMarketResult:
        """逐唯一键检测重复；读取日期由Java已发布日历限定。"""
        if not plan.reads or len(plan.reads) > 370 or plan.visible_at.tzinfo is None:
            raise ValueError("H market coverage or explicit business time missing")
        visible_date = plan.visible_at.astimezone(ZoneInfo("Asia/Shanghai")).date()
        quote_dates = []
        rows = {}
        for raw in plan.reads:
            read = DatasetRowsQuery.model_validate(raw)
            if (read.dataset_code != "DS_STOCK_DAILY_PRICE" or read.target_type != "STOCK"
                    or read.asset_codes != [plan.asset_code]
                    or set(read.field_codes) != {"full_symbol", "trade_date", "close", "pre_close"}
                    or read.page_no != 1 or read.page_size != 2
                    or set(read.filters) != {"trade_date"}
                    or read.from_time is not None or read.to_time is not None
                    or read.target_code_column != read.physical_columns.get("full_symbol")
                    or read.data_time_column != read.physical_columns.get("trade_date")):
                raise ValueError("invalid H stock daily Dataset binding")
            date = source_date(read.filters["trade_date"])
            if (date > plan.effective_date or date > visible_date or date in quote_dates
                    or plan.purpose == "REFERENCE" and date >= plan.effective_date):
                raise ValueError("unexpected/duplicate/future H stock date")
            quote_dates.append(date)
            values = await self.reader.query_rows(read)
            if len(values) > 1:
                raise ValueError("duplicate H stock daily rows")
            if values:
                row = values[0].fields
                if row.get("full_symbol") != plan.asset_code or source_date(row.get("trade_date")) != date:
                    raise ValueError("H stock daily identity mismatch")
                number(row.get("close"), "BD-08 close", positive=True)
                number(row.get("pre_close"), "BD-08 pre_close", positive=True)
                rows[date] = row
        source = max(rows) if rows else None
        if source is None:
            raise ValueError("missing H stock valuation price")
        for date in quote_dates:
            if date > source and not await self.suspension(plan.asset_code, date):
                raise ValueError("missing H daily price without suspension evidence")
        suspended = await self.suspension(plan.asset_code, plan.effective_date)
        frame = await self.provider.dividend(ts_code=plan.asset_code)
        events = day_events(frame, plan.asset_code, plan.effective_date)
        for event in events:
            announced = source_date(event["imp_ann_date"])
            ex_date = source_date(event["ex_date"])
            # BD-11 only carries a date, not an intraday disclosure time. An
            # announcement on the ex-date cannot prove visibility by 09:15.
            if announced > visible_date or announced >= ex_date:
                raise ValueError("corporate action was not visible at business time")
        if plan.effective_date in rows:
            previous = max((date for date in rows if date < plan.effective_date), default=None)
            if previous is not None:
                reported = number(rows[plan.effective_date].get("pre_close"), "BD-08 pre_close", positive=True)
                reconstructed = number(rows[previous]["close"], "BD-08 close", positive=True)
                for date in sorted({d for d in quote_dates if previous < d <= plan.effective_date} | {plan.effective_date}):
                    for event in day_events(frame, plan.asset_code, date):
                        if source_date(event["imp_ann_date"]) >= date:
                            raise ValueError("corporate action visibility cannot be proven before cutover")
                        cash = number(event.get("cash_div_tax"), "BD-11 cash_div_tax")
                        bonus = number(event.get("stk_div"), "BD-11 stk_div")
                        reconstructed = (reconstructed - cash) / (Decimal("1") + bonus)
                if abs(reported - reconstructed) > Decimal("0.00500001"):
                    raise ValueError("BD-10/11 reference mismatch; inspect missing/corrected event")
        # 旧价跨除权日必须逐日调整，不能把未复权旧价与新股份数相乘。
        with localcontext() as context:
            context.prec = 60
            context.rounding = ROUND_HALF_EVEN
            close = number(rows[source]["close"], "BD-08 close", positive=True)
            reference = close
            for date in sorted({*quote_dates, plan.effective_date}):
                if date <= source:
                    continue
                applicable = day_events(frame, plan.asset_code, date)
                for event in applicable:
                    if source_date(event["imp_ann_date"]) > visible_date or source_date(event["imp_ann_date"]) >= date:
                        raise ValueError("unavailable corporate action visibility")
                    cash = number(event.get("cash_div_tax"), "BD-11 cash_div_tax")
                    bonus = number(event.get("stk_div"), "BD-11 stk_div")
                    reference = (reference - cash) / (Decimal("1") + bonus)
                    if reference <= 0:
                        raise ValueError("nonpositive H reference price")
            return AccountMarketResult(
                asset_code=plan.asset_code, effective_date=plan.effective_date,
                source_date=source, close=format(close, "f"),
                reference_price=format(reference.quantize(Decimal("1e-18")), ".18f"),
                suspended=suspended, events=events,
                evidence={"datasetCode": "DS_STOCK_DAILY_PRICE", "sourceDate": source.isoformat(),
                          "datasetRows": [{"date": date.isoformat(), "fields": row} for date, row in rows.items()],
                          "eventRows": len(frame), "events": clean_records(frame)},
            )
