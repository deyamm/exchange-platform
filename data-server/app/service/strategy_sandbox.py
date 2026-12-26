"""S-04 single-file OS boundary; no candidate import in the service process."""

from __future__ import annotations

import fcntl
import hashlib
import json
import os
from pathlib import Path
import selectors
import stat
import subprocess
import sys
import tempfile
import threading
import time


PROFILE = "bwrap-check-v1"
LIMITS = {
    "sourceBytes": 131072, "inputBytes": 196608, "outputBytes": 65536,
    "cpuSeconds": 2, "addressSpaceBytes": 268435456, "wallSeconds": 5,
    "openFiles": 32, "processes": 1, "temporaryWriteBytes": 0, "concurrency": 1,
}
EVENT_PROFILE = "bwrap-event-v1"
EVENT_LIMITS = {**LIMITS, "inputBytes": 8 * 1024 * 1024}
ROOT = Path(__file__).resolve().parents[1] / "strategy_runtime"
_GATE = threading.BoundedSemaphore(1)


def _command(candidate_fd: int) -> list[str]:
    """Mount only runtime libraries and explicit readonly inputs; never host home or /run."""
    prefix = Path(sys.prefix)
    standard = f"python{sys.version_info.major}.{sys.version_info.minor}"
    command = [
        "/usr/bin/bwrap", "--die-with-parent", "--new-session", "--unshare-all",
        "--cap-drop", "ALL", "--dir", "/work", "--dir", "/runtime",
        "--dir", "/python/bin", "--ro-bind", str(Path(sys.executable).resolve()), "/python/bin/python",
        "--ro-bind", str(prefix / "lib"), "/python/lib",
        "--tmpfs", f"/python/lib/{standard}/site-packages",
        "--remount-ro", f"/python/lib/{standard}/site-packages",
        "--ro-bind", "/usr/lib", "/usr/lib", "--ro-bind", "/lib", "/lib",
        "--ro-bind", "/lib64", "/lib64",
        "--ro-bind", str(ROOT / "worker.py"), "/runtime/worker.py",
        "--ro-bind", str(ROOT / "strategy_sdk.py"), "/runtime/strategy_sdk.py",
        "--ro-bind-data", str(candidate_fd), "/work/candidate.py",
        "--dev-bind", "/dev/null", "/dev/null",
        "--dev-bind", "/dev/urandom", "/dev/urandom",
        "--proc", "/proc", "--remount-ro", "/proc", "--dir", "/tmp",
        "--remount-ro", "/", "--chdir", "/work",
        "/python/bin/python", "-I", "-S", "/runtime/worker.py",
    ]
    return command


def environment_identity(profile: str = PROFILE) -> dict:
    """Bind the trusted worker, SDK and exact interpreter bytes to every observation."""
    identity = hashlib.sha256()
    for path in (ROOT / "worker.py", ROOT / "strategy_sdk.py", ROOT / "guardian.py", Path(__file__),
                 Path(sys.executable).resolve(), Path("/usr/bin/bwrap"),
                 Path("/usr/lib/x86_64-linux-gnu/libseccomp.so.2")):
        identity.update(hashlib.sha256(path.read_bytes()).digest())
    return {"profile": profile, "runtimeDigest": identity.hexdigest(), "pythonVersion": sys.version.split()[0],
            "sdkVersion": "1.0.0", "limits": dict(_limits(profile))}


def _limits(profile: str) -> dict:
    """Profiles are selected by trusted callers, never by candidate payload fields."""
    if profile == PROFILE:
        return LIMITS
    if profile == EVENT_PROFILE:
        return EVENT_LIMITS
    raise ValueError("unknown sandbox profile")


def _encode_input(payload: dict, limit: int) -> bytes:
    """Bound UTF-8 wire bytes while serializing, without buffering the whole oversized document."""
    encoded = bytearray()
    for token in json.JSONEncoder(allow_nan=False, ensure_ascii=False).iterencode(payload):
        # Slice individual strings too: a large scalar must not allocate an unbounded UTF-8 copy.
        for offset in range(0, len(token), 4096):
            chunk = token[offset:offset + 4096].encode("utf-8")
            if len(encoded) + len(chunk) > limit:
                raise OverflowError("INPUT_LIMIT")
            encoded.extend(chunk)
    return bytes(encoded)


