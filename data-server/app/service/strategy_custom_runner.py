"""D5 execution build 2.1.1; legacy 2.0.1 remains in its original immutable module.

Shares trusted coverage/readers, exact arithmetic, event identity and SQL commit protocol.
Candidate code is only passed to the existing OS boundary, never imported here.
"""

import asyncio
import base64
import copy
import hashlib
import json
import platform
import threading
from pathlib import Path

from app.service import strategy_algorithms as algorithms
from app.service.strategy_runner import StrategyRunner as LegacyRunner, due, _datetime, VERSION, STAGES, ALGORITHMS, validate_investment, runtime_sources as legacy_sources
from app.service.strategy_parameters import validate_declared_parameters
from app.service.strategy_implementation import inspect_implementation, validate_declaration
from app.service.strategy_candidate import _bounded_json
from app.service.strategy_sandbox import run_candidate, environment_identity, EVENT_PROFILE
from app.utils.datetime_utils import validate_calendar


def runtime_sources():
    """New builtins explicitly pin this coordinator and all custom execution boundary code."""
    root = Path(__file__).resolve().parent
    return {**legacy_sources(), **{name: hashlib.sha256((root / path).read_bytes()).hexdigest()
        for name, path in {"customRunner": "strategy_custom_runner.py", "worker": "../strategy_runtime/worker.py",
                           "sdk": "../strategy_runtime/strategy_sdk.py", "sandbox": "strategy_sandbox.py",
                           "guardian": "../strategy_runtime/guardian.py", "candidate": "strategy_candidate.py"}.items()}}


def uses_current_build(plan):
    """Do not alter the lifecycle or pinned source identities of old-only publications."""
    return any(declaration.get("validator") == "isolated-python-v1" or declaration.get("version") in ("2.1.0", "2.1.1")
               for entry in plan.versions.values() for declaration in entry.snapshot.get("implementations", {}).values())


