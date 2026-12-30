"""Host-only qualification for the capture guard (no Android SDK or ADB needed)."""
from contextlib import redirect_stdout
import hashlib
import importlib.util
import io
import json
from pathlib import Path
import struct
import tempfile
from types import SimpleNamespace
import unittest
from unittest.mock import patch
import zlib

SCRIPT = Path(__file__).resolve().parents[1] / "capture_ui.py"
SPEC = importlib.util.spec_from_file_location("capture_ui", SCRIPT)
capture_ui = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(capture_ui)


def hierarchy(title="Channels", marker="Add channel", selected="true", package="org.hamconfig"):
    return f'''<hierarchy>
      <node package="{package}" text="{title}" bounds="[0,0][100,100]" />
      <node package="{package}" text="Channels" selected="{selected}" bounds="[0,100][100,200]" />
      <node package="{package}" text="{marker}" bounds="[0,200][100,300]" />
    </hierarchy>'''.encode()


def png():
    def chunk(kind, payload):
        return (struct.pack(">I", len(payload)) + kind + payload
                + struct.pack(">I", zlib.crc32(kind + payload) & 0xffffffff))
    return (capture_ui.PNG_SIGNATURE
            + chunk(b"IHDR", struct.pack(">IIBBBBB", 1, 1, 8, 2, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(b"\x00\x00\x00\x00"))
            + chunk(b"IEND", b""))


class HierarchyTest(unittest.TestCase):
    def test_matching_screen(self):
        self.assertTrue(capture_ui.inspect_hierarchy(
            hierarchy(), "Channels", ["Add channel"], [], "Channels"))

    def test_navigation_label_alone_does_not_validate_wrong_screen(self):
        with self.assertRaises(capture_ui.CaptureError):
            capture_ui.inspect_hierarchy(
                hierarchy(title="Radio", marker="Open Diagnostics", selected="false"),
                "Channels", ["Add channel"], [], None)

    def test_external_app_and_unselected_destination_rejected(self):
        with self.assertRaises(capture_ui.CaptureError):
            capture_ui.inspect_hierarchy(
                hierarchy(package="another.app"), "Channels", ["Add channel"], [], None)
        with self.assertRaises(capture_ui.CaptureError):
            capture_ui.inspect_hierarchy(
                hierarchy(selected="false"), "Channels", ["Add channel"], [], "Channels")

    def test_dynamic_prefix_and_signature_change(self):
        first = capture_ui.inspect_hierarchy(
            hierarchy(marker="Channels (18)"), "Channels", [], ["Channels ("], None)
        second = capture_ui.inspect_hierarchy(
            hierarchy(marker="Channels (19)"), "Channels", [], ["Channels ("], None)
        self.assertNotEqual(first, second)


class CaptureTest(unittest.TestCase):
    def test_capture_creates_candidate_not_final_evidence(self):
        def fake_run(command, timeout=15):
            if command[-1] == "get-state":
                return b"device\n"
            if command[-2:] == ["dumpsys", "window"]:
                return b"mCurrentFocus=Window{123 u0 org.hamconfig/org.hamconfig.MainActivity}"
            if "cat" in command:
                return hierarchy()
            if command[-2:] == ["screencap", "-p"]:
                return png()
            return b""

        args = SimpleNamespace(
            serial="test-device", screen="channels", title="Channels",
            layout="compact", theme="light", state="loaded", expect=["Add channel"],
            expect_prefix=[], selected="Channels", timeout=5,
        )
        with tempfile.TemporaryDirectory() as directory:
            candidate = Path(directory) / "candidate"
            candidate.mkdir()
            with patch.object(capture_ui, "run", side_effect=fake_run), \
                    patch.object(capture_ui.time, "sleep"), \
                    patch.object(capture_ui.tempfile, "mkdtemp", return_value=str(candidate)), \
                    redirect_stdout(io.StringIO()):
                capture_ui.capture(args)
            self.assertEqual((candidate / "capture.png").read_bytes(), png())
            metadata = json.loads((candidate / "metadata.json").read_text())
            self.assertEqual(metadata["filename"], "compact-light-channels-loaded.png")
            self.assertEqual(metadata["visual_review"], "pending")
            self.assertFalse((candidate / metadata["filename"]).exists())

    def test_reject_generic_title_as_only_context(self):
        args = SimpleNamespace(title="Channels", expect=["Channels"], expect_prefix=[])
        with self.assertRaises(capture_ui.CaptureError):
            capture_ui.capture(args)

    def test_changed_ui_during_capture_is_not_published(self):
        args = SimpleNamespace(
            serial="test-device", screen="channels", title="Channels",
            layout="compact", theme="light", state="loaded", expect=["Add channel"],
            expect_prefix=[], selected=None, timeout=1,
        )
        seen = iter([hierarchy(), hierarchy(), hierarchy(selected="false")])

        def fake_run(command, timeout=15):
            if command[-1] == "get-state":
                return b"device\n"
            if command[-2:] == ["dumpsys", "window"]:
                return b"mCurrentFocus=Window{123 u0 org.hamconfig/.MainActivity}"
            if "cat" in command:
                return next(seen)
            if command[-2:] == ["screencap", "-p"]:
                return png()
            return b""

        # Avoid a second loop by representing the deadline at retry time.
        current = [0.0]

        def timed_run(command, timeout=15):
            value = fake_run(command, timeout)
            if "cat" in command and b'selected="false"' in value:
                current[0] = 2.0
            return value

        with patch.object(capture_ui, "run", side_effect=timed_run), \
                patch.object(capture_ui.time, "sleep"), \
                patch.object(capture_ui.time, "monotonic", side_effect=lambda: current[0]), \
                patch.object(capture_ui.tempfile, "mkdtemp") as create:
            with self.assertRaises(capture_ui.CaptureError):
                capture_ui.capture(args)
            create.assert_not_called()


class PublishTest(unittest.TestCase):
    def test_png_validation(self):
        self.assertEqual(capture_ui.png_info(png()), (1, 1))
        with self.assertRaises(capture_ui.CaptureError):
            capture_ui.png_info(png()[:-4])
        with self.assertRaises(capture_ui.CaptureError):
            capture_ui.png_info(b"not a png")

    def test_publish_requires_attestation_and_rejects_duplicates(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            candidate = root / "candidate"
            candidate.mkdir()
            data = png()
            (candidate / "capture.png").write_bytes(data)
            metadata = {
                "filename": "compact-light-channels-loaded.png",
                "width": 1, "height": 1,
                "sha256": hashlib.sha256(data).hexdigest(),
                "hierarchy_check": "stable before and after capture",
            }
            (candidate / "metadata.json").write_text(json.dumps(metadata))
            args = SimpleNamespace(
                candidate=candidate, output_dir=root / "out",
                visual_confirmed=False, replace=False,
            )
            with self.assertRaises(capture_ui.CaptureError):
                capture_ui.publish(args)
            args.visual_confirmed = True
            with redirect_stdout(io.StringIO()):
                capture_ui.publish(args)
            target = args.output_dir / metadata["filename"]
            self.assertEqual(target.read_bytes(), data)
            with self.assertRaises(capture_ui.CaptureError):
                capture_ui.publish(args)
            metadata["filename"] = "compact-light-radio-loaded.png"
            (candidate / "metadata.json").write_text(json.dumps(metadata))
            with self.assertRaises(capture_ui.CaptureError):
                capture_ui.publish(args)


if __name__ == "__main__":
    unittest.main()
