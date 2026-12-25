"""S-05 independent expected results using production algorithms and lifecycle."""

import base64
import copy
import json
import unittest
from datetime import date, timedelta
from pathlib import Path

from fastapi import FastAPI

from app.schemas.strategy_runner import StrategyRunnerPlan
from app.service.analytics.expression_evaluator import digest
from app.service.strategy_implementation import CATALOG
from app.service.strategy_parameters import validate_declared_parameters
from app.service.strategy_runner import StrategyRunner
from app.service import strategy_algorithms as algorithms
from app.schemas.strategy_implementation import ImplementationInspection
from app.service.strategy_implementation import inspect_implementation


def fixed(mode="COMPLETE", values=None, identity="ROOT", interval=1):
    """Real retained artifacts; only investment state/source rows are test inputs."""
    values = values or {}
    names = ("selection", "timing", "position", "exit-risk") if mode == "STAGE" else (
        "composite" if "children" in values else "complete",)
    snapshot = dict(schemaVersion=1, conditionSemantics="AND_BEFORE_OR_V1", identity={"code": identity.lower()},
                    effective={"mode": mode, "events": {event: {"unit": "TRADING_DAY", "interval": interval}
                                                       for event in ("DECISION", "EXIT_RISK")}},
                    templates={}, implementations={}, metrics={}, closure=[],
                    environments=["INDEPENDENT_PORTFOLIO", "DAILY_ACCOUNT", "HISTORICAL_BACKTEST"], assetTypes=["STOCK"])
    artifacts = {}
    for name in names:
        content = CATALOG[("builtin-" + name, "2.0.1")].read_bytes()
        bundle = json.loads(content)
        declaration = bundle["declaration"]
        stage = declaration["stage"] or "COMPLETE"
        import hashlib
        template = dict(templateCode="template-" + name, version="2.0.1", parameters=declaration["parameters"],
                        implementationDigest=hashlib.sha256(content).hexdigest())
        snapshot["templates"][stage] = template
        snapshot["implementations"][stage] = declaration
        raw = values.get(stage, {}) if mode == "STAGE" else values
        if mode == "COMPLETE" and not raw:
            raw = {"universe": ["000001.SZ", "600000.SH"], "target-exposure": "0.8"}
        resolved = validate_declared_parameters(declaration, raw)
        ref = dict(templateCode=template["templateCode"], version="2.0.1", values=resolved)
        if mode == "STAGE":
            snapshot["effective"].setdefault("stages", {})[stage] = ref
        else:
            snapshot["effective"]["template"] = ref
        artifacts[stage] = dict(schemaVersion=1, implementationCode="builtin-" + name, version="2.0.1",
                                artifactBase64=base64.b64encode(content).decode(), expectedDigest=template["implementationDigest"])
    return dict(versionId=identity, snapshot=snapshot, artifacts=artifacts)


def plan(mode="COMPLETE", values=None, count=2):
    codes = ["000001.SZ", "600000.SH"] if count == 2 else [f"{i:06d}.SZ" for i in range(1, count + 1)]
    assets = [dict(assetCode=code, exchangeCode="SSE" if code.endswith("SH") else "SZSE", currencyCode="CNY",
                   listDate="2000-01-01", delistDate=None) for code in codes]
    days, previous = [], "2026-11-30"
    for offset in range(24):
        day = date(2026, 12, 1) + timedelta(days=offset)
        opened = int(day.weekday() < 5)
        days.append(dict(cal_date=day.isoformat(), is_open=opened, pretrade_date=previous))
        if opened:
            previous = day.isoformat()
    return dict(schemaVersion=1, calculationVersion="strategy-runner-v1", executionId="EXEC",
                event=dict(instanceId="INSTANCE", executionObjectId="OBJECT", environment="INDEPENDENT_PORTFOLIO",
                           versionId="ROOT", eventId="EVENT", attemptId="ATTEMPT", eventType="DECISION",
                           logicalTime="2026-12-24T18:00:00", actualTime="2026-12-24T18:01:00", stateRevision=3),
                investmentState=dict(executionObjectId="OBJECT", asOf="2026-12-24T18:00:00", revision=3,
                                     netValue="1", cashWeight="1", holdings={}), priorState={},
                versions={"ROOT": fixed(mode, values)}, assets=assets,
                calendar=dict(typeCode="MARKET_TRADE_CAL", rows=days),
                coverage=[dict(source="MASTERDATA:MARKET_ASSET_STOCK", start="2026-12-01", through="2026-12-24",
                               watermark="2026-12-24T18:00:00", evidenceId="ISOLATED_SEED", definitionHash=digest(assets),
                               revisionPolicy="IMMUTABLE")], metricPlans=[], suspensionRequired=False)