class StrategyCustomRunner(LegacyRunner):
    """The production Runner's explicit new build, with per-path, per-stage candidate state."""

    def __init__(self, metric_service=None, suspension_provider=None, cancel=None):
        super().__init__(metric_service, suspension_provider)
        self.cancel = cancel or threading.Event()

    async def _evaluate(self, plan, result):
        now = plan.event.logical_time
        calendar = validate_calendar(plan.calendar.rows, now.date())
        if now.date() not in calendar:
            raise ValueError("EVENT_NOT_ON_TRADING_DAY")
        assets = [asset.model_dump(by_alias=True, mode="json") for asset in plan.assets]
        if len({asset["assetCode"] for asset in assets}) != len(assets):
            raise ValueError("DUPLICATE_ASSET_IDENTITY")
        universe = {asset["assetCode"]: asset for asset in assets
                    if asset["listDate"] <= now.date().isoformat()
                    and (not asset["delistDate"] or now.date().isoformat() < asset["delistDate"])}
        if any(not code.endswith({"SSE": ".SH", "SZSE": ".SZ", "BSE": ".BJ"}[asset["exchangeCode"]])
               for code, asset in universe.items()):
            raise ValueError("ASSET_MARKET_IDENTITY_MISMATCH")
        state = validate_investment(plan, universe)
        coverage = self._coverage(plan, assets)
        declarations, node_values = self._versions(plan)
        identity = {"instanceId": plan.event.instance_id, "versionId": plan.event.version_id,
                    "environment": plan.event.environment, "executionObjectId": plan.event.execution_object_id,
                    "attemptId": plan.event.attempt_id}
        prior = copy.deepcopy(plan.prior_state)
        if prior:
            if (set(prior) != {"identity", "asOf", "revision", "nodes"} or prior["identity"] != identity
                    or _datetime(prior["asOf"]) > now or type(prior["revision"]) is not int
                    or prior["revision"] < 1 or not isinstance(prior["nodes"], dict)):
                raise ValueError("RUNNER_STATE_IDENTITY_OR_CLOCK_MISMATCH")
        else:
            prior = {"identity": identity, "revision": 0, "asOf": now.isoformat(), "nodes": {}}
        # Validate the entire state tree, including nodes not due in this event.
        paths = {}

        def paths_for(version_id, path, visiting):
            if version_id in visiting or len(visiting) > 32:
                raise ValueError("CHILD_VERSION_CYCLE")
            if len(paths) >= 10000:
                raise ValueError("STATE_TREE_LIMIT_EXCEEDED")
            paths[path] = version_id
            for child in self._children(plan, version_id):
                child_id = self._child_id(plan, version_id, child)
                paths_for(child_id, path + "/" + child_id, {*visiting, version_id})

        paths_for(plan.event.version_id, "root", set())
        if set(paths.values()) != set(plan.versions):
            raise ValueError("UNREACHABLE_OR_FOREIGN_FIXED_VERSION")
        if set(prior["nodes"]) - set(paths):
            raise ValueError("FOREIGN_CHILD_STATE")
        for path, node in prior["nodes"].items():
            if (set(node) != {"versionId", "events", "configuration", "custom"}
                    or node["versionId"] != paths[path] or not isinstance(node["events"], dict)
                    or set(node["events"]) - {"DECISION", "EXIT_RISK"}):
                raise ValueError("CHILD_STATE_IDENTITY_MISMATCH")
            self._validate_custom_state(node["custom"], declarations[paths[path]])
            for timestamp in node["events"].values():
                if _datetime(timestamp) > now or _datetime(timestamp).date() < min(calendar):
                    raise ValueError("CHILD_STATE_CLOCK_OR_CALENDAR_MISSING")
            self._validate_cached(node["configuration"], universe, now)
        root_snapshot = plan.versions[plan.event.version_id].snapshot
        root_previous = prior["nodes"].get("root", {"events": {}})
        if not due(root_snapshot, plan.event.event_type,
                   root_previous["events"].get(plan.event.event_type), now, calendar):
            result.update(status="HOLD", state=plan.prior_state or None,
                          evidence={"calculation": {"eventDue": False}, "sources": coverage})
            return result
        active_metrics, warmups, suspension, references = self._active_inputs(plan, prior, calendar)
        if plan.suspension_required != suspension:
            raise ValueError("SUSPENSION_REQUIREMENT_MISMATCH")
        metric_values, metric_evidence = await self._read_metrics(plan, universe, coverage, active_metrics, warmups, references)
        if suspension:
            await self._suspensions(plan, universe, coverage)
        result["evidence"] = {"metrics": metric_evidence, "sources": coverage,
                              "assetCount": len(universe),
                              "investmentStateRevision": plan.investment_state.revision}
        original_nodes = copy.deepcopy(prior["nodes"])

        async def run(version_id, path, root=False):
            snapshot = plan.versions[version_id].snapshot
            values = node_values[version_id]
            previous = original_nodes.get(path, {"versionId": version_id, "events": {}, "configuration": None, "custom": {}})
            event_type = plan.event.event_type
            is_due = due(snapshot, event_type, previous["events"].get(event_type), now, calendar)
            if not is_due:
                cached = previous["configuration"]
                if root:
                    return None, {"eventDue": False}, False
                # The cache must be a valid decision for exactly this fixed child.
                # Expiry is determined by the child's fixed DECISION interval.
                if cached is None or due(snapshot, "DECISION", previous["events"].get("DECISION", cached["asOf"]), now, calendar):
                    raise algorithms.NoDecision("CHILD_RESULT_MISSING_OR_EXPIRED:" + path)
                return cached["weights"], {"cachedAsOf": cached["asOf"], "path": path}, False
            risk_due = event_type == "EXIT_RISK" or due(
                snapshot, "EXIT_RISK", previous["events"].get("EXIT_RISK"), now, calendar)
            custom_state = copy.deepcopy(previous["custom"])
            async def invoke(stage, extra=None):
                output, updated, observed = await self._invoke(plan, version_id, path, stage, values[stage],
                    custom_state.get(stage), universe, state, extra or {})
                custom_state[stage] = updated
                return output, observed
            if snapshot["effective"]["mode"] == "STAGE":
                if "isolated-python-v1" not in declarations[version_id].values():
                    weights, evidence = algorithms.stages(values, event_type, risk_due, universe, metric_values, state)
                else:
                    weights, evidence = await self._stages(declarations[version_id], values, event_type, risk_due,
                        universe, metric_values, state, invoke)
            elif declarations[version_id]["COMPLETE"] == "composite-v1":
                child_results, child_evidence = [], []
                for child in values["COMPLETE"]["children"]:
                    child_id = self._child_id(plan, version_id, child)
                    weights, evidence, _ = await run(child_id, path + "/" + child_id)
                    child_results.append(weights)
                    child_evidence.append(evidence)
                weights, evidence = algorithms.merge(values["COMPLETE"], child_results, state, metric_values)
                evidence["children"] = child_evidence
            elif declarations[version_id]["COMPLETE"] == "isolated-python-v1":
                output, evidence = await invoke("COMPLETE")
                weights = output["weights"]
            else:
                weights, evidence = algorithms.complete(values["COMPLETE"], event_type, universe, metric_values, state)
            algorithms.validate_weights(weights, universe)
            events = dict(previous["events"], **{event_type: now.isoformat()})
            if risk_due and snapshot["effective"]["mode"] == "STAGE":
                events["EXIT_RISK"] = now.isoformat()
            prior["nodes"][path] = {"versionId": version_id, "events": events,
                                     "configuration": {"asOf": now.isoformat(), "weights": weights}, "custom": custom_state}
            return weights, dict(evidence, path=path, versionId=version_id), True

        weights, evidence, executed = await run(plan.event.version_id, "root", True)
        if not executed:
            result.update(status="HOLD", state=plan.prior_state or None,
                          evidence={"calculation": evidence, "sources": coverage})
            return result
        exposure = algorithms.validate_weights(weights, universe)
        prior.update(asOf=now.isoformat(), revision=prior["revision"] + 1)
        current = {code: row["weight"] for code, row in state["holdings"].items()}
        same = all(algorithms.decimal(weights.get(code, "0")) == algorithms.decimal(current.get(code, "0"))
                   for code in set(weights) | set(current))
        result.update(status="HOLD" if same else "VALID",
                      configuration={"weights": weights, "exposure": algorithms.text(exposure),
                                     "cashWeight": algorithms.text(1 - exposure), "allCash": exposure == 0},
                      evidence={"calculation": evidence, "metrics": metric_evidence,
                                "sources": coverage, "assetCount": len(universe),
                                "investmentStateRevision": plan.investment_state.revision}, state=prior)
        return result

    def _versions(self, plan):
        """Validate every fixed closure byte, declaration and effective parameter before execution."""
        declarations, values = {}, {}
        if plan.event.version_id not in plan.versions:
            raise ValueError("ROOT_VERSION_MISSING")
        for version_id, entry in plan.versions.items():
            fixed = entry.snapshot
            if (entry.version_id != version_id or fixed.get("conditionSemantics") != "AND_BEFORE_OR_V1"
                    or plan.event.environment not in fixed.get("environments", []) or fixed.get("assetTypes") != ["STOCK"]):
                raise ValueError("FIXED_VERSION_CAPABILITY_MISMATCH")
            mode = fixed["effective"]["mode"]
            if mode not in ("STAGE", "COMPLETE"):
                raise ValueError("FIXED_MODE_CONTRACT_INVALID")
            references = fixed["effective"]["stages"] if mode == "STAGE" else {"COMPLETE": fixed["effective"]["template"]}
            expected = set(STAGES) if mode == "STAGE" else {"COMPLETE"}
            if set(references) != expected or set(entry.artifacts) != expected or set(fixed["templates"]) != expected or set(fixed["implementations"]) != expected:
                raise ValueError("FIXED_ARTIFACT_SET_MISMATCH")
            declarations[version_id], values[version_id] = {}, {}
            for stage, ref in references.items():
                declaration, inspection = fixed["implementations"][stage], entry.artifacts[stage]
                template = fixed["templates"][stage]
                if declaration.get("validator") == "isolated-python-v1":
                    validate_declaration(declaration, inspection.implementation_code, inspection.version, candidate=True)
                    source = base64.b64decode(inspection.artifact_base64, validate=True)
                    artifact_hash = hashlib.sha256(source).hexdigest()
                    if (not 0 < len(source) <= 131072 or artifact_hash != inspection.expected_digest
                            or declaration["runtimeDependencies"] != [{"name": "python", "version": platform.python_version()}]
                            or any(item["code"] != "market-assets" or item["capability"] != "CURRENT" for item in declaration["dataDependencies"])):
                        raise ValueError("CUSTOM_FIXED_SOURCE_OR_DEPENDENCY_UNAVAILABLE")
                    algorithm = "isolated-python-v1"
                else:
                    checked = inspect_implementation(inspection)
                    if (checked["declarationStatus"] != "PASSED" or checked["artifactStatus"] != "PRESENT"
                            or checked["dependencyStatus"] != "SATISFIED"):
                        raise ValueError("FIXED_ARTIFACT_UNAVAILABLE")
                    bundle = json.loads(base64.b64decode(checked["artifactBase64"]))
                    execution = bundle.get("execution", {})
                    algorithm = ALGORITHMS.get(declaration["implementationCode"])
                    if (checked["declaration"] != declaration or declaration["version"] != "2.1.1"
                            or execution != {"protocolVersion": VERSION, "algorithm": algorithm,
                                "algorithmSource": Path(algorithms.__file__).read_text(), "runtimeSources": runtime_sources()}):
                        raise ValueError("EXECUTION_BUILD_2_1_1_REQUIRED")
                    if stage != "COMPLETE" and algorithm != stage.lower().replace("_", "-") + "-v1":
                        raise ValueError("FIXED_STAGE_ALGORITHM_MISMATCH")
                    artifact_hash = checked["digest"]
                if (declaration["parameters"] != template["parameters"] or artifact_hash != template["implementationDigest"]
                        or ref["templateCode"] != template["templateCode"] or ref["version"] != template["version"]
                        or declaration["stage"] != (None if stage == "COMPLETE" else stage)
                        or declaration["kind"] != ("COMPLETE" if stage == "COMPLETE" else "STAGE")
                        or plan.event.environment not in declaration["environments"]
                        or (plan.event.event_type if stage == "COMPLETE" else ("EXIT_RISK" if stage == "EXIT_RISK" else "DECISION")) not in declaration["events"] or declaration["assetTypes"] != ["STOCK"]):
                    raise ValueError("FIXED_EXECUTION_BINDING_MISMATCH")
                effective = validate_declared_parameters(declaration, ref["values"])
                if effective != ref["values"]:
                    raise ValueError("FIXED_EFFECTIVE_PARAMETERS_MISMATCH")
                declarations[version_id][stage], values[version_id][stage] = algorithm, effective
        return declarations, values

    def _children(self, plan, version_id):
        """A custom parameter named children never acquires composite semantics."""
        fixed = plan.versions[version_id].snapshot
        if fixed.get("implementations", {}).get("COMPLETE", {}).get("validator") != "composite-config-v1":
            return []
        return super()._children(plan, version_id)

    def _active_inputs(self, plan, prior, calendar):
        """Only builtin parameter vocabulary may create metric plans or suspension reads."""
        trusted = plan.model_copy(deep=True)
        for entry in trusted.versions.values():
            fixed = entry.snapshot
            refs = fixed["effective"].get("stages", {"COMPLETE": fixed["effective"].get("template")})
            for stage, ref in refs.items():
                if fixed["implementations"][stage]["validator"] == "isolated-python-v1":
                    ref["values"] = {"include-suspended": True} if stage == "SELECTION" else (
                        {"market-conditions": [], "lookback-days": 1} if stage == "TIMING" else {})
        return super()._active_inputs(trusted, prior, calendar)

    def _validate_custom_state(self, state, declarations):
        """Reject state belonging to builtin stages, another path or an invalid JSON domain."""
        allowed = {stage for stage, algorithm in declarations.items() if algorithm == "isolated-python-v1"}
        if not isinstance(state, dict) or set(state) - allowed or any(not isinstance(value, dict) for value in state.values()):
            raise ValueError("CUSTOM_STATE_IDENTITY_MISMATCH")
        _bounded_json(state)

    async def _invoke(self, plan, version_id, path, stage, parameters, previous, universe, investment, extra):
        """Pass only declared trusted rows and actual readonly state to the same G1 OS boundary."""
        if self.cancel.is_set():
            raise ValueError("CUSTOM_EXECUTION_CANCELLED")
        entry = plan.versions[version_id]
        declaration = entry.snapshot["implementations"][stage]
        rows = {code: {key: asset[key] for key in ("exchangeCode", "currencyCode", "listDate", "delistDate")}
                for code, asset in universe.items()} if declaration["dataDependencies"] else {}
        context = dict(logicalTime=plan.event.logical_time.isoformat(),
                       event=plan.event.event_type if stage == "COMPLETE" else ("EXIT_RISK" if stage == "EXIT_RISK" else "DECISION"),
                       environment=plan.event.environment, sample=False, assets=sorted(universe),
                       investmentState=investment, instanceId=plan.event.instance_id, versionId=version_id,
                       eventId=plan.event.event_id, attemptId=plan.event.attempt_id, path=path, stage=stage, **extra)
        payload = dict(operation="event", declaration=declaration, parameters=parameters, context=context,
                       priorState=copy.deepcopy(previous), sampleRows=rows)
        source = base64.b64decode(entry.artifacts[stage].artifact_base64, validate=True)
        active = asyncio.create_task(asyncio.to_thread(run_candidate, source, payload, self.cancel, profile=EVENT_PROFILE))
        try:
            response = await asyncio.shield(active)
        except asyncio.CancelledError:
            self.cancel.set()
            await asyncio.shield(active)
            raise
        if self.cancel.is_set() or response["status"] != "PASSED":
            raise ValueError("CUSTOM_EXECUTION_" + ("CANCELLED" if self.cancel.is_set() else response["code"]))
        if response["declaration"] != declaration:
            raise ValueError("CUSTOM_DECLARATION_CHANGED")
        value = response["value"]
        _bounded_json(value)
        if (not isinstance(value, dict) or set(value) != {"output", "state", "evidence"}
                or not isinstance(value["state"], dict) or not isinstance(value["evidence"], dict)
                or not isinstance(value["output"], dict)):
            raise ValueError("CUSTOM_RESULT_SHAPE_INVALID")
        output = value["output"]
        if stage in ("SELECTION", "EXIT_RISK"):
            key = "candidates" if stage == "SELECTION" else "exitAssets"
            if (set(output) != ({key} if stage == "SELECTION" else {key, "buyAllowed"})
                    or not isinstance(output[key], list) or any(not isinstance(code, str) or code not in universe for code in output[key])
                    or len(output[key]) != len(set(output[key]))
                    or stage == "EXIT_RISK" and (type(output["buyAllowed"]) is not bool or set(output[key]) - set(investment["holdings"]))):
                raise ValueError("CUSTOM_STAGE_SCOPE_INVALID")
        elif stage == "TIMING":
            if set(output) != {"entryAllowed"} or type(output["entryAllowed"]) is not bool:
                raise ValueError("CUSTOM_TIMING_OUTPUT_INVALID")
        else:
            if set(output) != ({"weights", "cashWeight"} if stage == "COMPLETE" else {"weights"}):
                raise ValueError("CUSTOM_WEIGHTS_OUTPUT_INVALID")
            exposure = algorithms.validate_weights(output["weights"], universe)
            if stage == "COMPLETE" and algorithms.decimal(output["cashWeight"]) != 1 - exposure:
                raise ValueError("CUSTOM_CASH_MISMATCH")
        return output, value["state"], {"implementationDigest": entry.artifacts[stage].expected_digest,
                "environment": environment_identity(EVENT_PROFILE), "usage": response["usage"], "diagnostics": value["evidence"]}

    async def _stages(self, declarations, values, event, risk_due, universe, metrics, state, invoke):
        """Builtin hard limits keep their original meaning; custom contracts do not invent parameter names."""
        custom = lambda stage: declarations[stage] == "isolated-python-v1"
        selection, timing, position, risk = (values[key] for key in STAGES)
        current = {code: row["weight"] for code, row in state["holdings"].items()}
        observed, exited, buy = {}, set(), True
        if risk_due:
            if custom("EXIT_RISK"):
                output, observed["EXIT_RISK"] = await invoke("EXIT_RISK")
                exited, buy = set(output["exitAssets"]), output["buyAllowed"]
            else:
                exited = algorithms.exit_targets(risk, state, metrics)
        evidence = {"EXIT_RISK": {"due": risk_due, "exited": sorted(exited), "buyAllowed": buy}, "custom": observed}
        if event == "EXIT_RISK":
            weights = {code: weight for code, weight in current.items() if code not in exited}
        elif not custom("POSITION") and algorithms.decimal(position["target-exposure"]) == 0:
            weights = {}
            evidence["POSITION"] = {"explicitZeroExposure": True}
        else:
            if custom("SELECTION"):
                output, observed["SELECTION"] = await invoke("SELECTION", {"exited": sorted(exited)})
                candidates = [code for code in output["candidates"] if code not in exited]
            else:
                # Reuse the unchanged eligibility/ranking algorithm with neutral timing/position/risk.
                probe = copy.deepcopy(values)
                probe["EXIT_RISK"] = {"min-exposure": "0", "max-exposure": "1", "min-cash-weight": "0", "max-targets": 10000, "max-target-weight": "1"}
                probe["TIMING"] = {"market-conditions": [], "target-conditions": [], "lookback-days": 1}
                probe["POSITION"] = {"target-exposure": "1", "allocation-method": "EQUAL", "fixed-weights": [], "rebalance-deviation": "0"}
                eligible = {code: asset for code, asset in universe.items() if code not in exited}
                if eligible:
                    try:
                        _, original = algorithms.stages(probe, "DECISION", False, eligible, metrics, {**state, "holdings": {}})
                        candidates = original["SELECTION"]["candidates"]
                    except algorithms.NoDecision as missing:
                        if str(missing) != "NO_ENTRY_SIGNAL":
                            raise
                        candidates = []
                else:
                    candidates = []
            evidence["SELECTION"] = {"candidates": candidates}
            if custom("TIMING"):
                output, observed["TIMING"] = await invoke("TIMING", {"candidates": candidates, "exited": sorted(exited)})
                allowed = candidates if output["entryAllowed"] and buy else []
            else:
                allowed = [code for code in candidates if buy
                           and algorithms.certain(algorithms.condition(timing["market-conditions"], timing.get("market-reference", {}).get("target-code", code), metrics))
                           and algorithms.certain(algorithms.condition(timing["target-conditions"], code, metrics))]
            evidence["TIMING"] = {"entryAllowed": allowed}
            retained = {code: weight for code, weight in current.items() if code not in exited and code not in allowed}
            if custom("POSITION"):
                output, observed["POSITION"] = await invoke("POSITION", {"candidates": candidates, "entryAllowed": allowed, "exited": sorted(exited), "buyAllowed": buy})
                weights = {**retained, **output["weights"]}
                if any(code in exited and algorithms.decimal(weight) > 0 or algorithms.decimal(weight) > algorithms.decimal(current.get(code, "0")) and code not in allowed for code, weight in weights.items()):
                    raise ValueError("CUSTOM_POSITION_ENTRY_EXIT_CONFLICT")
            else:
                if algorithms.decimal(position["target-exposure"]) == 0:
                    weights = {}
                else:
                    remaining = algorithms.decimal(position["target-exposure"]) - sum((algorithms.decimal(w) for w in retained.values()), algorithms.Decimal(0))
                    if remaining < 0:
                        raise algorithms.NoDecision("RETAINED_EXPOSURE_CONFLICT")
                    weights = dict(retained)
                    if allowed:
                        weights.update(algorithms.allocate(allowed, algorithms.text(remaining), position["allocation-method"], metrics, position.get("basis-metric"), position["fixed-weights"]))
                    elif not retained and not exited:
                        raise algorithms.NoDecision("NO_ENTRY_SIGNAL")
                deviation = algorithms.decimal(position["rebalance-deviation"])
                if not exited and deviation > 0 and all(abs(algorithms.decimal(weights.get(code, "0")) - algorithms.decimal(current.get(code, "0"))) < deviation for code in set(weights) | set(current)):
                    weights = current
            evidence["POSITION"] = {"weights": weights}
        algorithms.validate_weights(weights, universe)
        if not custom("EXIT_RISK"):
            algorithms.stage_constraints(weights, risk)
        return weights, evidence
