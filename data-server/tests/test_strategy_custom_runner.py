"""G3 real OS execution, fixed build and per-event state tests."""
import ast
import base64
import hashlib
import json
import os
import threading
import unittest
from unittest.mock import patch
from fastapi import FastAPI
from fastapi.testclient import TestClient
from app.api.v1.strategy_runner_api import router
from app.service.strategy_candidate import development_resource
from app.service.strategy_custom_runner import StrategyCustomRunner, uses_current_build
from app.service.strategy_implementation import CATALOG
from app.service.strategy_parameters import validate_declared_parameters
from app.service.strategy_runner import StrategyRunner
from tests.test_strategy_runner import plan, model, fixed

OUTPUTS = {'SELECTION': '{"candidates": ["000001.SZ"]}', 'TIMING': '{"entryAllowed": True}',
           'POSITION': '{"weights": {"000001.SZ": "0.4"}}', 'EXIT_RISK': '{"exitAssets": [], "buyAllowed": True}',
           'COMPLETE': '{"weights": {"000001.SZ": "0.4"}, "cashWeight": "0.6"}'}


def current(entry):
    """Select explicit new templates; old publications are never upgraded in production."""
    for stage, artifact in entry['artifacts'].items():
        raw = CATALOG[(artifact['implementationCode'], '2.1.1')].read_bytes()
        template = entry['snapshot']['templates'][stage]
        template.update(version='2.1.1', implementationDigest=hashlib.sha256(raw).hexdigest())
        entry['snapshot']['implementations'][stage] = json.loads(raw)['declaration']
        ref = entry['snapshot']['effective']['stages'][stage] if stage != 'COMPLETE' else entry['snapshot']['effective']['template']
        ref['version'] = '2.1.1'
        artifact.update(version='2.1.1', artifactBase64=base64.b64encode(raw).decode(), expectedDigest=template['implementationDigest'])
    return entry


def custom(entry, stage='COMPLETE', hook='', output=None, source_change=None):
    """Model the literal bytes and declaration frozen by S publication, with no host execution."""
    text = development_resource(stage).decode()
    begin, end = text.index('def on_event('), text.index('def finish(')
    text = text[:begin] + ('def on_event(context, parameters, state, sdk):\n    state["events"] += 1\n' + hook + '\n'
        '    return {"output": ' + (output or OUTPUTS[stage]) + ', "state": state, "evidence": {"events": state["events"]}}\n\n') + text[end:]
    if source_change:
        text = source_change(text)
    declaration = ast.literal_eval(ast.parse(text).body[1].value)
    raw = text.encode()
    template = entry['snapshot']['templates'][stage]
    template.update(templateCode='template-custom-' + stage.lower().replace('_', '-'), version='1.0.0',
                    parameters=declaration['parameters'], implementationDigest=hashlib.sha256(raw).hexdigest())
    entry['snapshot']['implementations'][stage] = declaration
    ref = dict(templateCode=template['templateCode'], version='1.0.0', values=validate_declared_parameters(declaration, {}))
    if stage == 'COMPLETE':
        entry['snapshot']['effective']['template'] = ref
    else:
        entry['snapshot']['effective']['stages'][stage] = ref
    entry['artifacts'][stage] = dict(schemaVersion=1, implementationCode=declaration['implementationCode'], version='1.0.0',
        artifactBase64=base64.b64encode(raw).decode(), expectedDigest=template['implementationDigest'])
    return entry


def custom_plan(stage='COMPLETE', **kwargs):
    p = plan('COMPLETE' if stage == 'COMPLETE' else 'STAGE', {} if stage == 'COMPLETE' else {'SELECTION': {'include-suspended': True}})
    custom(current(p['versions']['ROOT']), stage, **kwargs)
    return p