def _exchange(process: subprocess.Popen, data: bytes, cancel: threading.Event) -> tuple[bytes, dict]:
    """Bound both pipes while running; never buffer unbounded communicate() output."""
    started = time.monotonic()
    output = bytearray()
    combined = 0
    sent = 0
    peak_resident = 0
    with selectors.DefaultSelector() as selector:
        for stream, event in ((process.stdout, selectors.EVENT_READ), (process.stderr, selectors.EVENT_READ),
                              (process.stdin, selectors.EVENT_WRITE)):
            os.set_blocking(stream.fileno(), False)
            selector.register(stream, event)
        while selector.get_map():
            peak_resident = max(peak_resident, _resident_tree(process.pid))
            if cancel.is_set():
                raise InterruptedError("CANCELLED")
            if time.monotonic() - started >= LIMITS["wallSeconds"]:
                raise TimeoutError("WALL_LIMIT")
            for key, _ in selector.select(0.02):
                stream = key.fileobj
                if stream is process.stdin:
                    try:
                        sent += os.write(stream.fileno(), data[sent:sent + 4096])
                    except BrokenPipeError:
                        sent = len(data)
                    if sent == len(data):
                        selector.unregister(stream)
                        stream.close()
                else:
                    chunk = os.read(stream.fileno(), 4096)
                    if not chunk:
                        selector.unregister(stream)
                    else:
                        combined += len(chunk)
                        if combined > LIMITS["outputBytes"]:
                            raise OverflowError("OUTPUT_LIMIT")
                        if stream is process.stdout:
                            output.extend(chunk)
        return bytes(output), {"wallMilliseconds": round((time.monotonic() - started) * 1000),
                               "outputBytes": combined, "sampledPeakResidentBytes": peak_resident}


def _resident_tree(pid: int) -> int:
    """Observe our bounded wrapper/worker tree from procfs; never read candidate memory or environment."""
    pending = [pid]
    total = 0
    for _ in range(4):
        if not pending:
            break
        current = pending.pop()
        try:
            children = Path(f"/proc/{current}/task/{current}/children").read_text().split()
            pending.extend(int(child) for child in children)
            for line in Path(f"/proc/{current}/status").read_text().splitlines():
                if line.startswith("VmRSS:"):
                    total += int(line.split()[1]) * 1024
        except (OSError, ValueError):
            continue
    return total


def _unique_object(pairs):
    """Reject duplicate protocol keys and non-finite JSON values outside the sandbox."""
    result = {}
    for key, value in pairs:
        if key in result:
            raise ValueError("duplicate key")
        result[key] = value
    return result


def _invalid_constant(value):
    """JSON NaN/Infinity never represent valid strategy state."""
    raise ValueError("non-finite JSON")


