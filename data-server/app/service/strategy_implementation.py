"""S所属不可变声明检查；只解析声明束，从不import/exec策略制品。"""

import ast
import base64
import binascii
import hashlib
import importlib.metadata
import json
import platform
import re
from decimal import Decimal
from pathlib import Path

from app.schemas.strategy_implementation import ImplementationInspection


CHECKER = "strategy-inspector-v1"
PROTOCOL = "strategy-declaration-v1"
ROOT = Path(__file__).resolve().parents[1] / "strategy_builtins"
# 服务端显式目录，客户端编码从不参与路径构造。
CATALOG = {
    ("builtin-selection", "1.0.0"): ROOT / "selection_v1.json",
    ("builtin-selection", "1.1.0"): ROOT / "selection_v1_1.json",
    ("builtin-timing", "1.0.0"): ROOT / "timing_v1.json",
    ("builtin-position", "1.0.0"): ROOT / "position_v1.json",
    ("builtin-exit-risk", "1.0.0"): ROOT / "exit_risk_v1.json",
    ("builtin-complete", "1.0.0"): ROOT / "complete_v1.json",
    ("builtin-composite", "1.0.0"): ROOT / "composite_v1.json",
    **{("builtin-" + name, "2.0.0"): ROOT / (name.replace("-", "_") + "_v2.json")
       for name in ("selection", "timing", "position", "exit-risk", "complete", "composite")},
    **{("builtin-" + name, "2.0.1"): ROOT / (name.replace("-", "_") + "_v2_0_1.json")
       for name in ("selection", "timing", "position", "exit-risk", "complete", "composite")},
}
CATALOG.update({("builtin-" + name, "2.1.0"): ROOT / (name.replace("-", "_") + "_v2_1_0.json")
                for name in ("selection", "timing", "position", "exit-risk", "complete", "composite")})
CATALOG.update({("builtin-" + name, "2.1.1"): ROOT / (name.replace("-", "_") + "_v2_1_1.json")
               for name in ("selection", "timing", "position", "exit-risk", "complete", "composite")})
CODE = re.compile(r"[a-z][a-z0-9-]{0,63}\Z")
DECIMAL = re.compile(r"-?(?:0|[1-9][0-9]*)(?:\.[0-9]+)?\Z")
SAFE_INTEGER = 9007199254740991


class DeclarationError(ValueError):
    """可定位且不包含本机路径的声明错误。"""

    def __init__(self, path, message):
        """只保留受控字段位置和原因。"""
        super().__init__(message)
        self.path = path


def require(condition, path, message):
    """将所有受控拒绝转换为同一字段诊断。"""
    if not condition:
        raise DeclarationError(path, message)


def choices(value, allowed, path):
    """检查非空去重的受控枚举集合。"""
    require(isinstance(value, list) and 0 < len(value) <= 64, path, "须为非空有界列表")
    require(all(isinstance(item, str) and item in allowed for item in value), path, "包含未知值")
    require(len(value) == len(set(value)), path, "不允许重复")


def number(value, kind, path):
    """精确十进制只从文本构造，布尔不充当整数。"""
    if kind == "INTEGER":
        require(type(value) is int and abs(value) <= SAFE_INTEGER, path, "须为安全整数")
        return Decimal(value)
    require(isinstance(value, str) and len(value) <= 128 and DECIMAL.fullmatch(value), path, "须为有限十进制文本")
    return Decimal(value)