class StrategyCustomRunnerTest(unittest.IsolatedAsyncioTestCase):
    async def test_complete_and_each_partial_stage(self):
        for stage in OUTPUTS:
            with self.subTest(stage=stage):
                result = await StrategyCustomRunner().evaluate(model(custom_plan(stage)))
                self.assertIn(result['status'], ('VALID', 'HOLD'), result)
                self.assertEqual(result['state']['nodes']['root']['custom'], {stage: {'events': 1}})
                self.assertNotIn('sourceBase64', str(result))

    async def test_sdk_real_master_scope_future_and_read_limit(self):
        hook = '    assert not context["sample"]\n    assert sdk.read("000001.SZ", "exchangeCode", context["logicalTime"]) == "SZSE"'
        result = await StrategyCustomRunner().evaluate(model(custom_plan(hook=hook)))
        self.assertEqual(result['status'], 'VALID', result)
        for hook in ('    sdk.read("000001.SZ", "close", context["logicalTime"])',
                     '    sdk.read("000001.SZ", "exchangeCode", "2099-01-01")',
                     '    sdk.read("999999.SZ", "exchangeCode", context["logicalTime"])',
                     '    for _ in range(65): sdk.read("000001.SZ", "exchangeCode", context["logicalTime"])'):
            result = await StrategyCustomRunner().evaluate(model(custom_plan(hook=hook)))
            self.assertEqual(result['status'], 'FAILED', result)
            self.assertIsNone(result['state'])

    async def test_state_persistence_and_instance_isolation(self):
        p = custom_plan()
        p['event'].update(logicalTime='2026-12-23T18:00:00', actualTime='2026-12-23T18:01:00')
        p['investmentState']['asOf'] = p['event']['logicalTime']
        p['calendar']['rows'] = p['calendar']['rows'][:-1]
        first = await StrategyCustomRunner().evaluate(model(p))
        self.assertEqual(first['status'], 'VALID', first)
        p['priorState'] = first['state']
        p['event'].update(logicalTime='2026-12-24T18:00:00', actualTime='2026-12-24T18:01:00')
        p['investmentState']['asOf'] = p['event']['logicalTime']
        p['calendar'] = plan()['calendar']
        second = await StrategyCustomRunner().evaluate(model(p))
        self.assertEqual(second['state']['nodes']['root']['custom']['COMPLETE']['events'], 2, second)
        p['event']['instanceId'] = 'OTHER'
        self.assertEqual((await StrategyCustomRunner().evaluate(model(p)))['status'], 'FAILED')
        p['priorState'] = {}
        independent = await StrategyCustomRunner().evaluate(model(p))
        self.assertEqual(independent['state']['nodes']['root']['custom']['COMPLETE']['events'], 1)

    async def test_composite_budget_and_child_state(self):
        child = custom(current(fixed(identity='CHILD')))
        root = current(fixed(values={'children': [{'strategy-code': 'child', 'version': '1.0.0', 'budget-weight': '0.5'}]}))
        root['snapshot']['closure'] = [{'id': 'CHILD', 'strategyCode': 'child', 'version': '1.0.0', 'direct': True}]
        p = plan()
        p['versions'] = {'ROOT': root, 'CHILD': child}
        result = await StrategyCustomRunner().evaluate(model(p))
        self.assertEqual(result['configuration']['weights'], {'000001.SZ': '0.200000000000000000'}, result)
        self.assertEqual(result['state']['nodes']['root/CHILD']['custom']['COMPLETE']['events'], 1)
        self.assertEqual(result['state']['nodes']['root']['custom'], {})

    async def test_risk_precedence_and_no_entry_preserves_actual(self):
        p = custom_plan('EXIT_RISK', output='{"exitAssets": ["000001.SZ"], "buyAllowed": False}')
        p['investmentState'].update(cashWeight='0.6', holdings={'000001.SZ': {'weight': '0.4', 'holdingDays': 1}})
        result = await StrategyCustomRunner().evaluate(model(p))
        self.assertEqual(result['configuration']['weights'], {}, result)
        p['event']['eventType'] = 'EXIT_RISK'
        self.assertTrue((await StrategyCustomRunner().evaluate(model(p)))['configuration']['allCash'])
        p = custom_plan('TIMING', output='{"entryAllowed": False}')
        p['investmentState'].update(cashWeight='0.6', holdings={'000001.SZ': {'weight': '0.4', 'holdingDays': 1}})
        result = await StrategyCustomRunner().evaluate(model(p))
        self.assertEqual(result['status'], 'HOLD', result)
        self.assertEqual(result['configuration']['weights'], {'000001.SZ': '0.4'})

    async def test_builtin_hard_constraint_and_invalid_custom_outputs(self):
        p = custom_plan('POSITION', output='{"weights": {"000001.SZ": "0.9"}}')
        p['versions']['ROOT']['snapshot']['effective']['stages']['EXIT_RISK']['values']['max-target-weight'] = '0.5'
        self.assertEqual((await StrategyCustomRunner().evaluate(model(p)))['status'], 'NO_DECISION')
        for output in ('{"weights": {"999999.SZ": "0.2"}, "cashWeight": "0.8"}',
                       '{"weights": {"000001.SZ": "NaN"}, "cashWeight": "0"}',
                       '{"weights": {"000001.SZ": "-0.2"}, "cashWeight": "1.2"}',
                       '{"weights": {"000001.SZ": "0.2"}, "cashWeight": "0.7"}',
                       '{"weights": {"000001.SZ": 0.2}, "cashWeight": "0.8"}'):
            result = await StrategyCustomRunner().evaluate(model(custom_plan(output=output)))
            self.assertEqual(result['status'], 'FAILED', result)
            self.assertIsNone(result['state'])
            self.assertIsNone(result['configuration'])

    async def test_fixed_identity_declaration_and_missing_coverage(self):
        p = custom_plan()
        p['versions']['ROOT']['artifacts']['COMPLETE']['expectedDigest'] = '0' * 64
        self.assertEqual((await StrategyCustomRunner().evaluate(model(p)))['status'], 'FAILED')
        p = custom_plan(source_change=lambda s: s.replace('state["events"] += 1', 'STRATEGY_DECLARATION["name"] = "changed"\n    state["events"] += 1'))
        self.assertEqual((await StrategyCustomRunner().evaluate(model(p)))['status'], 'FAILED')
        p = custom_plan()
        p['coverage'][0]['through'] = '2026-12-23'
        self.assertEqual((await StrategyCustomRunner().evaluate(model(p)))['status'], 'FAILED')

    async def test_os_denials_limits_and_recovery(self):
        hook = '''    import os, socket
    assert 'STRATEGY_TEST_SECRET' not in os.environ
    for operation in (lambda: open('/etc/passwd').read(), lambda: socket.socket(), lambda: os.fork(), lambda: open('/tmp/out', 'w')):
        try:
            operation()
            raise AssertionError('boundary allowed')
        except OSError:
            pass'''
        with patch.dict(os.environ, {'STRATEGY_TEST_SECRET': 'isolated-probe'}):
            result = await StrategyCustomRunner().evaluate(model(custom_plan(hook=hook)))
        self.assertEqual(result['status'], 'VALID', result)
        for hook in ('    while True: pass', '    data = bytearray(512 * 1024 * 1024)', '    print("x" * 70000)'):
            result = await StrategyCustomRunner().evaluate(model(custom_plan(hook=hook)))
            self.assertEqual(result['status'], 'FAILED', result)
            self.assertIsNone(result['state'])
        self.assertEqual((await StrategyCustomRunner().evaluate(model(custom_plan())))['status'], 'VALID')

    async def test_cancellation_and_subsequent_legal_event(self):
        import asyncio
        cancelled = threading.Event()
        task = asyncio.create_task(StrategyCustomRunner(cancel=cancelled).evaluate(model(custom_plan(hook='    while True: pass'))))
        await asyncio.sleep(0.15)
        cancelled.set()
        result = await task
        self.assertEqual(result['status'], 'FAILED', result)
        self.assertIsNone(result['state'])
        self.assertEqual((await StrategyCustomRunner().evaluate(model(custom_plan())))['status'], 'VALID')

    async def test_legacy_build_not_silently_upgraded(self):
        p = model(plan())
        self.assertFalse(uses_current_build(p))
        self.assertEqual((await StrategyRunner().evaluate(p))['status'], 'VALID')
        self.assertEqual((await StrategyCustomRunner().evaluate(p))['status'], 'FAILED')


