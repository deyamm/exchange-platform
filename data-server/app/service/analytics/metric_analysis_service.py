"""Bounded single-Dataset readers plus the one numerical evaluation path."""

from datetime import datetime, timedelta
import asyncio
import os
import re
from sqlalchemy import text
from starlette.concurrency import run_in_threadpool

from app.schemas.analytics.metric_analysis import MetricAnalysisQuery
from app.service.analytics.expression_evaluator import (
    Evaluator,
    VERSION,
    day,
    validate_definition,
    previous_period,
)

_IDENTIFIER = re.compile(r"^[A-Za-z_][A-Za-z0-9_]{0,63}$")
MAX_INPUT_POINTS = 100000
MAX_RESPONSE_POINTS = 10000
MAX_ROWS_PER_TARGET = 20000
MAX_CALENDAR_DAYS = 25000
_WORKERS = asyncio.Semaphore(4)


def get_engine_by_schema(schema):
    # Testable without importing settings or opening database pools.
    from app.core.db import get_engine_by_schema as resolve

    return resolve(schema)


# 动态表名/列名无法使用值参数绑定，必须先通过严格的物理标识符校验。
def identifier(value):
    if not isinstance(value, str) or not _IDENTIFIER.fullmatch(value):
        raise ValueError("invalid physical identifier")
    return "`" + value + "`"


def table(schema, name):
    # Same fixed schema allowlist as db.py, checked before obtaining an engine.
    if schema not in {"type_basic_data", "type_exchange_data", "type_finance_data"}:
        raise ValueError("unsupported data schema")
    return identifier(schema) + "." + identifier(name)


def source_allowed(binding):
    # Deployment binds a dataSourceCode to each configured engine. No arbitrary DB routing.
    expected = os.environ.get("ANALYTICS_SOURCE_" + binding.schema_name.upper())
    if expected is None or binding.data_source_code != expected:
        raise ValueError("Dataset dataSourceCode is not configured for this schema")
    if binding.storage_type.upper() not in {"MYSQL", "MARIADB"}:
        raise ValueError("unsupported Dataset storageType")


def history_sql(binding, codes, as_of, max_rows, end_period=None):
    """Visible-time predicate is INSIDE version and per-target row selection."""
    location = table(binding.schema_name, binding.table_name)
    target = identifier(binding.target_code_column)
    temporal = binding.temporal
    period = identifier(temporal.get("periodColumn", binding.data_time_column))
    available = identifier(temporal.get("availableTimeColumn", binding.data_time_column))
    version = identifier(temporal["versionColumn"]) if temporal.get("versionColumn") else None
    params = {f"target_{i}": code for i, code in enumerate(codes)}
    params.update(as_of=as_of, max_rows=max_rows + 1, input_cap=MAX_INPUT_POINTS + 1)
    placeholders = ",".join(":" + name for name in params if name.startswith("target_"))
    visibility = f"{available} <= :as_of"
    if temporal.get("availableDateOnly"):
        visibility = f"{available} < :visible_date"
        params["visible_date"] = as_of.date()
    elif temporal.get("defaultBasis") != "REPORT_PERIOD" and temporal.get("dailyClose", False):
        visibility += f" AND {period} <= :ready_date"
        params["ready_date"] = (
            as_of.date()
            if (as_of.hour, as_of.minute) >= (17, 30)
            else as_of.date() - timedelta(days=1)
        )
    if end_period:
        visibility += f" AND {period} <= :end_period"
        params["end_period"] = day(end_period)
    metric_columns = ", ".join(
        identifier(m.physical_column) + f" AS metric_{i}" for i, m in enumerate(binding.metrics)
    )
    # Keep every visible revision of each selected period. Never cut through a period's versions.
    sql = f"""SELECT * FROM (
        SELECT {target} AS target_code, {period} AS period_key,
               {available} AS source_time, {version or available} AS source_version,
               {metric_columns},
               DENSE_RANK() OVER (PARTITION BY {target} ORDER BY {period} DESC) AS input_rank
        FROM {location}
        WHERE {target} IN ({placeholders}) AND {visibility}
    ) bounded WHERE input_rank <= :max_rows ORDER BY target_code, period_key, source_time, source_version LIMIT :input_cap"""
    return sql, params