def validate_value(value, definition, path):
    """验证实际默认值及其递归结构，保留false/零/空集合语义。"""
    kind = definition["type"]
    if kind in ("INTEGER", "DECIMAL"):
        actual = number(value, kind, path)
        for key, accepted in (("min", lambda a, b: a >= b), ("max", lambda a, b: a <= b)):
            if key in definition:
                require(accepted(actual, number(definition[key], kind, path)), path, "数值超出范围")
    elif kind in ("STRING", "ENUM"):
        require(isinstance(value, str), path, "须为字符串")
        if kind == "ENUM":
            require(value in definition["options"], path, "不属于可选值")
    elif kind == "BOOLEAN":
        require(type(value) is bool, path, "须为布尔值")
    elif kind == "LIST":
        require(isinstance(value, list) and len(value) <= 1000, path, "须为有界列表")
        for index, item in enumerate(value):
            validate_value(item, definition["items"], f"{path}[{index}]")
    elif kind == "OBJECT":
        require(isinstance(value, dict), path, "须为对象")
        fields = {field["code"]: field for field in definition["fields"]}
        require(set(value) <= set(fields), path, "对象包含未知字段")
        for code, field in fields.items():
            if code in value:
                require(
                    all(dep in value for dep in field.get("dependsOn", [])),
                    path + "." + code,
                    "依赖字段缺失"
                )
                validate_value(value[code], field, path + "." + code)
            else:
                require(field["missingPolicy"] != "REJECT", path + "." + code, "缺少字段")
    if kind in ("STRING", "LIST"):
        require(len(value) >= definition.get("minLength", 0), path, "长度不足")
        require(len(value) <= definition.get("maxLength", 1000), path, "长度超限")


def definitions(items, path="parameters", depth=0):
    """检查编码唯一、类型适用约束、默认值和同层依赖无环。"""
    require(depth <= 8 and isinstance(items, list) and len(items) <= 64, path, "参数结构超限")
    by_code = {}
    common = {
        "code",
        "name",
        "description",
        "type",
        "required",
        "missingPolicy",
        "defaultValue",
        "dependsOn"
    }
    extras = {
        "STRING": {"minLength", "maxLength"},
        "INTEGER": {"min", "max"},
        "DECIMAL": {"min", "max"},
        "BOOLEAN": set(),
        "ENUM": {"options"},
        "LIST": {"items", "minLength", "maxLength"},
        "OBJECT": {"fields"}
    }
    for index, definition in enumerate(items):
        here = f"{path}[{index}]"
        require(isinstance(definition, dict), here, "定义须为对象")
        kind = definition.get("type")
        require(isinstance(kind, str) and kind in extras, here + ".type", "未知参数类型")
        require(set(definition) <= common | extras[kind], here, "未知或不适用字段")
        code = definition.get("code")
        require(
            isinstance(code, str) and CODE.fullmatch(code) and code not in by_code,
            here + ".code",
            "编码非法或重复"
        )
        by_code[code] = definition
        require(
            isinstance(definition.get("name"), str) and 0 < len(definition["name"]) <= 100,
            here + ".name",
            "名称非法"
        )
        require(
            "description" not in definition or isinstance(definition["description"], str) and len(definition["description"]) <= 1000,
            here,
            "说明非法"
        )
        require(type(definition.get("required")) is bool, here + ".required", "须明确必填性")
        policy = definition.get("missingPolicy")
        require(policy in ("REJECT", "DEFAULT", "OMIT"), here + ".missingPolicy", "未知缺省规则")
        require(not (definition["required"] and policy == "OMIT"), here, "必填参数不可忽略")
        require(
            (policy == "DEFAULT") == ("defaultValue" in definition),
            here + ".defaultValue",
            "默认值与缺省规则不一致"
        )
        if kind in ("INTEGER", "DECIMAL"):
            bounds = {
                key: number(definition[key], kind, here + "." + key)
                for key in ("min", "max") if key in definition
            }
            require(
                not ("min" in bounds and "max" in bounds) or bounds["min"] <= bounds["max"],
                here,
                "数值范围倒置"
            )
        if kind in ("STRING", "LIST"):
            for key in ("minLength", "maxLength"):
                require(
                    key not in definition or type(definition[key]) is int and 0 <= definition[key] <= 1000,
                    here + "." + key,
                    "长度约束非法"
                )
            require(definition.get("minLength", 0) <= definition.get("maxLength", 1000), here, "长度范围倒置")
        if kind == "ENUM":
            options = definition.get("options")
            require(
                isinstance(options, list) and 0 < len(options) <= 64 and all(isinstance(v, str) and len(v) <= 100 for v in options),
                here + ".options",
                "选项非法"
            )
            require(len(options) == len(set(options)), here + ".options", "选项重复")
        if kind == "LIST":
            definitions([definition.get("items")], here + ".items", depth + 1)
        if kind == "OBJECT":
            definitions(definition.get("fields"), here + ".fields", depth + 1)
        if "defaultValue" in definition:
            validate_value(definition["defaultValue"], definition, here + ".defaultValue")
    for code, definition in by_code.items():
        dependencies = definition.get("dependsOn", [])
        require(
            isinstance(dependencies, list) and len(dependencies) <= 64 and all(isinstance(d, str) and d in by_code and d != code for d in dependencies),
            path + "." + code,
            "未知或自身依赖"
        )
        require(len(dependencies) == len(set(dependencies)), path + "." + code, "依赖重复")
        if "defaultValue" in definition:
            require(
                all("defaultValue" in by_code[d] for d in dependencies),
                path + "." + code,
                "默认值依赖无默认值参数"
            )
    visiting, visited = set(), set()

    def visit(code):
        """三色遍历阻止同层参数的传递依赖环。"""
        require(code not in visiting, path + "." + code, "参数依赖成环")
        if code in visited:
            return
        visiting.add(code)
        for dep in by_code[code].get("dependsOn", []):
            visit(dep)
        visiting.remove(code)
        visited.add(code)

    for code in by_code:
        visit(code)


