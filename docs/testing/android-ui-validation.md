# Android UI validation protocol

Use this procedure for all visible changes to Ham Config. It is independent
of the coding agent: follow it from OpenCode, Codex, a terminal or a manual
review. The capture is evidence of the **observed** screen, not proof that
a navigation command succeeded.

## 1. Prepare the environment

Requirements: JDK and Android SDK (see [development setup](../../DEVELOPMENT.md)),
ADB, Python 3.9+, and an authorized physical Android device or emulator.
Use the exact PR revision. Record the branch, commit, device model, Android
version/API, app version, and whether the working tree contains changes.
Do not claim revision-specific validation for an unrecorded dirty build.

```sh
git branch --show-current
git rev-parse HEAD
git status --short
./gradlew test assembleDebug
adb devices -l
export ANDROID_SERIAL="YOUR_DEVICE_SERIAL"
adb -s "$ANDROID_SERIAL" install -r app/build/outputs/apk/debug/app-debug.apk
adb -s "$ANDROID_SERIAL" shell getprop ro.product.model
adb -s "$ANDROID_SERIAL" shell getprop ro.build.version.release
adb -s "$ANDROID_SERIAL" shell getprop ro.build.version.sdk
```

Replace the placeholder before running the command. Choose one transport
explicitly when wired and wireless ADB are both present. Record the app
version from About or package information. Record the actual test result,
including the test count when available; do not count a build as a test.

Before launching, changing theme/orientation or opening a test backup,
check for pending edits. Do not discard them, replace the active image,
clear app data, change developer settings, delete backups, or write to the
radio for screenshot capture. Use an existing authorized test backup or a
synthetic fixture and keep the original. A dedicated emulator is preferable
for destructive or failure simulation in separate tests.

Keep the original theme and orientation and restore them after testing.
If changing settings or opening a browser would interrupt another task or
risk pending edits, ask the maintainer. Actual radio hardware qualification
is a separate, explicitly authorized workflow.

## 2. Plan a capture matrix

For each feature, list the intended destination, state, distinguishing
content, layout and theme before navigating.

Ham Config's current navigation adapts at 840 dp of available width. A
landscape phone is not necessarily wide: check the actual rail/bottom bar.
System night-mode settings are not proof of the effective app theme.
Visually confirm the rendered theme. Test both orientations where supported.

| Layout | Theme | Evidence required |
|---|---|---|
| Compact | Light | Changed screens/states and navigation |
| Compact | Dark | Changed screens/states and contrast |
| Wide | Light | Changed screens/states and adaptive rail |
| Wide | Dark | Changed screens/states and adaptive rail/contrast |

Adjust the scope to the actual issue. A screen's normal, empty, error,
disabled, loading, editing and confirmation states may be different scenarios;
only capture states that can be produced safely. Mark unavailable scenarios
as not tested with the reason; do not invent evidence.

## 3. Navigate, inspect and capture

1. Bring Ham Config to the foreground; dismiss unrelated overlays only
   when safe. Inspect the accessibility/UIAutomator hierarchy to locate
   the requested navigation item. Prefer matching text, content description
   or resource ID over fixed coordinates. If a coordinate tap is needed,
   derive it from the current element bounds.
2. Navigate. Poll with a bounded timeout until the actual title and
   **screen-specific** content are present. A navigation label can be visible
   on every screen; do not use it alone as proof of the active destination.
   When exposed, also verify the selected navigation element.
3. Use the capture helper from the repository root. Give it the exact
   title and at least one distinguishing visible label or label prefix from
   the expected state. The helper checks the focused Ham Config window,
   checks the accessibility hierarchy twice until stable, captures a PNG
   and compares the hierarchy again. It does not perform taps or change
   any settings.
4. Open the candidate PNG using an image-capable agent or human reviewer.
   Confirm the actual screen, data/state, selected destination, theme,
   orientation/layout, absence of external overlays, legibility and clipping.
   A stable accessibility tree alone cannot prove visual correctness, and
   theme/layout flags are claims to be reviewed, not detected properties.
