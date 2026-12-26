"""REV-008 independent full-scope observations and aggregate-budget guards."""

import copy
import json
import unittest
from unittest.mock import patch

from app.service import strategy_sandbox as sandbox
from app.service.strategy_custom_runner import StrategyCustomRunner
from tests.test_strategy_custom_runner import current, custom
from tests.test_strategy_runner import model, plan


class StrategyCapacityReviewTest(unittest.IsolatedAsyncioTestCase):
    async def test_complete_sees_last_master_and_actual_holding_at_each_legal_scale(self):
        for count in (1000, 2000, 10000):
            with self.subTest(count=count):
                document = plan(count=count)
                last = document["assets"][-1]["assetCode"]
                # Hold one unit of total exposure, independently of the new decision.
                weight = {1000: "0.001", 2000: "0.0005", 10000: "0.0001"}[count]
                document["investmentState"].update(cashWeight="0", holdings={
                    asset["assetCode"]: {"weight": weight, "holdingDays": 7}
                    for asset in document["assets"]})
                hook = f'''    assert len(context["assets"]) == {count}
    assert context["assets"][-1] == {last!r}
    assert len(context["investmentState"]["holdings"]) == {count}
    assert context["investmentState"]["holdings"][{last!r}]["holdingDays"] == 7
    assert sdk.read({last!r}, "currencyCode", context["logicalTime"]) == "CNY"
    state["seen"] = {count}
    state["last"] = {last!r}'''
                output = json.dumps({"weights": {last: "0.37"}, "cashWeight": "0.63"})
                custom(current(document["versions"]["ROOT"]), hook=hook, output=output)
                result = await StrategyCustomRunner().evaluate(model(document))
                self.assertEqual("VALID", result["status"], result)
                self.assertEqual({last: "0.37"}, result["configuration"]["weights"])
                self.assertEqual({"events": 1, "seen": count, "last": last},
                                 result["state"]["nodes"]["root"]["custom"]["COMPLETE"])

    async def test_position_receives_complete_stage_extra_scope(self):
        document = plan("STAGE", {"SELECTION": {"include-suspended": True, "max-candidates": 250}}, 10000)
        last = document["assets"][249]["assetCode"]
        hook = f'''    assert len(context["assets"]) == 10000
    assert len(context["candidates"]) == 250
    assert len(context["entryAllowed"]) == 250
    assert context["candidates"][-1] == {last!r}
    assert context["entryAllowed"][-1] == {last!r}
    state["seen"] = len(context["candidates"])'''
        custom(current(document["versions"]["ROOT"]), "POSITION", hook=hook,
               output=json.dumps({"weights": {last: "0.37"}}))
        result = await StrategyCustomRunner().evaluate(model(document))
        self.assertEqual("VALID", result["status"], result)
        self.assertEqual({last: "0.37"}, result["configuration"]["weights"])
        self.assertEqual(250, result["state"]["nodes"]["root"]["custom"]["POSITION"]["seen"])


class StrategyCapacityGuardReviewTest(unittest.TestCase):
    def test_utf8_aggregate_includes_stage_extras_and_rejects_before_process_start(self):
        # Independent standard-library byte oracle; several fields share one budget.
        payload = {"operation": "event", "parameters": {"memo": "汉" * 1000},
                   "priorState": {"memo": ["字" * 600] * 29},
                   "context": {"candidates": [f"{index:06d}.SZ" for index in range(10000)],
                               "exited": [], "padding": ""}, "sampleRows": {}}
        limit = 8388608
        base = len(json.dumps(payload, ensure_ascii=False, allow_nan=False).encode("utf-8"))
        for delta in (-1, 0, 1):
            request = copy.deepcopy(payload)
            request["context"]["padding"] = "x" * (limit - base + delta)
            self.assertEqual(limit + delta,
                             len(json.dumps(request, ensure_ascii=False).encode("utf-8")))
            if delta <= 0:
                self.assertEqual(limit + delta, len(sandbox._encode_input(request, limit)))
            else:
                with patch.object(sandbox.subprocess, "Popen") as spawn:
                    self.assertEqual({"status": "FAILED", "code": "INPUT_LIMIT"},
                                     sandbox.run_candidate(b"# never launched", request,
                                                           profile=sandbox.EVENT_PROFILE))
                    spawn.assert_not_called()
        with patch.object(sandbox.subprocess, "Popen") as spawn:
            self.assertEqual("SOURCE_SIZE_LIMIT", sandbox.run_candidate(b"x" * 131073)["code"])
            self.assertEqual("INPUT_LIMIT", sandbox.run_candidate(b"# never launched", {
                "operation": "event", "profile": sandbox.EVENT_PROFILE, "padding": "x" * 196608})["code"])
            spawn.assert_not_called()
