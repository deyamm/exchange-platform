"""FIX-002: real event capacity, resource budgets and immutable build compatibility."""

import base64
import copy
import hashlib
import importlib.util
import json
from pathlib import Path
import shutil
import tempfile
import unittest
from unittest.mock import patch

from app.service import strategy_sandbox as sandbox
from app.service.strategy_custom_runner import StrategyCustomRunner, uses_current_build
from app.service.strategy_implementation import CATALOG, inspect_implementation
from app.schemas.strategy_implementation import ImplementationInspection
from tests.test_strategy_custom_runner import current, custom, custom_plan
from tests.test_strategy_runner import plan, model


class StrategyEventCapacityTest(unittest.TestCase):
    def event(self):
        entry = custom_plan()["versions"]["ROOT"]
        source = base64.b64decode(entry["artifacts"]["COMPLETE"]["artifactBase64"])
        payload = dict(operation="event", declaration=entry["snapshot"]["implementations"]["COMPLETE"],
                       parameters=entry["snapshot"]["effective"]["template"]["values"],
                       context={"logicalTime": "2026-12-24T18:00:00", "padding": "汉字"},
                       priorState=None, sampleRows={})
        return source, payload

    def test_event_utf8_byte_boundary_and_resource_observation(self):
        source, payload = self.event()
        limit = 8 * 1024 * 1024
        base = len(json.dumps(payload, ensure_ascii=False, allow_nan=False).encode("utf-8"))
        observations = []
        for offset in (-1, 0, 1):
            payload["context"]["padding"] = "汉字" + "x" * (limit - base + offset)
            with self.subTest(bytes=limit + offset):
                result = sandbox.run_candidate(source, payload, profile=sandbox.EVENT_PROFILE)
                if offset > 0:
                    self.assertEqual({"status": "FAILED", "code": "INPUT_LIMIT"}, result)
                else:
                    self.assertEqual("PASSED", result["status"], result)
                    self.assertEqual({"000001.SZ": "0.4"}, result["value"]["output"]["weights"])
                    usage = result["usage"]
                    self.assertGreater(usage["sampledPeakResidentBytes"], 0)
                    self.assertLess(usage["sampledPeakResidentBytes"], 268435456)
                    self.assertLess(usage["wallMilliseconds"], 5000)
                    self.assertLessEqual(usage["outputBytes"], 65536)
                    observations.append(usage)
        print("FIX002_EVENT_BOUNDARY_USAGE", json.dumps(observations), flush=True)
        self.assertEqual("PASSED", sandbox.run_candidate(source)["status"])

    def test_candidate_budget_is_preserved_and_event_profile_cannot_be_payload_selected(self):
        source, _ = self.event()
        payload = {"operation": "describe", "padding": ""}
        base = len(json.dumps(payload).encode())
        for offset in (-1, 0, 1):
            payload["padding"] = "x" * (196608 - base + offset)
            result = sandbox.run_candidate(source, payload)
            self.assertEqual("INPUT_LIMIT" if offset > 0 else "PASSED", result.get("code", result["status"]))
        payload = {"operation": "describe", "profile": sandbox.EVENT_PROFILE, "padding": "x" * 196608}
        self.assertEqual("INPUT_LIMIT", sandbox.run_candidate(source, payload)["code"])
        self.assertEqual("INPUT_INVALID", sandbox.run_candidate(source, profile=sandbox.EVENT_PROFILE)["code"])
        self.assertEqual("INPUT_INVALID", sandbox.run_candidate(source, profile="unbounded")["code"])
        self.assertEqual(196608, sandbox.environment_identity()["limits"]["inputBytes"])
        event_limits = sandbox.environment_identity(sandbox.EVENT_PROFILE)["limits"]
        self.assertEqual(8388608, event_limits.pop("inputBytes"))
        self.assertEqual({key: value for key, value in sandbox.LIMITS.items() if key != "inputBytes"}, event_limits)

    def test_new_artifacts_rebuild_identically_without_modifying_legacy_templates(self):
        root = Path(__file__).resolve().parents[1]
        spec = importlib.util.spec_from_file_location("capacity_build", root / "tools/build_strategy_runner_v2_1_1.py")
        builder = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(builder)
        relative = "backend/invest-research/invest-research-server/src/main/resources/strategy_templates/builtin-v1.json"
        original_templates = json.loads((root.parent / relative).read_text())
        with tempfile.TemporaryDirectory() as directory:
            temp = Path(directory)
            artifacts = temp / "data-server/app/strategy_builtins"
            artifacts.mkdir(parents=True)
            for source in (root / "app/strategy_builtins").glob("*_v2_0_1.json"):
                shutil.copyfile(source, artifacts / source.name)
            template = temp / relative
            template.parent.mkdir(parents=True)
            template.write_text(json.dumps(original_templates))
            with patch.object(builder, "ROOT", temp / "data-server"):
                builder.build()
                first = template.read_bytes()
                builder.build()
            self.assertEqual(first, template.read_bytes())
            self.assertEqual(original_templates, json.loads(first))
            for built in artifacts.glob("*_v2_1_1.json"):
                self.assertEqual((root / "app/strategy_builtins" / built.name).read_bytes(), built.read_bytes())


