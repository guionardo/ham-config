import importlib.util
from pathlib import Path
import subprocess
import unittest
from unittest.mock import patch

SCRIPT = Path(__file__).resolve().parents[1] / "ci_classify_changes.py"
SPEC = importlib.util.spec_from_file_location("ci_classify_changes", SCRIPT)
ci = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(ci)


def diff(*changes):
    return b"".join(status.encode() + b"\0" + path.encode() + b"\0"
                    for status, path in changes)


class ClassifyChangesTest(unittest.TestCase):
    def test_documentation_only(self):
        raw = diff(("M", "AGENTS.md"), ("A", "docs/testing/example.md"),
                   ("D", "docs/screenshots/old image.png"),
                   ("A", "docs/testing/br-nominal-review/2026-12-31.1/review-status.tsv"),
                   ("A", "docs/testing/br-nominal-review/2026-12-31.1/checksums.sha256"),
                   ("M", ".planning/roadmap.md"))
        self.assertFalse(ci.classify_diff(raw).build_required)

    def test_mixed_changes_force_build(self):
        for path in (
            "app/src/main/java/org/hamconfig/MainActivity.kt",
            "app/src/main/res/values/strings.xml",
            "app/src/test/resources/test-data/README.md",
            "app/src/test/resources/test-data/br-nominal/segments.tsv",
            "gradle/libs.versions.toml", "build.gradle.kts",
            ".github/workflows/ci.yml", "scripts/ci_classify_changes.py",
            "docs/tools/build.py", "docs/config.json", "unlisted.md",
            "docs/testing/other/checksums.sha256", "LICENSE",
        ):
            with self.subTest(path=path):
                self.assertTrue(ci.classify_diff(diff(("M", "README.md"), ("M", path))).build_required)

    def test_rename_boundary_checks_both_paths(self):
        # --no-renames emits delete + add; a rename to/from source is not docs-only.
        self.assertTrue(ci.classify_diff(diff(("D", "app/source.kt"),
                                               ("A", "docs/source.md"))).build_required)
        self.assertTrue(ci.classify_diff(diff(("D", "docs/example.md"),
                                               ("A", "app/source.kt"))).build_required)
        self.assertFalse(ci.classify_diff(diff(("D", "docs/old.md"),
                                                ("A", "docs/new.md"))).build_required)

    def test_deletion_of_code_is_not_documentation(self):
        self.assertTrue(ci.classify_diff(diff(("D", "app/src/main/res/values/strings.xml"))).build_required)

    def test_ambiguous_or_unknown_diff_is_conservative(self):
        for raw in (b"", b"M\0README.md", b"M\0", b"M\0\0",
                    b"R100\0README.md\0docs/new.md\0", b"T\0docs/file.md\0",
                    b"M\0docs/\xff.md\0"):
            with self.subTest(raw=raw):
                self.assertTrue(ci.classify_diff(raw).build_required)
        for path in ("docs/../source.md", "/docs/foo.md", "docs//foo.md",
                     "docs/./foo.md", "docs\\foo.md"):
            self.assertTrue(ci.classify_diff(diff(("M", path))).build_required)

    def test_manual_dispatch_always_builds(self):
        with patch.object(ci.subprocess, "run") as run:
            self.assertTrue(ci.classify("workflow_dispatch", "a" * 40, "b" * 40).build_required)
            run.assert_not_called()

    def test_invalid_sha_or_diff_error_always_builds(self):
        with patch.object(ci.subprocess, "run") as run:
            self.assertTrue(ci.classify("pull_request", "--help", "b" * 40).build_required)
            run.assert_not_called()
        for failure in (OSError("missing git"),
                        subprocess.CalledProcessError(1, "git"),
                        subprocess.TimeoutExpired("git", 60)):
            with patch.object(ci.subprocess, "run", side_effect=failure):
                self.assertTrue(ci.classify("pull_request", "a" * 40, "b" * 40).build_required)

    def test_git_diff_uses_full_pr_range_and_no_rename_detection(self):
        with patch.object(ci.subprocess, "run",
                          return_value=subprocess.CompletedProcess([], 0, diff(("M", "README.md")))) as run:
            self.assertFalse(ci.classify("pull_request", "a" * 40, "b" * 40).build_required)
            args = run.call_args.args[0]
            self.assertIn("--no-renames", args)
            self.assertIn("-z", args)
            self.assertIn("a" * 40 + "..." + "b" * 40, args)


if __name__ == "__main__":
    unittest.main()
