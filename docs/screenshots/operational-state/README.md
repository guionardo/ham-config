# Operational state validation screenshots

## Context

- Feature / issue: issue #22 (Phase 6.2 — Model operational state and protect
  pending configuration edits), PR references #20
- Branch: `feat/22-operational-state`
- Tested revision: `fe06786fa85c06b9ac22354767d4208a4e7d0be0`
- Local changes during validation: none to application/runtime code; only
  screenshot evidence and this README were added for publication.
- Date: 2026-12-30
- Device: Redmi Note 9S (`curtana`)
- Android version / API: Android 12 / API 31
- App version: `0.1.0` (debug build)
- Native resolution: compact 1080×2400 portrait; wide/landscape 2400×1080
- ADB serial: `192.168.1.16:38003`

## Build, test and device checks

- `git branch --show-current` → `feat/22-operational-state`
- `git rev-parse HEAD` → `fe06786fa85c06b9ac22354767d4208a4e7d0be0`
- `python3 -m unittest discover -s scripts/tests -p 'test_capture_ui.py'` →
  **9 tests passed**
- `./gradlew test assembleDebug` → **BUILD SUCCESSFUL**, **116 JVM tests passed**
- `./scripts/verify.sh` (clean test + debug/release build) → **BUILD SUCCESSFUL**,
  **116 debug JVM tests passed**, **116 release JVM tests passed**, debug and
  release APKs assembled
- `adb -s 192.168.1.16:38003 install -r app/build/outputs/apk/debug/app-debug.apk`
  → **Success**
- Device build/API check: `Redmi_Note_9S`, Android 12 / API 31
- App package/version: `org.hamconfig`, `versionName=0.1.0`

## Capture method and synthetic-state harness

All evidence below uses synthetic UI state rendered by the debug-only
`app/src/debug/java/org/hamconfig/debug/DiagnosticSimulationActivity.kt`
(debug source set only; excluded from release builds). Each screen visibly
labels itself with:

> SIMULATED STATE — debug build only; no radio hardware or backups are involved.

The harness renders `DiagnosticScreen` with a synthetic `DiagnosticUiState` and
no-op callbacks. It performs no USB reads/writes, no radio protocol calls, no
backup deletion, no draft-journal mutation, no app-data clearing, and no
external file or location changes. The simulation activity mirrors MainActivity's
edge-to-edge setup so the wide layout follows the production 840 dp navigation
rail threshold.

The captures were produced with the repository helper:

```sh
./scripts/capture-ui.sh capture --serial 192.168.1.16:38003 ...
./scripts/capture-ui.sh publish <candidate> --output-dir docs/screenshots/operational-state --visual-confirmed
```

The helper verified the focused Ham Config window, a stable accessibility
hierarchy before and after capture, expected screen/dialog title and contextual
labels, PNG integrity/dimensions, and SHA-256 metadata. Each candidate PNG was
opened and visually reviewed before publication; all candidates were temporary
and deleted after review. Rejected candidates (for example an accidental
portrait capture during the first wide attempt) were discarded and never
published.

Simulated states that require scrolling to a lower Radio card (write recovery)
were scrolled into view before capture; the persistent global status banner
remains visible at the top in every state.

## Evidence matrix

All entries were captured from commit `fe06786` and validated with helper
hierarchy checks plus visual review.

