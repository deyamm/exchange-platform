"""REV-007 real TCP cancellation and the production 120-second aggregate deadline."""

from contextlib import closing
import http.client
import json
import os
import secrets
import select
import signal
import socket
import subprocess
import sys
import time
import unittest

from app.service.analytics.expression_evaluator import digest
from tests.test_strategy_custom_runner import current, custom, custom_plan
from tests.test_strategy_runner import fixed, plan
from tests.test_strategy_sandbox_lifecycle import observe_tree, live_handles, loaded_worker


class StrategyRunnerLifecycleTest(unittest.TestCase):
    """Use actual HTTP, coordinator, guardian and worker; never replace the result or clock."""

    def setUp(self):
        with socket.socket() as available:
            available.bind(("127.0.0.1", 0))
            self.port = available.getsockname()[1]
        self.capability = secrets.token_hex(32)
        self.handles = {}
        self.server = subprocess.Popen(
            [sys.executable, "-B", "-m", "uvicorn", "tests.strategy_runner_lifecycle_fixture:app",
             "--host", "127.0.0.1", "--port", str(self.port), "--log-level", "error"],
            env={**os.environ, "STRATEGY_CHECK_ENABLED": "true", "STRATEGY_CHECK_KEY": self.capability,
                 "STRATEGY_RUNNER_CUSTOM_ENABLED": "true"},
            stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
        )
        deadline = time.monotonic() + 8
        while True:
            try:
                with socket.create_connection(("127.0.0.1", self.port), timeout=0.2):
                    break
            except OSError:
                self.assertIsNone(self.server.poll(), "test ASGI server exited")
                self.assertLess(time.monotonic(), deadline, "test ASGI server did not start")
                time.sleep(0.01)

    def tearDown(self):
        # Contain failures only after the product assertions have examined all observed children.
        self.server.terminate()
        try:
            self.server.wait(timeout=5)
        except subprocess.TimeoutExpired:
            self.server.kill()
            self.server.wait()
        for pid in live_handles(self.handles):
            observe_tree(pid, self.handles)
        for pid in live_handles(self.handles):
            try:
                os.kill(pid, signal.SIGKILL)
            except ProcessLookupError:
                pass

    def send(self, document, timeout=5):
        document = {key: value for key, value in document.items() if key != "planHash"}
        document["planHash"] = digest(document)
        connection = http.client.HTTPConnection("127.0.0.1", self.port, timeout=timeout)
        connection.request("POST", "/research/strategy-runner/evaluate", json.dumps(document),
                           {"X-Strategy-Check-Key": self.capability, "Content-Type": "application/json"})
        return connection

    def wait_loaded(self):
        deadline = time.monotonic() + 4
        while time.monotonic() < deadline:
            observe_tree(self.server.pid, self.handles)
            if loaded_worker(self.handles):
                return
            time.sleep(0.002)
        self.fail("event candidate never loaded")

    def assert_reclaimed_and_recovered(self):
        deadline = time.monotonic() + 2
        while time.monotonic() < deadline:
            observe_tree(self.server.pid, self.handles)
            for pid in live_handles(self.handles):
                observe_tree(pid, self.handles)
            if not live_handles(self.handles):
                break
            time.sleep(0.002)
        self.assertEqual(set(), live_handles(self.handles), "Runner left live execution descendants")
        with closing(self.send(custom_plan())) as following:
            response = following.getresponse()
            self.assertEqual(200, response.status)
            result = json.loads(response.read())
            self.assertEqual("VALID", result["status"], result)
            self.assertEqual(1, result["state"]["nodes"]["root"]["custom"]["COMPLETE"]["events"])

    def test_disconnect_reclaims_actual_runner_worker_and_allows_next_event(self):
        # Full scope and actual holdings exercise cancellation after the larger event envelope is parsed.
        document = plan(count=10000)
        custom(current(document["versions"]["ROOT"]), hook="    import time\n    time.sleep(30)")
        document["investmentState"].update(cashWeight="0", holdings={
            asset["assetCode"]: {"weight": "0.0001", "holdingDays": 1} for asset in document["assets"]})
        with closing(self.send(document)) as connection:
            self.wait_loaded()
            connection.sock.shutdown(socket.SHUT_RDWR)
        self.assert_reclaimed_and_recovered()

    def test_real_120_second_deadline_cancels_active_composite_worker(self):
        # Each operation stays below the existing five-second limit; the aggregate crosses 120s.
        # Distinct fixed child versions use the ordinary recursive coordinator and budget contract.
        children = [{"strategy-code": "slow-" + str(index), "version": "1.0.0", "budget-weight": "0.01"}
                    for index in range(36)]
        document = plan()
        root = current(fixed(values={"children": children}))
        document["versions"] = {"ROOT": root}
        root["snapshot"]["closure"] = []
        for index, child in enumerate(children):
            identity = "CHILD-" + str(index)
            document["versions"][identity] = custom(current(fixed(identity=identity)),
                hook="    import time\n    time.sleep(4)")
            root["snapshot"]["closure"].append(dict(id=identity, strategyCode=child["strategy-code"],
                                                        version="1.0.0", direct=True))
        started = time.monotonic()
        with closing(self.send(document, timeout=130)) as connection:
            self.wait_loaded()
            # Keep observing adopted/short-lived execution trees while the real deadline runs.
            connection.sock.settimeout(0.25)
            while time.monotonic() - started < 125:
                observe_tree(self.server.pid, self.handles)
                ready, _, _ = select.select([connection.sock], [], [], 0.1)
                if ready:
                    break
            connection.sock.settimeout(5)
            response = connection.getresponse()
            result = json.loads(response.read())
            self.assertEqual(504, response.status, result)
            self.assertEqual({"detail": "策略计算或受控数据读取超时"}, result)
        self.assertGreaterEqual(time.monotonic() - started, 119)
        self.assertLess(time.monotonic() - started, 125)
        self.assert_reclaimed_and_recovered()


if __name__ == "__main__":
    unittest.main()