def needs_history(sources, expressions, groups, as_of, calendar, end_period):
    """Expand only when the intentional SQL cutoff can hide a required point.

    A gap inside the fetched range stays a gap; expanding cannot fill an absent
    calendar/report period. TRADE_BAR alone searches older valid bars.
    """
    evaluator = Evaluator(sources, as_of, calendar, end_period)
    requests = [(e, None) for e in expressions]
    for group in groups:
        for c in group["conditions"]:
            requests.append((c["left"], c.get("observation")))
            if (c.get("right") or {}).get("kind") == "METRIC":
                requests.append((c["right"]["expression"], c.get("observation")))
    for exp, observation in requests:
        code = exp["metricCode"]
        if code not in sources:
            continue
        spec = evaluator.period_spec(exp, observation)
        if spec.get("raw") and not observation:
            continue
        axis = observation["window"] if observation else spec
        anchors = evaluator.anchors(
            [exp], axis, observation["window"]["length"] if observation else 1
        )
        rows = evaluator.canonical[code]
        if not anchors or not rows:
            return True
        agg = exp["aggregation"]
        count = 1 if agg["method"] == "NONE" else agg["window"]["length"] + (agg["method"] == "CGR")
        earliest = anchors[0]
        if spec["basis"] == "TRADE_BAR":
            if sum(p <= earliest and r.get("value") is not None for p, r in rows.items()) < count:
                return True
        elif spec["unit"] == "TRADE_DAY":
            days = [p for p in evaluator.calendar if p <= earliest]
            if len(days) >= count and min(rows) > days[-count]:
                return True
        else:
            for _ in range(count - 1):
                earliest = previous_period(earliest, spec["unit"])
            # A calendar representative may be several days before the bucket end.
            if spec["basis"] == "CALENDAR":
                earliest = previous_period(earliest, spec["unit"]) + timedelta(days=1)
            if min(rows) > earliest:
                return True
    return False


