"""固定声明驱动的内置参数校验；不执行制品源码或外部表达式。"""

import json
import re
from decimal import Decimal, localcontext
from pathlib import Path

from app.service.strategy_implementation import validate_value

ROOT = Path(__file__).resolve().parents[1] / "strategy_builtins"
FILES = {
    "selection-config-v2": "selection_v1_1.json",
    "timing-config-v1": "timing_v1.json",
    "position-config-v1": "position_v1.json",
    "exit-risk-config-v1": "exit_risk_v1.json",
    "complete-config-v1": "complete_v1.json",
    "composite-config-v1": "composite_v1.json",
}


def validate_builtin_parameters(validator: str, values: dict) -> dict:
    """固定入口解析默认值并校验跨参数关系；不解析策略、指标或物理数据。"""
    filename = FILES.get(validator)
    if filename is None:
        raise ValueError("未知检查协议")
    declaration = json.loads((ROOT / filename).read_text(encoding="utf-8"))[
        "declaration"
    ]
    return validate_declared_parameters(declaration, values)


def validate_declared_parameters(declaration: dict, values: dict) -> dict:
    """Validate retained declarations without executing code or replacing fixed defaults."""
    validator = declaration["validator"]
    resolved = _object(values, declaration["parameters"], "parameters")
    if validator == "exit-risk-config-v1":
        if Decimal(resolved["min-exposure"]) > Decimal(resolved["max-exposure"]):
            raise ValueError("最低仓位不能高于最高仓位")
    if validator == "composite-config-v1":
        children = resolved["children"]
        # 十进制文本最长128位、最多64项，精度须覆盖加总而不按默认28位舍入。
        with localcontext() as context:
            context.prec = 256
            total = sum(
                (Decimal(child["budget-weight"]) for child in children), Decimal(0)
            )
        if total <= 0 or total > 1:
            raise ValueError("综合子策略预算权重总和须大于0且不超过1")
        identities = [(child["strategy-code"], child["version"]) for child in children]
        if len(set(identities)) != len(identities) or any(
            not re.fullmatch(r"[a-z][a-z0-9-]{0,63}", code)
            or not re.fullmatch(r"[0-9]{1,4}\.[0-9]{1,4}\.[0-9]{1,4}", version)
            for code, version in identities
        ):
            raise ValueError("子策略引用必须唯一且固定版本")
    if validator == "position-config-v1":
        method = resolved["allocation-method"]
        if method == "FIXED" and not resolved["fixed-weights"]:
            raise ValueError("固定分配须填写绝对权重")
        if method in ("SCORE", "MARKET_CAP") and "basis-metric" not in resolved:
            raise ValueError("相对分配缺少可信指标编码")
        weights = resolved["fixed-weights"]
        codes = [item["target-code"] for item in weights]
        with localcontext() as context:
            context.prec = 256
            total = sum((Decimal(item["weight"]) for item in weights), Decimal(0))
        if len(set(codes)) != len(codes) or total > Decimal(
            resolved["target-exposure"]
        ):
            raise ValueError("固定权重重复或合计超过配置仓位")
    return resolved


def _object(values: dict, definitions: list, path: str) -> dict:
    """递归区分未填、默认和显式false/0/空值，不按字段排列决定依赖。"""
    if not isinstance(values, dict) or set(values) - {
        item["code"] for item in definitions
    }:
        raise ValueError(f"未知配置项或非对象:{path}")
    resolved = {}
    for definition in definitions:
        code = definition["code"]
        if code in values:
            actual = values[code]
        elif definition["missingPolicy"] == "DEFAULT":
            actual = definition["defaultValue"]
        elif definition["missingPolicy"] == "OMIT":
            continue
        else:
            raise ValueError(f"缺少必填配置:{path}.{code}")
        resolved[code] = _resolve(actual, definition, f"{path}.{code}")
    for definition in definitions:
        if definition["code"] in resolved and any(
            dep not in resolved for dep in definition.get("dependsOn", [])
        ):
            raise ValueError(f"依赖配置缺失:{path}.{definition['code']}")
    return resolved


def _resolve(value, definition: dict, path: str):
    """复用S-04严格类型/精确数值验证，嵌套默认也形成独立返回对象。"""
    if definition["type"] == "OBJECT" and isinstance(value, dict):
        value = _object(value, definition["fields"], path)
    elif definition["type"] == "LIST" and isinstance(value, list):
        value = [
            _resolve(item, definition["items"], f"{path}[{index}]")
            for index, item in enumerate(value)
        ]
    validate_value(value, definition, path)
    return value
