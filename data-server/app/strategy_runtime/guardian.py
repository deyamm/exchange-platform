"""Trusted per-invocation supervisor; never reads, imports or executes candidate Python."""

import ctypes
import os
from pathlib import Path
import select
import signal
import subprocess
import sys
import time


def reap_children():
    """Kill only our unreaped children, including descendants adopted by the subreaper.

    Keep each PID reserved until after signalling it. Killing a wrapper can adopt a
    new child, so repeat until waitpid confirms that no children remain. Process
    groups alone cannot cover bwrap's namespace/session setup window.
    """
    children_path = Path(f"/proc/self/task/{os.getpid()}/children")
    while True:
        for pid in children_path.read_text().split():
            try:
                os.kill(int(pid), signal.SIGKILL)
            except ProcessLookupError:
                pass
        try:
            pid, _ = os.waitpid(-1, os.WNOHANG)
        except ChildProcessError:
            return
        if pid == 0:
            time.sleep(0.005)


def supervise(lifetime_fd: int, source_fd: int, lock_fd: int, timeout: float, command: list[str]) -> int:
    """EOF is durable even if the service died before this interpreter started.

    The service is the sole writer. Neither bwrap nor the worker inherits that
    writer or the host lock. This process owns the lock until all children die;
    it runs in its own session and requires no service-side finally on SIGKILL.
    """
    libc = ctypes.CDLL(None, use_errno=True)
    if libc.prctl(36, 1, 0, 0, 0) != 0:  # PR_SET_CHILD_SUBREAPER, before any fork
        raise OSError(ctypes.get_errno(), "subreaper unavailable")
    try:
        if select.select([lifetime_fd], [], [], 0)[0]:
            return 125
        process = subprocess.Popen(command, close_fds=True, pass_fds=(source_fd,))
        os.close(source_fd)
        source_fd = -1
        deadline = time.monotonic() + timeout
        while True:
            if select.select([lifetime_fd], [], [], 0.02)[0]:
                return 125
            if time.monotonic() >= deadline:
                return 125
            code = process.poll()
            if code is not None:
                return code if code >= 0 else 128 - code
    finally:
        # Even startup exceptions must finish reaping before closing the lock.
        reap_children()
        if source_fd >= 0:
            os.close(source_fd)
        os.close(lock_fd)
        os.close(lifetime_fd)


if __name__ == "__main__":
    try:
        exit_code = supervise(int(sys.argv[1]), int(sys.argv[2]), int(sys.argv[3]),
                              float(sys.argv[4]), sys.argv[5:])
    except (OSError, ValueError, subprocess.SubprocessError):
        exit_code = 125  # fixed bootstrap failure, no host paths or exception text
    sys.exit(exit_code)
