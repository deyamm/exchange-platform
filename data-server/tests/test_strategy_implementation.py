"""固定声明双端样本及受信目录/原字节检查的独立预期。"""

import base64
import copy
import hashlib
import importlib.metadata
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

from pydantic import ValidationError

from app.schemas.strategy_implementation import ImplementationInspection
from app.service import strategy_implementation as service


class StrategyImplementationTest(unittest.TestCase):
    """不依赖S模板、P/H/B、市场库或Runner。"""

    def setUp(self):
        self.content = service.CATALOG[("builtin-selection", "1.0.0")].read_bytes()
        self.bundle = json.loads(self.content)

    def request(self, content=None, **changes):
        """只通过正式Pydantic模型构造固定身份或原字节请求。"""
        values = dict(schemaVersion=1, implementationCode="builtin-selection", version="1.0.0")
        if content is not None:
            values.update(
                artifactBase64=base64.b64encode(content).decode(),
                expectedDigest=hashlib.sha256(content).hexdigest()
            )
        values.update(changes)
        return ImplementationInspection(**values)

    def inspect_bundle(self, change):
        """变更真实声明后重新编码原字节，独立于检查器预期。"""
        bundle = copy.deepcopy(self.bundle)
        change(bundle["declaration"])
        return service.inspect_implementation(self.request(json.dumps(bundle).encode()))

    def test_shared_declarations(self):
        cases = json.loads((Path(__file__).resolve().parents[2] / "contracts/examples/strategy-declarations-v1.json").read_text())
        for case in cases:
            with self.subTest(case=case["name"]):
                if case["valid"]:
                    service.validate_declaration(case["declaration"], "builtin-selection", "1.0.0")
                else:
                    with self.assertRaises((service.DeclarationError, ValueError)):
                        service.validate_declaration(case["declaration"], "builtin-selection", "1.0.0")

    def test_legacy_selection_validator_is_stage_scoped(self):
        root = Path(__file__).resolve().parents[1] / "app/strategy_builtins"
        for name in ("selection_v1_1.json", "position_v1.json", "exit_risk_v1.json", "complete_v1.json"):
            declaration = json.loads((root / name).read_text())["declaration"]
            declaration["validator"] = "selection-config-v1"
            if name == "selection_v1_1.json":
                service.validate_declaration(declaration, declaration["implementationCode"], declaration["version"])
            else:
                with self.assertRaises((service.DeclarationError, ValueError)):
                    service.validate_declaration(declaration, declaration["implementationCode"], declaration["version"])

    def test_builtin_actual_content_and_fixed_definition(self):
        result = service.inspect_implementation(self.request())
        self.assertEqual("PASSED", result["declarationStatus"])
        self.assertEqual("PRESENT", result["artifactStatus"])
        self.assertEqual("SATISFIED", result["dependencyStatus"])
        self.assertEqual(hashlib.sha256(self.content).hexdigest(), result["digest"])
        self.assertEqual(self.content, base64.b64decode(result["artifactBase64"]))
        self.assertEqual(False, result["declaration"]["parameters"][1]["defaultValue"])

    def test_actual_trusted_configuration_checker(self):
        # 测试显式装载随工程管理的受信代码，产品检查链不执行任何制品源码。
        namespace = {}
        exec(self.bundle["configurationChecker"], namespace)
        checker = namespace["validate_parameters"]
        self.assertEqual({"max-candidates": 50, "include-suspended": False}, checker({}))
        self.assertEqual(1, checker({"max-candidates": 1})["max-candidates"])
        for invalid in (
            {"max-candidates": True},
            {"max-candidates": 0},
            {"include-suspended": None},
            {"extra": 1}
        ):
            with self.subTest(invalid=invalid), self.assertRaises(ValueError):
                checker(invalid)

    def test_original_survives_catalog_removal(self):
        with patch.dict(service.CATALOG, {}, clear=True):
            self.assertEqual(
                "PRESENT",
                service.inspect_implementation(self.request(self.content))["artifactStatus"]
            )
            self.assertEqual(
                "UNKNOWN_BUILTIN",
                service.inspect_implementation(self.request())["diagnostics"][0]["code"]
            )

    def test_missing_artifact(self):
        with tempfile.TemporaryDirectory() as directory:
            with patch.dict(
                service.CATALOG,
                {("builtin-selection", "1.0.0"): Path(directory) / "absent"},
                clear=True
            ):
                result = service.inspect_implementation(self.request())
        self.assertEqual("MISSING", result["artifactStatus"])
        self.assertEqual("ARTIFACT_MISSING", result["diagnostics"][0]["code"])
        self.assertNotIn(directory, json.dumps(result))

    def test_digest_mismatch(self):
        result = service.inspect_implementation(self.request(self.content, expectedDigest="0" * 64))
        self.assertEqual("DIGEST_MISMATCH", result["artifactStatus"])
        self.assertEqual("NOT_CHECKED", result["declarationStatus"])

    def test_protocol_incompatible(self):
        result = self.inspect_bundle(lambda d: d.update(protocolVersion="future-v99"))
        self.assertEqual("PASSED", result["declarationStatus"])
        self.assertEqual("INCOMPATIBLE", result["dependencyStatus"])
        self.assertEqual("PROTOCOL_INCOMPATIBLE", result["diagnostics"][0]["code"])

    def test_dependency_missing_and_wrong_version(self):
        with patch.object(
            service.importlib.metadata,
            "version",
            side_effect=importlib.metadata.PackageNotFoundError
        ):
            result = service.inspect_implementation(self.request())
        self.assertEqual("MISSING", result["dependencyStatus"])
        self.assertEqual("DEPENDENCY_MISSING", result["diagnostics"][0]["code"])
        result = self.inspect_bundle(lambda d: d["runtimeDependencies"][0].update(version="0.0.0"))
        self.assertEqual("INCOMPATIBLE", result["dependencyStatus"])

    def test_invalid_bytes_duplicate_keys_and_oversize(self):
        for content in (b'{}', b'\xff', b'[]', b'{"declaration":{},"declaration":{}}', b'x' * 131073):
            with self.subTest(length=len(content)):
                result = service.inspect_implementation(self.request(content))
                self.assertEqual("FAILED", result["declarationStatus"])

    def test_source_never_runs_and_invalid_syntax_rejected(self):
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory) / "executed"
            bundle = copy.deepcopy(self.bundle)
            bundle["configurationChecker"] += f'\nopen({str(output)!r}, "w").write("unsafe")\n'
            result = service.inspect_implementation(self.request(json.dumps(bundle).encode()))
            self.assertEqual("PASSED", result["declarationStatus"])
            self.assertFalse(output.exists())
            bundle["configurationChecker"] = 'def broken('
            result = service.inspect_implementation(self.request(json.dumps(bundle).encode()))
            self.assertEqual("FAILED", result["declarationStatus"])

    def test_request_rejects_path_float_version_and_unpaired_original(self):
        for change in (
            dict(path="/tmp/unsafe"),
            dict(implementationCode="../../unsafe"),
            dict(version="latest"),
            dict(version=1),
            dict(artifactBase64="AA==")
        ):
            with self.subTest(change=change), self.assertRaises(ValidationError):
                self.request(**change)


if __name__ == "__main__":
    unittest.main()