def validate_declaration(declaration, code, version, *, candidate=False):
    """只检查固定配置声明，依赖满足及运行支持另行表达。"""
    fields = {
        "schemaVersion",
        "implementationCode",
        "version",
        "name",
        "source",
        "kind",
        "stage",
        "protocolVersion",
        "parameters",
        "environments",
        "events",
        "assetTypes",
        "dataDependencies",
        "runtimeDependencies",
        "inputContract",
        "outputContract",
        "validator"
    }
    require(isinstance(declaration, dict) and set(declaration) == fields, "declaration", "声明字段缺失或未知")
    require(
        type(declaration["schemaVersion"]) is int and declaration["schemaVersion"] == 1,
        "schemaVersion",
        "未知声明版本"
    )
    require(
        declaration["implementationCode"] == code and declaration["version"] == version,
        "implementationCode",
        "身份或版本与制品不符"
    )
    require(declaration["source"] == ("CANDIDATE" if candidate else "BUILTIN"), "source", "来源与受信调用不符")
    require(isinstance(declaration["name"], str) and 0 < len(declaration["name"]) <= 100, "name", "名称非法")
    kind, stage = declaration["kind"], declaration["stage"]
    require(
        (kind == "STAGE" and stage in ("SELECTION", "TIMING", "POSITION", "EXIT_RISK")) or (kind == "COMPLETE" and stage is None),
        "stage",
        "类型与唯一阶段不匹配"
    )
    require(isinstance(declaration["protocolVersion"], str), "protocolVersion", "协议须为字符串")
    choices(
        declaration["environments"],
        {"INDEPENDENT_PORTFOLIO", "DAILY_ACCOUNT", "HISTORICAL_BACKTEST"},
        "environments"
    )
    choices(declaration["events"], {"DECISION", "EXIT_RISK"}, "events")
    choices(declaration["assetTypes"], {"STOCK", "INDEX"}, "assetTypes")
    validators = {
        ("STAGE", "SELECTION"): "selection-config-v2",
        ("STAGE", "TIMING"): "timing-config-v1",
        ("STAGE", "POSITION"): "position-config-v1",
        ("STAGE", "EXIT_RISK"): "exit-risk-config-v1",
    }
    expected_validator = validators[(kind, stage)] if kind == "STAGE" else (
        "composite-config-v1" if code == "builtin-composite" else "complete-config-v1"
    )
    # v1已保留制品的历史声明继续可读/复查；新受控校验器必须匹配所属阶段。
    legacy_selection = kind == "STAGE" and stage == "SELECTION" and declaration["validator"] == "selection-config-v1"
    require(declaration["validator"] == "isolated-python-v1" if candidate else (
        legacy_selection or declaration["validator"] == expected_validator), "validator", "未知受控检查协议")
    expected_input = "selection-input-v1" if kind == "STAGE" and stage == "SELECTION" else "strategy-context-v1"
    expected_output = {
        "SELECTION": "candidates-v1",
        "TIMING": "entry-signal-v1",
        "POSITION": "target-weights-v1",
        "EXIT_RISK": "exit-signal-v1",
    }.get(stage, "investment-decision-v1")
    require(
        declaration["inputContract"] == expected_input and declaration["outputContract"] == expected_output,
        "outputContract",
        "输入输出声明不匹配"
    )
    definitions(declaration["parameters"])
    for field, allowed, keys in (
        ("runtimeDependencies", {"python", "pydantic"}, {"name", "version"}),
        ("dataDependencies", {"market-assets", "metric-series", "historical-members"}, {"code", "required", "capability"})
    ):
        items, seen = declaration[field], set()
        require(isinstance(items, list) and len(items) <= 64, field, "依赖须为有界列表")
        for index, dep in enumerate(items):
            here = f"{field}[{index}]"
            require(isinstance(dep, dict) and set(dep) == keys, here, "依赖字段缺失或未知")
            identity = dep.get("name" if field == "runtimeDependencies" else "code")
            require(
                isinstance(identity, str) and identity in allowed and identity not in seen,
                here,
                "未知或重复依赖"
            )
            seen.add(identity)
            if field == "runtimeDependencies":
                require(
                    isinstance(dep["version"], str) and re.fullmatch(r"[0-9]{1,4}\.[0-9]{1,4}\.[0-9]{1,4}", dep["version"]),
                    here + ".version",
                    "依赖须固定精确版本"
                )
            else:
                require(
                    type(dep["required"]) is bool and dep["capability"] in ("CURRENT", "POINT_IN_TIME"),
                    here,
                    "数据能力声明非法"
                )


