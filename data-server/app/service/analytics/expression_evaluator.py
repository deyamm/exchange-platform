"""Finite temporal metric evaluator. No database or application bootstrap imports.

All numeric operands and returned numeric values use Decimal, precision 34 and
18 fractional digits. A missing input is distinct from an invalid computation.
"""

from calendar import monthrange
from datetime import date, datetime, time, timedelta
from decimal import (
    Decimal,
    DecimalException,
    InvalidOperation,
    localcontext,
    ROUND_HALF_EVEN,
)
from hashlib import sha256
from dataclasses import dataclass
import json

from app.utils.datetime_utils import to_date

VERSION = "temporal-v4-report-series"
UNITS = {"DAY", "TRADE_DAY", "WEEK", "MONTH", "QUARTER", "HALF_YEAR", "YEAR"}
METHODS = {"NONE", "AVG", "SUM", "MIN", "MAX", "GEO_AVG", "CGR"}
OPERATORS = {
    "GT",
    "GTE",
    "LT",
    "LTE",
    "EQ",
    "NE",
    "IN",
    "NOT_IN",
    "IS_NULL",
    "IS_NOT_NULL",
}
QUANTUM = Decimal("1e-18")


# 对字典键排序后生成稳定摘要，用于跨语言计划校验及输入证据标识。
def digest(value):
    def safe(v):
        if isinstance(v, dict):
            return {str(k): safe(x) for k, x in v.items()}
        if isinstance(v, (list, tuple)):
            return [safe(x) for x in v]
        return v

    return sha256(
        json.dumps(
            safe(value),
            sort_keys=True,
            separators=(",", ":"),
            default=str,
            ensure_ascii=False,
        ).encode()
    ).hexdigest()


# 只接受有限十进制值；布尔值不能作为 0/1 隐式参与计算。
def number(value):
    if isinstance(value, bool):
        raise ValueError("boolean is not a number")
    result = Decimal(str(value))
    if not result.is_finite():
        raise ValueError("non-finite value")
    return result


# 数值统一为 34 位精度、18 位小数的字符串，避免 JSON 浮点传输损失精度。
def normalized(value):
    with localcontext() as ctx:
        ctx.prec = 34
        ctx.rounding = ROUND_HALF_EVEN
        return format(number(value).quantize(QUANTUM), "f")


# 仅记录公告日期时，从次日零点起可见；其余时间均按上海本地时间解释。
def visible_time(value, date_only=False):
    if date_only:
        return datetime.combine(to_date(value) + timedelta(days=1), time.min)
    if isinstance(value, datetime):
        return value
    if isinstance(value, date) or len(str(value)) in (8, 10):
        return datetime.combine(to_date(value), time.min)
    result = datetime.fromisoformat(str(value))
    if result.tzinfo is not None:
        raise ValueError("use local Asia/Shanghai time consistently")
    return result


# 区分报告周期、自然周期和有效日线；连续观察不能跳过缺失日线。
def validate_window(window, observation=False):
    if not isinstance(window, dict) or set(window) != {"length", "unit", "basis"}:
        raise ValueError("window requires length, unit and basis")
    n, unit, basis = window["length"], window["unit"], window["basis"]
    if isinstance(n, bool) or not isinstance(n, int) or not 1 <= n <= 10000:
        raise ValueError("window.length must be between 1 and 10000")
    if unit not in UNITS or basis not in {"CALENDAR", "REPORT_PERIOD", "TRADE_BAR"}:
        raise ValueError("unsupported window")
    if basis == "TRADE_BAR" and (unit != "TRADE_DAY" or observation):
        raise ValueError("TRADE_BAR is only for daily aggregation")


# 语义键忽略界面实例 ID，使相同表达式可复用计算结果。
def expression_key(expression):
    return digest(
        {k: v for k, v in expression.items() if k not in {"id", "expressionKey"}}
    )


# 只允许当前聚合方法适用的参数，防止切换方法后残留参数改变定义。
def validate_expression(expression):
    if not isinstance(expression, dict) or set(expression) - {
        "id",
        "metricCode",
        "aggregation",
        "samplePeriod",
        "financial",
        "displayLength",
        "expressionKey",
    }:
        raise ValueError("invalid expression fields")
    if not expression.get("metricCode") or not expression.get("id"):
        raise ValueError("expression id and metricCode required")
    financial = expression.get("financial")
    if financial is not None and (
        not isinstance(financial, dict)
        or set(financial) != {"reportType", "valueMode"}
        or financial["reportType"] not in {"Q1", "H1", "Q3", "ANNUAL"}
        or financial["valueMode"] not in {"REPORTED", "QUARTER"}
    ):
        raise ValueError("invalid financial report selection")
    length = expression.get("displayLength", 1)
    if (
        isinstance(length, bool)
        or not isinstance(length, int)
        or not 1 <= length <= 10000
    ):
        raise ValueError("displayLength must be between 1 and 10000")
    agg = expression.get("aggregation", {})
    method = agg.get("method")
    if method not in METHODS:
        raise ValueError("unsupported aggregation")
    fields = {"method"} if method == "NONE" else {"method", "window"}
    if method == "GEO_AVG":
        fields.add("geometricMode")
        if agg.get("geometricMode") not in {"VALUE", "GROWTH_FACTOR"}:
            raise ValueError("geometricMode required")
    if method == "CGR":
        fields.add("rateBasis")
        if agg.get("rateBasis") not in {"PER_PERIOD", "ANNUALIZED"}:
            raise ValueError("rateBasis required")
    if set(agg) != fields:
        raise ValueError("aggregation has missing or inapplicable fields")
    if method != "NONE":
        validate_window(agg["window"])
    sample = expression.get("samplePeriod")
    if sample:
        if set(sample) != {"unit", "basis"} or sample["basis"] == "TRADE_BAR":
            raise ValueError("invalid samplePeriod")
        validate_window(dict(sample, length=1))
        if method != "NONE" and sample != {
            k: agg["window"][k] for k in ("unit", "basis")
        }:
            raise ValueError("samplePeriod must agree with aggregation window")
    key = expression_key(expression)
    if expression.get("expressionKey") and expression["expressionKey"] != key:
        raise ValueError("expressionKey mismatch")
    return key


