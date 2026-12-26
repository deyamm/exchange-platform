"""FIX-001 real process ownership, repeated startup death and socket-disconnect regressions."""

import base64
from contextlib import closing
import hashlib
import http.client
import json
import os
from pathlib import Path
import secrets
import signal
import socket
import subprocess
import sys
import tempfile
import time
import unittest

from app.service.strategy_candidate import development_resource
from app.service import strategy_sandbox as sandbox


def process_state(pid):
    """Use kernel start time when identifying a test child, to avoid PID reuse."""
    try:
        fields = Path(f"/proc/{pid}/stat").read_text().rsplit(")", 1)[1].split()
        return fields[19], fields[0]
    except OSError:
        return None


def observe_tree(pid, handles):
    """Remember all observed descendants while they still belong to our test process."""
    try:
        children = set()
        for task in Path(f"/proc/{pid}/task").iterdir():
            try:
                children.update(task.joinpath("children").read_text().split())
            except OSError:
                pass
    except OSError:
        return
    for child in map(int, children):
        state = process_state(child)
        if state is not None:
            handles[child] = state[0]
            observe_tree(child, handles)


def live_handles(handles):
    """Linux proc(5): Z is zombie, X/x is dead; none can execute or retain a lock."""
    return {pid for pid, start in handles.items()
            if (state := process_state(pid)) is not None and state[0] == start and state[1] not in ("Z", "X", "x")}


def loaded_worker(handles):
    """The controlled candidate sleeps only after its code has actually been loaded."""
    for pid in live_handles(handles):
        try:
            if (b"/runtime/worker.py" in Path(f"/proc/{pid}/cmdline").read_bytes()
                    and "nanosleep" in Path(f"/proc/{pid}/wchan").read_text()):
                return True
        except OSError:
            pass
    return False


