"""S-05 trusted lifecycle, bounded data acquisition and isolated child state."""

import copy
import hashlib
import json
from datetime import date, datetime, timedelta
from pathlib import Path

from app.schemas.strategy_runner import StrategyRunnerPlan
from app.service import strategy_algorithms as algorithms
from app.service.analytics.expression_evaluator import digest, number
from app.service.analytics.metric_analysis_service import MetricAnalysisService
from app.service.strategy_implementation import inspect_implementation
from app.service.strategy_parameters import validate_declared_parameters
from app.utils.datetime_utils import validate_calendar

VERSION = "strategy-runner-v1"
STAGES = ("SELECTION", "TIMING", "POSITION", "EXIT_RISK")
ALGORITHMS = {"builtin-" + name: name + "-v1" for name in (
    "selection", "timing", "position", "exit-risk", "complete", "composite")}


def runtime_sources():
    """Retained build identities also pin the shared reader/evaluator and lifecycle."""
    root = Path(__file__).resolve().parent
    return {name: hashlib.sha256((root / relative).read_bytes()).hexdigest() for name, relative in {
        "runner": "strategy_runner.py", "evaluator": "analytics/expression_evaluator.py",
        "reader": "analytics/metric_analysis_service.py", "parameters": "strategy_parameters.py",
        "calendar": "../utils/datetime_utils.py", "schema": "../schemas/strategy_runner.py",
        "metricSchema": "../schemas/analytics/metric_analysis.py",
    }.items()}


def inspect_execution(inspection):
    """Compare retained code with the deployed trusted algorithm, never exec it."""
    result = inspect_implementation(inspection)
    if (result["declarationStatus"] != "PASSED" or result["artifactStatus"] != "PRESENT"
            or result["dependencyStatus"] != "SATISFIED"):
        raise ValueError("FIXED_ARTIFACT_UNAVAILABLE")
    import base64

    bundle = json.loads(base64.b64decode(result["artifactBase64"]))
    execution = bundle.get("execution")
    declaration = result["declaration"]
    if (not isinstance(execution, dict)
            or set(execution) != {"protocolVersion", "algorithm", "algorithmSource", "runtimeSources"}
            or execution["protocolVersion"] != VERSION
            or execution["algorithm"] != ALGORITHMS.get(declaration["implementationCode"])
            or execution["algorithmSource"] != Path(algorithms.__file__).read_text(encoding="utf-8")
            or execution["runtimeSources"] != runtime_sources()
            or declaration["version"] != "2.0.0"):
        raise ValueError("EXECUTION_NOT_SUPPORTED_FOR_FIXED_ARTIFACT")
    return declaration, result["digest"], execution["algorithm"]


def _datetime(value):
    result = datetime.fromisoformat(value)
    if result.tzinfo is not None:
        raise ValueError("STATE_CLOCK_INVALID")
    return result


def due(snapshot, event_type, previous, now, calendar):
    """Fixed trading-day interval; manual calls receive the same due calculation."""
    schedule = snapshot["effective"]["events"].get(event_type)
    if schedule is None:
        return False
    if (set(schedule) != {"unit", "interval"} or schedule["unit"] != "TRADING_DAY"
            or type(schedule["interval"]) is not int or not 1 <= schedule["interval"] <= 5000):
        raise ValueError("FIXED_EVENT_SCHEDULE_INVALID")
    if previous is None:
        return True
    last = _datetime(previous)
    if last > now:
        raise ValueError("FUTURE_STRATEGY_STATE")
    return sum(last.date() < day <= now.date() for day in calendar) >= schedule["interval"]


