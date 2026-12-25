"""REV-006 independent ownership and watchdog probes against real kernel processes."""

import base64
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import time
import unittest

from app.service import strategy_sandbox as sandbox
from app.service.strategy_candidate import development_resource
from tests import test_strategy_sandbox_lifecycle as lifecycle


def descriptors(pid):
    """Read only test-owned FD metadata, never candidate memory or process environments."""
    result = []
    for descriptor in Path(f"/proc/{pid}/fd").iterdir():
        try:
            target = os.readlink(descriptor)
            info = Path(f"/proc/{pid}/fdinfo/{descriptor.name}").read_text()
            flags = next(line.split()[1] for line in info.splitlines() if line.startswith("flags:"))
            result.append((target, int(flags, 8) & os.O_ACCMODE))
        except FileNotFoundError:
            continue
    return result


class StrategySandboxReviewTest(unittest.TestCase):
    """Reuse process identity/containment helpers, with new assertions before any cleanup."""

    def setUp(self):
        self.check = lifecycle.StrategySandboxLifecycleTest()

    def launch(self, phase, directory):
        source = development_resource("SELECTION") + b"\nimport time\ntime.sleep(30)\n"
        return subprocess.Popen(
            [sys.executable, "-B", "-m", "tests.strategy_lifecycle_fixture", phase,
             str(directory), base64.b64encode(source).decode()],
            stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, close_fds=True,
        )

    def await_condition(self, process, handles, predicate, timeout=3):
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            lifecycle.observe_tree(process.pid, handles)
            if predicate():
                return
            self.assertIsNone(process.poll(), "test service exited before observation")
            time.sleep(0.002)
        self.fail("did not reach independent review observation point")

    def test_lifetime_writer_and_lock_are_not_inherited_by_candidate(self):
        """Inspect actual FD ownership while candidate has loaded and is sleeping."""
        with tempfile.TemporaryDirectory() as name:
            process = self.launch("loaded", name)
            handles = {}
            try:
                self.await_condition(process, handles, lambda: lifecycle.loaded_worker(handles))
                guardians = []
                for pid in lifecycle.live_handles(handles):
                    command = Path(f"/proc/{pid}/cmdline").read_bytes().split(b"\0")
                    if str(sandbox.ROOT / "guardian.py").encode() in command:
                        guardians.append((pid, command))
                self.assertEqual(1, len(guardians))
                guardian_pid, command = guardians[0]
                lifetime_fd = int(command[command.index(str(sandbox.ROOT / "guardian.py").encode()) + 1])
                pipe = os.readlink(f"/proc/{guardian_pid}/fd/{lifetime_fd}")
                self.assertEqual(1, descriptors(process.pid).count((pipe, os.O_WRONLY)))
                for pid in lifecycle.live_handles(handles):
                    observed = descriptors(pid)
                    self.assertNotIn((pipe, os.O_WRONLY), observed, f"writer inherited by {pid}")
                    if pid != guardian_pid:
                        self.assertFalse(any(target.endswith("/execution.lock") for target, _ in observed))
                for pid in (process.pid, guardian_pid):
                    self.assertFalse(any("memfd:strategy-candidate" in target for target, _ in descriptors(pid)))
                self.assertTrue(any(target.endswith("/execution.lock") for target, _ in descriptors(guardian_pid)))
                self.assertEqual("BUSY", sandbox.run_candidate(development_resource("SELECTION"))["code"])
                process.kill()
                process.wait()
                self.check.wait_reclaimed(handles)
                self.assertEqual("PASSED", sandbox.run_candidate(development_resource("SELECTION"))["status"])
            finally:
                self.check.cleanup(process, handles)

    def test_service_death_between_subreaper_and_bwrap_spawn(self):
        """EOF arriving after the first check still reaps a newly spawned bwrap tree."""
        for attempt in range(5):
            with self.subTest(attempt=attempt), tempfile.TemporaryDirectory() as name:
                directory = Path(name)
                process = self.launch("pre-bwrap", directory)
                handles = {}
                try:
                    self.await_condition(process, handles, lambda: (directory / "ready").exists())
                    self.assertTrue(handles, "supervisor was never started")
                    process.kill()
                    process.wait()
                    self.assertEqual("BUSY", sandbox.run_candidate(development_resource("SELECTION"))["code"])
                    (directory / "release").touch()
                    self.check.wait_reclaimed(handles)
                    self.assertEqual("PASSED", sandbox.run_candidate(development_resource("SELECTION"))["status"])
                finally:
                    (directory / "release").touch()
                    self.check.cleanup(process, handles)

    def test_watchdog_reclaims_when_service_keeps_writer_open(self):
        """The real guardian deadline works even without EOF or service-side exchange/finally."""
        with tempfile.TemporaryDirectory() as name:
            directory = Path(name)
            process = self.launch("stalled-service", directory)
            handles = {}
            try:
                self.await_condition(process, handles, lambda: (directory / "ready").exists() and len(handles) >= 2)
                self.assertTrue(lifecycle.live_handles(handles))
                self.check.wait_reclaimed(handles, timeout=7)
                self.assertIsNone(process.poll(), "watchdog evidence requires the service still alive")
                (directory / "release").touch()
                self.assertEqual(1, process.wait(timeout=3), "dead isolation must not return PASSED")
                self.assertEqual("PASSED", sandbox.run_candidate(development_resource("SELECTION"))["status"])
            finally:
                (directory / "release").touch()
                self.check.cleanup(process, handles)


if __name__ == "__main__":
    unittest.main()
