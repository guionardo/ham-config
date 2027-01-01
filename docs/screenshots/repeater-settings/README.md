# Phase 6.4 · Repeater assistant and radio settings (#24)

The application revision tested on 2027-01-01 was
`f64249c6122848d56c0d447f26e948f7cd5e6df7` on
`feat/24-repeater-and-settings`. The application and tests matched the
commit. The working tree contained untracked provisional evidence from the
earlier revision. Each published PNG was captured again with the tested APK.

## Environment and verification

- Android SDK built for x86, Android 8.0.0 / API 26, `emulator-5564`.
  Ham Config 0.1.0 debug, version code 1, package `org.hamconfig`.
- `./scripts/verify.sh` passed with 282 JVM tests in each of debug and
  release, zero failures and zero skips. Both APKs built and release lint
  passed. [CI on the tested revision](https://github.com/guionardo/ham-config/actions/runs/53138504535)
  passed. The host capture tests passed (9 tests, `python3 -m unittest
  discover -s scripts/tests -p test_capture_ui.py`).
- Installed `app/build/outputs/apk/debug/app-debug.apk` with
  `adb -s emulator-5564 install -r`. Used the debug simulation activity
  with `channels-guide`, `channels-full` and `settings-rt85`. The radio data
  and locator were synthetic. The permission prompt came from Android.
- Portrait used 720 × 1280 logical pixels at 240 dpi. Landscape used
  1280 × 720 at 200 dpi and 160 dpi for the final review. The emulator
  returned native PNGs at 1080 × 1920 and 1920 × 1080 respectively.
  The system locale was en-US or pt-BR. The simulator's dark option
  selected the dark palette.
- `scripts/capture-ui.sh` checked focus, title and contextual labels in
  stable UIAutomator hierarchies before and after each capture. Each PNG
  was inspected at its original resolution for the active step, model,
  controls, layout, theme and legibility before publication. Settings
  showed the selected bottom tab or navigation rail. The assistant uses
  a full-screen dialog. Candidates obscured by the keyboard were rejected.
- Restored English, portrait, automatic rotation, native resolution and
  420 dpi. Confirmed the original light system theme.

## Capture matrix

Each row passed hierarchy checks and visual review. The compact settings
page scrolls to the local image actions below the visible controls.

| Layout and locale | Observed state | Evidence |
| --- | --- | --- |
| Compact dark, en | UV-5R manual shift, RX 146.940 and TX 146.340 MHz | [Frequency](compact-dark-assistant-frequency-en.png) |
| Compact dark, en | DTCS 023 NN after location denial | [Access](compact-dark-assistant-access-denied-en.png) |
| Compact dark, en | Slot 002 and explicit draft action | [Review](compact-dark-assistant-review-en.png) |
| Compact dark, en | UV-5R squelch, backlight and beep | [Settings](compact-dark-settings-uv5r-en.png) |
| Compact dark, en | Squelch 9, backlight and beep off, seven channels | [Edited settings](compact-dark-settings-edited-en.png) |
| Compact light, pt-BR | Region 2 suggestion, decimal commas | [Frequência](compact-light-assistant-frequency-pt-br.png) |
| Compact light, pt-BR | CTCSS 100,0 Hz and unselected locator | [Acesso](compact-light-assistant-access-pt-br.png) |
| Compact light, pt-BR | CSV comment after explicit opt-in | [Revisão](compact-light-assistant-review-pt-br.png) |
| Compact light, pt-BR | UV-5R with six-channel draft | [Configurações](compact-light-settings-uv5r-pt-br.png) |
| Wide light, en | RT-85 simplex with equal RX and TX | [Frequency](wide-light-assistant-simplex-en.png) |
| Wide light, en | RT-85 with two settings | [Settings](wide-light-settings-rt85-en.png) |
| Wide dark, pt-BR | DTCS code and polarity | [Acesso](wide-dark-assistant-access-pt-br.png) |
| Wide dark, pt-BR | RT-85 slot 001, range 1–200 and ten-character limit | [Revisão](wide-dark-assistant-review-pt-br.png) |
| Wide dark, pt-BR | RT-85 squelch and beep | [Configurações](wide-dark-settings-rt85-pt-br.png) |

## Behavioral checks

- Entered 1146.940 MHz on the UV-5R. The RX message appeared and Next
  was disabled. With RX 136.1 MHz and a manual negative 0.600 MHz shift,
  TX was 135.500 MHz. The TX message appeared and Next was disabled.
  The RT-85 also blocked 1146.940 MHz. JVM tests checked field attribution
  for RX, shifted TX and split TX in the manual editor and for RX and
  shifted TX in the assistant.
- Denied location in the Android prompt, selected DTCS and continued
  through review. Occupied position 1 disabled Add to draft. Restored
  position 2, went back and confirmed DTCS was retained. Adding the
  channel changed the count from six to seven. With all 128 slots occupied,
  both creation buttons were disabled.
- Reviewed the pt-BR draft with the synthetic locator GG66AA available.
  The comment was absent until explicitly selected. Cancel returned to
  six channels and three settings with the pending draft warning. JVM
  checks compared the existing channel and comment before and after preview.
- Confirmed a simplex channel on the RT-85 and observed the count change
  from zero to one. Both locales showed two settings and no backlight
  selector. On the UV-5R the slider, timeout choice and beep switch updated
  the local draft. Codec tests checked range limits and unsupported IDs.

## Limits

The matrix samples both languages across the four layout and theme
combinations. It does not cover every language, model and screen permutation.
The simulator handles edits in memory. Actual GPS fixes, provider timeouts,
private journal persistence, CSV file export and saving a local image were
outside the interactive session. The manual split TX case was tested on the
JVM. No physical radio operations were performed.
