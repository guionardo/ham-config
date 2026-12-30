# Operational state validation screenshots

## Context

- Feature / issue: issue #22 (Phase 6.2 — Model operational state and protect
  pending configuration edits), PR #31 references #20
- Branch: `feat/22-operational-state`
- Screenshot evidence revision: `bd2e86b352ea5c19765b40a56b1f63f64fb865a1` (review-fix commit)
- Final P2 verification commit: `ee72a19a70a86cddc500c9e7cf7dade64d354628`
- Local changes during validation: none to application/runtime code; only
  screenshot evidence and this README were added for publication.
- Date: 2026-12-30
- Device: Redmi Note 9S (`curtana`)
- Android version / API: Android 12 / API 31
- App version: `0.1.0` (debug build)
- Native resolution: compact 1080×2400 portrait; wide/landscape 2400×1080
- ADB serial: `192.168.1.16:38003`

### Evidence provenance

- Review-fix states (recovery barrier/card, recovery confirmations, missing
  recovery source, draft persistence/journal failures) were built, tested and
  installed at `bd2e86b352ea5c19765b40a56b1f63f64fb865a1` and recaptured on the
  device using the debug simulation harness. Four existing `write-recovery`
  screenshots were replaced because the old single-button recovery card is no
  longer present.
- The final P2 follow-up commit `ee72a19a70a86cddc500c9e7cf7dade64d354628`
  (pending-barrier edit rejection and unresolved-journal backup deletion guard)
  does not change the rendered states in this screenshot set; it was verified
  with the full test/build script after the captures.
- Other unchanged-state screenshots were retained from the earlier branch
  revision `fe06786fa85c06b9ac22354767d4208a4e7d0be0`; the review-fix commit did
  not change those rendered states. Their revision is noted in the matrix.

## Build, test and device checks

- `git branch --show-current` → `feat/22-operational-state`
- `git rev-parse HEAD` at screenshot capture → `bd2e86b352ea5c19765b40a56b1f63f64fb865a1`
- Final verification commit → `ee72a19a70a86cddc500c9e7cf7dade64d354628`
- `python3 -m unittest discover -s scripts/tests -p 'test_capture_ui.py'` →
  **9 tests passed**
