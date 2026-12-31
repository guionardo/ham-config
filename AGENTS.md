# Repository Guidelines

## Project Structure & Module Organization

The repository contains project planning in `.planning/` and a single Android
`app` module under `app/src/`. Runtime code lives in
`app/src/main/java/org/hamconfig/` (USB discovery in `usb/`, serial transport in
`transport/`, diagnostics UI/state in `ui/` and `diagnostics/`). JVM unit tests
are in `app/src/test/`; place future protocol fixtures in a clearly named
test-data directory.

The agreed stack is Kotlin with Jetpack Compose, Android API 26+, and a single
`app` module.

## Build, Test, and Development Commands

Requires a JDK 17+ and the Android SDK with platform/build tools (see
`DEVELOPMENT.md`).

```sh
./gradlew assembleDebug       # build the debug APK
./gradlew test                # run JVM unit tests
./gradlew installDebug        # install on a connected device or emulator
```

## Coding Style & Naming Conventions

Follow the formatter and linter selected for the project; formatting should be
automated rather than enforced by personal editor settings. Use descriptive,
lowercase names for files and directories, and match the conventions of the
chosen language for symbols. Keep modules focused and avoid introducing
abstractions before they are needed.

## Testing Guidelines

Every new protocol behavior should gain a focused deterministic test using a
captured image or byte fixture. Hardware tests should be clearly marked and
must preserve a known-good backup. Run the full Gradle test suite before a pull
request.

## Android UI Qualification

For changes visible to the user, follow
[`docs/testing/android-ui-validation.md`](docs/testing/android-ui-validation.md).
This applies to both human contributors and coding agents (including OpenCode
and Codex).

- Build, test and install the exact revision being qualified.
- Verify the focused app, destination and contextual UI state before and after
  each capture; a successful tap or fixed delay is not proof of navigation.
- Use `scripts/capture-ui.sh` to obtain a provisional screenshot, then inspect
  the actual image and publish it only after visual confirmation.
- Record compact/wide and light/dark coverage as applicable, exact commit,
  device, build/test results, capture checks and remaining gaps in the
  screenshot README. Never label unchecked evidence as passing.
- UI capture is non-destructive: do not program a radio, delete backups,
  clear app data or overwrite pending edits. Restore the device's theme and
  orientation after testing.

## Android UI Localization

- English is the default/fallback locale and Brazilian Portuguese (pt-BR) is
  a required MVP locale. Follow Android's selected system/app locale; UI
  language is independent of operator credential, operating jurisdiction,
  callsign and radio model. Do not introduce an app language selector or
  additional supported locales without a separate decision.
- From #24 onward, every new or materially changed user-facing string must
  have equivalent English and pt-BR resources in `res/values/` and
  `res/values-pt-rBR/`. Use named string/plural resources and Compose
  localization APIs (such as `stringResource`); do not hard-code UI copy in
  composables. Include dialogs, status/errors, validation, accessibility
  labels/content descriptions and action labels. Preserve technical names,
  protocol identifiers and literal data where translation is inappropriate.
- Keep placeholders/types, plural semantics and escaping equivalent between
  locales. Do not concatenate translatable sentence fragments; use formatted
  resources so translators can reorder arguments. Check text expansion and
  semantics/accessibility in both locales.
- Format display numbers/dates and parse user input with the intended locale;
  test decimal separator behavior and exact frequency precision. Store and
  evaluate frequencies as integer Hz. Keep CHIRP CSV, radio protocols,
  persisted values and machine-readable identifiers locale-independent; no
  locale-dependent rounding or conversion of technical values.
- For each new or changed frontend flow, verify matching resource keys and
  format arguments in en and pt-BR, test applicable locale-sensitive input
  and behavior, and qualify both languages per the Android UI validation
  protocol. Record actual evidence and any gaps; do not claim unchecked
  locales passed. The existing untranslated baseline is tracked for the
  translation/terminology audit in #27, not a license to add untranslated
  text. Spanish and further locales are future work, not MVP requirements.

## Mandatory Git Worktree Workflow for Issue Implementation

Every coding agent (including Codex and OpenCode) **must** implement each
GitHub issue in a dedicated Git worktree and feature branch. This applies
to code, tests and documentation changes, including follow-up fixes to an
open PR. The primary checkout is for coordination and is not the working
directory for implementation. Never commit directly to `main`.

### Start or resume an issue

