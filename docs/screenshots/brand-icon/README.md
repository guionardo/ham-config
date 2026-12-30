# Brand icon launcher validation screenshots

## Context

- Feature / issue: PR #30 / issue #29 — Introduce the Ham Config radio-and-controls icon
- Branch: `feat/29-brand-icon`
- Tested revision: `80ed63a803d46ab400ba15bbb7bc86a3e03d902e`
- Local changes during validation: none to application/runtime code; only
  screenshot evidence and this README were added for publication.
- Date: 2026-12-30
- Device: Redmi Note 9S (`curtana`), MIUI launcher (`com.miui.home`)
- Android version / API: Android 12 / API 31
- App version: `0.1.0` (debug build), package `org.hamconfig`
- Native resolution: compact 1080×2400 portrait
- ADB serial: `192.168.1.16:38003`

## Build, test and device checks

- `git branch --show-current` → `feat/29-brand-icon`
- `git rev-parse HEAD` → `80ed63a803d46ab400ba15bbb7bc86a3e03d902e`
- `git status --short` before evidence → clean
- `python3 -m unittest discover -s scripts/tests -p 'test_capture_ui.py'` → **9 passed**
- `./gradlew test assembleDebug` → **BUILD SUCCESSFUL**, **98 debug JVM tests
  passed**, **98 release JVM tests passed**
- `adb -s 192.168.1.16:38003 install -r app/build/outputs/apk/debug/app-debug.apk`
  → **Success** (app data preserved; Ham Config was not launched)
- Store PNG check: `docs/branding/ham-config-icon.png` is 512×512 RGBA, opaque
  full-square, 15,647 bytes.

## Capture method and validation

The launcher is owned by `com.miui.home`, so `scripts/capture-ui.sh` cannot be
used: its hierarchy guard intentionally requires the focused window to belong to
`org.hamconfig`. These captures are therefore **manual visual evidence** using
unmodified original `adb exec-out screencap -p` PNGs. Device UIAutomator hierarchy
was also inspected to verify the launcher package and locate the actual Ham Config
icon node (`content-desc="Ham Config"`, icon bounds `[74,180][246,352]`,
label bounds `[33,357][287,463]` on the selected launcher page) before visual
inspection of each PNG.

The device uses its native MIUI launcher icon mask (rounded-square/squircle).
The icon was visually reviewed at actual launcher size: the white HT silhouette,
antenna, side controls, display and two adjustment sliders remain distinguishable;
the green background fills the adaptive mask cleanly with no clipping of the
foreground content, and the `Ham Config` label is legible.

## Evidence matrix

| Expected scenario | Confirmed launcher/icon state | Evidence | Validation | Result |
|---|---|---|---|---|
| Compact light launcher, Ham Config icon | Page 3 with `Ham Config` icon/label; MIUI rounded-square mask; green background, white HT/sliders, mint display; no clipping; label legible | `compact-light-launcher-home-ham-config-icon.png` | UIAutomator hierarchy check + manual visual review | Pass |
| Compact dark launcher, Ham Config icon | Same launcher page under system dark mode (`cmd uimode night yes`); icon remains clearly legible with strong contrast against the dark-tinted launcher background | `compact-dark-launcher-home-ham-config-icon.png` | UIAutomator hierarchy check + manual visual review | Pass |
| Android 13+ monochrome/themed adaptive icon | Not captured | — | — | Not tested (device is Android 12 / API 31; API 33 monochrome resource compiled but requires API 33+ launcher) |
| Other adaptive-icon masks (circle, teardrop, etc.) | Not captured | — | — | Not tested (default MIUI launcher exposes only its native mask; no third-party launcher installed) |
| Platform-managed splash screen | Not captured | — | — | Not tested separately (Ham Config was not launched to avoid disturbing app data; no custom splash resource was added) |

## Observed notes and limitations

- Icon foreground stays inside the adaptive mask; the antenna, display, knob and
  slider knobs are all visible at the actual launcher size.
- The page-3 wallpaper/apps shown are the device's existing launcher state; no
  launcher layout was edited. The unread badge on the Mi Browser dock icon is
  unrelated system launcher state.
- The dark-mode capture applies the system night mode; MIUI's page-3 wallpaper
  remains visually similar, but the icon contrast and label legibility were
  checked in both modes.
- No physical radio reads/writes or app-data changes were performed.

## Device state restoration

- System theme restored to light (`cmd uimode night no`).
- Orientation unchanged and restored to auto-rotation (`accelerometer_rotation=1`,
  `user_rotation=0`); stay-on override restored off.
- Launcher page left on the original page 3 where the Ham Config icon is located.
- The debug APK from tested PR revision `80ed63a` remains installed with the new
  launcher icon; no backups or app data were cleared and no pending edits were
  discarded.