- `./scripts/verify.sh` (clean test + debug/release build, final P2 commit) →
  **BUILD SUCCESSFUL**, **136 debug JVM tests passed**, **136 release JVM tests
  passed**, debug and release APKs assembled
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
./scripts/capture-ui.sh publish <candidate> --output-dir docs/screenshots/operational-state --visual-confirmed [--replace]
```

The helper verified the focused Ham Config window, a stable accessibility
hierarchy before and after capture, expected screen/dialog title and contextual
labels, PNG integrity/dimensions, and SHA-256 metadata. Each candidate PNG was
opened and visually reviewed before publication; all candidates were temporary
and deleted after review. Rejected candidates (for example mislabeled orientation
or clipped-state attempts) were discarded and never published.

Simulated states that require scrolling to lower Radio content (wide write
recovery) were scrolled into view before capture; the persistent global recovery
warning banner remains fixed at the top across destinations.

## Evidence matrix

All entries were validated with helper hierarchy checks plus visual review.

| Expected scenario | Revision | Confirmed screen/state | Evidence | Result |
|---|---|---|---|---|
| Compact light Radio, disconnected | `fe06786` | No USB devices detected, simulated banner, read disabled, saved local image still shown | `compact-light-radio-disconnected.png` | Pass |
| Compact light Radio, permission required | `fe06786` | Simulated cable, `Permission required`, `Grant USB permission`, readiness message | `compact-light-radio-permission-required.png` | Pass |
| Compact light Radio, permission denied | `fe06786` | Error banner and card readiness message, grant action available | `compact-light-radio-permission-denied.png` | Pass |
| Compact light Radio, draft guard | `fe06786` | `Unsaved configuration draft` dialog with `Save draft`, `Discard and continue`, `Cancel` | `compact-light-radio-draft-guard.png` | Pass |
| Compact light Radio, write progress | `fe06786` | Determinate write progress bar and `Writing radio image: 120 / 402 blocks…` | `compact-light-radio-write-progress.png` | Pass |
| Compact light Radio, write recovery barrier | `bd2e86b` | Persistent global recovery warning, verified known-good source in recovery card, verified recovery write and explicit external acknowledgment actions; write action disabled | `compact-light-radio-write-recovery.png` | Pass |
| Compact light Radio, recovery write confirmation | `bd2e86b` | `Restore known-good backup?` confirmation with source/model/file/hash and cancel/confirm | `compact-light-radio-recovery-write-confirm.png` | Pass |
| Compact light Radio, external restoration confirmation | `bd2e86b` | `Confirm external restoration` dialog clearly stating app cannot verify external restoration, with cancel/confirm | `compact-light-radio-recovery-external-confirm.png` | Pass |
| Compact light Radio, recovery source missing | `bd2e86b` | Global recovery warning; source missing/failed verification status; verified-write action disabled; external path still available | `compact-light-radio-recovery-source-missing.png` | Pass |
| Compact light Radio, draft persistence failed | `bd2e86b` | Persistent `Draft not durably saved` warning with error and `Retry draft save` action | `compact-light-radio-draft-persist-failed.png` | Pass |
| Compact light Radio, unresolved draft journal | `bd2e86b` | Persistent `Unresolved draft journal` warning with explicit `Discard unresolved draft journal` action | `compact-light-radio-draft-unrecoverable.png` | Pass |
| Compact light Radio, read failed | `fe06786` | Actionable `Radio read failed: Simulated timeout.` error banner | `compact-light-radio-read-failed.png` | Pass |
| Compact light Radio, write verified | `fe06786` | Success shown only after verified return, with identity/size/hash | `compact-light-radio-write-verified.png` | Pass |
| Compact light Channels, recovered draft | `fe06786` | `Recovered unsaved draft` warning, shared dirty draft, `Save local image`, `Discard changes` | `compact-light-channels-draft-recovered.png` | Pass |
| Compact dark Radio, disconnected | `fe06786` | Dark-theme disconnected state and saved local image | `compact-dark-radio-disconnected.png` | Pass |
| Compact dark Radio, permission required | `fe06786` | Dark-theme permission-required state and grant action | `compact-dark-radio-permission-required.png` | Pass |
| Compact dark Radio, permission denied | `fe06786` | Dark-theme error banner/readiness contrast | `compact-dark-radio-permission-denied.png` | Pass |
| Compact dark Radio, draft guard | `fe06786` | Dark-theme draft guard dialog with all three decisions | `compact-dark-radio-draft-guard.png` | Pass |
| Compact dark Radio, write progress | `fe06786` | Dark-theme determinate progress and status banner | `compact-dark-radio-write-progress.png` | Pass |
| Compact dark Radio, write recovery barrier | `bd2e86b` | Dark-theme persistent recovery warning, verified source, and both recovery actions | `compact-dark-radio-write-recovery.png` | Pass |
| Compact dark Radio, read failed | `fe06786` | Dark-theme read failure banner | `compact-dark-radio-read-failed.png` | Pass |
| Compact dark Radio, write verified | `fe06786` | Dark-theme verified success message | `compact-dark-radio-write-verified.png` | Pass |
| Compact dark Channels, recovered draft | `fe06786` | Dark-theme recovered draft warning and shared editor actions | `compact-dark-channels-draft-recovered.png` | Pass |
| Wide light Radio, disconnected | `fe06786` | Navigation rail visible; disconnected card and saved image | `wide-light-radio-disconnected.png` | Pass |
| Wide light Radio, permission required | `fe06786` | Navigation rail; permission-required banner/card and grant action | `wide-light-radio-permission-required.png` | Pass |
| Wide light Radio, draft guard | `fe06786` | Navigation rail behind draft guard dialog with all three decisions | `wide-light-radio-draft-guard.png` | Pass |
| Wide light Radio, write progress | `fe06786` | Navigation rail; progress bar and write status banner | `wide-light-radio-write-progress.png` | Pass |
| Wide light Radio, write recovery barrier | `bd2e86b` | Navigation rail; global recovery warning, recovery card title/hint, verified source and primary verified-write action (external action via scroll) | `wide-light-radio-write-recovery.png` | Pass |
| Wide dark Radio, permission denied | `fe06786` | Navigation rail; dark-theme permission-denied banner/card | `wide-dark-radio-permission-denied.png` | Pass |
| Wide dark Radio, draft guard | `fe06786` | Navigation rail; dark-theme draft guard dialog | `wide-dark-radio-draft-guard.png` | Pass |
| Wide dark Radio, write progress | `fe06786` | Navigation rail; dark-theme progress bar and status banner | `wide-dark-radio-write-progress.png` | Pass |
| Wide dark Radio, write recovery barrier | `bd2e86b` | Navigation rail; dark-theme global recovery warning, recovery card title/hint, verified source and primary verified-write action (external action via scroll) | `wide-dark-radio-write-recovery.png` | Pass |
| Wide dark Radio, write verified | `fe06786` | Navigation rail; dark-theme verified success message | `wide-dark-radio-write-verified.png` | Pass |

### Combinations not captured

| Expected scenario | Outcome | Reason |
|---|---|---|
| Wide light Radio permission-denied, read-failed, write-verified; Channels recovered draft | Not tested | Wide captures focused on adaptive rail plus representative states; these states were captured in compact light/dark and wide dark where applicable. |
| Wide dark Radio disconnected, permission-required, read-failed; Channels recovered draft | Not tested | Same scoped wide matrix; captured in compact dark. |
| Recovery confirmations and draft safety warnings in wide/dark | Not tested | Focused new-state screenshots captured in compact light plus recovery card dark/wide variants; dialog wording and contrast reviewed in compact light. |
| Permission pending OS dialog, unsupported driver, no-port states | Not captured | Would require OS/real USB interaction or additional synthetic scenarios; state transitions are covered by deterministic JVM tests. |
| Cross-destination progress/recovery and About hidden-notice runtime navigation | Not captured | Device notification shade overlay prevented additional automated navigation captures; persistent recovery/draft warnings are rendered in the shared `GlobalStatus` outside notice display rules and covered by state-transition tests. |
| Physical radio read/write verification | Not tested | Explicitly deferred to issue #27; no physical radio protocol call or write was performed. |

## Observed notes and limitations

- In compact portrait write-recovery, both recovery actions are visible in the
  initial viewport after the persistent warning and connection card (the lower
  card border sits close to the bottom navigation area). In wide landscape the
  recovery card requires a small scroll to align under the persistent warning,
  and the secondary external-acknowledgment action requires scrolling further;
  the global recovery warning is always visible.
- Draft safety warnings (persist failure / unresolved journal) appear both in the
  global warning banner (with action) and in the Radio/editor safety card for
  prominence.
- The permission-denied state repeats the same actionable sentence in the
  global error banner and the cable card; this was retained.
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