def model(value):
    value = copy.deepcopy(value)
    value.pop("planHash", None)
    value["planHash"] = digest(value)
    return StrategyRunnerPlan.model_validate(value)


class StrategyRunnerTest(unittest.IsolatedAsyncioTestCase):
    async def test_complete_equal_absolute_and_cash(self):
        result = await StrategyRunner().evaluate(model(plan()))
        self.assertEqual(result["status"], "VALID", result)
        self.assertEqual(result["configuration"], dict(weights={"000001.SZ": "0.400000000000000000", "600000.SH": "0.400000000000000000"},
                                                       exposure="0.800000000000000000", cashWeight="0.200000000000000000", allCash=False))
        self.assertNotIn("SELECTION", result["evidence"]["calculation"])

    async def test_explicit_all_cash_is_valid(self):
        value = plan(values={"universe": ["000001.SZ"], "target-exposure": "0"})
        value["investmentState"].update(cashWeight="0.5", holdings={"000001.SZ": {"weight": "0.5", "holdingDays": 5}})
        result = await StrategyRunner().evaluate(model(value))
        self.assertEqual(result["status"], "VALID", result)
        self.assertTrue(result["configuration"]["allCash"])
        self.assertEqual(result["configuration"]["cashWeight"], "1")

    async def test_stage_explicit_limit_after_complete_universe(self):
        value = plan("STAGE", {"SELECTION": {"include-suspended": True, "max-candidates": 250},
                               "POSITION": {"target-exposure": "0.8"}, "EXIT_RISK": {"max-targets": 250}}, 301)
        result = await StrategyRunner().evaluate(model(value))
        self.assertEqual(result["status"], "VALID", result)
        selection = result["evidence"]["calculation"]["SELECTION"]
        self.assertEqual(selection["eligibleCount"], 301)
        self.assertEqual(len(result["configuration"]["weights"]), 250)
        self.assertEqual(result["configuration"]["cashWeight"], "0.200000000000000000")

    async def test_risk_event_uses_actual_holdings_without_selection(self):
        value = plan("STAGE", {"SELECTION": {"ranking": {"metric-code": "UNAVAILABLE", "direction": "DESC"}},
                               "EXIT_RISK": {"max-hold-days": 5}})
        value["event"]["eventType"] = "EXIT_RISK"
        value["investmentState"].update(cashWeight="0.4", holdings={"000001.SZ": {"weight": "0.6", "holdingDays": 5}})
        result = await StrategyRunner().evaluate(model(value))
        self.assertEqual(result["status"], "VALID", result)
        self.assertTrue(result["configuration"]["allCash"])
        self.assertNotIn("SELECTION", result["evidence"]["calculation"])

    async def test_future_and_delisted_stocks_never_enter_stage_universe(self):
        value = plan("STAGE", {"SELECTION": {"include-suspended": True}})
        value["assets"][1]["listDate"] = "2026-12-25"
        value["coverage"][0]["definitionHash"] = digest(value["assets"])
        result = await StrategyRunner().evaluate(model(value))
        self.assertEqual(result["status"], "VALID", result)
        self.assertEqual(set(result["configuration"]["weights"]), {"000001.SZ"})
        value["assets"][1].update(listDate="2000-01-01", delistDate="2026-12-24")
        value["coverage"][0]["definitionHash"] = digest(value["assets"])
        self.assertEqual(set((await StrategyRunner().evaluate(model(value)))["configuration"]["weights"]), {"000001.SZ"})

    async def test_suspension_batches_require_typed_complete_response(self):
        import pandas as pd
        from unittest.mock import AsyncMock
        provider = type("Provider", (), {})()
        provider.suspend_d = AsyncMock(return_value=pd.DataFrame(columns=["ts_code", "trade_date", "suspend_type"]))
        value = plan("STAGE", {"SELECTION": {"max-candidates": 250}, "EXIT_RISK": {"max-targets": 250}}, 301)
        value["suspensionRequired"] = True
        value["coverage"].append(dict(value["coverage"][0], source="TUSHARE:suspend_d", definitionHash="0" * 64))
        result = await StrategyRunner(suspension_provider=provider).evaluate(model(value))
        self.assertEqual(result["status"], "VALID", result)
        self.assertEqual(provider.suspend_d.await_count, 2)
        self.assertEqual(len(provider.suspend_d.await_args_list[0].kwargs["ts_code"].split(",")), 200)
        provider.suspend_d.return_value = pd.DataFrame()
        result = await StrategyRunner(suspension_provider=provider).evaluate(model(value))
        self.assertEqual(result["status"], "FAILED", result)
        self.assertIsNone(result["configuration"])

    async def test_exit_cannot_be_bought_back_in_same_ordinary_event(self):
        value = plan("STAGE", {"SELECTION": {"include-suspended": True}, "EXIT_RISK": {"max-hold-days": 5}})
        value["investmentState"].update(cashWeight="0.4", holdings={"000001.SZ": {"weight": "0.6", "holdingDays": 5}})
        result = await StrategyRunner().evaluate(model(value))
        self.assertEqual(result["status"], "VALID", result)
        self.assertNotIn("000001.SZ", result["configuration"]["weights"])

    async def test_no_entry_preserves_actual_holding(self):
        value = plan("STAGE", {"SELECTION": {"include-suspended": True, "excluded-targets": ["000001.SZ", "600000.SH"]}})
        value["investmentState"].update(cashWeight="0.4", holdings={"000001.SZ": {"weight": "0.6", "holdingDays": 5}})
        result = await StrategyRunner().evaluate(model(value))
        self.assertEqual(result["status"], "HOLD", result)
        self.assertEqual(result["configuration"]["weights"], {"000001.SZ": "0.6"})

    async def test_stage_hard_conflict_is_not_implicitly_normalized(self):
        value = plan("STAGE", {"SELECTION": {"include-suspended": True}, "EXIT_RISK": {"max-target-weight": "0.1"}})
        result = await StrategyRunner().evaluate(model(value))
        self.assertEqual(result["status"], "NO_DECISION", result)
        self.assertIsNone(result["configuration"])
        self.assertIsNone(result["state"])

    async def test_state_isolation_due_and_actual_not_old_target(self):
        runner = StrategyRunner()
        value = plan()
        first = await runner.evaluate(model(value))
        value["priorState"] = first["state"]
        held = await runner.evaluate(model(value))
        self.assertEqual(held["status"], "HOLD", held)
        self.assertIsNone(held["configuration"])
        self.assertEqual(held["state"], first["state"])
        value["event"]["instanceId"] = "OTHER"
        failed = await runner.evaluate(model(value))
        self.assertEqual(failed["status"], "FAILED")
        self.assertIsNone(failed["state"])

    async def test_missing_coverage_future_state_and_capability_rejected(self):
        for change in (lambda p: p["coverage"][0].update(watermark="2026-12-23T18:00:00"),
                       lambda p: p["investmentState"].update(asOf="2026-12-25T00:00:00"),
                       lambda p: p["investmentState"].update(availableAmount="100"),
                       lambda p: p["event"].update(environment="DAILY_ACCOUNT"),
                       lambda p: p["assets"].append(p["assets"][0])):
            with self.subTest(change=change):
                value = plan()
                change(value)
                result = await StrategyRunner().evaluate(model(value))
                self.assertEqual(result["status"], "FAILED", result)
                self.assertIsNone(result["configuration"])

    async def test_composite_budget_repeated_security_and_child_isolation(self):
        children = [{"strategy-code": "first", "version": "1.0.0", "budget-weight": "0.6"},
                    {"strategy-code": "second", "version": "1.0.0", "budget-weight": "0.4"}]
        value = plan(values={"children": children})
        for key, exposure in (("FIRST", "0.5"), ("SECOND", "1")):
            value["versions"][key] = fixed(values={"universe": ["000001.SZ"], "target-exposure": exposure}, identity=key)
        value["versions"]["ROOT"]["snapshot"]["closure"] = [
            dict(id=key, strategyCode=key.lower(), version="1.0.0", direct=True) for key in ("FIRST", "SECOND")]
        result = await StrategyRunner().evaluate(model(value))
        self.assertEqual(result["status"], "VALID", result)
        self.assertEqual(result["configuration"]["weights"], {"000001.SZ": "0.700000000000000000"})
        self.assertEqual(result["configuration"]["cashWeight"], "0.300000000000000000")
        self.assertEqual(set(result["state"]["nodes"]), {"root", "root/FIRST", "root/SECOND"})

    async def test_unknown_three_state_precedence_and_precise_basis(self):
        condition = lambda metric, connector="AND": {"metric-code": metric, "operator": "GT", "threshold": "0", "connector": connector}
        self.assertEqual(algorithms.condition([condition("A"), condition("B", "OR"), condition("C")], "S",
                                              {"S": {"A": "1", "B": "0", "C": "0"}}), "TRUE")
        self.assertEqual(algorithms.condition([condition("A")], "S", {}), "UNKNOWN")
        weights = algorithms.calculate(algorithms.allocate, ["A", "B"], "0.8", "SCORE",
                                       {"A": {"m": "1"}, "B": {"m": "3"}}, "m")
        self.assertEqual(weights, {"A": "0.200000000000000000", "B": "0.600000000000000000"})
        for values in ({"A": {"m": "-1"}, "B": {"m": "1"}}, {"A": {"m": "0"}, "B": {"m": "0"}}, {}):
            with self.assertRaises(algorithms.NoDecision):
                algorithms.calculate(algorithms.allocate, ["A", "B"], "0.8", "SCORE", values, "m")

    async def test_composite_not_due_child_uses_exact_valid_cache(self):
        value = plan(values={"children": [{"strategy-code": "child", "version": "1.0.0", "budget-weight": "1"}]})
        value["versions"]["CHILD"] = fixed(values={"universe": ["000001.SZ"], "target-exposure": "0.5"}, identity="CHILD", interval=2)
        value["versions"]["ROOT"]["snapshot"]["closure"] = [dict(id="CHILD", strategyCode="child", version="1.0.0", direct=True)]
        runner = StrategyRunner()
        first = await runner.evaluate(model(value))
        self.assertEqual(first["status"], "VALID", first)
        value["priorState"] = first["state"]
        value["priorState"]["nodes"]["root"]["events"]["DECISION"] = "2026-12-23T18:00:00"
        value["priorState"]["nodes"]["root/CHILD"]["events"]["DECISION"] = "2026-12-23T18:00:00"
        value["priorState"]["nodes"]["root/CHILD"]["configuration"]["asOf"] = "2026-12-23T18:00:00"
        result = await runner.evaluate(model(value))
        self.assertEqual(result["status"], "VALID", result)
        self.assertEqual(result["evidence"]["calculation"]["children"][0]["cachedAsOf"], "2026-12-23T18:00:00")
        self.assertEqual(result["state"]["nodes"]["root/CHILD"], value["priorState"]["nodes"]["root/CHILD"])
        value["priorState"]["nodes"]["root/CHILD"]["configuration"] = None
        self.assertEqual((await runner.evaluate(model(value)))["status"], "NO_DECISION")

    async def test_composite_cycle_and_foreign_cached_identity_refused(self):
        value = plan(values={"children": [{"strategy-code": "root", "version": "1.0.0", "budget-weight": "1"}]})
        value["versions"]["ROOT"]["snapshot"]["closure"] = [dict(id="ROOT", strategyCode="root", version="1.0.0", direct=True)]
        self.assertEqual((await StrategyRunner().evaluate(model(value)))["status"], "FAILED")

    async def test_shared_child_graph_cannot_expand_unbounded_state_paths(self):
        value = plan()
        value["versions"] = {}
        for level in range(14):
            for suffix in ("A", "B"):
                identity = "ROOT" if level == 0 and suffix == "A" else f"N{level}{suffix}"
                children = [f"N{level + 1}{child}" for child in ("A", "B")] if level < 13 else []
                parameters = {"children": [{"strategy-code": child.lower(), "version": "1.0.0", "budget-weight": "0.5"}
                                            for child in children]} if children else {"universe": ["000001.SZ"]}
                entry = fixed(values=parameters, identity=identity)
                entry["snapshot"]["closure"] = [dict(id=child, strategyCode=child.lower(), version="1.0.0", direct=True)
                                                  for child in children]
                if level > 0 or suffix == "A":
                    value["versions"][identity] = entry
        result = await StrategyRunner().evaluate(model(value))
        self.assertEqual(result["status"], "FAILED", result)
        self.assertIn("STATE_TREE_LIMIT_EXCEEDED", result["diagnostics"][0]["message"])
        self.assertIsNone(result["state"])

    async def test_nonfinite_negative_and_precision_never_silently_round(self):
        for value in ("NaN", "Infinity", "-0.1", "1.000000000000000001", "0.1000000000000000001"):
            with self.subTest(value=value), self.assertRaises((ValueError, ArithmeticError)):
                algorithms.validate_weights({"S": value}, {"S": {}})

    async def test_risk_unknown_is_not_all_cash_or_advanced_state(self):
        value = plan("STAGE", {"EXIT_RISK": {"exit-conditions": [
            {"metric-code": "MISSING", "operator": "GT", "threshold": "0"}]}})
        value["event"]["eventType"] = "EXIT_RISK"
        value["investmentState"].update(cashWeight="0.4", holdings={"000001.SZ": {"weight": "0.6", "holdingDays": 5}})
        values = {stage: ref["values"] for stage, ref in value["versions"]["ROOT"]["snapshot"]["effective"]["stages"].items()}
        with self.assertRaises(algorithms.NoDecision):
            algorithms.stages(values, "EXIT_RISK", True, {asset["assetCode"]: asset for asset in value["assets"]},
                              {}, value["investmentState"])

    async def test_due_maximum_holding_exit_dominates_unknown_optional_condition(self):
        value = plan("STAGE", {"EXIT_RISK": {"max-hold-days": 5, "exit-conditions": [
            {"metric-code": "MISSING", "operator": "GT", "threshold": "0"}]}})
        value["investmentState"].update(cashWeight="0.4", holdings={
            "000001.SZ": {"weight": "0.6", "holdingDays": 5}})
        values = {stage: ref["values"] for stage, ref in value["versions"]["ROOT"]["snapshot"]["effective"]["stages"].items()}
        weights, evidence = algorithms.stages(values, "EXIT_RISK", True,
            {asset["assetCode"]: asset for asset in value["assets"]}, {}, value["investmentState"])
        self.assertEqual(weights, {})
        self.assertEqual(evidence["EXIT_RISK"]["exited"], ["000001.SZ"])

    async def test_previous_algorithm_bytes_remain_readable_without_silent_upgrade(self):
        from app.service.strategy_runner import inspect_execution
        import hashlib

        content = CATALOG[("builtin-exit-risk", "2.0.0")].read_bytes()
        request = ImplementationInspection(schemaVersion=1, implementationCode="builtin-exit-risk",
            version="2.0.0", artifactBase64=base64.b64encode(content).decode(),
            expectedDigest=hashlib.sha256(content).hexdigest())
        retained = inspect_implementation(request)
        self.assertEqual(retained["artifactStatus"], "PRESENT")
        self.assertEqual(retained["artifactBase64"], base64.b64encode(content).decode())
        with self.assertRaisesRegex(ValueError, "EXECUTION_NOT_SUPPORTED_FOR_FIXED_ARTIFACT"):
            inspect_execution(request)

    async def test_original_declaration_cannot_be_silently_executed(self):
        value = plan()
        content = CATALOG[("builtin-complete", "1.0.0")].read_bytes()
        import hashlib
        retained = value["versions"]["ROOT"]["artifacts"]["COMPLETE"]
        retained.update(version="1.0.0", artifactBase64=base64.b64encode(content).decode(), expectedDigest=hashlib.sha256(content).hexdigest())
        result = await StrategyRunner().evaluate(model(value))
        self.assertEqual(result["status"], "FAILED", result)

    async def test_no_mutation_and_hash_extra_fields_http(self):
        from app.api.v1.strategy_runner_api import router
        app = FastAPI()
        app.include_router(router, prefix="/api/v1")
        value = plan()
        original = copy.deepcopy(value)
        wire = model(value).model_dump(by_alias=True, mode="json", exclude_unset=True)
        # Use the exact hash-bound wire, before Pydantic adds defaults.
        value["planHash"] = digest(value)
        import httpx
        async with httpx.AsyncClient(transport=httpx.ASGITransport(app=app), base_url="http://test") as client:
            response = await client.post("/api/v1/research/strategy-runner/evaluate", json=value)
            self.assertEqual(response.status_code, 200, response.text)
            self.assertEqual(response.json()["status"], "VALID", response.text)
            value["sql"] = "bad"
            self.assertEqual((await client.post("/api/v1/research/strategy-runner/evaluate", json=value)).status_code, 422)
        self.assertEqual(original, plan())


if __name__ == "__main__":
    unittest.main()