@dataclass
class CompiledDefinition:
    expressions: list
    groups: list
    group_operator: str
    keys: dict
    history_requests: list


# 汇总独立表达式和条件两侧依赖，同时验证 ID、操作数及条件连接符。
def compile_definition(expressions, groups, group_operator):
    if group_operator not in {"AND", "OR"}:
        raise ValueError("invalid groupOperator")
    registry = {}
    conditions = set()
    all_expressions = list(expressions)
    for group in groups:
        if set(group) != {"conditions"} or not group["conditions"]:
            raise ValueError("empty or invalid condition group")
        for index, condition in enumerate(group["conditions"]):
            if set(condition) - {
                "id",
                "left",
                "right",
                "operator",
                "observation",
                "nextOperator",
            }:
                raise ValueError("invalid condition fields")
            if not condition.get("id") or condition["id"] in conditions:
                raise ValueError("condition IDs must be unique")
            conditions.add(condition["id"])
            op = condition.get("operator")
            if op not in OPERATORS:
                raise ValueError("unsupported operator")
            link = condition.get("nextOperator")
            if index == len(group["conditions"]) - 1:
                if link is not None:
                    raise ValueError("last condition must not have nextOperator")
            elif link not in {"AND", "OR"}:
                raise ValueError("nextOperator required")
            all_expressions.append(condition["left"])
            right = condition.get("right")
            if op in {"IS_NULL", "IS_NOT_NULL"}:
                if right is not None:
                    raise ValueError("null operator has no right operand")
            else:
                if not isinstance(right, dict) or right.get("kind") not in {
                    "METRIC",
                    "CONSTANT",
                }:
                    raise ValueError("right operand required")
                if right["kind"] == "METRIC":
                    if set(right) != {"kind", "expression"} or op in {"IN", "NOT_IN"}:
                        raise ValueError("invalid metric operand")
                    all_expressions.append(right["expression"])
                elif set(right) != {"kind", "value"} or right["value"] is None:
                    raise ValueError("constant value required")
                elif op in {"IN", "NOT_IN"} and (
                    not isinstance(right["value"], list) or not right["value"]
                ):
                    raise ValueError("IN requires a nonempty constant array")
                elif op in {"GT", "GTE", "LT", "LTE"}:
                    try:
                        number(right["value"])
                    except (ValueError, InvalidOperation):
                        raise ValueError(
                            "ordered comparisons require a finite numeric constant"
                        )
            observation = condition.get("observation")
            if observation:
                if (
                    set(observation) != {"mode", "window"}
                    or observation["mode"] != "ALL"
                ):
                    raise ValueError("only ALL observation supported")
                validate_window(observation["window"], observation=True)
    if len(all_expressions) > 200 or len(conditions) > 100:
        raise ValueError("too many expressions or conditions")
    for expression in all_expressions:
        key = validate_expression(expression)
        previous = registry.get(expression["id"])
        if previous and previous != key:
            raise ValueError("conflicting expression ID")
        registry[expression["id"]] = key
    if not registry:
        raise ValueError("at least one expression required")
    requests = [(e, None) for e in all_expressions]
    for group in groups:
        for condition in group["conditions"]:
            if condition.get("observation"):
                requests.append((condition["left"], condition["observation"]))
                if (condition.get("right") or {}).get("kind") == "METRIC":
                    requests.append((condition["right"]["expression"], condition["observation"]))
    return CompiledDefinition(all_expressions, groups, group_operator, registry, requests)


def aggregate(values, aggregation, periods_per_year=None):
    """Returns (decimal string, status). N CGR intervals require N+1 points."""
    method = aggregation["method"]
    expected = (
        1 if method == "NONE" else aggregation["window"]["length"] + (method == "CGR")
    )
    if len(values) != expected or any(value is None for value in values):
        return None, "MISSING"
    with localcontext() as ctx:
        ctx.prec = 34
        ctx.rounding = ROUND_HALF_EVEN
        try:
            numbers = [number(value) for value in values]
            if method == "NONE":
                result = numbers[0]
            elif method == "AVG":
                result = sum(numbers) / len(numbers)
            elif method == "SUM":
                result = sum(numbers)
            elif method == "MIN":
                result = min(numbers)
            elif method == "MAX":
                result = max(numbers)
            elif method == "GEO_AVG":
                growth = aggregation["geometricMode"] == "GROWTH_FACTOR"
                factors = [n + 1 if growth else n for n in numbers]
                if any(n <= 0 for n in factors):
                    return None, "INVALID_GEOMETRIC_DOMAIN"
                # 在对数域求几何均值；增长率先转为增长因子，计算后再减 1。
                result = (sum((n.ln() for n in factors), Decimal(0)) / len(factors)).exp() - (
                    1 if growth else 0
                )
            elif method == "CGR":
                if numbers[0] <= 0 or numbers[-1] <= 0:
                    return None, "INVALID_GROWTH_DOMAIN"
                factor = 1
                if aggregation["rateBasis"] == "ANNUALIZED":
                    factor = periods_per_year
                    if factor is None or number(factor) <= 0:
                        raise ValueError("periodsPerYear required for annualization")
                # CGR 仅由首尾值和间隔数决定；中间点仍须存在，以证明窗口完整。
                result = (
                    (numbers[-1].ln() - numbers[0].ln())
                    * number(factor)
                    / (len(numbers) - 1)
                ).exp() - 1
            else:
                raise ValueError("unsupported aggregation")
            return normalized(result), "VALID"
        except (DecimalException, ValueError, OverflowError):
            return None, "INVALID_NUMERIC_VALUE"