class StrategyEventFullContextTest(unittest.IsolatedAsyncioTestCase):
    async def test_full_master_and_funded_holdings_optional_fields_parameters_and_prior_state(self):
        document = plan(count=10000)
        document["event"]["environment"] = "HISTORICAL_BACKTEST"
        decimal = "0.0001" + "0" * 14
        quantity = "1" + "0" * 127
        cost = "1" * 128
        document["investmentState"].update(cashWeight="0", availableAmount="0", holdings={
            asset["assetCode"]: dict(weight=decimal, holdingDays=9007199254740991, quantity=quantity, cost=cost)
            for asset in document["assets"]})
        hook = '''    assert len(context["assets"]) == 10000
    assert len(context["investmentState"]["holdings"]) == 10000
    last = context["assets"][-1]
    assert sdk.read(last, "exchangeCode", context["logicalTime"]) == "SZSE"
    assert len(context["investmentState"]["holdings"][last]["quantity"]) == 128
    assert len(context["investmentState"]["holdings"][last]["cost"]) == 128
    assert len(parameters["memo"]) == 1000
    assert len(state["memo"]) == 29
    assert state["memo"][-1] == "汉" * 600
    del state["memo"]'''
        definition = dict(code="memo", name="说明", type="STRING", required=True, missingPolicy="DEFAULT",
                          defaultValue="汉" * 1000, minLength=0, maxLength=1000)
        def declaration_change(source):
            return source.replace("'parameters': [", "'parameters': [" + repr(definition) + ", ", 1)
        # Establish a genuine previous event state, then keep the next event's valid JSON state bounded.
        seed = copy.deepcopy(document)
        seed["event"].update(logicalTime="2026-12-23T18:00:00", actualTime="2026-12-23T18:01:00")
        seed["investmentState"]["asOf"] = seed["event"]["logicalTime"]
        seed["calendar"]["rows"] = seed["calendar"]["rows"][:-1]
        custom(current(seed["versions"]["ROOT"]))
        prior = await StrategyCustomRunner().evaluate(model(seed))
        self.assertEqual("VALID", prior["status"], prior)
        custom(current(document["versions"]["ROOT"]), hook=hook, source_change=declaration_change)
        document["priorState"] = prior["state"]
        document["priorState"]["nodes"]["root"]["custom"]["COMPLETE"]["memo"] = ["汉" * 600] * 29
        result = await StrategyCustomRunner().evaluate(model(document))
        self.assertEqual("VALID", result["status"], result)
        self.assertEqual({"000001.SZ": "0.4"}, result["configuration"]["weights"])
        self.assertEqual(2, result["state"]["nodes"]["root"]["custom"]["COMPLETE"]["events"])

    async def test_oversized_context_fails_without_new_state_or_decision_and_recovers(self):
        document = custom_plan()
        seed = copy.deepcopy(document)
        seed["event"].update(logicalTime="2026-12-23T18:00:00", actualTime="2026-12-23T18:01:00")
        seed["investmentState"]["asOf"] = seed["event"]["logicalTime"]
        seed["calendar"]["rows"] = seed["calendar"]["rows"][:-1]
        previous = await StrategyCustomRunner().evaluate(model(seed))
        self.assertEqual("VALID", previous["status"], previous)
        document["priorState"] = previous["state"]
        # Each scalar/container satisfies the existing JSON shape bounds; the aggregate must still fail closed.
        document["priorState"]["nodes"]["root"]["custom"]["COMPLETE"]["memo"] = {
            str(index): ["x" * 2000] * 1000 for index in range(5)}
        result = await StrategyCustomRunner().evaluate(model(document))
        self.assertEqual("FAILED", result["status"], result["diagnostics"])
        self.assertIsNone(result["state"])
        self.assertIsNone(result["configuration"])
        self.assertEqual("CUSTOM_EXECUTION_INPUT_LIMIT", result["diagnostics"][0]["message"])
        self.assertEqual("VALID", (await StrategyCustomRunner().evaluate(model(custom_plan())))["status"])

    async def test_old_fixed_build_is_readable_but_explicitly_refused_for_execution(self):
        document = plan()
        entry = document["versions"]["ROOT"]
        current(entry)
        raw = CATALOG[("builtin-complete", "2.1.0")].read_bytes()
        declaration = json.loads(raw)["declaration"]
        artifact = entry["artifacts"]["COMPLETE"]
        artifact.update(version="2.1.0", artifactBase64=base64.b64encode(raw).decode(), expectedDigest=hashlib.sha256(raw).hexdigest())
        entry["snapshot"]["implementations"]["COMPLETE"] = declaration
        entry["snapshot"]["templates"]["COMPLETE"].update(version="2.1.0", implementationDigest=artifact["expectedDigest"])
        entry["snapshot"]["effective"]["template"]["version"] = "2.1.0"
        inspection = inspect_implementation(ImplementationInspection(**artifact))
        self.assertEqual("PASSED", inspection["declarationStatus"])
        self.assertEqual(raw, base64.b64decode(inspection["artifactBase64"]))
        self.assertTrue(uses_current_build(model(document)))
        result = await StrategyCustomRunner().evaluate(model(document))
        self.assertEqual("FAILED", result["status"])
        self.assertEqual("EXECUTION_BUILD_2_1_1_REQUIRED", result["diagnostics"][0]["message"])
        self.assertIsNone(result["state"])
        self.assertIsNone(result["configuration"])
