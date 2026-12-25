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
        for token in ("true", "1.0"):
            raw = self.body().replace('"schemaVersion": 1', '"schemaVersion": ' + token)
            with self.subTest(token=token):
                self.assert_rejected_before_execution(raw)


if __name__ == "__main__":
    unittest.main()
