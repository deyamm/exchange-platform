"""Bounded single-Dataset readers plus the one numerical evaluation path."""

from datetime import timedelta
import asyncio
import re
from sqlalchemy import text
from starlette.concurrency import run_in_threadpool

from app.schemas.analytics.metric_analysis import MetricAnalysisQuery
from app.service.analytics.expression_evaluator import (
    CompiledDefinition,
    Evaluator,
    VERSION,
    compile_definition,
    previous_period,
    sampling_key,
)

_IDENTIFIER = re.compile(r"^[A-Za-z_][A-Za-z0-9_]{0,63}$")
MAX_INPUT_POINTS = 100000
MAX_RESPONSE_POINTS = 10000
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


def history_sql(binding, codes, as_of, read_range):
    """Read one Dataset's explicit Java-planned SQL period range."""
    location = table(binding.schema_name, binding.table_name)
    target = identifier(binding.target_code_column)
    temporal = binding.temporal.model_dump(by_alias=True, exclude_none=True)
    period = identifier(temporal.get("periodColumn", binding.data_time_column))
    available = identifier(
        temporal.get("availableTimeColumn", binding.data_time_column)
    )
    version = (
        identifier(temporal["versionColumn"]) if temporal.get("versionColumn") else None
    )
    params = {f"target_{i}": code for i, code in enumerate(codes)}
    params.update(
        as_of=as_of,
        start_inclusive=read_range.start_inclusive,
        end_exclusive=read_range.end_exclusive,
        input_cap=MAX_INPUT_POINTS + 1,
    )
    placeholders = ",".join(":" + name for name in params if name.startswith("target_"))
    visibility = f"{available} <= :as_of"
    if binding.read_range.available_before is not None:
        visibility = f"{available} < :available_before"
        params["available_before"] = binding.read_range.available_before
    metric_columns = ", ".join(
        identifier(m.physical_column) + f" AS metric_{i}"
        for i, m in enumerate(binding.metrics)
    )
    # Keep every visible revision of each selected period; canonicalization picks the latest.
    sql = f"""SELECT {target} AS target_code, {period} AS period_key,
               {available} AS source_time, {version or available} AS source_version,
               {metric_columns}
        FROM {location}
        WHERE {target} IN ({placeholders})
          AND {period} >= :start_inclusive AND {period} < :end_exclusive
          AND {visibility}
        ORDER BY target_code, period_key, source_time, source_version
        LIMIT :input_cap"""
    return sql, params