def validate_investment(plan, universe):
    """Actual read-only state must belong to this execution object and revision."""
    event, state = plan.event, plan.investment_state
    if (state.execution_object_id != event.execution_object_id
            or state.revision != event.state_revision or state.as_of.tzinfo is not None
            or state.as_of > event.logical_time or number(state.net_value) <= 0):
        raise ValueError("INVESTMENT_STATE_IDENTITY_OR_CLOCK_MISMATCH")
    raw = state.model_dump(by_alias=True, mode="json")
    total = algorithms.validate_weights({code: row["weight"] for code, row in raw["holdings"].items()}, universe)
    if algorithms.decimal(raw["cashWeight"]) != 1 - total:
        raise ValueError("INVESTMENT_STATE_CASH_MISMATCH")
    if event.environment == "INDEPENDENT_PORTFOLIO":
        if state.available_amount is not None or any(
                holding.quantity is not None or holding.cost is not None for holding in state.holdings.values()):
            raise ValueError("THEORETICAL_STATE_HAS_FABRICATED_CASH_CAPABILITY")
    elif (state.available_amount is None or algorithms.decimal(state.available_amount) < 0
          or any(holding.quantity is None or holding.cost is None
                 or algorithms.decimal(holding.quantity) <= 0 or algorithms.decimal(holding.cost) < 0
                 for holding in state.holdings.values())):
        raise ValueError("FUNDED_STATE_CAPABILITY_MISSING")
    return raw


