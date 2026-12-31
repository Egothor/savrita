# Copyright (c) 2026, Leo Galambos
# SPDX-License-Identifier: BSD-3-Clause
"""Exercise JLine and Savrita rendering with XTEST or injected PTY bytes."""

import argparse
import contextlib
import fcntl
import os
from pathlib import Path
import pty
import secrets
import signal
import struct
import subprocess
import sys
import tempfile
import termios
import time

# Gesture, equivalent byte fixture, decoded event and dispatch state.
# State records help calls, export calls, menu, submenu, focus and editor bytes.
FIELD = "1 1 false false field"
MODAL = "1 1 false false modal"
KEYS = [
    ("F1", b"\x1bOP", "FUNCTION 0 4631", "1 0 false false field"),
    ("alt+h", b"\x1bh", "MNEMONIC 2 68", "1 0 true false menu"),
    ("e", b"e", "TEXT 0 65", "1 0 true true menu"),
    ("c", b"c", "TEXT 0 63", FIELD),
    ("F2", b"\x1bOQ", "FUNCTION 0 4632", MODAL),
    ("F1", b"\x1bOP", "FUNCTION 0 4631", MODAL),
    ("Escape", b"\x1b", "ESCAPE 0", FIELD),
    ("alt+s", b"\x1bs", "MNEMONIC 2 73", FIELD),
    ("F4", b"\x1bOS", "FUNCTION 0 4634", FIELD),
    ("alt+w", b"\x1bw", "MNEMONIC 2 77", FIELD),
    ("F9", b"\x1b[20~", "FUNCTION 0 4639", FIELD),
    ("alt+c", b"\x1bc", "MNEMONIC 2 63", FIELD),
    ("F12", b"\x1b[24~", "FUNCTION 0 463132", FIELD),
    ("ctrl+Left", b"\x1b[1;5D", "LEFT 4", FIELD),
    ("shift+Tab", b"\x1b[Z", "PREVIOUS 1", "1 1 false false button"),
    ("Tab", b"\t", "NEXT 0", FIELD),
    ("a", b"a", "TEXT 0 61", FIELD + " 61"),
]
PASTE = (None, b"\x1b[200~h\xe2\x82\xac\x1b[201~", "PASTE_TEXT 0 68e282ac", FIELD + " 6168e282ac")


@contextlib.contextmanager
def process(command, log, **options):
    """Run command with stderr in log and stop its isolated group on exit."""
    with log.open("wb") as stream:
        child = subprocess.Popen(command, start_new_session=True, stderr=stream, **options)
        try:
            yield child
        finally:
            if child.poll() is None:
                os.killpg(child.pid, signal.SIGTERM)
                try:
                    child.wait(timeout=2)
                except subprocess.TimeoutExpired:
                    os.killpg(child.pid, signal.SIGKILL)
                    child.wait()


def wait_for(child, condition):
    """Wait for condition while child runs, raising on premature exit or timeout."""
    deadline = time.monotonic() + 8
    while not condition():
        if child.poll() is not None:
            raise RuntimeError(f"Exited {child.returncode} before expected event")
        if time.monotonic() >= deadline:
            raise TimeoutError("Missing terminal response")
        time.sleep(0.03)


def display(stack, directory, tcp):
    """Register a private X server with stack, using directory for settings and tcp for transport."""
    env = os.environ.copy()
    env.update(XAUTHORITY=str(directory / "auth"), LIBGL_ALWAYS_SOFTWARE="1",
               QT_QPA_PLATFORM="xcb", GDK_BACKEND="x11")
    env.pop("WAYLAND_DISPLAY", None)
    env.pop("DBUS_SESSION_BUS_ADDRESS", None)
    for name in ("XDG_RUNTIME_DIR", "XDG_CONFIG_HOME", "XDG_DATA_HOME", "XDG_CACHE_HOME"):
        path = directory / name
        path.mkdir(mode=0o700)
        env[name] = str(path)
    number = 100 + secrets.randbelow(400)
    env["DISPLAY"] = ("127.0.0.1" if tcp else "") + f":{number}"
    Path(env["XAUTHORITY"]).touch(mode=0o600)
    subprocess.run(["xauth", "add", env["DISPLAY"], "MIT-MAGIC-COOKIE-1", secrets.token_hex(16)],
                   env=env, check=True)
    transport = ["-listen", "tcp", "-nolisten", "unix", "-nolisten", "local"] if tcp else ["-nolisten", "tcp"]
    server = stack.enter_context(process(["Xvfb", f":{number}", "-screen", "0", "1280x800x24",
                                          "-auth", env["XAUTHORITY"], *transport],
                                         directory / "Xvfb.log", env=env))
    wait_for(server, lambda: subprocess.run(["xdpyinfo"], env=env, stdout=subprocess.DEVNULL,
                                           stderr=subprocess.DEVNULL).returncode == 0)
    return env


