"""G1 actual OS security tests; no simulated isolation or skipped prerequisites."""

import base64
import hashlib
import os
from pathlib import Path
import secrets
import signal
import subprocess
import sys
import time
import tempfile
import threading
import unittest
from unittest.mock import patch

from fastapi import FastAPI
from fastapi.testclient import TestClient
from app.api.v1.strategy_implementation_api import router
from app.schemas.strategy_candidate import CandidateInspection
from app.service.strategy_candidate import development_resource, inspect_candidate
from app.service import strategy_sandbox as sandbox


class StrategySandboxTest(unittest.TestCase):
    """Security probes must catch the actual OS denial and still return a valid strategy result."""

    def source(self, hook="", module="", kind="SELECTION"):
        """Inject a test-owned operation into a real compatible skeleton."""
        text = development_resource(kind).decode()
        if hook:
            text = text.replace('    state["events"] += 1', hook + '\n    state["events"] += 1')
        return (text + "\n" + module).encode()

    def request(self, source=None, kind="SELECTION", values=None, **changes):
        """Use formal fixed identity with no caller runtime privileges."""
        source = source or self.source(kind=kind)
        fields = dict(schemaVersion=1, checkId=secrets.token_hex(16),
                      implementationCode="custom-" + kind.lower().replace("_", "-"), version="1.0.0",
                      sourceBase64=base64.b64encode(source).decode(),
                      expectedDigest=hashlib.sha256(source).hexdigest(), values=values or {})
        fields.update(changes)
        return CandidateInspection(**fields)

    def assert_passed(self, source):
        """Denial must come from the target operation, not a generic bootstrap failure."""
        result = inspect_candidate(self.request(source))
        self.assertEqual("PASSED", result["status"], result["diagnostics"])
        return result

    def test_all_five_resources_real_lifecycle(self):
        """Defaults preserve false/zero and each invocation starts with independent state."""
        for kind in ("SELECTION", "TIMING", "POSITION", "EXIT_RISK", "COMPLETE"):
            with self.subTest(kind=kind):
                result = inspect_candidate(self.request(kind=kind))
                self.assertEqual("PASSED", result["status"], result["diagnostics"])
                self.assertEqual({"enabled": False, "window": 0, "exposure": "0"}, result["effectiveParameters"])
                self.assertEqual({"events": 1}, result["sampleResult"]["state"])
                self.assertEqual("bwrap-check-v1", result["environment"]["profile"])

    def test_syntax_error_has_bounded_line_diagnostic(self):
        """No candidate line content, exception text or host path is echoed."""
        source = self.source() + b"\ndef broken(\n"
        result = inspect_candidate(self.request(source))
        self.assertEqual("FAILED", result["status"])
        self.assertEqual("SYNTAX_INVALID", result["diagnostics"][0]["code"])
        self.assertRegex(result["diagnostics"][0]["path"], r"source\.line\.[0-9]+")
        self.assertNotIn("broken(", str(result))

    def test_generic_parameter_errors(self):
        """Invalid values never reach user business validation."""
        for values in ({"unknown": 1}, {"window": True}, {"enabled": None}, {"exposure": "NaN"},
                       {"exposure": 0.5}, {"window": -1}):
            with self.subTest(values=values):
                self.assertEqual("FAILED", inspect_candidate(self.request(values=values))["status"])

    def test_interface_stage_protocol_source_errors(self):
        """Wrong signatures, stage, protocol and self-declared trust source are rejected."""
        original = self.source().decode()
        for source in (original.replace("def initialize(", "def absent_initialize("),
                       original.replace("def finish(context, state):", "def finish(context):"),
                       original.replace("'SELECTION'", "'OTHER'"),
                       original.replace("'strategy-declaration-v1'", "'future-v2'"),
                       original.replace("'CANDIDATE'", "'BUILTIN'")):
            self.assertEqual("FAILED", inspect_candidate(self.request(source.encode()))["status"])

    def test_readonly_context_and_sdk_scope(self):
        """Future time, unknown asset/field, excess reads and context mutation fail."""
        self.assert_passed(self.source(hook='''    assert sdk.read("000001.SZ", "close", context["logicalTime"]) == "10"
    for asset, field, at in [("UNKNOWN", "close", context["logicalTime"]),
                            ("000001.SZ", "secret", context["logicalTime"]),
                            ("000001.SZ", "close", "2099-01-01T00:00:00")]:
        try:
            sdk.read(asset, field, at)
        except ValueError:
            pass
        else:
            raise AssertionError("SDK scope expanded")
    try:
        context["investmentState"]["cashWeight"] = "0"
    except TypeError:
        pass
    else:
        raise AssertionError("mutable context")
    for i in range(70):
        try:
            sdk.read("000001.SZ", "close", context["logicalTime"])
        except ValueError:
            break
    else:
        raise AssertionError("unbounded reads")'''))

    def test_files_credentials_network_denied(self):
        """Host sentinel and readonly code/runtime/temp paths cannot be opened beyond policy."""
        with tempfile.TemporaryDirectory() as directory:
            sentinel = Path(directory) / "secret"
            sentinel.write_text("test-sentinel")
            source = self.source(hook=f'''    import os, socket
    assert "STRATEGY_TEST_SECRET" not in os.environ
    for path in [{str(sentinel)!r}, "/work/candidate.py", "/tmp/unbounded", "/runtime/strategy_sdk.py", "/var/run/docker.sock"]:
        try:
            open(path, "w" if path != {str(sentinel)!r} else "r")
        except OSError:
            pass
        else:
            raise AssertionError("file access escaped")
    try:
        socket.socket()
    except OSError:
        pass
    else:
        raise AssertionError("network escaped")''')
            with patch.dict(os.environ, {"STRATEGY_TEST_SECRET": "test-only-secret"}):
                self.assert_passed(source)
            self.assertEqual("test-sentinel", sentinel.read_text())

    def test_actual_kernel_limits_and_descriptor_exhaustion(self):
        """Check live kernel state, then exhaust descriptors inside the unit without leaking host FDs."""
        self.assert_passed(self.source(hook='''    import resource
    for kind, expected in [(resource.RLIMIT_CPU, 2), (resource.RLIMIT_AS, 268435456),
                           (resource.RLIMIT_NOFILE, 32), (resource.RLIMIT_CORE, 0),
                           (resource.RLIMIT_FSIZE, 0), (resource.RLIMIT_NPROC, 1)]:
        assert resource.getrlimit(kind) == (expected, expected)
    status = open("/proc/self/status").read()
    assert "NoNewPrivs:\t1" in status and "Seccomp:\t2" in status
    assert "CapEff:\t0000000000000000" in status
    opened = []
    try:
        while True:
            opened.append(open("/dev/null", "rb"))
    except OSError:
        assert 0 < len(opened) <= 32
    finally:
        for stream in opened:
            stream.close()'''))

    def test_fork_exec_namespace_denied(self):
        """Irreversible kernel filters also apply to direct native syscalls."""
        self.assert_passed(self.source(hook='''    import ctypes, os
    try:
        os.fork()
    except OSError:
        pass
    else:
        raise AssertionError("fork escaped")
    try:
        os.execve("/python/bin/python", ["python", "-c", "pass"], {})
    except OSError:
        pass
    else:
        raise AssertionError("exec escaped")
    libc = ctypes.CDLL(None, use_errno=True)
    assert libc.unshare(0x10000000) == -1'''))

    def test_every_lifecycle_hook_is_isolated(self):
        """Import, business validation, initialization and finish share the same boundary."""
        with tempfile.TemporaryDirectory() as directory:
            sentinel = str(Path(directory) / "not-created")
            sources = [self.source(module=f'open({sentinel!r}, "w").write("bad")')]
            for before in (b'    if parameters["window"] < 0:', b'    return {"events": 0}', b'    return None'):
                sources.append(self.source().replace(before, f'    open({sentinel!r}, "w")\n'.encode() + before))
            for source in sources:
                self.assertEqual("FAILED", inspect_candidate(self.request(source))["status"])
                self.assertFalse(Path(sentinel).exists())

    def test_resources_cancellation_and_recovery(self):
        """Each abusive invocation is reaped, temp bytes removed and the next candidate works."""
        probes = [
            ('    while True:\n        pass', "RESOURCE_OR_EXECUTION_FAILURE"),
            ('    value = bytearray(400 * 1024 * 1024)', "CANDIDATE_EXCEPTION"),
            ('    import os\n    os.write(1, b"x" * 100000)', "OUTPUT_LIMIT"),
            ('    import os\n    os.write(2, b"x" * 100000)', "OUTPUT_LIMIT"),
            ('    import time\n    time.sleep(30)', "WALL_LIMIT"),
        ]
        for hook, code in probes:
            with self.subTest(code=code):
                source = self.source(module="def probe():\n" + hook + "\nprobe()")
                result = sandbox.run_candidate(source)
                self.assertEqual("FAILED", result["status"])
                self.assertEqual(code, result["code"])
                self.assertEqual("PASSED", sandbox.run_candidate(self.source())["status"])
        cancel = threading.Event()
        timer = threading.Timer(0.2, cancel.set)
        timer.start()
        try:
            result = sandbox.run_candidate(self.source(module="import time\ntime.sleep(30)"), cancel=cancel)
        finally:
            timer.cancel()
        self.assertEqual("CANCELLED", result["code"])
        lock_dir = Path(tempfile.gettempdir()) / f"strategy-sandbox-{os.getuid()}"
        self.assertEqual([], list(lock_dir.glob("candidate-*")))
        self.assertEqual("PASSED", sandbox.run_candidate(self.source())["status"])

    def test_missing_runtime_concurrency_and_source_limit(self):
        """No direct-execution fallback exists when isolation cannot start."""
        sandbox._GATE.acquire()
        try:
            self.assertEqual("BUSY", sandbox.run_candidate(self.source())["code"])
        finally:
            sandbox._GATE.release()
        with patch.object(sandbox, "_command", return_value=["/nonexistent-strategy-bwrap"]):
            self.assertEqual("ISOLATION_UNAVAILABLE", sandbox.run_candidate(self.source())["code"])
        self.assertEqual("SOURCE_SIZE_LIMIT", sandbox.run_candidate(b"x" * 131073)["code"])

    def test_invalid_output_rejected(self):
        """Trusted side rejects wrong shapes, unknown assets, nonfinite and floating outputs."""
        for source in (self.source().replace(b"'candidates': []", b"'candidates': ['UNKNOWN']"),
                       self.source(kind="COMPLETE").replace(b"'cashWeight': '1'", b"'cashWeight': 'NaN'"),
                       self.source().replace(b'"state": state', b'"state": []'),
                       self.source().replace(b'"evidence": {"sample": context["sample"]}', b'"evidence": float("nan")')):
            kind = "COMPLETE" if b"custom-complete" in source else "SELECTION"
            self.assertEqual("FAILED", inspect_candidate(self.request(source, kind=kind))["status"])

    def test_service_death_reclaims_process_and_memory_source(self):
        """SIGKILL of the launcher cannot leave a worker or host executable source file."""
        source = base64.b64encode(self.source(module="import time\ntime.sleep(30)")).decode()
        code = ("import base64; from app.service.strategy_sandbox import run_candidate; "
                + "run_candidate(base64.b64decode(" + repr(source) + "))")
        launcher = subprocess.Popen([sys.executable, "-B", "-c", code], stdout=subprocess.DEVNULL,
                                    stderr=subprocess.DEVNULL, close_fds=True)
        descendants = set()
        handles = {}

        def alive(pid, start):
            try:
                fields = Path(f"/proc/{pid}/stat").read_text().rsplit(")", 1)[1].split()
                return fields[19] == start and fields[0] != "Z"
            except OSError:
                return False

        deadline = time.monotonic() + 3
        try:
            while time.monotonic() < deadline:
                pending = [launcher.pid]
                while pending:
                    pid = pending.pop()
                    try:
                        children = Path(f"/proc/{pid}/task/{pid}/children").read_text().split()
                    except OSError:
                        continue
                    descendants.update(int(child) for child in children)
                    for child in children:
                        child = int(child)
                        if child not in handles:
                            try:
                                handles[child] = Path(f"/proc/{child}/stat").read_text().rsplit(")", 1)[1].split()[19]
                            except OSError:
                                pass
                    pending.extend(int(child) for child in children if int(child) not in pending)
                if len(descendants) >= 2:
                    break
                time.sleep(0.002)
            self.assertGreaterEqual(len(descendants), 2)
            launcher.kill()
            launcher.wait()
            deadline = time.monotonic() + 3
            active = set(handles)
            while time.monotonic() < deadline:
                active = {pid for pid, start in handles.items() if alive(pid, start)}
                if not active:
                    break
                time.sleep(0.02)
            self.assertEqual(set(), active, "service death left live isolation descendants")
        finally:
            if launcher.poll() is None:
                launcher.kill()
                launcher.wait()
            # Check start time before cleaning up only this test's still-live descendants.
            for pid, start in handles.items():
                try:
                    if alive(pid, start):
                        os.kill(pid, signal.SIGKILL)
                except ProcessLookupError:
                    pass
        self.assertEqual("PASSED", sandbox.run_candidate(self.source())["status"])

    def test_http_authorization_limits_and_resource_download(self):
        """Default-off auth is enforced on the Python port and body is bounded before parsing."""
        app = FastAPI()
        app.include_router(router)
        token = secrets.token_hex(32)
        request = self.request().model_dump(by_alias=True)
        root = "/research/strategy-implementations"
        with TestClient(app) as client, patch.dict(os.environ, {"STRATEGY_CHECK_ENABLED": "false"}):
            self.assertEqual(503, client.post(root + "/candidate-checks", json=request).status_code)
        with TestClient(app) as client, patch.dict(os.environ, {"STRATEGY_CHECK_ENABLED": "true", "STRATEGY_CHECK_KEY": token}):
            self.assertEqual(403, client.post(root + "/candidate-checks", json=request).status_code)
            headers = {"X-Strategy-Check-Key": token}
            self.assertEqual("PASSED", client.post(root + "/candidate-checks", json=request, headers=headers).json()["status"])
            self.assertEqual(413, client.post(root + "/candidate-checks", content=b"x" * 196609, headers=headers).status_code)
            self.assertEqual(422, client.post(root + "/candidate-checks", json={**request, "owner": "spoof"}, headers=headers).status_code)
            self.assertEqual(200, client.get(root + "/development-resources/COMPLETE", headers=headers).status_code)
            self.assertEqual(404, client.get(root + "/development-resources/unknown", headers=headers).status_code)


if __name__ == "__main__":
    unittest.main()