def run_candidate(source: bytes, payload: dict | None = None, cancel: threading.Event | None = None,
                  *, profile: str = PROFILE) -> dict:
    """Run one isolated operation; all exits reap the child and remove private source bytes."""
    if not 0 < len(source) <= LIMITS["sourceBytes"]:
        return {"status": "FAILED", "code": "SOURCE_SIZE_LIMIT"}
    try:
        limits = _limits(profile)
        request = payload or {"operation": "describe"}
        if profile == EVENT_PROFILE and request.get("operation") != "event":
            return {"status": "FAILED", "code": "INPUT_INVALID"}
        encoded = _encode_input(request, limits["inputBytes"])
    except OverflowError:
        return {"status": "FAILED", "code": "INPUT_LIMIT"}
    except (ValueError, TypeError, RecursionError):
        return {"status": "FAILED", "code": "INPUT_INVALID"}
    if not _GATE.acquire(blocking=False):
        return {"status": "FAILED", "code": "BUSY"}
    process = None
    source_fd = None
    lock = None
    lifetime_read = None
    lifetime_write = None
    try:
        # This lock enforces concurrency across ASGI workers without introducing a scheduler service.
        lock_dir = Path(tempfile.gettempdir()) / f"strategy-sandbox-{os.getuid()}"
        lock_dir.mkdir(mode=0o700, exist_ok=True)
        info = lock_dir.lstat()
        if not stat.S_ISDIR(info.st_mode) or info.st_uid != os.getuid() or stat.S_IMODE(info.st_mode) != 0o700:
            raise OSError("unsafe lock directory")
        lock = os.open(lock_dir / "execution.lock", os.O_CREAT | os.O_RDWR | os.O_NOFOLLOW, 0o600)
        try:
            fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError:
            return {"status": "FAILED", "code": "BUSY"}
        # No executable copy reaches host storage: an immutable memfd dies with its final file descriptor.
        source_fd = os.memfd_create("strategy-candidate", os.MFD_CLOEXEC | os.MFD_ALLOW_SEALING)
        os.write(source_fd, source)
        os.lseek(source_fd, 0, os.SEEK_SET)
        fcntl.fcntl(source_fd, fcntl.F_ADD_SEALS,
                    fcntl.F_SEAL_WRITE | fcntl.F_SEAL_SHRINK | fcntl.F_SEAL_GROW | fcntl.F_SEAL_SEAL)
        lifetime_read, lifetime_write = os.pipe2(os.O_CLOEXEC)
        command = [sys.executable, "-I", "-S", str(ROOT / "guardian.py"), str(lifetime_read),
                   str(source_fd), str(lock), str(LIMITS["wallSeconds"] + 1), *_command(source_fd)]
        process = subprocess.Popen(command, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                                   stderr=subprocess.PIPE, env={"LANG": "C.UTF-8"},
                                   pass_fds=(source_fd, lock, lifetime_read),
                                   start_new_session=True, close_fds=True)
        os.close(lifetime_read)
        lifetime_read = None
        os.close(source_fd)
        source_fd = None
        try:
            output, usage = _exchange(process, encoded, cancel or threading.Event())
            process.wait(timeout=1)
            if process.returncode != 0:
                code = "ISOLATION_UNAVAILABLE" if process.returncode == 125 else "RESOURCE_OR_EXECUTION_FAILURE"
                return {"status": "FAILED", "code": code, "usage": usage}
            result = json.loads(output, object_pairs_hook=_unique_object, parse_constant=_invalid_constant)
            if isinstance(result, dict) and set(result) == {"failure"}:
                failure = result["failure"]
                if (isinstance(failure, dict) and set(failure) == {"code", "line"}
                        and failure["code"] in ("SYNTAX_INVALID", "CANDIDATE_EXCEPTION")
                        and type(failure["line"]) is int and 0 <= failure["line"] <= len(source)):
                    return {"status": "FAILED", "code": failure["code"], "line": failure["line"], "usage": usage}
                raise ValueError("failure shape")
            if not isinstance(result, dict) or set(result) != {"declaration", "value"}:
                raise ValueError("protocol shape")
            return {"status": "PASSED", **result, "usage": usage}
        finally:
            # EOF asks the independent subreaper to kill/wait the whole tree.
            # Never SIGKILL the guardian: it owns the lock until cleanup completes.
            os.close(lifetime_write)
            lifetime_write = None
            process.wait()
            for stream in (process.stdin, process.stdout, process.stderr):
                stream.close()
    except InterruptedError:
        return {"status": "FAILED", "code": "CANCELLED"}
    except TimeoutError:
        return {"status": "FAILED", "code": "WALL_LIMIT"}
    except OverflowError:
        return {"status": "FAILED", "code": "OUTPUT_LIMIT"}
    except (UnicodeError, ValueError, RecursionError):
        return {"status": "FAILED", "code": "OUTPUT_INVALID"}
    except (OSError, subprocess.SubprocessError):
        return {"status": "FAILED", "code": "ISOLATION_UNAVAILABLE"}
    finally:
        for descriptor in (lifetime_read, lifetime_write):
            if descriptor is not None:
                os.close(descriptor)
        if source_fd is not None:
            os.close(source_fd)
        if lock is not None:
            os.close(lock)
        _GATE.release()
