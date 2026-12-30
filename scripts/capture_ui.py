#!/usr/bin/env python3
"""Capture a provisional Android UI screenshot; publish only after visual review."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import struct
import subprocess
import tempfile
import time
import uuid
import xml.etree.ElementTree as ET
import zlib

PACKAGE = "org.hamconfig"
SLUG = re.compile(r"[a-z0-9]+(?:-[a-z0-9]+)*\Z")
PNG_SIGNATURE = b"\x89PNG\r\n\x1a\n"


class CaptureError(Exception):
    pass


def run(command, timeout=15):
    return subprocess.run(command, check=True, capture_output=True, timeout=timeout).stdout


def device_serial(requested):
    if requested:
        return requested
    if os.environ.get("ANDROID_SERIAL"):
        return os.environ["ANDROID_SERIAL"]
    lines = run(["adb", "devices"]).decode().splitlines()[1:]
    devices = [line.split() for line in lines if "\t" in line]
    if len(devices) != 1 or devices[0][1] != "device":
        raise CaptureError("Select one authorized ADB transport with --serial.")
    return devices[0][0]


def normalized(value):
    return " ".join(value.split())


def inspect_hierarchy(xml, title, markers, prefixes, selected):
    try:
        root = ET.fromstring(xml)
    except ET.ParseError as exc:
        raise CaptureError("UI hierarchy is not valid XML.") from exc
    nodes = [
        node for node in root.iter("node")
        if node.get("package") == PACKAGE and node.get("visible-to-user", "true") != "false"
    ]
    if not nodes:
        raise CaptureError("No visible Ham Config nodes.")
    labels = {
        normalized(node.get(attribute, ""))
        for node in nodes for attribute in ("text", "content-desc")
    } - {""}
    if normalized(title) not in labels:
        raise CaptureError("Expected screen title not visible: " + title)
    for marker in markers:
        if normalized(marker) not in labels:
            raise CaptureError("Expected contextual marker not visible: " + marker)
    for prefix in prefixes:
        if not any(label.startswith(normalized(prefix)) for label in labels):
            raise CaptureError("Expected contextual prefix not visible: " + prefix)
    if selected and not any(
        node.get("selected") == "true" and normalized(selected) in {
            normalized(node.get("text", "")), normalized(node.get("content-desc", ""))
        }
        for node in nodes
    ):
        raise CaptureError("Expected selected destination not exposed: " + selected)
    # Ignore system/status-bar nodes; detect changes in app content, bounds and selection.
    return tuple(
        tuple(node.get(key, "") for key in (
            "class", "resource-id", "text", "content-desc", "bounds",
            "selected", "checked", "enabled", "focused",
        ))
        for node in nodes
    )


def png_info(data):
    if not data.startswith(PNG_SIGNATURE):
        raise CaptureError("ADB did not return a PNG.")
    offset = len(PNG_SIGNATURE)
    dimensions = None
    image_data = False
    while offset + 12 <= len(data):
        length, kind = struct.unpack_from(">I4s", data, offset)
        end = offset + 12 + length
        if end > len(data):
            break
        payload = data[offset + 8:end - 4]
        crc = struct.unpack_from(">I", data, end - 4)[0]
        if zlib.crc32(kind + payload) & 0xffffffff != crc:
            raise CaptureError("PNG checksum failed.")
        if kind == b"IHDR" and offset == 8 and length == 13:
            dimensions = struct.unpack_from(">II", payload)
        elif kind == b"IDAT":
            image_data = True
        elif kind == b"IEND":
            if dimensions and all(dimensions) and image_data and length == 0 and end == len(data):
                return dimensions
            break
        offset = end
    raise CaptureError("PNG is incomplete or invalid.")


def capture(args):
    if not args.expect and not args.expect_prefix:
        raise CaptureError("Provide at least one screen-specific --expect or --expect-prefix.")
    generic = {"ham config", "radio", "channels", "settings", "backups", "diagnostics", "about",
               normalized(args.title).casefold()}
    if any(normalized(m).casefold() in generic or not normalized(m)
           for m in args.expect + args.expect_prefix):
        raise CaptureError("Contextual markers must differ from the title and navigation labels.")
    serial = device_serial(args.serial)
    adb = ["adb", "-s", serial]
    if run(adb + ["get-state"]).strip() != b"device":
        raise CaptureError("ADB device is not ready.")
    remote = "/data/local/tmp/ham-config-ui-" + uuid.uuid4().hex + ".xml"
    deadline = time.monotonic() + args.timeout
    last_error = "Screen did not stabilize."

    def command(*parts):
        remaining = deadline - time.monotonic()
        if remaining <= 0:
            raise CaptureError("Capture deadline exceeded.")
        return run(adb + list(parts), timeout=remaining)

    def snapshot():
        focus = command("shell", "dumpsys", "window").decode(errors="replace")
        focused = [line for line in focus.splitlines() if "mCurrentFocus=" in line]
        if not focused or not any(re.search(r"[\s{]org\.hamconfig/", line) for line in focused):
            raise CaptureError("Ham Config is not the focused window.")
        # Some UIAutomator failures exit successfully; never read an earlier dump.
        command("shell", "rm", "-f", remote)
        command("shell", "uiautomator", "dump", remote)
        xml = command("exec-out", "cat", remote)
        return inspect_hierarchy(xml, args.title, args.expect, args.expect_prefix, args.selected)

    try:
        while time.monotonic() < deadline:
            try:
                first = snapshot()
                time.sleep(min(0.4, max(0, deadline - time.monotonic())))
                before = snapshot()
                if before != first:
                    raise CaptureError("UI changed while waiting for stabilization.")
                data = command("exec-out", "screencap", "-p")
                width, height = png_info(data)
                after = snapshot()
                if before != after:
                    raise CaptureError("UI changed during screenshot capture.")
                filename = f"{args.layout}-{args.theme}-{args.screen}-{args.state}.png"
                candidate = Path(tempfile.mkdtemp(prefix="ham-config-ui-"))
                (candidate / "capture.png").write_bytes(data)
                metadata = {
                    "filename": filename,
                    "screen": args.screen,
                    "title": args.title,
                    "layout_claim": args.layout,
                    "theme_claim": args.theme,
                    "state_claim": args.state,
                    "expected_labels": args.expect,
                    "expected_prefixes": args.expect_prefix,
                    "expected_selected": args.selected,
                    "width": width,
                    "height": height,
                    "sha256": hashlib.sha256(data).hexdigest(),
                    "hierarchy_check": "stable before and after capture",
                    "visual_review": "pending",
                }
                (candidate / "metadata.json").write_text(json.dumps(metadata, indent=2) + "\n")
                print(candidate)
                return
            except (CaptureError, subprocess.SubprocessError) as exc:
                last_error = str(exc)
                time.sleep(min(0.4, max(0, deadline - time.monotonic())))
        raise CaptureError("No validated candidate: " + last_error)
    finally:
        try:
            run(adb + ["shell", "rm", "-f", remote], timeout=5)
        except (OSError, subprocess.SubprocessError):
            pass


def publish(args):
    if not args.visual_confirmed:
        raise CaptureError("Inspect capture.png visually, then attest with --visual-confirmed.")
    candidate = Path(args.candidate)
    metadata = json.loads((candidate / "metadata.json").read_text())
    data = (candidate / "capture.png").read_bytes()
    width, height = png_info(data)
    digest = hashlib.sha256(data).hexdigest()
    if (digest != metadata.get("sha256") or
            (width, height) != (metadata.get("width"), metadata.get("height")) or
            metadata.get("hierarchy_check") != "stable before and after capture"):
        raise CaptureError("Candidate does not match capture metadata.")
    filename = metadata.get("filename", "")
    if not re.fullmatch(r"(compact|wide)-(light|dark)-[a-z0-9]+(?:-[a-z0-9]+)+\.png", filename):
        raise CaptureError("Invalid evidence filename.")
    output = Path(args.output_dir)
    output.mkdir(parents=True, exist_ok=True)
    target = output / filename
    for existing in output.glob("*.png"):
        if existing != target and hashlib.sha256(existing.read_bytes()).hexdigest() == digest:
            raise CaptureError("Identical image already exists as " + existing.name)
    if target.exists() and not args.replace:
        raise CaptureError("Evidence exists; use --replace after reviewing the replacement.")
    # Preserve the original bytes. Publish atomically when replacing existing evidence.
    if args.replace:
        with tempfile.NamedTemporaryFile(dir=output, prefix=".capture-", delete=False) as stream:
            temporary = Path(stream.name)
            stream.write(data)
        try:
            os.replace(temporary, target)
        finally:
            temporary.unlink(missing_ok=True)
    else:
        with target.open("xb") as stream:
            stream.write(data)
    print(target)
    print("SHA-256:", digest)
    print("Hierarchy checked; visual review attested by caller. Record the result in the README.")


def slug(value):
    if not SLUG.fullmatch(value):
        raise argparse.ArgumentTypeError("Use lowercase letters, digits and hyphens.")
    return value


def positive_timeout(value):
    seconds = float(value)
    if not 1 <= seconds <= 300:
        raise argparse.ArgumentTypeError("Timeout must be between 1 and 300 seconds.")
    return seconds


def parser():
    root = argparse.ArgumentParser(description=__doc__)
    commands = root.add_subparsers(dest="command", required=True)
    take = commands.add_parser("capture", help="Capture a provisional, hierarchy-checked PNG.")
    take.add_argument("--serial")
    take.add_argument("--screen", required=True, type=slug)
    take.add_argument("--title", required=True, help="Exact visible screen or dialog title.")
    take.add_argument("--layout", required=True, choices=("compact", "wide"))
    take.add_argument("--theme", required=True, choices=("light", "dark"))
    take.add_argument("--state", required=True, type=slug)
    take.add_argument("--expect", action="append", default=[], help="Exact contextual label; repeatable.")
    take.add_argument("--expect-prefix", action="append", default=[], help="Contextual label prefix; repeatable.")
    take.add_argument("--selected", help="Exact selected accessibility label, when exposed.")
    take.add_argument("--timeout", type=positive_timeout, default=45)
    take.set_defaults(handler=capture)
    save = commands.add_parser("publish", help="Publish only after inspecting the candidate visually.")
    save.add_argument("candidate")
    save.add_argument("--output-dir", required=True)
    save.add_argument("--visual-confirmed", action="store_true")
    save.add_argument("--replace", action="store_true")
    save.set_defaults(handler=publish)
    return root


def main():
    args = parser().parse_args()
    try:
        args.handler(args)
    except (CaptureError, OSError, ValueError, subprocess.SubprocessError) as exc:
        raise SystemExit("capture-ui: " + str(exc)) from exc


if __name__ == "__main__":
    main()