def extract_declaration(content):
    """从固定JSON束读取声明及真实检查代码，只做语法检查而不执行。"""
    require(0 < len(content) <= 131072, "artifact", "制品大小超限")

    def unique_object(pairs):
        """JSON重复键不能用后值覆盖已固定字段。"""
        result = {}
        for key, value in pairs:
            require(key not in result, "artifact", "不允许重复JSON键")
            result[key] = value
        return result

    bundle = json.loads(content.decode("utf-8"), object_pairs_hook=unique_object)
    require(
        isinstance(bundle, dict) and set(bundle) in (
            {"declaration", "configurationChecker"}, {"declaration", "configurationChecker", "execution"}),
        "artifact",
        "制品束字段缺失或未知"
    )
    source = bundle["configurationChecker"]
    require(isinstance(source, str) and source.strip(), "configurationChecker", "须保留真实配置检查代码")
    tree = ast.parse(source)
    require(
        any(isinstance(node, ast.FunctionDef) and node.name == "validate_parameters" for node in tree.body),
        "configurationChecker",
        "缺少配置检查函数"
    )
    if "execution" in bundle:
        execution = bundle["execution"]
        require(isinstance(execution, dict) and set(execution) == {
            "protocolVersion", "algorithm", "algorithmSource", "runtimeSources"}, "execution", "执行内容字段非法")
        require(execution["protocolVersion"] == "strategy-runner-v1"
                and execution["algorithm"] in {name + "-v1" for name in (
                    "selection", "timing", "position", "exit-risk", "complete", "composite")}
                and isinstance(execution["algorithmSource"], str), "execution", "未知执行协议")
        runtime_keys = {"runner", "evaluator", "reader", "parameters", "calendar", "schema", "metricSchema"}
        if bundle["declaration"].get("version") in ("2.1.0", "2.1.1"):
            runtime_keys |= {"customRunner", "worker", "sdk", "sandbox", "guardian", "candidate"}
        require(isinstance(execution["runtimeSources"], dict)
                and set(execution["runtimeSources"]) == runtime_keys
                and all(isinstance(value, str) and re.fullmatch(r"[a-f0-9]{64}", value)
                        for value in execution["runtimeSources"].values()), "execution.runtimeSources", "执行依赖身份非法")
        # Syntax validation does not authorize importing or executing retained text.
        ast.parse(execution["algorithmSource"])
    return bundle["declaration"]