5. Publish only if the PNG is correct. If not, repeat the navigation and
   capture; do not rename a wrong screenshot to the requested scenario.
   Review the full evidence set for near-duplicates and incorrect names.

Example: Channels with a configuration loaded (English UI). Adjust labels
to what the application actually displays. Do not relax a contextual marker
just to make validation pass.

```sh
candidate=$(./scripts/capture-ui.sh capture \
  --screen channels --title Channels --layout compact --theme light \
  --state loaded --expect "Add channel" --expect-prefix "Channels (")

# Examine "$candidate/capture.png" at its original resolution.
# Review "$candidate/metadata.json" for capture checks and image dimensions.
# Only after actually confirming the image:
./scripts/capture-ui.sh publish "$candidate" \
  --output-dir docs/screenshots/ui-foundation --visual-confirmed
```

Optional: pass `--serial SERIAL` to select a device, `--selected Channels`
when UIAutomator exposes an exact selected accessibility label, or
`--timeout 60` to allow more time for stabilization. Repeat `--expect` or
`--expect-prefix` for additional distinguishing markers. Use the actual
localized labels for the selected locale.

The capture command prints a temporary candidate directory only on success.
It does not save a definitive screenshot in the project. Publish checks
PNG metadata/hash, rejects exact duplicates under a different name and
requires explicit visual confirmation. It refuses overwriting an existing
file unless `--replace` is supplied. For legacy evidence with a wrong
filename or a changed scenario name, replace/remove the invalid file
deliberately and update the index; do not leave misleading duplicates.

If the hierarchy is incomplete (e.g. merged Compose semantics), cannot be
stabilized, or the window is not focused, the helper fails rather than
silently approving a capture. Use a different distinctive visible element
if available. Otherwise record the automation limitation and, if an
image-capable agent or human can independently verify the exact screen
and state, obtain manual evidence with the original PNG and document
"manual visual verification" and why the hierarchy check was unavailable.
When neither verification is possible, mark the evidence as pending.

The helper keeps temporary candidate data outside the repository. Delete
your own candidate directories after review/publish; do not commit temporary
files, XML hierarchies or metadata dumps containing unrelated device data.

## 4. Publish evidence

Save original PNGs under `docs/screenshots/<feature>/` and include a
README.md. The filename pattern for new evidence is:

```text
<layout>-<theme>-<screen>-<state>.png
```

Use lowercase words separated by hyphens. For example,
`compact-light-channels-loaded.png` or `wide-dark-about-default.png`.
Do not use ambiguous names such as `current.png` or `screen1.png`.
Preserve native resolution and do not retouch screenshots to make tests
appear to pass. Use approved test data and avoid accidentally including
unrelated notifications or private device information.

The README must include:

- Feature/issue, branch, tested commit and any local changes.
- Device model, Android version/API, app version, resolution, orientation.
- Build/test commands, results, passing/failing counts when available.
- Expected matrix and actual outcome for each scenario (passed, failed,
  or not tested), including the relative screenshot path and validation
  method (hierarchy + visual review, or explicitly manual).
- Observed defects, incomplete coverage and any restrictions on test data.
- Confirmation that theme/orientation were restored, or any intentional
  changes left for the maintainer.

Example matrix:

| Expected scenario | Confirmed screen/state | Evidence | Validation | Result |
|---|---|---|---|---|
| Compact light Channels, loaded | Channels with Add channel visible | compact-light-channels-loaded.png | Hierarchy + visual | Pass |
| Wide dark About | Not captured | — | — | Not tested (reason) |

For behavioral checks such as scroll retention or external About links,
perform the action and observe the result separately; static screenshots
alone cannot establish those behaviors. Do not record a pass unless it was
actually tested. Link the evidence README in the relevant PR and report any
remaining gaps before requesting review or merge.

## 5. Host-only script qualification

The helper uses only Python's standard library and ADB. Its deterministic
tests do not require an Android SDK or physical device:

```sh
python3 -m unittest discover -s scripts/tests -p 'test_capture_ui.py'
```

The tests exercise hierarchy guard conditions, PNG integrity, provisional
capture, screen change detection, explicit publish confirmation and duplicate
detection. They do not replace device qualification or visual inspection.