- Inspect `git status --short`, `git worktree list` and the issue/PR state
  before making changes. Fetch the latest remote refs without changing the
  primary checkout or disturbing uncommitted work.
- Use one dedicated worktree and branch per issue/PR; reuse the existing
  issue worktree when resuming, after checking its owner, branch and status.
  Never share a live worktree between concurrent agents. If another agent
  owns it or its state is uncertain, coordinate before touching it.
- Create new worktrees outside the primary checkout, preferably in a sibling
  `ham-config-worktrees/issue-<number>-<slug>` directory. Base new branches
  on the freshly fetched target branch (normally `origin/main`). Use
  descriptive issue-scoped branch names, for example `feat/38-simplex-ui`.
  Run edits, builds, tests, commits and pushes from that worktree only.

Example for a new issue (run from the repository root; substitute the
actual issue and slug, and verify the paths/branch are unused first):

```sh
git fetch origin
git worktree list
mkdir -p ../ham-config-worktrees
git worktree add -b feat/38-simplex-ui ../ham-config-worktrees/issue-38-simplex-ui origin/main
cd ../ham-config-worktrees/issue-38-simplex-ui
git status --short --branch
```

Configure local SDK/environment settings independently as needed (see
`DEVELOPMENT.md`); never commit local settings or secrets. Do not use shell
commands affecting another agent's files, index, branch or worktree.

### Publish and clean up after merge

- Open a focused PR referencing the issue and report the branch, absolute
  worktree path, PR number, head commit and verification results. Keep the
  worktree while the PR is open so review changes can be applied there.
- **After the PR is confirmed merged on GitHub**, return to the primary
  checkout (or another safe directory) and remove the issue worktree using
  `git worktree remove <verified-path>`. A closed, abandoned or merely
  approved PR is not a merge and must not trigger automatic cleanup.
- Before removal, fetch remote refs, verify the exact PR and its merged
  head, the worktree's path/branch, and that no other process or agent is
  using it. Check `git status --porcelain --untracked-files=all` in the
  worktree and inspect ignored files too (for example, local SDK settings
  or unpublished evidence). Preserve non-reproducible files first. Ensure
  the worktree's commits are included in the merged PR; for squash/rebase
  merges, verify against the PR's actual merged head rather than assuming
  its original commits are ancestors of `main`. If any check is uncertain
  or there is unpublished work, stop and report what needs resolution.
- Never use `git worktree remove --force`, `git clean`, `git reset --hard`
  or recursive directory deletion as a cleanup shortcut. After successful
  removal, verify with `git worktree list`; optionally delete the local
  issue branch with `git branch -d <branch>` only if safe. If Git refuses
  after a squash/rebase, leave the branch and report it; do not force-delete
  it or delete remote branches automatically.
- If the agent session ends before merge, report that cleanup is pending
  with the exact path and branch. On the next session, check previously
  reported worktrees against merged PRs and clean up only those that pass
  the checks above. Do not wait indefinitely for merge or claim that a
  remote-only action removed files on the maintainer's machine.

If a tool provides only remote repository APIs (no local Git checkout),
use a dedicated branch and focused PR for that task; explicitly report
that no local worktree exists to remove. Do not use this exception when
local Git worktrees are available.

## Commit & Pull Request Guidelines

Use short, imperative commit subjects (for example,
`Add initial project structure`) and keep each commit focused. Pull requests
should explain the change, describe validation performed, link the relevant
issue when one exists, and include screenshots or other evidence for visible
behavior changes.

## Issue Tracking

Use GitHub issues to document development and verification:

- Track implementation and documentation tasks with the development task issue
  template; link them to the relevant phase issue and requirements.
- Record physical USB cable and radio tests with the hardware test report
  template. Include device, Android version, cable chipset/VID:PID, radio
  firmware, backup status, and evidence.
- Post concise progress comments on phase issues with commits, test commands,
  hardware results, and remaining work. Keep a phase issue open until its scope
  and verification are complete.
- Reference issues in commits and pull requests (`Refs #1`, `Closes #1`).
- Use the `needs-hardware` label when work is blocked on a physical device or
  cable, and apply `area:*` labels to show the affected subsystem.

## Security & Configuration Tips

Do not commit credentials, private keys, generated secrets, or local machine
configuration. Add required environment variables to a documented example
file, such as `.env.example`, with safe placeholder values.
