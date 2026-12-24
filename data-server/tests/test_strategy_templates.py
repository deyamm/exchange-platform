"""G2固定定义、真实制品和受控参数检查，不依赖投资业务对象。"""

import hashlib
import json
from pathlib import Path
import unittest
from app.schemas.strategy_implementation import ImplementationInspection
from app.service import strategy_implementation as service
from app.service.strategy_parameters import validate_builtin_parameters as validate


class StrategyTemplateTest(unittest.TestCase):
    def test_retained_parameter_http_contract_and_original_defaults(self):
        from fastapi import FastAPI
        from fastapi.testclient import TestClient
        from app.api.v1.strategy_implementation_api import router
        import base64
        from unittest.mock import patch

        app = FastAPI()
        app.include_router(router, prefix="/api/v1")
        raw = service.CATALOG[("builtin-selection", "1.0.0")].read_bytes()
        body = {"inspection": {"schemaVersion": 1, "implementationCode": "builtin-selection",
                "version": "1.0.0", "artifactBase64": base64.b64encode(raw).decode(),
                "expectedDigest": hashlib.sha256(raw).hexdigest()},
                "values": {"include-suspended": False}}
        with TestClient(app) as client, patch.dict(service.CATALOG, {("builtin-selection", "1.0.0"): Path("/missing/deployment")}):
            result = client.post("/api/v1/research/strategy-implementations/parameters/check", json=body)
            self.assertEqual(200, result.status_code, result.text)
            self.assertEqual({"include-suspended": False, "max-candidates": 50}, result.json()["effective"])
            self.assertEqual({"include-suspended": False}, body["values"])
            body["values"]["physicalTable"] = "untrusted"
            self.assertEqual(422, client.post("/api/v1/research/strategy-implementations/parameters/check", json=body).status_code)
            body["values"] = {}
            body["inspection"]["expectedDigest"] = "0" * 64
            self.assertEqual(422, client.post("/api/v1/research/strategy-implementations/parameters/check", json=body).status_code)

    def test_catalog_matches_real_artifacts(self):
        catalog = json.loads(
            (
                Path(__file__).resolve().parents[2]
                / "backend/invest-research/invest-research-server/src/main/resources/strategy_templates/builtin-v1.json"
            ).read_text()
        )
        self.assertEqual(12, len(catalog))
        stages = set()
        for template in catalog:
            with self.subTest(template=template["templateCode"]):
                key = (
                    template["implementationCode"],
                    template["implementationVersion"],
                )
                result = service.inspect_implementation(
                    ImplementationInspection(
                        schemaVersion=1, implementationCode=key[0], version=key[1]
                    )
                )
                self.assertEqual("PASSED", result["declarationStatus"])
                self.assertEqual("SATISFIED", result["dependencyStatus"])
                self.assertEqual(template["implementationDigest"], result["digest"])
                self.assertEqual(
                    template["parameters"], result["declaration"]["parameters"]
                )
                for key_, value in template["capabilities"].items():
                    self.assertEqual(value, result["declaration"][key_])
                if template["kind"] == "STAGE":
                    stages.add(template["stage"])
                else:
                    self.assertIsNone(template["stage"])
                namespace = {}
                exec(
                    json.loads(service.CATALOG[key].read_bytes())[
                        "configurationChecker"
                    ],
                    namespace,
                )
                self.assertEqual(result["declaration"], namespace["FIXED_DECLARATION"])
                values = (
                    {"universe": ["600000.SH"]}
                    if template["templateCode"] == "template-complete"
                    else {
                        "children": [
                            {
                                "strategy-code": "child-a",
                                "version": "1.0.0",
                                "budget-weight": "1",
                            }
                        ]
                    }
                    if template["templateCode"] == "template-composite"
                    else {}
                )
                self.assertIsInstance(namespace["validate_parameters"](values), dict)
        self.assertEqual({"SELECTION", "TIMING", "POSITION", "EXIT_RISK"}, stages)
        self.assertEqual(
            "91fcc4510bb7bbb834d539085c15f807a9d09f6cbc20c3de9a04b9fdcb7b9248",
            hashlib.sha256(
                service.CATALOG[("builtin-selection", "1.0.0")].read_bytes()
            ).hexdigest(),
        )

    def test_defaults_false_zero_empty_and_unknown(self):
        result = validate(
            "selection-config-v2", {"include-suspended": False, "universe": []}
        )
        self.assertEqual(False, result["include-suspended"])
        self.assertEqual([], result["universe"])
        self.assertEqual(50, result["max-candidates"])
        self.assertEqual(
            "0",
            validate("position-config-v1", {"target-exposure": "0"})["target-exposure"],
        )
        for values in (
            {"max-candidates": False},
            {"max-candidates": 0},
            {"include-suspended": None},
            {"universe": ""},
            {"unknown": 0},
        ):
            with self.subTest(values=values), self.assertRaises(ValueError):
                validate("selection-config-v2", values)

    def test_recursive_conditions_and_explicit_precise_values(self):
        condition = {
            "metric-code": "close",
            "operator": "GT",
            "threshold": "0.123456789012345678",
        }
        result = validate("timing-config-v1", {"market-conditions": [condition]})
        self.assertEqual("AND", result["market-conditions"][0]["connector"])
        self.assertNotIn("connector", condition)
        self.assertEqual(
            "0.123456789012345678", result["market-conditions"][0]["threshold"]
        )
        for changes in (
            {"threshold": 0.1},
            {"physical-table": "prices"},
            {"operator": "DROP"},
            {"threshold": "NaN"},
            {"threshold": "1e3"},
            {"metric-code": ""},
        ):
            with self.subTest(changes=changes), self.assertRaises(ValueError):
                validate(
                    "timing-config-v1",
                    {"market-conditions": [{**condition, **changes}]},
                )

    def test_boundaries_and_cross_parameter_rules(self):
        self.assertEqual(
            "0.999999999999999999",
            validate("position-config-v1", {"target-exposure": "0.999999999999999999"})[
                "target-exposure"
            ],
        )
        for values in (
            {"target-exposure": "1.000000000000000001"},
            {"allocation-method": "SCORE"},
            {"allocation-method": "FIXED"},
            {
                "allocation-method": "FIXED",
                "target-exposure": "0.1",
                "fixed-weights": [
                    {"target-code": "600000.SH", "weight": "0.100000000000000001"}
                ],
            },
        ):
            with self.subTest(values=values), self.assertRaises(ValueError):
                validate("position-config-v1", values)
        with self.assertRaises(ValueError):
            validate(
                "exit-risk-config-v1", {"min-exposure": "0.8", "max-exposure": "0.7"}
            )
        with self.assertRaises(ValueError):
            validate("complete-config-v1", {})

    def test_fixed_children_and_exact_budget(self):
        def child(code, version, weight):
            return {"strategy-code": code, "version": version, "budget-weight": weight}

        values = {
            "children": [
                child("child-a", "1.0.0", "0.999999999999999999"),
                child("child-b", "2.0.0", "0.000000000000000001"),
            ]
        }
        self.assertEqual(
            "BUDGET_WEIGHTED_SUM", validate("composite-config-v1", values)["merge-rule"]
        )
        for children in (
            [],
            [child("child-a", "latest", "1")],
            [child("child-a", "1.0.0", "0")],
            [
                child("child-a", "1.0.0", "1"),
                child("child-b", "1.0.0", "0.000000000000000001"),
            ],
            [child("child-a", "1.0.0", "0.5")] * 2,
        ):
            with self.subTest(children=children), self.assertRaises(ValueError):
                validate("composite-config-v1", {"children": children})
