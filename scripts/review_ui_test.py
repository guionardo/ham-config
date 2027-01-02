#!/usr/bin/env python3
"""Exercise the debug review scenarios on a dedicated, idle Android emulator."""
import argparse
import re
import subprocess
import time
import uuid
import xml.etree.ElementTree as ET

from capture_ui import PACKAGE, run


def exercise(serial):
    if not re.fullmatch(r"emulator-\d+", serial):
        raise ValueError("Use a dedicated emulator serial.")
    adb = ["adb", "-s", serial]
    remote = "/data/local/tmp/ham-review-" + uuid.uuid4().hex + ".xml"

    def start(scenario):
        run(adb + [
            "shell", "am", "start", "-W", "-S", "-n",
            PACKAGE + "/.debug.DiagnosticSimulationActivity",
            "--es", "scenario", scenario, "--es", "locale", "en-US",
        ])

    def screen(*expected):
        deadline = time.monotonic() + 55
        labels = {}
        while time.monotonic() < deadline:
            focus = run(adb + ["shell", "dumpsys", "window"]).decode()
            if not any("mCurrentFocus=" in line and PACKAGE + "/" in line for line in focus.splitlines()):
                continue
            try:
                run(adb + ["shell", "rm", "-f", remote])
                run(adb + ["shell", "uiautomator", "dump", remote])
                root = ET.fromstring(run(adb + ["exec-out", "cat", remote]))
            except (subprocess.CalledProcessError, ET.ParseError):
                continue
            labels = {
                node.get("text"): node for node in root.iter("node")
                if node.get("package") == PACKAGE and node.get("bounds") != "[0,0][0,0]"
            }
            if all(text in labels for text in expected):
                return labels
        missing = [label for label in expected if label not in labels]
        raise AssertionError(f"Missing visible labels {missing}")

    def tap(*expected):
        node = screen(*expected)[expected[-1]]
        left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds")))
        run(adb + ["shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2)])

    try:
        start("review-invalid")
        invalid = screen("CHIRP CSV preview", "Position 1 · Duplicate position.", "Cancel")
        if any(label in invalid for label in ("Merge", "Replace", "Apply to draft")):
            raise AssertionError("Invalid file offered an import action")
        tap("CHIRP CSV preview", "Cancel")
        screen("Channels", "6 active channels · 3 editable settings")
        print("Invalid CSV and cancellation passed", flush=True)

        for mode, count in (("Merge", 8), ("Replace", 3)):
            start("review-import")
            tap("CHIRP CSV preview", "Occupied positions (1)", mode)
            tap("Review changes", mode, "Apply to draft")
            screen("Channels", f"{count} active channels · 3 editable settings")
            print(mode, "passed", flush=True)

        start("review-write")
        tap("Confirm radio write", "uv5r-simulated.img", "Write to radio", "Cancel")
        screen("Channels", "3 active channels · 3 editable settings")
        print("Write confirmation and cancellation passed", flush=True)
    finally:
        run(adb + ["shell", "rm", "-f", remote])


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    exercise(parser.parse_args().serial)
