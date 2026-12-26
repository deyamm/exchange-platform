"""Trusted bootstrap. Install irreversible kernel restrictions before loading candidate code."""

import ctypes
import errno
import inspect
import json
import os
import resource
import runpy
import sys

sys.path.insert(0, "/runtime")
from strategy_sdk import ReadOnlyData, readonly


def restrict():
    """Hard rlimits plus no_new_privs/seccomp: no children, exec, namespace or privilege operations."""
    for kind, amount in ((resource.RLIMIT_CPU, 2), (resource.RLIMIT_AS, 268435456),
                         (resource.RLIMIT_NOFILE, 32), (resource.RLIMIT_CORE, 0),
                         (resource.RLIMIT_FSIZE, 0), (resource.RLIMIT_NPROC, 1)):
        resource.setrlimit(kind, (amount, amount))
    libc = ctypes.CDLL(None, use_errno=True)
    if libc.prctl(38, 1, 0, 0, 0) != 0:
        raise RuntimeError("no_new_privs unavailable")
    seccomp = ctypes.CDLL("libseccomp.so.2", use_errno=True)
    seccomp.seccomp_init.argtypes = [ctypes.c_uint32]
    seccomp.seccomp_init.restype = ctypes.c_void_p
    seccomp.seccomp_rule_add.argtypes = [ctypes.c_void_p, ctypes.c_uint32, ctypes.c_int, ctypes.c_uint]
    seccomp.seccomp_syscall_resolve_name.argtypes = [ctypes.c_char_p]
    seccomp.seccomp_syscall_resolve_name.restype = ctypes.c_int
    seccomp.seccomp_load.argtypes = [ctypes.c_void_p]
    seccomp.seccomp_release.argtypes = [ctypes.c_void_p]
    context = seccomp.seccomp_init(0x7FFF0000)  # SCMP_ACT_ALLOW
    if not context:
        raise RuntimeError("seccomp unavailable")
    try:
        for name in ("clone", "clone3", "fork", "vfork", "execve", "execveat", "unshare", "setns",
                     "mount", "umount2", "pivot_root", "chroot", "ptrace", "process_vm_readv", "process_vm_writev",
                     "bpf", "perf_event_open", "userfaultfd", "keyctl", "add_key", "request_key", "open_by_handle_at",
                     "socket", "socketpair", "io_uring_setup", "reboot", "kexec_load", "init_module", "finit_module"):
            number = seccomp.seccomp_syscall_resolve_name(name.encode())
            if number >= 0 and seccomp.seccomp_rule_add(context, 0x00050000 | errno.EPERM, number, 0) != 0:
                raise RuntimeError("seccomp rule failure")
        if seccomp.seccomp_load(context) != 0:
            raise RuntimeError("seccomp load failure")
    finally:
        seccomp.seccomp_release(context)


def main():
    """All import/inspection/custom validation/lifecycle execution is inside the same OS boundary."""
    restrict()
    # The coordinator already bounds each trusted profile. Parse even its largest
    # admitted envelope under the same hard memory/CPU limits as candidate code.
    request = json.load(sys.stdin)
    namespace = runpy.run_path("/work/candidate.py", run_name="strategy_candidate")
    declaration = namespace["STRATEGY_DECLARATION"]
    for name, count in (("validate_parameters", 1), ("initialize", 2), ("on_event", 4), ("finish", 2)):
        function = namespace.get(name)
        if not inspect.isfunction(function):
            raise ValueError("INTERFACE_REQUIRED")
        signature = inspect.signature(function)
        if len(signature.parameters) != count or any(
                parameter.kind not in (parameter.POSITIONAL_ONLY, parameter.POSITIONAL_OR_KEYWORD)
                or parameter.default is not parameter.empty for parameter in signature.parameters.values()):
            raise ValueError("INTERFACE_SIGNATURE")
    value = None
    if request["operation"] in ("trial", "event"):
        if declaration != request["declaration"]:
            raise ValueError("DECLARATION_CHANGED")
        parameters = readonly(request["parameters"])
        context = readonly(request["context"])
        if namespace["validate_parameters"](parameters) is not None:
            raise ValueError("VALIDATOR_MUST_RETURN_NONE")
        state = (request["priorState"] if request["operation"] == "event" and request["priorState"] is not None
                 else namespace["initialize"](context, parameters))
        if not isinstance(state, dict):
            raise ValueError("STATE_MUST_BE_OBJECT")
        sdk = ReadOnlyData(request["sampleRows"], request["context"]["logicalTime"])
        value = namespace["on_event"](context, parameters, state, sdk)
        if namespace["finish"](context, state) is not None:
            raise ValueError("FINISH_MUST_RETURN_NONE")
    json.dump({"declaration": declaration, "value": value}, sys.stdout, allow_nan=False, ensure_ascii=False)


if __name__ == "__main__":
    try:
        main()
    except SyntaxError as invalid:
        # Only a bounded line number crosses the boundary; never echo source text or paths.
        json.dump({"failure": {"code": "SYNTAX_INVALID", "line": invalid.lineno or 0}}, sys.stdout)
    except Exception:
        json.dump({"failure": {"code": "CANDIDATE_EXCEPTION", "line": 0}}, sys.stdout)
