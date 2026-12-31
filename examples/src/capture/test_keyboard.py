# Copyright (c) 2026, Leo Galambos
# SPDX-License-Identifier: BSD-3-Clause
"""Test the keyboard capture runner without starting an emulator."""

from contextlib import ExitStack
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

import keyboard


class RunnerTest(unittest.TestCase):
    def setUp(self):
        """Own an empty output directory for each capture."""
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.output = Path(directory.name)

    def test_child_lifecycle(self):
        """Reap an exited process, stop a live one and propagate spawn failures."""
        log = self.output / "child.log"
        with keyboard.process([sys.executable, "-c", "pass"], log) as child:
            self.assertEqual(0, child.wait(timeout=5))
        with keyboard.process([sys.executable, "-c", "import time; time.sleep(20)"], log) as child:
            self.assertIsNone(child.poll())
        self.assertIsNotNone(child.poll())
        with self.assertRaises(FileNotFoundError):
            with keyboard.process([str(self.output / "missing")], log):
                self.fail("Unexpected process")

    def test_wait(self):
        """Accept immediate readiness, reject premature exit and bound the deadline."""
        with keyboard.process([sys.executable, "-c", "pass"], self.output / "log") as child:
            child.wait(timeout=5)
            keyboard.wait_for(child, lambda: True)
            with self.assertRaises(RuntimeError):
                keyboard.wait_for(child, lambda: False)
        with keyboard.process([sys.executable, "-c", "import time; time.sleep(20)"],
                              self.output / "log") as child:
            with patch("keyboard.time.monotonic", side_effect=[0, 8]):
                with self.assertRaises(TimeoutError):
                    keyboard.wait_for(child, lambda: False)

    def test_display(self):
        """Keep local sockets by default, select TCP explicitly and propagate Xauth failures."""
        for tcp in (False, True):
            with ExitStack() as stack:
                directory = self.output / str(tcp)
                directory.mkdir()
                stack.enter_context(patch("keyboard.subprocess.run"))
                stack.enter_context(patch("keyboard.process"))
                stack.enter_context(patch("keyboard.wait_for"))
                env = keyboard.display(stack, directory, tcp)
                self.assertEqual(tcp, env["DISPLAY"].startswith("127.0.0.1"))
                self.assertEqual(str(directory / "auth"), env["XAUTHORITY"])
        directory = self.output / "failure"
        directory.mkdir()
        with ExitStack() as stack, patch("keyboard.subprocess.run", side_effect=OSError):
            with self.assertRaises(OSError):
                keyboard.display(stack, directory, False)

    def test_trial(self):
        """Exercise a real PTY with one fixture, then reject a wrong event and early exit."""
        echo = """import os, pathlib, sys, time, tty
tty.setraw(0)
log = pathlib.Path(sys.argv[1])
log.write_text('READY\\n')
with log.open('a') as out:
    out.write(os.read(0, 1).hex() + '\\n')
    out.flush()
    while not pathlib.Path(sys.argv[2]).exists():
        time.sleep(0.01)
    out.write('CLOSED\\n')
"""
        for expected in ("61", "62"):
            directory = self.output / expected
            directory.mkdir()
            with patch("keyboard.KEYS", []), patch("keyboard.PASTE", (None, b"a", expected, "")):
                if expected == "61":
                    keyboard.trial("pty", [sys.executable, "-c", echo], directory, {})
                else:
                    with self.assertRaises(ValueError):
                        keyboard.trial("pty", [sys.executable, "-c", echo], directory, {})
        with self.assertRaises(RuntimeError):
            keyboard.trial("pty", [sys.executable, "-c", "pass"], self.output, {})


if __name__ == "__main__":
    unittest.main()
