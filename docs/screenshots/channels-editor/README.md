# Channels list and contextual editor validation screenshots

## Context

- Feature / issue: Phase 6.3 — issue #23, searchable channel list and contextual channel editor
- Branch: `feat/23-channel-editor`
- Tested revision: `3ba6ceb3edfe40939d8d639a32fd3c156c4104e6`
- Local changes during validation: none to application/runtime code; only
  screenshot evidence and this README were added for publication.
- Date: 2026-12-30
- Device: Redmi Note 9S (`curtana`)
- Android version / API: Android 12 / API 31
- App version: `0.1.0` (debug build), package `org.hamconfig`
- Native resolution: compact 1080×2400 portrait; wide/landscape 2400×1080
- ADB serial: `192.168.1.16:38003`
- Device locale during UI validation: pt-BR (localized decimal input observed as
  comma in the editor/list; CHIRP CSV remains dot-decimal via unit tests)

## Build, test and device checks

- `git branch --show-current` → `feat/23-channel-editor`
- `git rev-parse HEAD` → `3ba6ceb3edfe40939d8d639a32fd3c156c4104e6`
- `git status --short` before evidence → clean
- `python3 -m unittest discover -s scripts/tests -p 'test_capture_ui.py'` →
  **9 tests passed**
- `./scripts/verify.sh` (clean test + debug/release build) → **BUILD SUCCESSFUL**,
  **153 debug JVM tests passed**, **153 release JVM tests passed**, debug and
  release APKs assembled
- `adb -s 192.168.1.16:38003 install -r app/build/outputs/apk/debug/app-debug.apk`
  → **Success** (app data preserved; Ham Config main activity was not used for
  simulated captures)
- Device build/API check: `Redmi_Note_9S`, Android 12 / API 31
- App package/version: `org.hamconfig`, `versionName=0.1.0`

## Capture method and synthetic-state harness

All screenshots below use synthetic UI state rendered by the debug-only
`app/src/debug/java/org/hamconfig/debug/DiagnosticSimulationActivity.kt`
(debug source set only; excluded from release builds). Each screen visibly
labels itself with:

> SIMULATED STATE — debug build only; no radio hardware or backups are involved.

The harness renders `DiagnosticScreen` with synthetic `DiagnosticUiState` and
no-op persistence callbacks. It performs no USB/radio reads or writes, no backup
deletion, no draft-journal mutation, no app-data clearing, and no location or
external file changes. For the search screenshot, the synthetic search field
was interacted with in the debug activity (`146`) to exercise the local list
filtering UI; no real configuration draft was changed.

The captures were produced with the repository helper:

```sh
./scripts/capture-ui.sh capture --serial 192.168.1.16:38003 ...
./scripts/capture-ui.sh publish <candidate> --output-dir docs/screenshots/channels-editor --visual-confirmed
```

The helper verified the focused Ham Config window, stable accessibility
hierarchy before and after capture, expected screen title and contextual
labels, PNG integrity/dimensions and SHA-256 metadata. Every candidate PNG was
opened and visually reviewed before publication; temporary candidates were
deleted afterward. Scroll/landscape captures were navigated with explicit
swipes and hierarchy checks. Rejected/misaligned candidates were discarded.

## Evidence matrix

