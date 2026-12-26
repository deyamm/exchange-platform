"""Kernel dead-state observations must not masquerade as surviving execution."""

import unittest
from unittest.mock import patch

from tests import test_strategy_sandbox_lifecycle as lifecycle


class StrategyProcessObservationTest(unittest.TestCase):
    def test_dead_missing_and_reused_pids_are_distinguished_from_live_states(self):
        handles = {123: "start"}
        for state in ("Z", "X", "x"):
            with self.subTest(state=state), patch.object(lifecycle, "process_state", return_value=("start", state)):
                self.assertEqual(set(), lifecycle.live_handles(handles))
        for state in ("R", "S", "D", "T", "t", "I"):
            with self.subTest(state=state), patch.object(lifecycle, "process_state", return_value=("start", state)):
                self.assertEqual({123}, lifecycle.live_handles(handles))
        for result in (None, ("different-start", "S")):
            with self.subTest(result=result), patch.object(lifecycle, "process_state", return_value=result):
                self.assertEqual(set(), lifecycle.live_handles(handles))

    def test_zombie_to_dead_transition_is_not_a_revived_descendant(self):
        # Linux /proc stat exposes X (dead) after a zombie can have been observed.
        with patch.object(lifecycle, "process_state", side_effect=[
                ("start", "S"), ("start", "Z"), ("start", "X")]), \
                patch.object(lifecycle, "observe_tree"), \
                patch.object(lifecycle.time, "monotonic", return_value=0):
            lifecycle.StrategySandboxLifecycleTest().wait_reclaimed({123: "start"})

    def test_running_blocked_and_stopped_descendants_still_fail_the_three_second_bound(self):
        for state in ("R", "S", "D", "T", "t"):
            with self.subTest(state=state), \
                    patch.object(lifecycle, "process_state", return_value=("start", state)), \
                    patch.object(lifecycle, "observe_tree"), \
                    patch.object(lifecycle.time, "sleep"), \
                    patch.object(lifecycle.time, "monotonic", side_effect=[0, 0, 3.01, 3.02]):
                with self.assertRaisesRegex(AssertionError, "live descendants survived"):
                    lifecycle.StrategySandboxLifecycleTest().wait_reclaimed({123: "start"})