class StrategyCustomRunnerHttpTest(unittest.TestCase):
    def test_auth_disabled_and_strict_json(self):
        app = FastAPI()
        app.include_router(router)
        from app.service.analytics.expression_evaluator import digest
        p = custom_plan()
        p['planHash'] = digest(p)
        with TestClient(app) as client, patch.dict(os.environ, {'STRATEGY_RUNNER_CUSTOM_ENABLED': 'false'}):
            self.assertEqual(client.post('/research/strategy-runner/evaluate', json=p).status_code, 503)
        key = 'isolated-g3-check-key-for-test-0000'
        with TestClient(app) as client, patch.dict(os.environ, {'STRATEGY_RUNNER_CUSTOM_ENABLED': 'true', 'STRATEGY_CHECK_ENABLED': 'true', 'STRATEGY_CHECK_KEY': key}):
            self.assertEqual(client.post('/research/strategy-runner/evaluate', json=p).status_code, 403)
            response = client.post('/research/strategy-runner/evaluate', json=p, headers={'X-Strategy-Check-Key': key})
            self.assertEqual(response.status_code, 200, response.text)
            self.assertEqual(response.json()['status'], 'VALID', response.text)
            for body in ('{"schemaVersion":1,"schemaVersion":1}', '{"schemaVersion":true}', '{"schemaVersion":1,"value":NaN}'):
                self.assertEqual(client.post('/research/strategy-runner/evaluate', content=body).status_code, 422)
