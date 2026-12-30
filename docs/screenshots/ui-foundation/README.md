# UI foundation validation screenshots

## Context

- Feature / PR / issue: PR #28, issue #21 (Phase 6.1 — Establish UI foundation,
  navigation and About screen)
- Branch: `feat/21-ui-foundation`
- Tested revision: `727f647e613ecfbdccc1140b8fa85cbc63cf0318`
- Local changes during validation: none to application/runtime code; only
  screenshot evidence and this README were added/replaced for publication.
- Date: 2026-12-30
- Device: Redmi Note 9S (`curtana`)
- Android version / API: Android 12 / API 31
- App version: `0.1.0` (debug build)
- Native resolution: compact 1080×2400 portrait; wide/landscape 2400×1080

## Build, test and device checks

- `git branch --show-current` → `feat/21-ui-foundation`
- `git rev-parse HEAD` → `727f647e613ecfbdccc1140b8fa85cbc63cf0318`
- `git status --short` before capture → clean
- `python3 -m unittest discover -s scripts/tests -p 'test_capture_ui.py'` →
  **9 tests passed**
- `./gradlew test assembleDebug` → **BUILD SUCCESSFUL**, **98 JVM tests passed**
- `adb -s 192.168.1.16:38003 install -r app/build/outputs/apk/debug/app-debug.apk`
  → **Success**
- `adb devices -l` → one authorized device, Redmi Note 9S (`curtana`),
  Android 12 / API 31
- App package/version: `org.hamconfig`, `versionName=0.1.0`

## Capture method and script qualification

The new captures below were produced with the repository helper on the physical
device:

```sh
./scripts/capture-ui.sh capture ... --serial 192.168.1.16:38003
./scripts/capture-ui.sh publish <candidate> --output-dir docs/screenshots/ui-foundation --visual-confirmed
```

The helper verified the focused Ham Config window, a stable accessibility
hierarchy before and after capture, expected screen title and contextual labels,
PNG integrity/dimensions, and SHA-256 metadata. Each candidate PNG was opened and
visually reviewed before publication; candidates were temporary and deleted
after publishing.

The optional `--selected` check was not used for these captures because the
current Compose/UIAutomator hierarchy exposes the selected destination as a
selected navigation node without its label text/content-description attached to
that node. Destination and screen identity were verified with the top-bar title
plus screen-specific contextual markers and visual review.

Older captures from commit `1ec74d8` were retained as legacy evidence and were
captured before the helper protocol was added; they are marked as legacy below.
The mislabeled legacy `compact-light-channels.png` (it showed Radio) was removed
and replaced with `compact-light-channels-loaded.png`. The ambiguous legacy
`wide-light-current.png` was renamed to `wide-light-about-default.png` after
visual confirmation that it shows the wide light About screen.

## Evidence matrix

| Expected scenario | Confirmed screen/state | Evidence | Validation | Result |
|---|---|---|---|---|
| Compact light Radio | Radio tab; USB/cable, Current location, radio selector and read action | `compact-light-radio.png` | Legacy visual review (PR #28) | Pass |
| Compact light Channels, loaded | Channels top bar, Configuration editor, `Channels (19)`, `Add channel`, loaded backup status | `compact-light-channels-loaded.png` | Helper hierarchy + visual review | Pass |
| Compact light Settings, loaded | Settings tab with configuration actions and Radio settings | `compact-light-settings.png` | Legacy visual review (PR #28) | Pass |
| Compact light Backups | Backups list and actions | `compact-light-backups.png` | Legacy visual review (PR #28) | Pass |
| Compact light More menu | More menu with Diagnostics and About | `compact-light-more-menu.png` | Legacy visual review (PR #28) | Pass |
| Compact light About | About top bar, version, supported models, author/links | `compact-light-about.png` | Legacy visual review (PR #28) | Pass |
| Compact dark Radio | Radio tab in effective dark theme | `compact-dark-radio.png` | Legacy visual review (PR #28) | Pass |
| Compact dark About | About in effective dark theme | `compact-dark-about.png` | Legacy visual review (PR #28) | Pass |
| Wide light Radio | Radio tab with adaptive navigation rail | `wide-light-radio.png` | Legacy visual review (PR #28) | Pass |
| Wide light About | About tab with adaptive navigation rail | `wide-light-about-default.png` | Legacy visual review + current rename review | Pass |
| Wide dark Radio | Radio tab in landscape/dark theme with navigation rail and radio read action | `wide-dark-radio-default.png` | Helper hierarchy + visual review | Pass |
| Wide dark About | About top bar, version, supported models, navigation rail in landscape/dark theme | `wide-dark-about-default.png` | Helper hierarchy + visual review | Pass |
| Compact/wide dark Settings, Backups, Diagnostics, Channels | Not captured in this pass | — | — | Not tested (scope: requested wide dark Radio/About plus prior evidence; no runtime UI changes) |
| Compact/wide light Diagnostics | Not captured in this pass | — | — | Not tested (outside requested evidence scope) |

### Notes on states

- `compact-light-channels-loaded.png` and `compact-light-settings.png` use an
  existing authorized local test backup; no backup was deleted or modified.
- `wide-dark-radio-default.png` was captured after temporarily revoking location
  permissions to avoid publishing a live Maidenhead grid locator; permissions
  were restored afterward.
- Legacy compact light/dark Radio screenshots contain the live grid locator
  captured during earlier validation; they are retained as historical evidence
  and should be replaced or masked before any public store-listing use.

## Behavioral checks (observed separately from static screenshots)

| Check | Action and observation | Result |
|---|---|---|
| Scroll position preservation across navigation | In compact light Channels, scrolled to Channel 13 (`Channel 13 · TALK13` at bounds `[77,554][439,609]`, followed by Channels 14–16). Opened Settings (configuration actions + Radio settings; Settings nav selected), then returned to Channels. The same first visible channel and bounds were preserved. | Pass |
| About external links | From More → About, tapped **GitHub repository**, **Report an issue**, and **View license**. Each launched Chrome (`com.android.chrome/...ChromeTabbedActivity`) with the expected URL (`github.com/guionardo/ham-config`, `/issues`, `/blob/main/LICENSE`). Android Back returned to About in Ham Config each time. | Pass |

## Observed defects, restrictions and follow-ups

- The global status banner remains visible on About and wide layouts and
  consumes viewport height; this is already tracked as follow-up #22, not a
  Phase 6.1 blocker.
- Wide dark captures were limited to Radio and About as requested; other
  destinations in that combination were not captured.
- Screenshots use the current local test backup and live app state; no app data
  was cleared, no backup deleted, no radio write performed, and no pending edit
  discarded.
- Capture helper qualification on device succeeded (`capture` and `publish`
  flows, stable hierarchy checks, visual review, duplicate/metadata guards);
  host-only tests remain 9/9 passing.

## Device state restoration

- Orientation restored to original portrait/auto-rotation settings
  (`user_rotation=0`, `accelerometer_rotation=1`).
- System theme restored to light (`cmd uimode night no`).
- Location permissions restored (`ACCESS_FINE_LOCATION` and
  `ACCESS_COARSE_LOCATION` granted again).
- Ham Config remained the focused app after validation.