# 三态逻辑保留 UNKNOWN：AND 中 FALSE 优先，OR 中 TRUE 优先。
def logic(left, right, operator):
    if operator == "AND":
        return (
            "FALSE"
            if "FALSE" in (left, right)
            else "UNKNOWN" if "UNKNOWN" in (left, right) else "TRUE"
        )
    return (
        "TRUE"
        if "TRUE" in (left, right)
        else "UNKNOWN" if "UNKNOWN" in (left, right) else "FALSE"
    )


# 缺失值和非法计算结果分别处理；非法结果即使参与空值判断也仍为 UNKNOWN。
def compare(left, right, operator):
    # A bounded read that could hide older inputs is not proof of a null value.
    if (
        left.get("inputComplete") is False
        or (right or {}).get("inputComplete") is False
    ):
        return "UNKNOWN"
    if operator in {"IS_NULL", "IS_NOT_NULL"}:
        if left["status"] not in {"VALID", "MISSING"}:
            return "UNKNOWN"
        matched = left["status"] == "MISSING"
        return "TRUE" if matched == (operator == "IS_NULL") else "FALSE"
    if left["status"] != "VALID" or right["status"] != "VALID":
        return "UNKNOWN"
    a, b = left["value"], right["value"]

    def equal(x, y):
        try:
            if left.get("dataType", "NUMBER") != "NUMBER":
                return type(x) is type(y) and x == y
            return number(x) == number(y)
        except (InvalidOperation, ValueError):
            return type(x) is type(y) and x == y

    try:
        if operator in {"IN", "NOT_IN"}:
            found = any(equal(a, value) for value in b)
            matched = found == (operator == "IN")
        elif operator in {"EQ", "NE"}:
            matched = equal(a, b) == (operator == "EQ")
        else:
            if left.get("dataType", "NUMBER") != "NUMBER":
                raise ValueError("ordered comparisons require numeric values")
            a, b = number(a), number(b)
            matched = {"GT": a > b, "GTE": a >= b, "LT": a < b, "LTE": a <= b}[operator]
        return "TRUE" if matched else "FALSE"
    except (InvalidOperation, ValueError, TypeError):
        return "UNKNOWN"


def previous_period(value, unit):
    if unit == "DAY":
        return value - timedelta(days=1)
    if unit == "WEEK":
        return value - timedelta(days=7)
    months = {"MONTH": 1, "QUARTER": 3, "HALF_YEAR": 6, "YEAR": 12}[unit]
    index = value.year * 12 + value.month - 1 - months
    year, month = divmod(index, 12)
    return date(year, month + 1, monthrange(year, month + 1)[1])