def builtin_catalog():
    """只列固定受信身份，不泄露物理路径。"""
    return [{"implementationCode": code, "version": version} for code, version in sorted(CATALOG)]


def inspect_implementation(request: ImplementationInspection):
    """检查目录或原字节，返回分别可复核的状态及诊断。"""
    result = dict(
        schemaVersion=1,
        checkerVersion=CHECKER,
        implementationCode=request.implementation_code,
        version=request.version,
        digest=None,
        artifactBase64=None,
        declaration=None,
        declarationStatus="NOT_CHECKED",
        artifactStatus="MISSING",
        dependencyStatus="NOT_CHECKED",
        diagnostics=[]
    )

    def diagnostic(code, path, message):
        """只追加受控诊断，不携带系统异常或路径。"""
        result["diagnostics"].append(dict(code=code, path=path, message=message))

    try:
        if request.artifact_base64 is not None:
            content = base64.b64decode(request.artifact_base64, validate=True)
        else:
            path = CATALOG.get((request.implementation_code, request.version))
            if path is None:
                diagnostic("UNKNOWN_BUILTIN", "implementationCode", "未部署此固定内置版本")
                return result
            with path.open("rb") as artifact:
                content = artifact.read(131073)
        require(0 < len(content) <= 131072, "artifact", "制品大小超限")
        result["digest"] = hashlib.sha256(content).hexdigest()
        result["artifactBase64"] = base64.b64encode(content).decode("ascii")
        result["artifactStatus"] = "PRESENT"
        if request.expected_digest is not None and request.expected_digest != result["digest"]:
            result["artifactStatus"] = "DIGEST_MISMATCH"
            diagnostic("DIGEST_MISMATCH", "artifact", "原字节与固定摘要不符")
            return result
        declaration = extract_declaration(content)
        validate_declaration(declaration, request.implementation_code, request.version)
        result["declaration"] = declaration
        result["declarationStatus"] = "PASSED"
        result["dependencyStatus"] = "SATISFIED"
        if declaration["protocolVersion"] != PROTOCOL:
            result["dependencyStatus"] = "INCOMPATIBLE"
            diagnostic("PROTOCOL_INCOMPATIBLE", "protocolVersion", "当前检查器不支持此协议")
        for index, dependency in enumerate(declaration["runtimeDependencies"]):
            try:
                if dependency["name"] == "python":
                    actual = platform.python_version()
                else:
                    actual = importlib.metadata.version(dependency["name"])
                if actual != dependency["version"]:
                    if result["dependencyStatus"] != "MISSING":
                        result["dependencyStatus"] = "INCOMPATIBLE"
                    diagnostic("DEPENDENCY_INCOMPATIBLE", f"runtimeDependencies[{index}]", "运行依赖版本不匹配")
            except importlib.metadata.PackageNotFoundError:
                result["dependencyStatus"] = "MISSING"
                diagnostic("DEPENDENCY_MISSING", f"runtimeDependencies[{index}]", "缺少声明的运行依赖")
    except (FileNotFoundError, PermissionError, OSError):
        diagnostic("ARTIFACT_MISSING", "artifact", "固定制品不可读取")
    except DeclarationError as failure:
        result["declarationStatus"] = "FAILED"
        diagnostic("DECLARATION_INVALID", failure.path, str(failure))
    except (SyntaxError, UnicodeError, ValueError, TypeError, RecursionError, binascii.Error):
        result["declarationStatus"] = "FAILED"
        diagnostic("DECLARATION_INVALID", "artifact", "制品编码、语法或字面量声明非法")
    return result