def needs_history(evaluator, requests, read_start):
    """Check the SQL boundary, not the oldest returned row.

    Missing points inside a complete calendar/report range stay missing. Only
    TRADE_BAR and latest-raw requests may search older available source rows.
    """
    for exp, observation in requests:
        code = exp["metricCode"]
        spec = evaluator.period_spec(exp, observation)
        rows = evaluator.canonical[code]
        if spec.get("raw") and not observation:
            if not rows:
                return True
            continue
        anchors = evaluator.anchors(
            [exp],
            spec,
            (
                observation["window"]["length"]
                if observation
                else exp.get("displayLength", 1)
            ),
        )
        if not anchors:
            return True
        aggregation = exp["aggregation"]
        count = (
            1
            if aggregation["method"] == "NONE"
            else aggregation["window"]["length"] + (aggregation["method"] == "CGR")
        )
        earliest = anchors[0]
        if spec["basis"] == "TRADE_BAR":
            if (
                sum(
                    p <= earliest and r.get("value") is not None
                    for p, r in rows.items()
                )
                < count
            ):
                return True
            continue
        if spec["unit"] == "TRADE_DAY":
            days = [p for p in evaluator.calendar if p <= earliest]
            if len(days) < count:
                raise ValueError(
                    "planned exchange calendar does not cover required inputs"
                )
            earliest = days[-count]
        else:
            for _ in range(count - 1):
                earliest = evaluator.previous(earliest, spec)
            if spec["basis"] == "CALENDAR" and spec["unit"] != "DAY":
                earliest = evaluator.previous(earliest, spec) + timedelta(days=1)
            if spec.get("valueMode") == "QUARTER" and spec.get("reportType") != "Q1":
                earliest = previous_period(earliest, "QUARTER")
        if read_start > earliest:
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
        definition = compile_definition(
            query.expressions, query.condition_groups, query.group_operator
        )
        dependencies = {e["metricCode"] for e in definition.expressions}
        supplied = [m.metric_code for b in query.bindings for m in b.metrics]
        if len(supplied) != len(set(supplied)) or set(supplied) != dependencies:
            raise ValueError("binding dependencies mismatch")
        # Serialize input validation/fetch/CPU through a bounded service worker budget.
        async with _WORKERS:
            return await asyncio.wait_for(self._evaluate(query, definition), timeout=60)

    # 按 Dataset 分别取数，再在内存中按标的汇集依赖，保持单 Dataset 查询边界。
    async def _evaluate(
        self, query: MetricAnalysisQuery, definition: CompiledDefinition
    ):
        calendar = self._calendar(query) if query.calendar else []
        sources = {code: {} for code in query.target_codes}
        evaluators = {
            code: Evaluator(
                sources[code],
                query.effective_as_of_time,
                calendar,
                (
                    min(row.cal_date for row in query.calendar.rows)
                    if query.calendar
                    else None
                ),
                (
                    max(row.cal_date for row in query.calendar.rows)
                    if query.calendar
                    else None
                ),
            )
            for code in query.target_codes
        }
        count = 0
        # 每个 binding 是一个独立的 Dataset，按标的汇集依赖，避免跨 Dataset 查询。
        for binding in query.bindings:
            engine = get_engine_by_schema(binding.schema_name)
            for metric in binding.metrics:
                caps = dict(
                    binding.temporal.model_dump(by_alias=True, exclude_none=True),
                    **metric.capabilities.model_dump(by_alias=True, exclude_none=True),
                )
                for code in query.target_codes:
                    sources[code][metric.metric_code] = dict(
                        rows=[], capabilities=caps, outputUnit=metric.output_unit
                    )
            codes = {m.metric_code for m in binding.metrics}
            requests = [
                (e, o)
                for e, o in definition.history_requests
                if e["metricCode"] in codes
            ]
            ranges = [binding.read_range, *binding.read_range.fallback_ranges]
            pending = list(query.target_codes)
            for read_range in ranges:
                if not pending:
                    break
                sql, params = history_sql(
                    binding, pending, query.effective_as_of_time, read_range
                )
                async with engine.connect() as connection:
                    result = await connection.execute(text(sql), params)
                    rows = result.mappings().all()

                count += len(rows) * len(binding.metrics)
                if count > MAX_INPUT_POINTS:
                    raise ValueError("analysis input point limit exceeded")
                pending_codes = set(pending)
                # A wider query replaces earlier rows, retaining every visible revision.
                for code in pending:
                    for metric in binding.metrics:
                        sources[code][metric.metric_code]["rows"] = []
                for row in rows:
                    code = row["target_code"]
                    if code not in pending_codes:
                        raise ValueError("reader returned unexpected target")
                    for index, metric in enumerate(binding.metrics):
                        sources[code][metric.metric_code]["rows"].append(
                            dict(
                                periodKey=str(row["period_key"]),
                                sourceTime=str(row["source_time"]),
                                sourceVersion=str(row["source_version"]),
                                value=row[f"metric_{index}"],
                            )
                        )
                for code in pending:
                    evaluators[code].load_sources(
                        {
                            m.metric_code: sources[code][m.metric_code]
                            for m in binding.metrics
                        }
                    )
                pending = [
                    code
                    for code in pending
                    if needs_history(
                        evaluators[code], requests, read_range.start_inclusive
                    )
                ]

            # Exhausted ranges are unknown input, even for IS_NULL. A missing point
            # inside a fully covered strict window remains normal MISSING instead.
            for code in pending:
                evaluator = evaluators[code]
                for expression, observation in requests:
                    if needs_history(
                        evaluator,
                        [(expression, observation)],
                        read_range.start_inclusive,
                    ):
                        spec = evaluator.period_spec(expression, observation)
                        evaluator.incomplete_history.add(
                            (expression["id"], sampling_key(spec))
                        )

        # CPU 计算移到线程池，避免窗口聚合占用异步事件循环。
        def calculate():
            targets, metadata = [], {}
            response_count = 0
            for code in query.target_codes:
                evaluator = evaluators[code]
                result = evaluator.evaluate_compiled(definition, query.detail_level)
                if query.detail_level in {"FULL", "AUTO"}:
                    response_count += sum(
                        len(s["points"]) for s in result["inputSeries"].values()
                    )
                    response_count += sum(
                        len(p) for p in result["observationPoints"].values()
                    )
                    response_count += sum(
                        len(v.get("displayPoints", []))
                        for v in result["expressionValues"].values()
                    )
                    limit = (
                        MAX_INPUT_POINTS
                        if query.detail_level == "AUTO"
                        else MAX_RESPONSE_POINTS
                    )
                    if response_count > limit:
                        raise ValueError(
                            query.detail_level
                            + " analysis detail point limit exceeded; reduce scope or periods"
                        )
                # 同一批标的共享指标、表达式、条件及采样定义，只在批次顶层返回一次。
                current = result.pop("metadata")
                if not metadata:
                    metadata = current
                else:
                    metadata["series"].update(current["series"])
                result.pop("effectiveAsOfTime", None)
                targets.append(dict(result, targetCode=code))
            return {
                "schemaVersion": 2,
                "executionId": query.execution_id,
                "planHash": query.plan_hash,
                "calculationVersion": VERSION,
                "targetType": query.target_type,
                "effectiveAsOfTime": query.effective_as_of_time.isoformat(),
                "complete": True,
                "truncated": False,
                "metadata": metadata,
                "targets": targets,
            }

        return await run_in_threadpool(calculate)

    def _calendar(self, query):
        """校验统一主数据快照逐日覆盖、前一交易日链，再提取开市日。"""
        from app.utils.datetime_utils import validate_calendar

        through = max(row.cal_date for row in query.calendar.rows)
        if through < query.effective_as_of_time.date():
            raise ValueError("MARKET_TRADE_CAL coverage is incomplete or stale")
        return validate_calendar(query.calendar.rows, through)