def bucket_end(value, unit):
    if unit in {"TRADE_DAY", "DAY"}:
        return value
    if unit == "WEEK":
        return value + timedelta(days=6 - value.weekday())
    size = {"MONTH": 1, "QUARTER": 3, "HALF_YEAR": 6, "YEAR": 12}[unit]
    month = ((value.month - 1) // size + 1) * size
    return date(value.year, month, monthrange(value.year, month)[1])


def supported_period(caps, spec):
    """单位和依据必须匹配同一服务端生成的周期选项。"""
    return any(
        p["unit"] == spec["unit"] and spec["basis"] in p["bases"]
        for p in caps.get("periods", [])
    )


def caps_unit(source):
    """来源同频数据使用自身期间末日，不强制查找交易日代表。"""
    return source.get("capabilities", {}).get("sourceUnit")


def raw_value(value, data_type):
    """非数值原值按类型规范化，保留文本前导零和布尔类型。"""
    if value is None:
        return None, "MISSING"
    try:
        if data_type == "DATE":
            return to_date(value).isoformat(), "VALID"
        if data_type == "DATETIME":
            return visible_time(value).isoformat(), "VALID"
        if data_type == "BOOLEAN":
            if value in (True, 1, "1", "true", "True"):
                return True, "VALID"
            if value in (False, 0, "0", "false", "False"):
                return False, "VALID"
            raise ValueError("invalid boolean")
        return str(value), "VALID"
    except (ValueError, TypeError):
        return None, "INVALID_NUMERIC_VALUE"


def sampling_key(spec):
    """观察是否保留缺口只影响观察位置，不改变底层采样序列的缓存身份。"""
    return digest({key: value for key, value in spec.items() if key != "observation"})


class Evaluator:
    """Evaluate one target using already bounded, trusted source rows.

    sources[metricCode] = {rows:[{periodKey,value,sourceTime,sourceVersion}],
                          capabilities:{...}, outputUnit:...}
    calendar is an explicit sequence of actual open dates, never weekdays.
    """

    def __init__(
        self, sources, as_of, calendar=None, calendar_start=None, calendar_end=None
    ):
        self.as_of = visible_time(as_of)
        self.calendar_start = to_date(calendar_start) if calendar_start else None
        self.calendar_end = to_date(calendar_end) if calendar_end else None
        self.calendar = sorted(set(to_date(d) for d in calendar or []))
        self.sources = sources
        self.canonical = {}
        self.used = {}
        self.series_metadata = {}
        self.expression_cache = {}
        self.expression_keys = {}
        # The reader records only request axes still incomplete after all fallbacks.
        self.incomplete_history = set()
        self.checked_capabilities = set()
        self.work_points = 0
        self.cache = {}
        self.load_sources(sources)

    def load_sources(self, sources):
        """Normalize each fetched Dataset once, shared by probing and evaluation."""
        self.sources.update(sources)
        self.cache.clear()
        self.expression_cache.clear()
        self.checked_capabilities.clear()
        self.used.clear()
        self.series_metadata.clear()
        self.work_points = 0
        # 先过滤截至时间不可见的修订，再按可见时间和版本选出每期唯一值。
        for code, source in sources.items():
            caps = source.get("capabilities", {})
            rows = {}
            for raw in source["rows"]:
                period = to_date(raw["periodKey"])
                available = visible_time(
                    raw.get("sourceTime", raw["periodKey"]),
                    caps.get("availableDateOnly", False)
                    and not caps.get("dailyClose", False),
                )
                if (
                    available > self.as_of
                    or period > self.as_of.date()
                    or caps.get("dailyClose", False)
                    and period == self.as_of.date()
                    and self.as_of.time() < time(17, 30)
                ):
                    continue
                row = dict(raw, periodKey=period.isoformat())
                if (
                    caps.get("dataType") == "NUMBER"
                    and row.get("value") is not None
                    and caps.get("inputScale", "1") != "1"
                ):
                    try:
                        with localcontext() as context:
                            context.prec = 34
                            row["value"] = normalized(
                                number(row["value"])
                                * number(caps.get("inputScale", "1"))
                            )
                    except (ValueError, DecimalException):
                        # 换算失败不能退回未换算的源值，否则会产生单位错误的有效结果。
                        row["value"] = "INVALID"
                version = str(raw.get("sourceVersion", ""))
                try:
                    version_key = (0, number(version))
                except (ValueError, InvalidOperation):
                    version_key = (1, version)
                order = (available, version_key)
                if (
                    period in rows
                    and order == rows[period][0]
                    and row.get("value") != rows[period][1].get("value")
                ):
                    raise ValueError("ambiguous duplicate period version")
                if period not in rows or order > rows[period][0]:
                    rows[period] = (order, row)
            self.canonical[code] = {p: r for p, (_, r) in rows.items()}

    # 解析采样轴，并确保连续观察的频率与表达式采样频率兼容。
    def period_spec(self, expression, observation=None):
        agg = expression["aggregation"]
        spec = expression.get("samplePeriod") or agg.get("window")
        caps = self.sources[expression["metricCode"]].get("capabilities", {})
        financial = expression.get("financial")
        if financial is None and caps.get("reportTypes"):
            financial = {"reportType": "ANNUAL", "valueMode": "REPORTED"}
        if financial:
            if observation and (
                observation["window"]["unit"] != "YEAR"
                or observation["window"]["basis"] != "REPORT_PERIOD"
            ):
                raise ValueError(
                    "financial observations must use the selected report annually"
                )
            return dict(unit="YEAR", basis="REPORT_PERIOD", **financial)
        if observation:
            axis = observation["window"]
            if not supported_period(caps, axis):
                raise ValueError(
                    "metric does not declare requested observation capability"
                )
            if spec and not (
                spec["unit"] == axis["unit"]
                and (
                    spec["basis"] == axis["basis"]
                    or spec["basis"] == "TRADE_BAR"
                    and axis["basis"] == "CALENDAR"
                )
            ):
                raise ValueError("incompatible observation frequency")
            return dict(
                {k: (spec or axis)[k] for k in ("unit", "basis")},
                observation=True,
                includePartial=caps.get("dailyClose", False)
                and caps.get("semanticType") == "PRICE"
                and agg["method"] not in {"NONE", "CGR"},
            )
        if spec:
            return dict(
                {k: spec[k] for k in ("unit", "basis")},
                includePartial=caps.get("dailyClose", False)
                and caps.get("semanticType") == "PRICE"
                and agg["method"] not in {"NONE", "CGR"},
            )
        return (
            {k: spec[k] for k in ("unit", "basis")}
            if spec
            else {
                "unit": caps.get("defaultPeriod", {}).get("unit", "TRADE_DAY"),
                "basis": caps.get("defaultPeriod", {}).get("basis", "CALENDAR"),
                "raw": True,
            }
        )

    def check_capability(self, expression, spec):
        """消费 Java 编译的类型策略，仅保留方法、模式和时间轴校验。"""
        caps = self.sources[expression["metricCode"]].get("capabilities", {})
        if expression.get("financial") and not caps.get("financial"):
            raise ValueError("financial selection requires a financial source")
        if spec.get("reportType"):
            if spec["reportType"] not in caps.get("reportTypes", []):
                raise ValueError("source does not provide selected report type")
            if expression["aggregation"]["method"] == "GEO_AVG":
                raise ValueError("financial geometric mean is not supported")
        aggregation = expression["aggregation"]
        method = aggregation["method"]
        if method not in caps.get("methods", []):
            raise ValueError("metric type does not support requested method")
        if (
            method != "NONE" or expression.get("samplePeriod")
        ) and not supported_period(caps, spec):
            raise ValueError("source frequency does not support requested period")
        if spec["basis"] == "REPORT_PERIOD" and not caps.get("availableTimeColumn"):
            raise ValueError("report availability metadata required")
        if method == "GEO_AVG" and aggregation["geometricMode"] not in caps.get(
            "geometricModes", []
        ):
            raise ValueError("metric semantic type does not support geometric mode")

    def financial_end(self, spec):
        """按固定披露期限计算所有标的共同使用的最新报告年份。"""
        report = spec["reportType"]
        year = self.as_of.year
        while True:
            boundary = {
                "Q1": datetime(year, 5, 1),
                "H1": datetime(year, 9, 1),
                "Q3": datetime(year, 11, 1),
                "ANNUAL": datetime(year + 1, 5, 1),
            }[report]
            if boundary <= self.as_of:
                month = {"Q1": 3, "H1": 6, "Q3": 9, "ANNUAL": 12}[report]
                return date(year, month, monthrange(year, month)[1])
            year -= 1

    def previous(self, value, spec):
        """财务只回退同类报告的一年，其余来源按采样周期回退。"""
        if spec.get("reportType"):
            return value.replace(year=value.year - 1)
        return previous_period(value, spec["unit"])

    def ready_days(self):
        """当日日线自上海时间 17:30 起才进入可用范围。"""
        return [
            p
            for p in self.calendar
            if p < self.as_of.date()
            or p == self.as_of.date()
            and self.as_of.time() >= time(17, 30)
        ]

    def complete_end(self, unit):
        """结合本周期全部计划交易日判断完成，不能把缺少未来日历误判为完成。"""
        end = bucket_end(self.as_of.date(), unit)
        if self.calendar_end is not None and self.calendar_end < end:
            raise ValueError("exchange calendar must cover the requested period end")
        planned = [p for p in self.calendar if bucket_end(p, unit) == end]
        if planned and planned[-1] in self.ready_days():
            return end
        return previous_period(end, unit)

    # 财务序列先按同年报告差分，再按所选报告位置逐年聚合。
    def series(self, code, spec):
        cache_key = (code, sampling_key(spec))
        if cache_key in self.cache:
            return self.cache[cache_key]
        rows = self.canonical[code]
        unit, basis = spec["unit"], spec["basis"]
        if spec.get("reportType"):
            month = {"Q1": 3, "H1": 6, "Q3": 9, "ANNUAL": 12}[spec["reportType"]]
            result = {}
            for period, row in rows.items():
                if period.month != month or period != date(
                    period.year, month, monthrange(period.year, month)[1]
                ):
                    continue
                value = row.get("value")
                dependencies = [dict(row)]
                if spec["valueMode"] == "QUARTER" and month != 3:
                    previous = date(
                        period.year, month - 3, monthrange(period.year, month - 3)[1]
                    )
                    prior = rows.get(previous)
                    dependencies.append(
                        dict(prior or {}, periodKey=previous.isoformat())
                    )
                    if value is None or prior is None or prior.get("value") is None:
                        value = None
                    else:
                        try:
                            with localcontext() as context:
                                context.prec = 34
                                value = normalized(
                                    number(value) - number(prior["value"])
                                )
                        except (ValueError, DecimalException):
                            value = "INVALID"
                result[period] = dict(
                    row,
                    value=value,
                    reportInputs=dependencies,
                    reportType=spec["reportType"],
                    valueMode=spec["valueMode"],
                )
        elif spec.get("raw") or unit in {"TRADE_DAY", "DAY"}:
            result = rows
        elif basis == "REPORT_PERIOD" or caps_unit(self.sources[code]) == unit:
            result = {p: r for p, r in rows.items() if p == bucket_end(p, unit)}
        else:
            if not self.calendar:
                raise ValueError("real exchange calendar required")
            representatives = {}
            ready = set(self.ready_days())
            for trading_day in self.calendar:
                representatives[bucket_end(trading_day, unit)] = trading_day
            result = {
                end: rows[p]
                for end, p in representatives.items()
                if p in ready and p in rows
            }
            if spec.get("includePartial"):
                current = bucket_end(self.as_of.date(), unit)
                available = [
                    p
                    for p in rows
                    if p in ready
                    and bucket_end(p, unit) == current
                    and rows[p].get("value") is not None
                ]
                if available:
                    latest = max(available)
                    result[current] = dict(
                        rows[latest], partial=representatives.get(current) != latest
                    )
        self.cache[cache_key] = result
        return result

    # 预期观察位置独立于各标的是否已有数据，缺年、缺日不得跳过。
    def anchors(self, expressions, spec, count):
        if spec.get("reportType"):
            end = self.financial_end(spec)
        elif spec.get("raw"):
            points = [
                p for exp in expressions for p in self.canonical[exp["metricCode"]]
            ]
            return sorted(set(points))[-count:]
        elif spec["basis"] == "REPORT_PERIOD":
            raise ValueError(
                "financial sources must declare report types and use an annual report selection"
            )
        elif spec["unit"] == "TRADE_DAY":
            ready = self.ready_days()
            if not self.calendar:
                raise ValueError("real exchange calendar required")
            return ready[-count:]
        elif spec["unit"] == "DAY":
            end = self.as_of.date()
        elif any(
            self.sources[exp["metricCode"]].get("capabilities", {}).get("dailyClose")
            for exp in expressions
        ):
            end = self.complete_end(spec["unit"])
            if spec.get("includePartial"):
                current = bucket_end(self.as_of.date(), spec["unit"])
                # Whether the current period has started depends on the calendar, not a target's missing value.
                started = any(
                    bucket_end(p, spec["unit"]) == current for p in self.ready_days()
                )
                has_data = any(
                    current in self.series(exp["metricCode"], spec)
                    for exp in expressions
                )
                if started and (spec.get("observation") or has_data):
                    end = current
        else:
            end = bucket_end(self.as_of.date(), spec["unit"])
            if end >= self.as_of.date():
                end = previous_period(end, spec["unit"])
        result = [end]
        for _ in range(count - 1):
            result.append(self.previous(result[-1], spec))
        return sorted(result)

    def trading_periods_per_year(self):
        """交易日年化使用上一完整自然年的实际开市日数量，无可编辑年化配置。"""
        if not hasattr(self, "_annual_trading_periods"):
            year = self.as_of.year - 1
            start = date(year, 1, 1)
            self._annual_trading_periods = (
                None
                if self.calendar_start is None or self.calendar_start > start
                else sum(current.year == year for current in self.calendar)
            )
        return self._annual_trading_periods

    # 在指定观察点计算窗口值，并记录实际使用的输入及预热数据作为证据。
    def evaluate_expression(self, expression, anchor, spec):
        eid = expression["id"]
        if eid not in self.expression_keys:
            self.expression_keys[eid] = expression_key(expression)
        key = self.expression_keys[eid]
        axis_key = sampling_key(spec)
        cache_key = (key, anchor, axis_key)
        if cache_key in self.expression_cache:
            return self.expression_cache[cache_key]
        code = expression["metricCode"]
        if (key, axis_key) not in self.checked_capabilities:
            self.check_capability(expression, spec)
            self.checked_capabilities.add((key, axis_key))
        source = self.sources[code]
        caps = source.get("capabilities", {})
        rows = self.series(code, spec)
        agg = expression["aggregation"]
        count = (
            1
            if agg["method"] == "NONE"
            else agg["window"]["length"] + (agg["method"] == "CGR")
        )
        keys = []
        if anchor is not None:
            if agg["method"] == "NONE":
                keys = [anchor]
            elif spec["basis"] == "TRADE_BAR":
                keys = sorted(
                    p
                    for p, row in rows.items()
                    if p <= anchor and row.get("value") is not None
                )[-count:]
                # Aggregation may end at the last valid bar. Observation completeness is checked separately.
            elif spec["unit"] == "TRADE_DAY":
                keys = [p for p in self.calendar if p <= anchor][-count:]
            else:
                keys = [anchor]
                for _ in range(count - 1):
                    keys.append(self.previous(keys[-1], spec))
                keys.sort()
        series_id = code + ":" + sampling_key(spec)[:16]
        self.series_metadata[series_id] = {
            "metricCode": code,
            "samplePeriod": {k: v for k, v in spec.items() if k != "observation"},
        }
        self.work_points += len(keys)
        if self.work_points > 1000000:
            raise ValueError(
                "evaluation work point limit exceeded; reduce windows or observation length"
            )
        inputs = []
        for key in keys:
            row = rows.get(key)
            value = None if row is None else row.get("value")
            point = dict(
                row or {},
                sourcePeriodKey=(row or {}).get("periodKey"),
                periodKey=key.isoformat(),
                value=None if value is None else str(value),
                status="MISSING" if value is None else "VALID",
            )
            self.used.setdefault(series_id, {})[key] = point
            inputs.append(value)
        periods = {
            "WEEK": 52,
            "MONTH": 12,
            "QUARTER": 4,
            "HALF_YEAR": 2,
            "YEAR": 1,
        }.get(spec["unit"], self.trading_periods_per_year())
        value, status = aggregate(inputs, agg, periods)
        if (
            spec.get("reportType")
            and agg["method"] == "CGR"
            and status == "VALID"
            and any(number(v) <= 0 for v in inputs)
        ):
            value, status = None, "INVALID_GROWTH_DOMAIN"
        if spec.get("valueMode") == "QUARTER" and caps.get("dataType") != "NUMBER":
            value, status = None, "INVALID_NUMERIC_VALUE"
        elif agg["method"] == "NONE" and caps.get("dataType") != "NUMBER" and inputs:
            raw = rows.get(anchor, {}).get("value")
            value, status = raw_value(raw, caps.get("dataType"))
        output_unit = (
            "RATIO"
            if agg["method"] == "CGR" or agg.get("geometricMode") == "GROWTH_FACTOR"
            else source.get("outputUnit", "NUMBER")
        )
        result = {
            "value": value,
            "status": status,
            "metricCode": code,
            "displayUnit": (
                "%"
                if agg["method"] == "CGR" or agg.get("geometricMode") == "GROWTH_FACTOR"
                else caps.get("displayUnit", output_unit)
            ),
            "displayScale": (
                "0.01"
                if agg["method"] == "CGR" or agg.get("geometricMode") == "GROWTH_FACTOR"
                else caps.get("displayScale", "1")
            ),
            "actualDataTime": (
                rows.get(keys[-1], {}).get("periodKey") if keys else None
            ),
            "partial": bool(keys and rows.get(keys[-1], {}).get("partial")),
            "financial": expression.get("financial"),
            "outputUnit": output_unit,
            "dataType": caps.get("dataType", "NUMBER"),
            "semanticType": (
                "PERCENT" if output_unit == "RATIO" else caps.get("semanticType")
            ),
            "periodKey": None if anchor is None else anchor.isoformat(),
            "seriesId": series_id,
            "windowStart": keys[0].isoformat() if keys else None,
            "windowEnd": keys[-1].isoformat() if keys else None,
            "expectedCount": count,
            "validCount": sum(v is not None for v in inputs),
            "rateBasis": agg.get("rateBasis"),
            "dayCountConvention": "PERIODS_PER_YEAR_" + str(periods),
        }
        # Older display/observation anchors may exhaust the range while newer
        # anchors are already complete. Preserve those successfully computed values.
        if (
            (status == "MISSING" or len(keys) < count)
            and (eid, axis_key) in self.incomplete_history
        ):
            result.update(
                value=None,
                status="MISSING",
                inputComplete=False,
                missingReason="READ_RANGE_EXHAUSTED",
            )
        self.expression_cache[cache_key] = result
        return result

    def constant(self, expression, value):
        """常量和入库值采用相同的规范单位，不做任何隐式尺度换算。"""
        caps = self.sources[expression["metricCode"]].get("capabilities", {})

        def convert(item):
            if caps.get("dataType") == "BOOLEAN" and isinstance(item, str):
                return {"true": True, "false": False}.get(item.lower(), item)
            return item

        return {
            "value": (
                [convert(v) for v in value]
                if isinstance(value, list)
                else convert(value)
            ),
            "status": "VALID",
            "dataType": caps.get("dataType", "NUMBER"),
        }

    # 先计算表达式，再按观察轴比较条件，最后汇总三态结论与摘要/完整证据。
    def evaluate(
        self, expressions, groups, group_operator="AND", detail_level="SUMMARY"
    ):
        return self.evaluate_compiled(
            compile_definition(expressions, groups, group_operator), detail_level
        )

    def evaluate_compiled(self, definition, detail_level="SUMMARY"):
        all_expressions = definition.expressions
        groups, group_operator = definition.groups, definition.group_operator
        self.expression_keys = definition.keys
        if any(exp["metricCode"] not in self.sources for exp in all_expressions):
            raise ValueError("missing metric binding")
        if detail_level not in {"SUMMARY", "FULL", "AUTO"}:
            raise ValueError("unsupported detailLevel")
        values, results, observation_points = {}, {}, {}
        for expression in all_expressions:
            spec = self.period_spec(expression)
            # Plain NONE is the latest visible raw value; temporal requests use expected anchors.
            if spec.get("raw") and expression.get("displayLength", 1) == 1:
                anchors = sorted(self.canonical[expression["metricCode"]])[-1:]
            else:
                anchors = self.anchors([expression], spec, 1)
            length = expression.get("displayLength", 1)
            if length > 1:
                if spec.get("raw"):
                    raise ValueError("multi-period display requires a period")
                anchors = self.anchors([expression], spec, length)
            points = [
                self.evaluate_expression(expression, anchor, spec) for anchor in anchors
            ]
            values[expression["id"]] = dict(
                points[-1]
                if points
                else self.evaluate_expression(expression, None, spec)
            )
            if length > 1:
                values[expression["id"]]["displayPoints"] = [dict(p) for p in points]
        group_truths = []
        for group in groups:
            runs, run = [], "TRUE"
            for condition in group["conditions"]:
                left = condition["left"]
                right_exp = (condition.get("right") or {}).get("expression")
                observation = condition.get("observation")
                spec = self.period_spec(left, observation)
                if right_exp:
                    right_spec = self.period_spec(right_exp, observation)
                    if spec.get("reportType") != right_spec.get("reportType"):
                        raise ValueError(
                            "financial operands must use the same report type"
                        )
                    if spec["unit"] != right_spec["unit"] or (
                        spec["basis"] == "REPORT_PERIOD"
                    ) != (right_spec["basis"] == "REPORT_PERIOD"):
                        raise ValueError("incompatible operand frequency")
                    lu = values[left["id"]]["outputUnit"]
                    ru = values[right_exp["id"]]["outputUnit"]
                    if lu != ru:
                        raise ValueError("incompatible operand units")
                    lc = self.sources[left["metricCode"]].get("capabilities", {})
                    rc = self.sources[right_exp["metricCode"]].get("capabilities", {})
                    if any(lc.get(k) != rc.get(k) for k in ("currency", "adjustment")):
                        raise ValueError("incompatible currency or adjustment")
                count = observation["window"]["length"] if observation else 1
                axis = spec
                if (
                    not observation
                    and left["aggregation"]["method"] == "NONE"
                    and spec.get("raw")
                ):
                    if right_exp and not right_spec.get("raw"):
                        anchors = self.anchors([right_exp], right_spec, count)
                    else:
                        raw_keys = [
                            p
                            for exp in [left] + ([right_exp] if right_exp else [])
                            for p in self.canonical[exp["metricCode"]]
                        ]
                        anchors = [max(raw_keys)] if raw_keys else [None]
                else:
                    anchors = self.anchors(
                        [left] + ([right_exp] if right_exp else []), axis, count
                    )
                points = []
                for anchor in anchors:
                    lv = self.evaluate_expression(left, anchor, spec)
                    rv = (
                        self.evaluate_expression(right_exp, anchor, right_spec)
                        if right_exp
                        else self.constant(
                            left, (condition.get("right") or {}).get("value")
                        )
                    )
                    truth = compare(lv, rv, condition["operator"])
                    if observation:
                        operands = [(left, spec)] + (
                            [(right_exp, right_spec)] if right_exp else []
                        )
                        for exp, operand_spec in operands:
                            if (
                                operand_spec["basis"] == "TRADE_BAR"
                                and self.canonical[exp["metricCode"]]
                                .get(anchor, {})
                                .get("value")
                                is None
                            ):
                                truth = "UNKNOWN"
                    points.append(
                        {
                            "periodKey": anchor.isoformat() if anchor else None,
                            "leftValue": dict(lv),
                            "rightValue": dict(rv),
                            "truth": truth,
                            "reason": (
                                None
                                if truth != "UNKNOWN"
                                else "INCOMPLETE_OR_INVALID_INPUT"
                            ),
                        }
                    )
                # ALL completeness dominates FALSE; a missing point is not a proved continuous window.
                valid = sum(p["truth"] != "UNKNOWN" for p in points)
                truth = (
                    "UNKNOWN"
                    if valid != count
                    else (
                        "TRUE" if all(p["truth"] == "TRUE" for p in points) else "FALSE"
                    )
                )
                fingerprint = digest(
                    {"condition": condition, "points": points, "inputs": self.used}
                )
                result = {
                    "truth": truth,
                    "expectedCount": count,
                    "validCount": valid,
                    "matchedCount": sum(p["truth"] == "TRUE" for p in points),
                    "windowStart": (
                        anchors[0].isoformat() if anchors and anchors[0] else None
                    ),
                    "windowEnd": (
                        anchors[-1].isoformat() if anchors and anchors[-1] else None
                    ),
                    "actualDataTime": max(
                        (
                            str(v.get("actualDataTime"))
                            for v in (
                                [points[-1]["leftValue"], points[-1]["rightValue"]]
                                if points
                                else []
                            )
                            if v.get("actualDataTime")
                        ),
                        default=None,
                    ),
                    "inputFingerprint": fingerprint,
                    "lastPointIndex": len(points) - 1 if points else None,
                    "failurePointIndex": next(
                        (i for i, p in enumerate(points) if p["truth"] != "TRUE"), None
                    ),
                }
                if detail_level == "SUMMARY":
                    # 摘要仅保留最后点和首个失败点，下标指向实际返回的数组。
                    selected = sorted({i for i in (result["lastPointIndex"], result["failurePointIndex"]) if i is not None})
                    for field in ("lastPointIndex", "failurePointIndex"):
                        if result[field] is not None:
                            result[field] = selected.index(result[field])
                    points = [points[i] for i in selected]
                results[condition["id"]] = {k: v for k, v in result.items() if v is not None}
                observation_points[condition["id"]] = points
                # 先收集连续 AND 段，再对各段做 OR，保持组内 AND 优先于 OR。
                run = logic(run, truth, "AND")
                if condition.get("nextOperator") != "AND":
                    runs.append(run)
                    run = "TRUE"
            truth = "FALSE"
            for run in runs:
                truth = logic(truth, run, "OR")
            group_truths.append(truth)
        truth = "TRUE" if group_operator == "AND" else "FALSE"
        for group in group_truths:
            truth = logic(truth, group, group_operator)
        # 计算和指纹完成后直接整理返回 dict，不修改求值缓存中的原始证据。
        metadata_fields = {"metricCode", "outputUnit", "displayUnit", "displayScale", "dataType", "semanticType", "financial", "rateBasis"}
        metadata = {
            "expressions": {
                eid: {k: v for k, v in value.items() if k in metadata_fields and v is not None}
                for eid, value in values.items()
            },
            "conditions": {},
            "series": dict(self.series_metadata),
            "metrics": {
                code: {k: v for k, v in source.get("capabilities", {}).items()
                       if v is not None and k in {
                           "metricName", "dataType", "semanticType", "outputUnit", "inputScale",
                           "displayUnit", "displayScale", "sourceUnit", "sourceInterval",
                           "availableTimeColumn", "availableDateOnly", "versionColumn", "dailyClose",
                           "financial", "reportTypes",
                       } and not (k == "reportTypes" and not v)}
                for code, source in self.sources.items()
            },
        }
        for code, source in self.sources.items():
            metadata["metrics"][code].setdefault("outputUnit", source.get("outputUnit", "NUMBER"))
        for group in groups:
            for condition in group["conditions"]:
                right_exp = (condition.get("right") or {}).get("expression")
                definition = {"leftExpressionId": condition["left"]["id"], "operator": condition["operator"]}
                if right_exp:
                    definition["rightExpressionId"] = right_exp["id"]
                elif condition.get("right"):
                    definition["rightConstant"] = self.constant(condition["left"], condition["right"].get("value"))
                metadata["conditions"][condition["id"]] = definition
                if not right_exp:
                    for point in observation_points[condition["id"]]:
                        point.pop("rightValue")
        output_values = list(values.values()) + [p for v in values.values() for p in v.get("displayPoints", [])]
        for points in observation_points.values():
            for point in points:
                if point.get("reason") is None:
                    point.pop("reason", None)
                if point.get("periodKey") is None:
                    point.pop("periodKey", None)
                output_values.extend(point[k] for k in ("leftValue", "rightValue") if k in point)
        for value in output_values:
            if value.get("rateBasis") != "ANNUALIZED" or value.get("dayCountConvention") == "PERIODS_PER_YEAR_None":
                value.pop("dayCountConvention", None)
            for key in list(value):
                if key in metadata_fields or (value[key] is None and key != "value"):
                    value.pop(key)
        for cid, points in observation_points.items():
            definition = metadata["conditions"][cid]
            for point in points:
                for side in ("left", "right"):
                    eid = definition.get(side + "ExpressionId")
                    if eid and point[side + "Value"] == {k: v for k, v in values[eid].items() if k != "displayPoints"}:
                        point.pop(side + "Value")
                        point[side + "ValueRef"] = eid
        result = {
            "expressionValues": values,
            "conditionResults": results,
            "groupTruth": truth,
            "effectiveAsOfTime": self.as_of.isoformat(),
            "inputFingerprint": digest(self.used),
            "metadata": metadata,
            "observationPoints": observation_points,
        }
        if detail_level in {"FULL", "AUTO"}:
            result["inputSeries"] = {
                sid: {"points": [{k: v for k, v in rows[p].items() if v is not None or k == "value"} for p in sorted(rows)]}
                for sid, rows in self.used.items()
            }
        return result