def trial(profile, command, output, env):
    """Run command for profile with env and store checked events and screenshots in output."""
    log = output / f"{profile}.events"
    finish = output / f"{profile}.finish"
    rows = KEYS + [PASTE] if profile == "pty" else KEYS
    palette = {"pty": "MONO", "xterm": "ANSI256", "kitty": "RGB", "konsole": "RGB"}[profile]
    args = [*command, str(log), str(finish), str(len(rows)), palette]
    launch = {
        "xterm": ["xterm", "-u8", "-tn", "xterm-256color", "-geometry", "80x24",
                  "-fa", "DejaVu Sans Mono", "-fs", "12", "-e"],
        "kitty": ["kitty", "--config", "NONE", "-o", "linux_display_server=x11",
                  "-o", "initial_window_width=80c", "-o", "initial_window_height=24c",
                  "-o", "remember_window_size=no"],
        "konsole": ["konsole", "--separate", "--builtin-profile",
                    "--hide-menubar", "--hide-tabbar", "--notransparency", "-e"],
    }
    if profile == "konsole" and env["DISPLAY"].startswith(":"):
        launch["konsole"][:0] = ["dbus-run-session", "--"]
    options = dict(env=env, stdout=subprocess.DEVNULL)
    with contextlib.ExitStack() as stack:
        if profile == "pty":
            master, slave = pty.openpty()
            stack.callback(os.close, master)
            stack.callback(os.close, slave)
            fcntl.ioctl(slave, termios.TIOCSWINSZ, struct.pack("HHHH", 24, 80, 0, 0))
            options.update(stdin=slave, stdout=slave, env=dict(env, TERM="xterm-256color"))
        child = stack.enter_context(process([*launch.get(profile, []), *args],
                                            output / f"{profile}.log", **options))
        wait_for(child, lambda: log.exists() and "READY" in log.read_text())
        if profile != "pty":
            def xdo(*args):
                return subprocess.check_output(["xdotool", *args], env=env, text=True).strip()
            window = xdo("search", "--onlyvisible", "--class", "XTerm|kitty|konsole").splitlines()[0]
            xdo("windowfocus", "--sync", window)
            # Let the emulator's initial size notification disappear before capturing it.
            time.sleep(1.0)
        for index, (gesture, data, decoded, state) in enumerate(rows, 1):
            if profile == "pty":
                os.write(master, data)
            else:
                xdo("key", "--clearmodifiers", gesture)
            wait_for(child, lambda: len(log.read_text().splitlines()) > index)
            actual = log.read_text().splitlines()[index].strip()
            expected = decoded + " " + state
            if actual.split() != expected.split():
                raise ValueError(f"{gesture or 'paste'} expected {expected}, received {actual}")
            if profile != "pty" and gesture in ("e", "F2", "a"):
                suffix = {"e": "menu", "F2": "modal", "a": "editor"}[gesture]
                time.sleep(0.2)
                image = output / f"{profile}-{suffix}.png"
                subprocess.run(["import", "-window", window, str(image)], env=env, check=True, timeout=5)
        finish.touch()
        if child.wait(timeout=6) != 0 or log.read_text().splitlines()[-1] != "CLOSED":
            raise RuntimeError("Terminal session did not close normally")
        print(f"PASS {profile} {len(rows)} events")


def main():
    """Compile the probe and return a nonzero status if any selected profile fails."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("classpath", help="Output of :terminal:exampleClasspath")
    parser.add_argument("--tcp", action="store_true",
                        help="Use authenticated TCP Xvfb on a trusted network")
    parser.add_argument("--profiles", nargs="+", choices=["pty", "xterm", "kitty", "konsole"],
                        default=["pty", "xterm", "kitty", "konsole"])
    args = parser.parse_args()
    output = Path(tempfile.mkdtemp(prefix="keyboard-", dir=Path("build").resolve()))
    print(output, flush=True)
    source = Path(__file__).with_name("KeyboardTrial.java")
    subprocess.run(["javac", "-cp", args.classpath, "-d", str(output), str(source)], check=True)
    command = ["java", "-cp", str(output) + os.pathsep + args.classpath, "KeyboardTrial"]
    failed = False
    for profile in args.profiles:
        try:
            with contextlib.ExitStack() as stack:
                env = os.environ.copy()
                if profile != "pty":
                    directory = Path(stack.enter_context(tempfile.TemporaryDirectory()))
                    env = display(stack, directory, args.tcp)
                trial(profile, command, output, env)
        except (OSError, RuntimeError, ValueError, subprocess.SubprocessError) as error:
            print(f"FAIL {profile} {error}", file=sys.stderr)
            failed = True
    return int(failed)


if __name__ == "__main__":
    sys.exit(main())