class StrategySandboxLifecycleTest(unittest.TestCase):
    """Every assertion runs before failure-only test cleanup can remove residual children."""

    def source(self, sleeping=False):
        """No host executable source copy is created, including by the test fixtures."""
        return development_resource("SELECTION") + (b"\nimport time\ntime.sleep(30)\n" if sleeping else b"")

    def wait_reclaimed(self, handles, timeout=3):
        """Continue tracking children adopted during shutdown, before checking the bound."""
        started = time.monotonic()
        deadline = started + timeout
        while time.monotonic() < deadline:
            for pid in live_handles(handles):
                observe_tree(pid, handles)
            if not live_handles(handles):
                break
            time.sleep(0.002)
        # Capture the exact state used by the assertion. A later diagnostic read
        # can miss a process that exits between the assertion and failure cleanup.
        remaining = {}
        for pid, start in handles.items():
            state = process_state(pid)
            if state is not None and state[0] == start and state[1] not in ("Z", "X", "x"):
                remaining[pid] = state
        self.assertFalse(remaining, "live descendants survived service death/disconnect "
                         f"after {time.monotonic() - started:.6f}s: {remaining}")

    def cleanup(self, process, handles):
        """Failure containment only: never call this until the product assertions finish."""
        if process.poll() is None:
            process.kill()
            process.wait()
        for pid in live_handles(handles):
            observe_tree(pid, handles)
        for pid in live_handles(handles):
            try:
                os.kill(pid, signal.SIGKILL)
            except ProcessLookupError:
                pass

    def test_service_death_at_controlled_lifecycle_windows(self):
        """Kill at guardian exec, first bwrap, namespace fork, loaded candidate and return."""
        for phase in ("pre-guardian", "bwrap-start", "namespace", "loaded", "post-result"):
            for attempt in range(3):
                with self.subTest(phase=phase, attempt=attempt), tempfile.TemporaryDirectory() as name:
                    directory = Path(name)
                    source = self.source(sleeping=phase != "post-result")
                    process = subprocess.Popen(
                        [sys.executable, "-B", "-m", "tests.strategy_lifecycle_fixture", phase,
                         name, base64.b64encode(source).decode()],
                        stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, close_fds=True,
                    )
                    handles = {}
                    try:
                        deadline = time.monotonic() + 3
                        ready = False
                        while time.monotonic() < deadline:
                            observe_tree(process.pid, handles)
                            if phase in ("pre-guardian", "post-result"):
                                ready = (directory / "ready").exists()
                            elif phase == "loaded":
                                ready = loaded_worker(handles)
                            else:
                                wrappers = []
                                for pid in live_handles(handles):
                                    try:
                                        if Path(f"/proc/{pid}/comm").read_text().strip() == "bwrap":
                                            wrappers.append(pid)
                                    except OSError:
                                        pass
                                ready = len(wrappers) >= (2 if phase == "namespace" else 1)
                                if ready:
                                    for pid in wrappers:
                                        try:
                                            os.kill(pid, signal.SIGSTOP)
                                        except ProcessLookupError:
                                            pass
                            if ready:
                                break
                            time.sleep(0.001)
                        self.assertTrue(ready, "did not reach lifecycle window")
                        process.kill()
                        process.wait()
                        if phase == "pre-guardian":
                            # The guardian has not run yet. Its inherited lock must
                            # exclude another service until EOF has been handled.
                            self.assertEqual("BUSY", sandbox.run_candidate(self.source())["code"])
                        (directory / "release").touch()
                        self.wait_reclaimed(handles)
                        self.assertEqual("PASSED", sandbox.run_candidate(self.source())["status"])
                    finally:
                        (directory / "release").touch()
                        self.cleanup(process, handles)

    def test_descriptors_memory_source_and_lock_do_not_accumulate(self):
        """Repeated success/parse failure does not leak service FDs, memfds or the host lock."""
        self.assertEqual("PASSED", sandbox.run_candidate(self.source())["status"])
        before = len(list(Path("/proc/self/fd").iterdir()))
        for _ in range(8):
            self.assertEqual("PASSED", sandbox.run_candidate(self.source())["status"])
            invalid = self.source() + b'\nimport os\nos.write(1, b"invalid-json")\n'
            self.assertEqual("OUTPUT_INVALID", sandbox.run_candidate(invalid)["code"])
        self.assertEqual(before, len(list(Path("/proc/self/fd").iterdir())))
        for descriptor in Path("/proc/self/fd").iterdir():
            try:
                self.assertNotIn("memfd:strategy-candidate", os.readlink(descriptor))
            except FileNotFoundError:
                pass

    def test_real_socket_disconnect_reclaims_loaded_candidate_and_recovers(self):
        """A real TCP peer disconnect cancels a loaded worker before its 5-second wall limit."""
        with socket.socket() as available:
            available.bind(("127.0.0.1", 0))
            port = available.getsockname()[1]
        capability = secrets.token_hex(32)
        process = subprocess.Popen(
            [sys.executable, "-B", "-m", "uvicorn", "tests.strategy_lifecycle_fixture:app",
             "--host", "127.0.0.1", "--port", str(port), "--log-level", "error"],
            env={**os.environ, "STRATEGY_CHECK_ENABLED": "true", "STRATEGY_CHECK_KEY": capability},
            stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
        )
        handles = {}
        connection = None
        try:
            deadline = time.monotonic() + 4
            while True:
                try:
                    with socket.create_connection(("127.0.0.1", port), timeout=0.2):
                        break
                except OSError:
                    self.assertLess(time.monotonic(), deadline, "test ASGI server did not start")
                    time.sleep(0.01)
            source = self.source(sleeping=True)
            payload = dict(schemaVersion=1, checkId=secrets.token_hex(16), implementationCode="custom-selection",
                           version="1.0.0", sourceBase64=base64.b64encode(source).decode(),
                           expectedDigest=hashlib.sha256(source).hexdigest(), values={})
            headers = {"X-Strategy-Check-Key": capability, "Content-Type": "application/json"}
            connection = http.client.HTTPConnection("127.0.0.1", port, timeout=3)
            connection.request("POST", "/candidate-checks", json.dumps(payload), headers)
            deadline = time.monotonic() + 3
            while time.monotonic() < deadline:
                observe_tree(process.pid, handles)
                if loaded_worker(handles):
                    break
                time.sleep(0.002)
            self.assertTrue(loaded_worker(handles), "candidate never loaded before disconnect")
            connection.sock.shutdown(socket.SHUT_RDWR)
            connection.close()
            self.wait_reclaimed(handles, timeout=2)
            source = self.source()
            payload.update(sourceBase64=base64.b64encode(source).decode(),
                           expectedDigest=hashlib.sha256(source).hexdigest())
            with closing(http.client.HTTPConnection("127.0.0.1", port, timeout=3)) as following:
                following.request("POST", "/candidate-checks", json.dumps(payload), headers)
                response = following.getresponse()
                self.assertEqual(200, response.status)
                self.assertEqual("PASSED", json.loads(response.read())["status"])
        finally:
            if connection is not None:
                connection.close()
            self.cleanup(process, handles)


if __name__ == "__main__":
    unittest.main()
