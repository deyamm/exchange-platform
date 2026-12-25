"""Test-owned pause points around the real launcher; production code has no test switches."""

import base64
from pathlib import Path
import os
import sys
import time

if __name__ != "__main__":
    from fastapi import FastAPI
    from app.api.v1.strategy_candidate_api import router

    app = FastAPI()
    app.include_router(router)


def pause(directory):
    """Pause at a test-owned file barrier, never inside candidate or production code."""
    (directory / "ready").touch()
    while not (directory / "release").exists():
        time.sleep(0.002)


def main():
    """Keep candidate bytes in process memory and use the unmodified OS execution path."""
    phase = sys.argv[1]
    directory = Path(sys.argv[2])
    if phase == "hold-exec":
        pause(directory)
        os.execv(sys.argv[3], sys.argv[3:])
    if phase == "hold-bwrap":
        # Load only the trusted supervisor; pause after subreaper is established
        # and before its real bwrap Popen. No candidate code runs here.
        import importlib.util
        specification = importlib.util.spec_from_file_location("review_guardian", sys.argv[3])
        guardian = importlib.util.module_from_spec(specification)
        specification.loader.exec_module(guardian)
        spawn = guardian.subprocess.Popen

        def held_bwrap(*args, **kwargs):
            pause(directory)
            return spawn(*args, **kwargs)

        guardian.subprocess.Popen = held_bwrap
        sys.exit(guardian.supervise(int(sys.argv[4]), int(sys.argv[5]), int(sys.argv[6]),
                                   float(sys.argv[7]), sys.argv[8:]))

    from app.service import strategy_sandbox as sandbox

    if phase == "pre-guardian":
        spawn = sandbox.subprocess.Popen

        def held_spawn(command, **kwargs):
            """Delay guardian exec while preserving the real inherited FDs and session."""
            return spawn([sys.executable, "-B", __file__, "hold-exec", str(directory), *command], **kwargs)

        sandbox.subprocess.Popen = held_spawn
    elif phase == "pre-bwrap":
        spawn = sandbox.subprocess.Popen

        def held_guardian(command, **kwargs):
            return spawn([sys.executable, "-B", __file__, "hold-bwrap", str(directory),
                          *command[3:]], **kwargs)

        sandbox.subprocess.Popen = held_guardian
    elif phase == "stalled-service":
        exchange = sandbox._exchange

        def stalled_exchange(*args):
            pause(directory)
            return exchange(*args)

        sandbox._exchange = stalled_exchange
    elif phase == "post-result":
        exchange = sandbox._exchange

        def held_result(*args):
            """Wait after the actual worker/guardian exit, just before returning the result."""
            result = exchange(*args)
            pause(directory)
            return result

        sandbox._exchange = held_result
    result = sandbox.run_candidate(base64.b64decode(sys.argv[3]))
    if result["status"] != "PASSED":
        sys.exit(1)


if __name__ == "__main__":
    main()
