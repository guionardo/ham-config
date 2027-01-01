#!/usr/bin/env python3
"""Conservative classification for PRs that change only documentation."""

import os
from pathlib import PurePosixPath
import re
import subprocess
from typing import NamedTuple


ROOT_DOCS = {
    "AGENTS.md", "README.md", "DEVELOPMENT.md", "RELEASE.md",
    "CHANGELOG.md", "CONTRIBUTING.md", "SECURITY.md", "CODE_OF_CONDUCT.md",
}
DOC_SUFFIXES = {".md", ".rst", ".adoc", ".txt"}
SCREENSHOT_SUFFIXES = {".png", ".jpg", ".jpeg", ".webp", ".gif", ".svg", ".pdf"}
REVIEW_LEDGER_DIR = ("docs", "testing", "br-nominal-review")
SHA = re.compile(r"[0-9a-fA-F]{40}([0-9a-fA-F]{24})?\Z")


class Decision(NamedTuple):
    build_required: bool
    reason: str


def is_documentation(path: str) -> bool:
    # Reject ambiguous path shapes rather than normalizing them into the allowlist.
    if not path or path.startswith("/") or "\\" in path:
        return False
    parts = tuple(path.split("/"))
    if any(part in ("", ".", "..") for part in parts):
        return False
    suffix = PurePosixPath(path).suffix.lower()
    if len(parts) == 1:
        return path in ROOT_DOCS
    if parts[0] == "docs":
        if suffix in DOC_SUFFIXES:
            return True
        if parts[:2] == ("docs", "screenshots") and suffix in SCREENSHOT_SUFFIXES:
            return True
        # Review metadata under docs/ is not the actual test-data snapshot.
        if parts[:3] == REVIEW_LEDGER_DIR and len(parts) == 5:
            return path.endswith("/checksums.sha256") or parts[-1] in {
                "review-status.tsv", "sources-supplement.tsv",
            }
    if parts[0] == ".planning" and suffix == ".md":
        return True
    return False


def classify_diff(raw: bytes) -> Decision:
    """Parse git diff --name-status -z --no-renames records."""
    if not raw:
        return Decision(True, "Empty/non-verifiable diff; run full build.")
    if not raw.endswith(b"\0"):
        return Decision(True, "Malformed diff; run full build.")
    fields = raw[:-1].split(b"\0")
    if len(fields) % 2:
        return Decision(True, "Malformed diff records; run full build.")
    for status, path_bytes in zip(fields[::2], fields[1::2]):
        if status not in {b"A", b"M", b"D"}:
            return Decision(True, "Unexpected change status; run full build.")
        try:
            path = path_bytes.decode("utf-8", errors="strict")
        except UnicodeError:
            return Decision(True, "Unrecognized filename encoding; run full build.")
        if not is_documentation(path):
            return Decision(True, f"Non-documentation path: {path!r}")
    return Decision(False, "All changed paths are on the documentation allowlist.")


def classify(event: str, base: str, head: str) -> Decision:
    if event != "pull_request":
        return Decision(True, "Non-PR event (including manual dispatch): full build.")
    if not SHA.fullmatch(base) or not SHA.fullmatch(head):
        return Decision(True, "Missing or invalid PR commit SHA; run full build.")
    try:
        result = subprocess.run(
            ["git", "diff", "--name-status", "-z", "--no-renames",
             "--no-ext-diff", f"{base}...{head}", "--"],
            check=True, stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=60,
        )
    except (OSError, subprocess.SubprocessError):
        return Decision(True, "Cannot determine complete PR diff; run full build.")
    return classify_diff(result.stdout)


def main() -> None:
    decision = classify(
        os.environ.get("GITHUB_EVENT_NAME", ""),
        os.environ.get("PR_BASE_SHA", ""),
        os.environ.get("PR_HEAD_SHA", ""),
    )
    print(decision.reason)
    # Only an explicit 'false' enables the lightweight path in the workflow.
    with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as output:
        output.write(f"build_required={str(decision.build_required).lower()}\n")


if __name__ == "__main__":
    main()