| Expected scenario | Confirmed screen/state | Evidence | Validation | Result |
|---|---|---|---|---|
| Compact light Radio, disconnected | No USB devices detected, simulated banner, read disabled, saved local image still shown | `compact-light-radio-disconnected.png` | Hierarchy + visual | Pass |
| Compact light Radio, permission required | Simulated cable, `Permission required`, `Grant USB permission`, readiness message | `compact-light-radio-permission-required.png` | Hierarchy + visual | Pass |
| Compact light Radio, permission denied | Error banner and card readiness message, grant action available | `compact-light-radio-permission-denied.png` | Hierarchy + visual | Pass |
| Compact light Radio, draft guard | `Unsaved configuration draft` dialog with `Save draft`, `Discard and continue`, `Cancel` | `compact-light-radio-draft-guard.png` | Hierarchy + visual | Pass |
| Compact light Radio, write progress | Determinate write progress bar and `Writing radio image: 120 / 402 blocks…` | `compact-light-radio-write-progress.png` | Hierarchy + visual | Pass |
| Compact light Radio, write recovery | Error banner, `Write recovery required` card, acknowledge/clear action, write action disabled | `compact-light-radio-write-recovery.png` | Hierarchy + visual | Pass |
| Compact light Radio, read failed | Actionable `Radio read failed: Simulated timeout.` error banner | `compact-light-radio-read-failed.png` | Hierarchy + visual | Pass |
| Compact light Radio, write verified | Success shown only after verified return, with identity/size/hash | `compact-light-radio-write-verified.png` | Hierarchy + visual | Pass |
| Compact light Channels, recovered draft | `Recovered unsaved draft` warning, shared dirty draft, `Save local image`, `Discard changes` | `compact-light-channels-draft-recovered.png` | Hierarchy + visual | Pass |
| Compact dark Radio, disconnected | Dark-theme disconnected state and saved local image | `compact-dark-radio-disconnected.png` | Hierarchy + visual | Pass |
| Compact dark Radio, permission required | Dark-theme permission-required state and grant action | `compact-dark-radio-permission-required.png` | Hierarchy + visual | Pass |
| Compact dark Radio, permission denied | Dark-theme error banner/readiness contrast | `compact-dark-radio-permission-denied.png` | Hierarchy + visual | Pass |
| Compact dark Radio, draft guard | Dark-theme draft guard dialog with all three decisions | `compact-dark-radio-draft-guard.png` | Hierarchy + visual | Pass |
| Compact dark Radio, write progress | Dark-theme determinate progress and status banner | `compact-dark-radio-write-progress.png` | Hierarchy + visual | Pass |
| Compact dark Radio, write recovery | Dark-theme recovery banner and card/action | `compact-dark-radio-write-recovery.png` | Hierarchy + visual | Pass |
| Compact dark Radio, read failed | Dark-theme read failure banner | `compact-dark-radio-read-failed.png` | Hierarchy + visual | Pass |
| Compact dark Radio, write verified | Dark-theme verified success message | `compact-dark-radio-write-verified.png` | Hierarchy + visual | Pass |
| Compact dark Channels, recovered draft | Dark-theme recovered draft warning and shared editor actions | `compact-dark-channels-draft-recovered.png` | Hierarchy + visual | Pass |
| Wide light Radio, disconnected | Navigation rail visible; disconnected card and saved image | `wide-light-radio-disconnected.png` | Hierarchy + visual | Pass |
| Wide light Radio, permission required | Navigation rail; permission-required banner/card and grant action | `wide-light-radio-permission-required.png` | Hierarchy + visual | Pass |
| Wide light Radio, draft guard | Navigation rail behind draft guard dialog with all three decisions | `wide-light-radio-draft-guard.png` | Hierarchy + visual | Pass |
| Wide light Radio, write progress | Navigation rail; progress bar and write status banner | `wide-light-radio-write-progress.png` | Hierarchy + visual | Pass |
| Wide light Radio, write recovery | Navigation rail; recovery banner and recovery card/action | `wide-light-radio-write-recovery.png` | Hierarchy + visual | Pass |
| Wide dark Radio, permission denied | Navigation rail; dark-theme permission-denied banner/card | `wide-dark-radio-permission-denied.png` | Hierarchy + visual | Pass |
| Wide dark Radio, draft guard | Navigation rail; dark-theme draft guard dialog | `wide-dark-radio-draft-guard.png` | Hierarchy + visual | Pass |
| Wide dark Radio, write progress | Navigation rail; dark-theme progress bar and status banner | `wide-dark-radio-write-progress.png` | Hierarchy + visual | Pass |
| Wide dark Radio, write recovery | Navigation rail; dark-theme recovery banner and recovery card/action | `wide-dark-radio-write-recovery.png` | Hierarchy + visual | Pass |
| Wide dark Radio, write verified | Navigation rail; dark-theme verified success message | `wide-dark-radio-write-verified.png` | Hierarchy + visual | Pass |

### Combinations not captured

| Expected scenario | Outcome | Reason |
|---|---|---|
| Wide light Radio permission-denied, read-failed, write-verified; Channels recovered draft | Not tested | Wide captures focused on adaptive rail plus representative states; these states were captured in compact light/dark and wide dark where applicable. |
| Wide dark Radio disconnected, permission-required, read-failed; Channels recovered draft | Not tested | Same scoped wide matrix; captured in compact dark. |
| Permission pending OS dialog, unsupported driver, no-port states | Not captured | Would require OS/real USB interaction or additional synthetic scenarios; state transitions are covered by deterministic JVM tests. |
| Cross-destination progress/recovery and About hidden-notice runtime navigation | Not captured | Device notification shade overlay prevented additional automated navigation captures; `OperationalRules.displayStatus` priority and showNotice behavior are covered by deterministic JVM tests (`OperationalModelsTest`). |
| Physical radio read/write verification | Not tested | Explicitly deferred to issue #27; no physical radio protocol call or write was performed. |

## Observed notes and limitations

- In the compact portrait write-recovery state, the recovery card sits below the
  Radio selection card and requires scrolling; the global error banner is always
  visible without scrolling and the recovery action is reachable in the same
  screen. Wide layouts show the recovery card directly after scrolling.
- The permission-denied state repeats the same actionable sentence in the
  global error banner and the cable card for prominence; this was retained.
- All screenshots use approved synthetic fixture values (`uv5r-simulated.img`,
  `SIMCHAN`, sample hashes) and show no live radio identity, GPS coordinates, or
  unrelated device data.
- The real device had a CH34x USB serial device attached during validation. The
  simulation activity did not open, read, or write it; real hardware behavior
  remains out of scope for this task.

## Device state restoration

- Orientation restored to original auto-rotation (`accelerometer_rotation=1`,
  `user_rotation=0`; `wm user-rotation free`); rotation lock was only temporary
  for deterministic portrait/landscape captures.
- System theme restored to light (`cmd uimode night no`).
- Screen stay-on override restored off (`stay_on_while_plugged_in=0`).
- No app data was cleared, no backups were deleted, no pending edits were
  discarded, and no radio writes were performed.
