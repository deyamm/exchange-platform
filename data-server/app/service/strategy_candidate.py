"""Trusted G1 orchestration: two isolated operations and independent output validation."""

import base64
import hashlib
import platform
from pathlib import Path

from app.schemas.strategy_candidate import CandidateInspection
from app.service.strategy_implementation import (
    DeclarationError, require, validate_declaration,
)
from app.service.strategy_sandbox import environment_identity, run_candidate


ROOT = Path(__file__).resolve().parents[1] / "strategy_skeletons"
KINDS = ("SELECTION", "TIMING", "POSITION", "EXIT_RISK", "COMPLETE")
LOGICAL_TIME = "2026-12-24T18:00:00"
SAMPLE_ROWS = {"000001.SZ": {"close": "10"}, "600000.SH": {"close": "20"}}


def _bounded_json(value, depth=0):
    """State/evidence only contain bounded JSON primitives; floats cannot hide NaN/precision loss."""
    require(depth <= 8, "output", "JSON结构超深")
    if isinstance(value, dict):
        require(len(value) <= 64 and all(isinstance(key, str) and len(key) <= 128 for key in value),
                "output", "JSON对象超限")
        for item in value.values():
            _bounded_json(item, depth + 1)
    elif isinstance(value, list):
        require(len(value) <= 1000, "output", "JSON列表超限")
        for item in value:
            _bounded_json(item, depth + 1)
    else:
        require(value is None or type(value) is bool or type(value) is int and abs(value) <= 9007199254740991
                or isinstance(value, str) and len(value) <= 2000, "output", "非有界精确JSON值")


def validate_output(value, kind):
    """Same exact weight rule as trusted Runner; stage-specific shapes remain fixed."""
    from app.service.strategy_algorithms import decimal, validate_weights

    require(isinstance(value, dict) and set(value) == {"output", "state", "evidence"}, "result", "返回字段非法")
    require(isinstance(value["state"], dict), "state", "状态必须为对象")
    _bounded_json(value)
    output = value["output"]
    require(isinstance(output, dict), "output", "输出必须为对象")
    if kind == "SELECTION":
        require(set(output) == {"candidates"}, "output", "标的输出协议非法")
        codes = output["candidates"]
        require(isinstance(codes, list) and all(isinstance(code, str) and code in SAMPLE_ROWS for code in codes)
                and len(codes) == len(set(codes)), "candidates", "标的越界")
    elif kind == "TIMING":
        require(set(output) == {"entryAllowed"} and type(output["entryAllowed"]) is bool,
                "entryAllowed", "择时输出协议非法")
    elif kind == "EXIT_RISK":
        require(set(output) == {"exitAssets", "buyAllowed"} and type(output["buyAllowed"]) is bool,
                "output", "退出输出协议非法")
        codes = output["exitAssets"]
        require(isinstance(codes, list) and all(isinstance(code, str) and code in SAMPLE_ROWS for code in codes)
                and len(codes) == len(set(codes)), "exitAssets", "退出标的越界")
    else:
        require(set(output) == ({"weights", "cashWeight"} if kind == "COMPLETE" else {"weights"}),
                "output", "权重输出协议非法")
        exposure = validate_weights(output["weights"], SAMPLE_ROWS)
        if kind == "COMPLETE":
            require(decimal(output["cashWeight"]) >= 0 and decimal(output["cashWeight"]) + exposure == 1,
                    "cashWeight", "证券及现金权重必须合计1")


def inspect_candidate(request: CandidateInspection, cancel=None):
    """The candidate never determines trust source, samples, execution limits or business writes."""
    result = dict(schemaVersion=1, checkerVersion="strategy-candidate-check-v1", checkId=request.check_id,
                  implementationCode=request.implementation_code, version=request.version,
                  digest=request.expected_digest, status="FAILED", declaration=None,
                  environment=environment_identity(), diagnostics=[], usage=[])
    try:
        source = base64.b64decode(request.source_base64, validate=True)
        require(0 < len(source) <= 131072, "source", "源码大小超限")
        require(hashlib.sha256(source).hexdigest() == request.expected_digest, "digest", "源码摘要不符")
        isolated = run_candidate(source, {"operation": "describe"}, cancel)
        if isolated["status"] != "PASSED":
            location = "source.line." + str(isolated["line"]) if isolated.get("line", 0) else "isolation"
            result["diagnostics"] = [{"code": isolated["code"], "path": location, "message": "受限加载未通过"}]
            return result
        declaration = isolated["declaration"]
        validate_declaration(declaration, request.implementation_code, request.version, candidate=True)
        require(declaration["protocolVersion"] == "strategy-declaration-v1", "protocolVersion", "协议不兼容")
        # Candidate runtime ships stdlib + SDK only; declaring installed service packages does not grant imports.
        require(declaration["runtimeDependencies"] == [{"name": "python", "version": platform.python_version()}],
                "runtimeDependencies", "隔离依赖必须精确匹配Python，仅支持标准库和固定SDK")
        require(all(dependency["code"] == "market-assets" and dependency["capability"] == "CURRENT"
                    for dependency in declaration["dataDependencies"]), "dataDependencies", "检查样例不支持此数据依赖")
        from app.service.strategy_parameters import _object
        effective = _object(request.values, declaration["parameters"], "parameters")
        _bounded_json(effective)
        kind = declaration["stage"] or "COMPLETE"
        context = dict(logicalTime=LOGICAL_TIME, event="EXIT_RISK" if kind == "EXIT_RISK" else "DECISION",
                       environment="HISTORICAL_BACKTEST", sample=True,
                       assets=list(SAMPLE_ROWS), investmentState={"holdings": {}, "cashWeight": "1"})
        require(context["environment"] in declaration["environments"] and context["event"] in declaration["events"],
                "events", "声明不支持检查样例环境或事件")
        trial = run_candidate(source, dict(operation="trial", declaration=declaration, parameters=effective,
                                           context=context, sampleRows=SAMPLE_ROWS), cancel)
        if trial["status"] != "PASSED":
            result["diagnostics"] = [{"code": trial["code"], "path": "trial", "message": "受限生命周期未通过"}]
            return result
        require(trial["declaration"] == declaration, "declaration", "两次隔离声明不一致")
        validate_output(trial["value"], kind)
        result.update(status="PASSED", declaration=declaration, effectiveParameters=effective,
                      sampleResult=trial["value"], usage=[isolated["usage"], trial["usage"]])
    except DeclarationError as failure:
        # Candidate-provided strings and keys do not become diagnostics/logs.
        result["diagnostics"] = [{"code": "CONTRACT_INVALID", "path": "contract", "message": "声明、参数或输出不符合固定契约"}]
    except (ValueError, TypeError, KeyError, UnicodeError, RecursionError):
        result["diagnostics"] = [{"code": "CONTRACT_INVALID", "path": "contract", "message": "源码或输出协议非法"}]
    return result


def development_resource(kind: str) -> bytes:
    """Only five exact server-owned resources exist; a caller cannot supply paths."""
    if kind not in KINDS:
        raise ValueError("unknown skeleton")
    return (ROOT / (kind.lower().replace("_", "-") + "_skeleton.py")).read_bytes()
