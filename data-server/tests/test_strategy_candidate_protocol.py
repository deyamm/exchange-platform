"""REV-005 strict wire-protocol regressions; parsing must reject before any execution."""

import json
import os
import secrets
import unittest
from unittest.mock import patch

from fastapi import FastAPI
from fastapi.testclient import TestClient

from app.api.v1.strategy_candidate_api import router


class StrategyCandidateProtocolTest(unittest.TestCase):
    """Ambiguous JSON and schema types cannot determine an executable check request."""

    def body(self):
        """Protocol-shaped bytes suffice: these tests never start the OS executor."""
        return json.dumps(dict(schemaVersion=1, checkId="a" * 32,
                               implementationCode="custom-selection", version="1.0.0",
                               sourceBase64="eA==", expectedDigest="b" * 64, values={}))

    def assert_rejected_before_execution(self, raw):
        """Only the executor is stubbed: exercise the actual HTTP auth/body/parser boundary."""
        app = FastAPI()
        app.include_router(router)
        capability = secrets.token_hex(32)
        with patch.dict(os.environ, {"STRATEGY_CHECK_ENABLED": "true", "STRATEGY_CHECK_KEY": capability}), \
                patch("app.api.v1.strategy_candidate_api.inspect_candidate", return_value={"status": "FAILED"}) as execute, \
                TestClient(app) as client:
            response = client.post("/candidate-checks", content=raw,
                                   headers={"X-Strategy-Check-Key": capability, "Content-Type": "application/json"})
            self.assertEqual(422, response.status_code, response.text)
            execute.assert_not_called()

    def test_duplicate_wire_keys_rejected(self):
        """Neither top-level nor nested parameters may silently use the last value."""
        for raw in (self.body()[:-1] + ', "values": {"window": 7}}',
                    self.body().replace('"values": {}', '"values": {"window": 0, "window": 7}')):
            with self.subTest(raw=raw):
                self.assert_rejected_before_execution(raw)

    def test_schema_version_requires_integer_token(self):
        """JSON true and 1.0 are not the integer schema version 1."""
        for token in ("true", "1.0", "1e0", '"1"', "null", "false", "2"):
            raw = self.body().replace('"schemaVersion": 1', '"schemaVersion": ' + token)
            with self.subTest(token=token):
                self.assert_rejected_before_execution(raw)

    def test_nested_escaped_duplicate_keys_and_invalid_json(self):
        """Strict parsing applies to every object, including objects inside arrays."""
        for value in ('{"rows": [{"a": 1, "\\u0061": 2}]}', '{"bad": NaN}',
                      '{"bad": Infinity}', '{"bad": -Infinity}'):
            with self.subTest(value=value):
                self.assert_rejected_before_execution(self.body().replace('"values": {}', '"values": ' + value))
        for raw in (b"\xff", self.body()[:-1], self.body() + "{}", "[]", "null"):
            with self.subTest(raw=raw):
                self.assert_rejected_before_execution(raw)

    def test_unknown_fields_wrong_types_and_field_limits(self):
        """Invalid envelope fields are rejected without loading candidate declarations."""
        changes = ({"owner": "spoof"}, {"values": []}, {"checkId": 1},
                   {"expectedDigest": "x" * 64}, {"sourceBase64": "a" * 174765},
                   {"implementationCode": "../host"}, {"version": "latest"})
        for change in changes:
            with self.subTest(field=next(iter(change))):
                self.assert_rejected_before_execution(json.dumps({**json.loads(self.body()), **change}))

    def test_valid_integer_envelope_preserves_nested_values(self):
        """A legal Java-shaped envelope reaches the executor once, with exact primitive types."""
        app = FastAPI()
        app.include_router(router)
        capability = secrets.token_hex(32)
        values = {"enabled": False, "window": 0, "exposure": "0.123456789012345678"}
        body = {**json.loads(self.body()), "values": values}
        with patch.dict(os.environ, {"STRATEGY_CHECK_ENABLED": "true", "STRATEGY_CHECK_KEY": capability}), \
                patch("app.api.v1.strategy_candidate_api.inspect_candidate", return_value={"status": "FAILED"}) as execute, \
                TestClient(app) as client:
            response = client.post("/candidate-checks", json=body, headers={"X-Strategy-Check-Key": capability})
            self.assertEqual(200, response.status_code)
            execute.assert_called_once()
            model = execute.call_args.args[0]
            self.assertIs(type(model.schema_version), int)
            self.assertEqual(values, model.values)

    def test_wire_byte_limit_and_rejection_redaction(self):
        """192KiB is a byte limit; malformed envelopes never echo their contents."""
        app = FastAPI()
        app.include_router(router)
        capability = secrets.token_hex(32)
        marker = "review-only-sensitive-candidate"
        escaped_duplicate = self.body()[:-1] + ', "\\u0073chemaVersion": 1}'
        deep = self.body().replace('"values": {}', '"values": {"nested": ' + '[' * 1200 + '0' + ']' * 1200 + '}')
        valid = self.body().encode()
        boundary = valid + b" " * (196608 - len(valid))
        invalid = ((boundary + b" ", 413), (escaped_duplicate, 422), (deep, 422),
                   (self.body()[:-1] + ', "unknown": "' + marker + '"}', 422))
        with patch.dict(os.environ, {"STRATEGY_CHECK_ENABLED": "true", "STRATEGY_CHECK_KEY": capability}), \
                patch("app.api.v1.strategy_candidate_api.inspect_candidate", return_value={"status": "FAILED"}) as execute, \
                TestClient(app) as client:
            headers = {"X-Strategy-Check-Key": capability, "Content-Type": "application/json"}
            for raw, status in invalid:
                with self.subTest(status=status, length=len(raw)):
                    response = client.post("/candidate-checks", content=raw, headers=headers)
                    self.assertEqual(status, response.status_code)
                    self.assertNotIn(marker, response.text)
                    self.assertNotIn(capability, response.text)
                    execute.assert_not_called()
            self.assertEqual(200, client.post("/candidate-checks", content=boundary, headers=headers).status_code)
            execute.assert_called_once()


if __name__ == "__main__":
    unittest.main()