class StrategyRunner:
    """One stateless service for both modes; returned state is committed by Java later."""

    def __init__(self, metric_service=None, suspension_provider=None):
        self.metrics = metric_service or MetricAnalysisService()
        self.suspension_provider = suspension_provider

    async def evaluate(self, plan: StrategyRunnerPlan):
        """Never return a configuration or advanced state after a failed lifecycle."""
        base = dict(schemaVersion=1, calculationVersion=VERSION, executionId=plan.execution_id,
                    planHash=plan.plan_hash, eventId=plan.event.event_id,
                    versionId=plan.event.version_id, logicalTime=plan.event.logical_time.isoformat(),
                    status="FAILED", configuration=None, evidence={}, state=None, diagnostics=[])
        try:
            with algorithms.localcontext() as context:
                context.prec = 256
                return await self._evaluate(plan, base)
        except algorithms.NoDecision as unavailable:
            base.update(status="NO_DECISION", configuration=None, state=None,
                        diagnostics=[{"code": str(unavailable), "path": "calculation"}])
        except (ValueError, KeyError, TypeError, ArithmeticError) as invalid:
            base.update(status="FAILED", configuration=None, state=None,
                        diagnostics=[{"code": "RUNNER_INPUT_OR_RESULT_INVALID",
                                      "path": "plan", "message": str(invalid)[:200]}])
        return base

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
            if (set(node) != {"versionId", "events", "configuration"}
                    or node["versionId"] != paths[path] or not isinstance(node["events"], dict)
                    or set(node["events"]) - {"DECISION", "EXIT_RISK"}):
                raise ValueError("CHILD_STATE_IDENTITY_MISMATCH")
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

        def run(version_id, path, root=False):
            snapshot = plan.versions[version_id].snapshot
            values = node_values[version_id]
            previous = original_nodes.get(path, {"versionId": version_id, "events": {}, "configuration": None})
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
            if snapshot["effective"]["mode"] == "STAGE":
                weights, evidence = algorithms.stages(values, event_type, risk_due, universe, metric_values, state)
            elif declarations[version_id]["COMPLETE"] == "composite-v1":
                child_results, child_evidence = [], []
                for child in values["COMPLETE"]["children"]:
                    child_id = self._child_id(plan, version_id, child)
                    weights, evidence, _ = run(child_id, path + "/" + child_id)
                    child_results.append(weights)
                    child_evidence.append(evidence)
                weights, evidence = algorithms.merge(values["COMPLETE"], child_results, state, metric_values)
                evidence["children"] = child_evidence
            else:
                weights, evidence = algorithms.complete(values["COMPLETE"], event_type, universe, metric_values, state)
            algorithms.validate_weights(weights, universe)
            events = dict(previous["events"], **{event_type: now.isoformat()})
            if risk_due and snapshot["effective"]["mode"] == "STAGE":
                events["EXIT_RISK"] = now.isoformat()
            prior["nodes"][path] = {"versionId": version_id, "events": events,
                                     "configuration": {"asOf": now.isoformat(), "weights": weights}}
            return weights, dict(evidence, path=path, versionId=version_id), True

        weights, evidence, executed = run(plan.event.version_id, "root", True)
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

    def _coverage(self, plan, assets):
        now = plan.event.logical_time
        result = {}
        for item in plan.coverage:
            if (item.source in result or item.start > item.through or item.watermark.tzinfo is not None
                    or not item.start <= now.date() <= item.through or item.watermark < now):
                raise ValueError("SOURCE_COVERAGE_OR_WATERMARK_INVALID:" + item.source)
            result[item.source] = item.model_dump(by_alias=True, mode="json")
        item = result.get("MASTERDATA:MARKET_ASSET_STOCK")
        if (item is None or item["definitionHash"] != digest(assets)
                or item["revisionPolicy"] != "IMMUTABLE"):
            raise ValueError("HISTORICAL_ASSET_UNIVERSE_UNPROVEN")
        if plan.reference_assets:
            item = result.get("MASTERDATA:MARKET_ASSET_INDEX")
            indices = [asset.model_dump(by_alias=True, mode="json") for asset in plan.reference_assets]
            if (item is None or item["definitionHash"] != digest(indices)
                    or item["revisionPolicy"] != "IMMUTABLE"
                    or len({row["assetCode"] for row in indices}) != len(indices)
                    or any(row["launchDate"] > now.date().isoformat()
                           or row["endDate"] and now.date().isoformat() >= row["endDate"] for row in indices)):
                raise ValueError("INDEX_REFERENCE_IDENTITY_OR_COVERAGE_UNPROVEN")
        return result

    def _versions(self, plan):
        declarations, values = {}, {}
        if plan.event.version_id not in plan.versions:
            raise ValueError("ROOT_VERSION_MISSING")
        for version_id, entry in plan.versions.items():
            fixed = entry.snapshot
            if (entry.version_id != version_id or fixed.get("conditionSemantics") != "AND_BEFORE_OR_V1"
                    or plan.event.environment not in fixed.get("environments", [])
                    or fixed.get("assetTypes") != ["STOCK"]):
                raise ValueError("FIXED_VERSION_CAPABILITY_MISMATCH:" + version_id)
            references = fixed["effective"]["stages"] if fixed["effective"]["mode"] == "STAGE" else {
                "COMPLETE": fixed["effective"]["template"]}
            if set(references) != (set(STAGES) if fixed["effective"]["mode"] == "STAGE" else {"COMPLETE"}):
                raise ValueError("FIXED_MODE_CONTRACT_INVALID")
            if set(entry.artifacts) != set(references) or set(fixed["templates"]) != set(references):
                raise ValueError("FIXED_ARTIFACT_SET_MISMATCH")
            declarations[version_id], values[version_id] = {}, {}
            for stage, ref in references.items():
                declaration, artifact_hash, algorithm = inspect_execution(entry.artifacts[stage])
                template = fixed["templates"][stage]
                expected = stage.lower().replace("_", "-") + "-v1"
                if (declaration != fixed["implementations"][stage]
                        or artifact_hash != template["implementationDigest"]
                        or ref["templateCode"] != template["templateCode"] or ref["version"] != template["version"]
                        or declaration["parameters"] != template["parameters"]
                        or stage != "COMPLETE" and algorithm != expected):
                    raise ValueError("FIXED_EXECUTION_BINDING_MISMATCH")
                effective = validate_declared_parameters(declaration, ref["values"])
                if effective != ref["values"]:
                    raise ValueError("FIXED_EFFECTIVE_PARAMETERS_MISMATCH")
                declarations[version_id][stage] = algorithm
                values[version_id][stage] = effective
        return declarations, values

    def _children(self, plan, version_id):
        return plan.versions[version_id].snapshot["effective"].get("template", {}).get("values", {}).get("children", [])

    def _child_id(self, plan, parent_id, child):
        matches = [entry["id"] for entry in plan.versions[parent_id].snapshot["closure"]
                   if entry["strategyCode"] == child["strategy-code"] and entry["version"] == child["version"]
                   and entry["direct"]]
        if len(matches) != 1 or matches[0] not in plan.versions:
            raise ValueError("FIXED_CHILD_CLOSURE_MISMATCH")
        return matches[0]

    def _validate_cached(self, cached, universe, now):
        if cached is not None:
            if set(cached) != {"asOf", "weights"} or _datetime(cached["asOf"]) > now:
                raise ValueError("CACHED_CONFIGURATION_INVALID")
            algorithms.validate_weights(cached["weights"], universe)

    def _active_inputs(self, plan, prior, calendar):
        """Only due nodes/stages may require market inputs; risk skips selection."""
        expected, warmups, suspension, references = {}, {}, False, {}

        def codes_in(node):
            codes = set()
            if isinstance(node, dict):
                for key, value in node.items():
                    if key in {"metric-code", "basis-metric"}:
                        codes.add(value)
                    else:
                        codes.update(codes_in(value))
            elif isinstance(node, list):
                for item in node:
                    codes.update(codes_in(item))
            return codes

        def visit(version_id, path):
            nonlocal suspension
            fixed = plan.versions[version_id].snapshot
            previous = prior["nodes"].get(path, {"events": {}})
            event_type, now = plan.event.event_type, plan.event.logical_time
            if not due(fixed, event_type, previous["events"].get(event_type), now, calendar):
                return
            if fixed["effective"]["mode"] == "STAGE":
                stages = fixed["effective"]["stages"]
                required = ["EXIT_RISK"] if event_type == "EXIT_RISK" else ["SELECTION", "TIMING", "POSITION"]
                if event_type == "DECISION":
                    suspension |= not stages["SELECTION"]["values"]["include-suspended"]
                    if due(fixed, "EXIT_RISK", previous["events"].get("EXIT_RISK"), now, calendar):
                        required.append("EXIT_RISK")
                    timing = stages["TIMING"]["values"]
                    if timing["market-conditions"]:
                        reference = timing.get("market-reference")
                        if reference is None:
                            raise ValueError("MARKET_CONDITION_REFERENCE_REQUIRED")
                        if reference["target-type"] == "STOCK" and reference["target-code"] not in {
                                asset.asset_code for asset in plan.assets if asset.list_date <= now.date()
                                and (asset.delist_date is None or now.date() < asset.delist_date)}:
                            raise ValueError("FIXED_STOCK_REFERENCE_MISSING")
                        for condition in timing["market-conditions"]:
                            code = condition["metric-code"]
                            if fixed["metrics"][code]["definition"]["targetType"] != reference["target-type"]:
                                raise ValueError("MARKET_REFERENCE_METRIC_ASSET_MISMATCH")
                            if reference["target-type"] == "INDEX":
                                if reference["target-code"] not in {asset.asset_code for asset in plan.reference_assets}:
                                    raise ValueError("FIXED_INDEX_REFERENCE_MISSING")
                                references.setdefault(code, set()).add(reference["target-code"])
                    for code in codes_in(timing):
                        warmups[code] = max(warmups.get(code, 1), timing["lookback-days"])
                codes = set().union(*(codes_in(stages[stage]["values"]) for stage in required))
            else:
                codes = codes_in(fixed["effective"]["template"]["values"])
            for code in codes:
                metric = fixed["metrics"].get(code)
                if metric is None or code in expected and expected[code] != metric:
                    raise ValueError("FIXED_METRIC_DEPENDENCY_MISSING_OR_CONFLICTING:" + code)
                expected[code] = metric
            for child in self._children(plan, version_id):
                child_id = self._child_id(plan, version_id, child)
                visit(child_id, path + "/" + child_id)

        visit(plan.event.version_id, "root")
        for code, metric in expected.items():
            if metric["definition"]["targetType"] == "INDEX" and code not in references:
                raise ValueError("INDEX_METRIC_REQUIRES_FIXED_MARKET_REFERENCE")
        return expected, warmups, suspension, references

    async def _read_metrics(self, plan, universe, coverage, expected, warmups, references):
        values, evidence, seen = {}, [], set()
        if not expected and plan.metric_plans:
            raise ValueError("UNEXPECTED_METRIC_PLAN")
        for query in plan.metric_plans:
            if (query.effective_as_of_time != plan.event.logical_time
                    or query.execution_id != plan.execution_id or query.detail_level != "SUMMARY"
                    or query.calendar != plan.calendar
                    or not 0 < len(query.target_codes) <= 200):
                raise ValueError("METRIC_BATCH_CLOCK_OR_SIZE_MISMATCH")
            requested = {metric.metric_code for binding in query.bindings for metric in binding.metrics}
            expressions = []
            for code in sorted(requested):
                expression = {"id": "metric-" + code, "metricCode": code, "aggregation": {"method": "NONE"}}
                if warmups.get(code, 1) > 1:
                    if expected[code]["capabilities"].get("defaultPeriod") != {"unit": "TRADE_DAY", "basis": "CALENDAR"}:
                        raise ValueError("TIMING_LOOKBACK_REQUIRES_DAILY_CALENDAR_INPUT")
                    expression.update(displayLength=warmups[code], samplePeriod=expected[code]["capabilities"]["defaultPeriod"])
                expressions.append(expression)
            if query.condition_groups or query.expressions != expressions:
                raise ValueError("FIXED_SCALAR_EXPRESSION_MISMATCH")
            for binding in query.bindings:
                source = coverage.get("DATASET:" + binding.dataset_code)
                if source is None or source["start"] > binding.read_range.start_inclusive.isoformat():
                    raise ValueError("METRIC_WARMUP_OR_COVERAGE_MISSING:" + binding.dataset_code)
                if (binding.read_range.end_exclusive != plan.event.logical_time.date() + timedelta(days=1)
                        or binding.read_range.available_before is not None or binding.read_range.fallback_ranges):
                    raise ValueError("METRIC_VISIBLE_READ_RANGE_MISMATCH")
                for metric in binding.metrics:
                    original = expected.get(metric.metric_code)
                    if original is None or source["definitionHash"] != digest(original["binding"]):
                        raise ValueError("FIXED_SOURCE_COVERAGE_MISMATCH:" + metric.metric_code)
                    frozen = original["binding"]
                    if (frozen["datasetCode"] in {"DS_STOCK_ADJ_FACTOR", "DS_STOCK_BALANCE_SHEET",
                                                 "DS_STOCK_INCOME", "DS_STOCK_CASHFLOW"}
                            or "report_type" in frozen["fields"]):
                        raise ValueError("SOURCE_REQUIRES_UNSUPPORTED_TYPED_ADAPTER:" + frozen["datasetCode"])
                    field = original["definition"]["fieldCode"]
                    temporal = dict(original["temporal"])
                    if source["revisionPolicy"] == "VISIBLE_REVISIONS" and (
                            not temporal.get("versionColumn")
                            or temporal["availableTimeColumn"] == temporal["periodColumn"]):
                        raise ValueError("REVISION_VISIBILITY_METADATA_REQUIRED:" + frozen["datasetCode"])
                    # BD-14..17 are explicitly same-day ann_date visibility. A's
                    # general date-only default stays unchanged for existing callers.
                    if temporal["financial"]:
                        if temporal["availableTimeColumn"] != frozen["fields"].get("ann_date"):
                            raise ValueError("FINANCIAL_ANN_DATE_BINDING_REQUIRED")
                        temporal["availableDateOnly"] = False
                    if (binding.schema_name != frozen["schemaName"] or binding.table_name != frozen["tableName"]
                            or binding.storage_type != frozen["storageType"] or binding.data_time_column != frozen["dataTimeColumn"]
                            or binding.data_source_code != frozen["dataSourceCode"]
                            or binding.target_code_column != frozen["targetCodeColumn"]
                            or binding.temporal.model_dump(by_alias=True, exclude_none=True) != temporal
                            or metric.physical_column != frozen["fields"][field]
                            or metric.capabilities.model_dump(by_alias=True, exclude_none=True, exclude_unset=True) != original["capabilities"]
                            or metric.output_unit != original["capabilities"]["outputUnit"]):
                        raise ValueError("FROZEN_METRIC_PLAN_MISMATCH:" + metric.metric_code)
                    if query.target_type != original["definition"]["targetType"]:
                        raise ValueError("METRIC_TARGET_TYPE_MISMATCH")
            response = await self.metrics.evaluate(query)
            targets = response.get("targets", [])
            if (response.get("planHash") != query.plan_hash or response.get("executionId") != query.execution_id
                    or response.get("complete") is not True or response.get("truncated") is not False
                    or [row.get("targetCode") for row in targets] != query.target_codes):
                raise ValueError("METRIC_RESPONSE_INCOMPLETE")
            for row in targets:
                code = row["targetCode"]
                for metric in requested:
                    if (code, metric) in seen:
                        raise ValueError("DUPLICATE_METRIC_BATCH")
                    seen.add((code, metric))
                    value = row["expressionValues"].get("metric-" + metric)
                    if value is None:
                        raise ValueError("METRIC_EXPRESSION_RESPONSE_MISSING")
                    points = value.get("displayPoints", [value])
                    ready = (len(points) == warmups.get(metric, 1) and all(
                        point.get("status") == "VALID" and point.get("inputComplete") is not False for point in points))
                    values.setdefault(code, {})[metric] = value["value"] if ready else None
                evidence.append({"targetCode": code, "inputFingerprint": row["inputFingerprint"],
                                 "planHash": query.plan_hash, "expressions": row["expressionValues"]})
        # First execution versions support stock metrics on the complete universe.
        # A referenced index needs its own fixed reference identity (not a stock code).
        required = {(code, metric) for metric in expected for code in (
            references.get(metric, set()) if expected[metric]["definition"]["targetType"] == "INDEX" else universe)}
        if seen != required:
            raise ValueError("METRIC_BATCH_SET_INCOMPLETE_OR_FOREIGN")
        return values, evidence

    async def _suspensions(self, plan, universe, coverage):
        if "TUSHARE:suspend_d" not in coverage:
            raise ValueError("SUSPENSION_COVERAGE_MISSING")
        if self.suspension_provider is None:
            from app.core.providers import ts_provider
            provider = ts_provider
        else:
            provider = self.suspension_provider
        codes = sorted(universe)
        for offset in range(0, len(codes), 200):
            batch = codes[offset:offset + 200]
            frame = await provider.suspend_d(ts_code=",".join(batch),
                                            trade_date=plan.event.logical_time.strftime("%Y%m%d"))
            if not {"ts_code", "trade_date", "suspend_type"}.issubset(frame.columns):
                raise ValueError("SUSPENSION_SCHEMA_INCOMPLETE")
            from app.service.portfolio_valuation import clean_records
            rows = clean_records(frame)
            if len(rows) >= 5000:
                raise ValueError("SUSPENSION_RESPONSE_TRUNCATED")
            for code in batch:
                universe[code]["suspended"] = False
            identities = set()
            for row in rows:
                code = row.get("ts_code")
                if (code not in batch or str(row.get("trade_date")).replace("-", "")[:8]
                        != plan.event.logical_time.strftime("%Y%m%d") or row.get("suspend_type") not in {"S", "R"}):
                    raise ValueError("SUSPENSION_ROW_IDENTITY_INVALID")
                key = (code, row["suspend_type"], str(row.get("suspend_timing", "")))
                if key in identities:
                    raise ValueError("SUSPENSION_DUPLICATE_ROW")
                identities.add(key)
                if row["suspend_type"] == "S":
                    universe[code]["suspended"] = True