# 将受控 Dataset 读取与统一计算串联；每次请求均受并发、输入量和输出量限制。
class MetricAnalysisService:
    # 核对请求依赖与物理绑定完全一致后，才占用受限工作槽读取数据。
    async def evaluate(self, query: MetricAnalysisQuery):
        if query.effective_as_of_time.tzinfo is not None:
            raise ValueError("effectiveAsOfTime must be Shanghai local datetime")
        if len(set(query.target_codes)) != len(query.target_codes) or any(
            not c.strip() for c in query.target_codes
        ):
            raise ValueError("targetCodes must be unique and nonblank")
        expressions = validate_definition(
            query.expressions, query.condition_groups, query.group_operator
        )
        dependencies = {e["metricCode"] for e in expressions}
        supplied = [m.metric_code for b in query.bindings for m in b.metrics]
        if len(supplied) != len(set(supplied)) or set(supplied) != dependencies:
            raise ValueError("binding dependencies mismatch")
        # Serialize input validation/fetch/CPU through a bounded service worker budget.
        async with _WORKERS:
            return await asyncio.wait_for(self._evaluate(query, expressions), timeout=60)

    # 按 Dataset 分别取数，再在内存中按标的汇集依赖，保持单 Dataset 查询边界。
    async def _evaluate(self, query, expressions):
        calendar = await self._calendar(query) if query.calendar else []
        sources = {code: {} for code in query.target_codes}
        count = 0
        for binding in query.bindings:
            source_allowed(binding)
            engine = get_engine_by_schema(binding.schema_name)
            for code in query.target_codes:
                for metric in binding.metrics:
                    caps = dict(binding.temporal, **metric.capabilities)
                    sources[code][metric.metric_code] = dict(
                        rows=[], capabilities=caps, outputUnit=metric.output_unit
                    )
            # 从小窗口开始倍增；仅当 SQL 截断可能遮住所需历史点时继续扩展。
            bound = 16
            pending = list(query.target_codes)
            while pending:
                sql, params = history_sql(
                    binding, pending, query.effective_as_of_time, bound, query.end_period
                )
                async with engine.connect() as connection:
                    rows = (await connection.execute(text(sql), params)).mappings().all()
                count += len(rows) * len(binding.metrics)
                if count > MAX_INPUT_POINTS:
                    raise ValueError("analysis input point limit exceeded")
                more = set()
                # 扩容读取覆盖上轮结果，避免同一来源版本重复进入计算。
                for code in pending:
                    for metric in binding.metrics:
                        sources[code][metric.metric_code]["rows"] = []
                for row in rows:
                    code = row["target_code"]
                    if code not in pending:
                        raise ValueError("reader returned unexpected target")
                    if row["input_rank"] > bound:
                        more.add(code)
                        continue
                    for index, metric in enumerate(binding.metrics):
                        sources[code][metric.metric_code]["rows"].append(
                            dict(
                                periodKey=str(row["period_key"]),
                                sourceTime=str(row["source_time"]),
                                sourceVersion=str(row["source_version"]),
                                value=row[f"metric_{index}"],
                            )
                        )
                pending = [
                    code
                    for code in pending
                    if code in more
                    and needs_history(
                        {m.metric_code: sources[code][m.metric_code] for m in binding.metrics},
                        expressions,
                        query.condition_groups,
                        query.effective_as_of_time,
                        calendar,
                        query.end_period,
                    )
                ]
                if pending and bound == MAX_ROWS_PER_TARGET:
                    raise ValueError(
                        "per-target history limit exceeded; required window is incomplete"
                    )
                bound = min(bound * 2, MAX_ROWS_PER_TARGET)

        # CPU 计算移到线程池，避免窗口聚合占用异步事件循环。
        def calculate():
            targets = []
            response_count = 0
            for code in query.target_codes:
                evaluator = Evaluator(
                    sources[code], query.effective_as_of_time, calendar, query.end_period
                )
                result = evaluator.evaluate(
                    query.expressions,
                    query.condition_groups,
                    query.group_operator,
                    query.detail_level,
                )
                result.update(targetType=query.target_type, targetCode=code)
                if query.detail_level == "FULL":
                    response_count += sum(len(s["points"]) for s in result["inputSeries"].values())
                    response_count += sum(len(p) for p in result["observationPoints"].values())
                    if response_count > MAX_RESPONSE_POINTS:
                        raise ValueError("FULL response point limit exceeded")
                targets.append(result)
            return dict(
                schemaVersion=2,
                executionId=query.execution_id,
                planHash=query.plan_hash,
                calculationVersion=VERSION,
                targets=targets,
                complete=True,
                truncated=False,
            )

        return await run_in_threadpool(calculate)

    # 先验证日历逐日覆盖到截至日期，再提取开市日；不能用工作日推算交易日。
    async def _calendar(self, query):
        calendar = query.calendar
        location = table(calendar.schema_name, calendar.table_name)
        date_col, market_col, open_col = map(
            identifier, [calendar.date_column, calendar.market_column, calendar.open_column]
        )
        sql = f"SELECT {date_col} AS calendar_date, {open_col} AS is_open FROM {location} WHERE {market_col}=:market AND {date_col}<=:end_date ORDER BY {date_col} DESC LIMIT :limit"
        async with get_engine_by_schema(calendar.schema_name).connect() as connection:
            rows = (
                (
                    await connection.execute(
                        text(sql),
                        dict(
                            market=calendar.market_code,
                            end_date=query.effective_as_of_time.date(),
                            limit=MAX_CALENDAR_DAYS + 1,
                        ),
                    )
                )
                .mappings()
                .all()
            )
        dates = sorted(day(row["calendar_date"]) for row in rows)
        if (
            not dates
            or dates[-1] != query.effective_as_of_time.date()
            or any(b - a != timedelta(days=1) for a, b in zip(dates, dates[1:]))
        ):
            raise ValueError("exchange calendar coverage is incomplete or stale")
        return [row["calendar_date"] for row in rows if row["is_open"] == 1]