| Expected scenario | Confirmed screen/state | Evidence | Validation | Result |
|---|---|---|---|---|
| Compact light Channels, list controls/count | `Channels (6 / 128)`, Add channel/repeater, search field, All/VHF/UHF/Repeaters filter chips | `compact-light-channels-list.png` | Hierarchy + visual | Pass |
| Compact light Channels, sorted list | Sort controls and two-column/row list with zero-padded positions `000`–`127`, localized MHz/tone values, repeater/TSQL/DTCS/split/TX-off summaries | `compact-light-channels-list-results.png` | Hierarchy + visual | Pass |
| Compact light Channels, search | Query `146`, `Showing 1 of 6 channels`, matching `Channel 000 · CALL146` with `146,520 MHz` | `compact-light-channels-search-146.png` | Hierarchy + visual | Pass |
| Compact light Channels, full memory | `Channels (128 / 128)`, `Memory full: all 128 positions are occupied.`, Add actions disabled | `compact-light-channels-memory-full.png` | Hierarchy + visual | Pass |
| Compact light editor, identity/preview | Dedicated edit screen (no dialog), numeric Memory position `12`, `Allowed 0–127 · Slot 012`, Name on display `SPLIT`, `5 / 7 characters`, conceptual preview `012  SPLIT` | `compact-light-channels-editor-identity.png` | Hierarchy + visual | Pass |
| Compact light editor, frequency/duplex | Contextual Split TX field, computed `RX: 145,500 MHz`, computed `TX: 445,500 MHz`, Tone and DTCS section with Cross mode | `compact-light-channels-editor-frequency-tone.png` | Hierarchy + visual | Pass |
| Compact light editor, contextual tone fields | Cross mode `Tone->DTCS`; contextual TX tone `88,5 Hz`, RX DTCS `025`, DTCS polarity `NN`; Radio behavior mode/power/step | `compact-light-channels-editor-tone.png` | Hierarchy + visual | Pass |
| Compact light editor, actions/advanced | Skip chip, collapsed CSV/advanced fields, Save channel, Duplicate channel, Delete, Cancel | `compact-light-channels-editor-actions.png` | Hierarchy + visual | Pass |
| Compact light editor, inline conflict/validation | Position `4` shows `position 4 is already occupied`; `TOO-LONG-NAME` shows `13 / 7 characters` and maximum-length error; preview/padded position `004` | `compact-light-channels-editor-conflict.png` | Hierarchy + visual | Pass |
| Compact dark Channels, list | Dark-theme list controls, count/capacity, Add actions, search/filter chips | `compact-dark-channels-list.png` | Hierarchy + visual | Pass |
| Compact dark editor, identity | Dark-theme dedicated editor with position/name/counter/preview contrast | `compact-dark-channels-editor-identity.png` | Hierarchy + visual | Pass |
| Wide light Channels, sorted list | Navigation rail; two-column channel rows with zero-padded positions and localized summaries | `wide-light-channels-list-results.png` | Hierarchy + visual | Pass |
| Wide light editor, identity header | Navigation rail; Back to channels, Edit channel, Memory and display, position/name fields | `wide-light-channels-editor-identity.png` | Hierarchy + visual | Pass |
| Wide light editor, counter/preview | Navigation rail; Name on display, `5 / 7 characters`, conceptual preview `012  SPLIT`, zero-padding presentation hint | `wide-light-channels-editor-preview.png` | Hierarchy + visual | Pass |
| Wide light editor, contextual tone | Navigation rail; Tone and DTCS card, Cross mode dropdown, Tone mode, TX tone | `wide-light-channels-editor-contextual.png` | Hierarchy + visual | Pass |
| Wide dark Channels, sorted list | Navigation rail; dark-theme two-column channel rows | `wide-dark-channels-list-results.png` | Hierarchy + visual | Pass |

### Combinations not captured

| Expected scenario | Outcome | Reason |
|---|---|---|
| Wide light Channels list controls/search/memory-full/conflict | Not tested | Controls/search/conflict/full-memory are captured in compact light; wide captures focused on rail, list rows and editor sections. |
| Wide dark editor, editor conflict/actions, and compact dark contextual/conflict | Not tested | Scoped light/dark set; compact light covers editor sections/errors and compact dark covers editor identity; dark controls use the same Compose theme tokens. |
| RT-85 editor screenshot | Not captured visually | Model-specific constraints (1–200, 10-character names, tones/modes/power/steps) are covered by `ChannelEditingTest`; synthetic screenshots use UV-5R. |
| Real radio read/write/apply | Not tested | Editing remains local; no physical radio writes were performed. Real write qualification remains #27. |

## Observed notes and limitations

- In compact portrait the Configuration editor actions card precedes the channel
  count/list controls, matching the Phase 6.2 action-first layout; scrolling is
  needed to see list rows/editor lower sections. In landscape the short viewport
  requires vertical scrolling through the helper/editor cards; all fields and
  actions are reachable and legible.
- The dedicated editor shows localized decimal separators (`145,500`, `88,5`,
  `4,0 W`) on the pt-BR device while unit tests confirm CHIRP CSV export/import
  stays dot-decimal (`145.212500`, `0.600000`) with exact Hz preservation.
- Zero-padded positions (`000`/`012`/`127`) appear only in presentation; CSV
  `Location` and internal `RadioChannel.location` remain numeric.
- Inline errors are shown below the relevant fields and repeated in the
  validation summary when Save is disabled.
- No physical USB/radio operation or app data/draft mutation was performed by
  the synthetic simulation activity.

## Device state restoration

- System theme restored to light (`cmd uimode night no`).
- Orientation restored to original auto-rotation (`accelerometer_rotation=1`,
  `user_rotation=0`; `wm user-rotation free`).
- Screen stay-on override restored off (`stay_on_while_plugged_in=0`).
- The debug APK from tested revision `3ba6ceb` remains installed; no app data,
  backups, or pending edits were cleared or discarded.
