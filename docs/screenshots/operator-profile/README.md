# Operator profile – #36 completion evidence

## Revision and environment

- Branch: `feat/36-operator-profile-completion`.
- Qualification revision: `1310baf1744f42dbd209923a7f95178620d4cba4`
  (`Keep operator dialog usable with IME and large text`) for the full UI
  matrix; review follow-up `f44fcbe303f4f6043aadb8d06d27f35a46370d90`
  changed the projection status rule and reconfirmation copy, and the affected
  physical reconfirmation screenshot was refreshed there. The installed app
  had no source changes beyond those commits; only documentation/evidence
  files were uncommitted during capture.
- Physical device: Redmi Note 9S (Mi 9S global), Android 12 / API 31, app
  0.1.0 (1), 1080×2400 physical, 440 dpi, pt-BR. No radio was programmed.
- API 26 emulator: disposable headless AOSP x86 AVD `ham36-api26`, Android
  8.0 / API 26, app 0.1.0 (1), default en-US then changed to pt-BR in the
  emulator. Display was 320×640 at 160 dpi with `wm size 540x960` / `wm
  density 240` overrides; `screencap` PNGs are 320×640. The AVD was deleted
  after qualification.
- Installed debug APK SHA-256 at `f44fcbe`:
  `926ddb08a170e3df5238bd3c45d0e67c00561ae004b6897f8462b3f28754a35e`;
  the same hash was verified on the physical device at `/data/app/.../base.apk`.
  The earlier API 26 run at `1310baf` used debug APK
  `b0f16140b4e5691ce168d9790ab2ac94aea4e8d9c2baa09eb96d2b09c0b31a46`
  verified at the emulator's `/data/app/.../base.apk`.
- Release unsigned APK SHA-256 at `f44fcbe`:
  `11364c559789137fd00de990e589e70e05c23e040f420f3a028356c73f92fe57`.
- Synthetic data only: profile values `test1`/`test1X`/`TEST1X`, `SYNTH1`
  and `SYNTH2`, all made up for testing; no real station callsigns were
  entered. Physical radio data came from the existing synthetic test backup
  `uv5r-20261230-214155-bee2d7fe.img` loaded for local editing only; no
  radio write, backup deletion, app data clear or CSV left behind.

## Build, tests and captures

`./scripts/verify.sh` at `f44fcbe` completed `BUILD SUCCESSFUL in 7m 45s`
(95 actionable tasks, clean `test assembleDebug assembleRelease`):
240 JVM tests in each debug and release variant, 0 failures, 0 errors,
0 skipped. `python3 -m unittest discover -s scripts/tests -p 'test_capture_ui.py'`
passed 9 tests. All linked PNGs were produced by
`scripts/capture-ui.sh capture` (physical device via ADB, `emulator-5556` on
API 26) with focus and stable-hierarchy checks
before and after capture, then visually inspected before `publish
--visual-confirmed`. The helper's title check requires the dialog title to be
visible, so lower fields in the landscape, API 26 and large-text views were
checked by scrolling and UIAutomator hierarchy inspection rather than by
hiding the title in the image.

## UI evidence matrix

| Scenario | Confirmed state | Evidence | Validation | Result |
|---|---|---|---|---|
| Compact light, channel editor with unsaved live draft | Channels tab selected, `Loaded uv5r-…`, `Edit channel`, `TALK12X` (7/7), original editor context | [compact-light-channels-draft-preserved.png](compact-light-channels-draft-preserved.png) | Hierarchy + visual | Pass |
| Compact light, first use / cleared profile | Operator dialog, unspecified issuer/territory/status, no saved confirmation date, no warning | [compact-light-operator-empty.png](compact-light-operator-empty.png) | Hierarchy + visual | Pass |
| Compact light, reconfirmation warning | Callsign `test1X`; station license/authorization reset to `Não informado`; warning explains reconfirmation retains a known status or saves as unspecified; COER B, credential `Vigente`, issuer/territory/presence unchanged | [compact-light-operator-reconfirm.png](compact-light-operator-reconfirm.png) | Hierarchy + visual | Pass |
| Compact light, IME/autofocus and scrolling | Callsign field focused, Gboard visible; dialog resized above IME. Swiping inside the dialog brought `Confirmar e salvar`, `Cancelar` and `Limpar perfil` into the hierarchy above the keyboard | [compact-light-operator-ime.png](compact-light-operator-ime.png) | Hierarchy + visual + scroll check | Pass |
| Compact light, saved profile at 1.5 font scale | Persisted `BR/B/Vigente/Brasil/Doméstico/Vigente` and `SYNTH1` after cold launch; large text wraps legibly and scrolls | [compact-light-operator-saved-large-font.png](compact-light-operator-saved-large-font.png) | Hierarchy + visual + scroll check | Pass |
| Compact dark, unsaved declaration | Dark theme, same synthetic BR/BR domestic class B declaration with both statuses `Vigente`; retained after light/dark and rotation changes | [compact-dark-operator-declaration.png](compact-dark-operator-declaration.png) | Hierarchy + visual | Pass |
| Wide light, landscape phone | Adaptive rail visible behind dialog; dialog is centered with max width; top of scrollable declaration shows `Brasil`, `SYNTH1`, `Classe COER declarada · B` | [wide-light-operator-declaration.png](wide-light-operator-declaration.png) | Hierarchy + visual | Pass (top viewport; lower fields verified after scroll) |
| Wide dark, landscape phone | Dark wide layout, same declaration; top viewport legible with good contrast | [wide-dark-operator-declaration.png](wide-dark-operator-declaration.png) | Hierarchy + visual | Pass (top viewport; lower fields verified after scroll) |
| API 26 compact light, English, empty profile | `Operator profile` dialog in en-US; unspecified issuer/territory/status; localized English labels | [compact-light-operator-api26-empty.png](compact-light-operator-api26-empty.png) | Hierarchy + visual | Pass |
| API 26 compact light, English, saved profile | Persisted `SYNTH2`, Brazil / class B / `Current` credential / `Domestic`; `Last confirmed on 2026-12-31` | [compact-light-operator-api26-saved.png](compact-light-operator-api26-saved.png) | Hierarchy + visual + scroll check | Pass (scroll viewport shows top fields; lower fields/buttons reachable by scrolling) |
| API 26 compact light, pt-BR, empty profile | Menu entry `Perfil do operador`; Portuguese dialog labels with `Não informado`; surrounding app navigation remains English | [compact-light-operator-api26-ptbr-empty.png](compact-light-operator-api26-ptbr-empty.png) | Hierarchy + visual | Pass |

## Behavioral checks observed on physical device and API 26 emulator

- **Return to originating editor:** Opened from More options while the
  Channel 012 editor had unsaved `TALK12` → `TALK12X`; after Cancel the same
  editor, active Channels tab, channel name `TALK12X` and form state
  remained. No `files/draft-journal` entry was created and no radio/backup
  was written.
- **First use:** After clearing the profile, typing `x` in the callsign field
  left station status `Não informado` and showed no warning; `no_backup` stayed
  empty. JVM test `firstRunCallsignEntryDoesNotWarnUntilAStationStatusWasDeclared`
  also covers this and the subsequent declared-then-changed case.
- **Outer whitespace / case:** Leading space (` test1`) kept station license
  `Vigente` with no warning; Cancel/reopen restored saved `test1`. A direct
  edit `test1` → `test1X` showed the warning. Replacing the whole field by
  backspacing was not used as a case test because intermediate edits are
  genuine normalized changes; locale/case normalization is covered by
  deterministic JVM tests under tr/pt-BR/en locales.
- **Reset + cancel:** `test1` → `test1X` reset station license to `Não
  informado`, kept COER B, credential `Vigente`, issuer Brasil, operation
  Brasil and context Doméstico; Cancel discarded it and reopening showed
  `test1` + `Vigente`.
- **Save + reopen + cold launch:** Confirming `test1X` after explicitly
  selecting station `Vigente` closed the dialog over the preserved editor and
  changed `no_backup/operator.bin` (old SHA-256 `5eafd41d…`, new
  `7437ff7b…`). Reopening showed `test1X` and `Vigente` with no warning. Later
  saving `SYNTH1` and force-stopping/relaunching also showed the persisted
  fields.
- **Rotation and theme:** With unsaved form fields, forced portrait →
  landscape (`user_rotation=1`) → portrait and light → dark → light retained
  all selected values and the open dialog. Original text/field values did not
  reset.
- **Clear and cancel clear:** Tapping `Limpar perfil` showed the explicit
  removal confirmation; Cancel kept the saved profile. Confirming removal
  deleted `no_backup/operator.bin`, returned to the editor with `TALK12X`
  still present, and reopening showed the empty first-use form.
- **Reconfirmation does not force a positive declaration (`f44fcbe`):** With
  the warning visible for `test1X` and station `Não informado`, tapping
  `Confirmar e salvar` closed the dialog and persisted the unspecified station
  status (`operator.bin` SHA-256 changed from `3a5833b2…` to `e552a449…`);
  reopening showed `test1X` + `Não informado` with no warning. The profile was
  then cleared, leaving `no_backup` empty. `OperatorProfileTest` covers the
  same non-blocking save path.
- **Corrupt storage recovery:** Appending one byte to the synthetic
  `operator.bin` produced `Não foi possível ler o perfil…` with Retry, Cancel
  and Clear. Retry and Cancel left the corrupted file and hash unchanged
  (`3dfc3e26…`), so no silent overwrite occurred; confirming `Limpar perfil`
  removed it and reopened empty. Host tests additionally cover truncated,
  future-version, checksum-failing, staging-interruption and save/clear
  failures.
- **TalkBack (partial):** Enabled the installed TalkBack service; `dumpsys
  accessibility` showed `Bound services: TalkBack` and the training overlay
  was dismissed. A green accessibility focus outline appeared over the
  profile notice, and UIAutomator exposed labels for fields, buttons and
  warning text. Automated ADB swipe traversal did not reliably advance the
  focus rectangle and spoken audio cannot be observed over ADB, so spoken
  announcements and complete focus order were **not verified**. TalkBack was
  disabled afterwards (`enabled_accessibility_services=null`,
  `accessibility_enabled=0`).
- **API 26 English flow:** On the AOSP x86 API 26 emulator, first-use callsign
  entry `SYNTH2` showed no warning. Selecting Brazil, class B, credential
  `Current`, local operation Brazil, `Domestic`, station license `Current` and
  saving created `no_backup/operator.bin`. Reopening showed `Last confirmed on
  2026-12-31` and the saved values. Appending `X` (`SYNTH2X`) reset station
  license to `Unspecified`, kept COER B / credential `Current` / issuer /
  operation / context, and displayed the reconfirmation warning. Back/Cancel
  preserved saved `SYNTH2`. `Clear profile` showed the English confirmation
  and removed `no_backup/operator.bin`.
- **API 26 pt-BR:** After changing only the emulator locale to pt-BR, the
  menu entry `Perfil do operador` and dialog labels appeared in Portuguese
  (`País de emissão da habilitação`, `Indicativo da estação (opcional)`,
  `Não informado`); surrounding app navigation remains English as in the
  existing localization scope. No radio/USB hardware is available on this
  emulator, so no hardware or backup claims are made for it.

## Privacy checks on device

- The profile was stored only in app-private
  `/data/user/0/org.hamconfig/no_backup/operator.bin`; `run-as` listing showed
  no callsign in `files/` (only existing `profileInstalled` and empty
  `draft-journal`) and none in external backups. Binary inspection showed the
  expected local callsign in `no_backup/operator.bin` only. Source boundary
  test `OperatorPrivacyBoundaryTest` confirms operator types are absent from
  CSV/CHIRP, radio backup, journal, diagnostics and log code, and manifest
  permissions remain only the existing location permissions with
  `allowBackup=true` unchanged.
- `adb logcat -c`, opening the saved profile, closing it and dumping logs showed
  no app log containing `SYNTH1`, `operator.bin` or `COER`.
- Actual CSV export from Settings loaded with the existing backup produced
  `/sdcard/Download/ham-config-channels.csv` (1,905 bytes, 21 lines: header +
  20 channels). `grep -c SYNTH1` returned 0; the temporary CSV was deleted.
  No radio backup was modified; the existing backup directory remained 22
  `.img`/`.txt` pairs.
- `bmgr list transports` showed Local, D2D (`com.google.android.gms/...D2dTransport`)
  and Google backup transports. `bmgr backupnow org.hamconfig` ended with
  `Transport error` in this environment, and no second device/account was
  available for D2D; therefore actual cloud/D2D backup or restore was **not**
  verified. Exclusion from Auto Backup relies on `noBackupFilesDir` platform
  behavior and is not claimed as tested beyond the observed storage location.
- OS services active: GMS AutofillService and Gboard LatinIME. The app does
  not control keyboard/autofill learning or suggestions; no claim is made
  about whether Gboard/autofill retain or surface typed synthetic text. No
  autofill suggestion flow was tested.

## Not tested or remaining gaps

- **English on physical device:** The physical device is pt-BR and `cmd
  locale` is unavailable on this Android 12 build. English runtime was
  qualified on the API 26 en-US emulator (menu and dialog labels); pt-BR
  runtime was qualified on the physical device and API 26. Both
  `values/operator.xml` and `values-pt-rBR/operator.xml` have the same 28
  keys in the same order. Surrounding existing screens/navigation outside the
  operator menu/dialog remain English where not otherwise translated.
- **API 26 scope:** API 26 emulator qualification covered the operator profile
  flow only; the headless AOSP emulator has no USB radio, backup fixtures or
  GMS keyboard/autofill/TalkBack. Hardware, backup and TalkBack findings still
  come only from the physical API 31 device.
- **TalkBack spoken output/full traversal** and cloud/D2D restore are
  unverified as described above.
- No physical radio or RF operation was performed; #37 engine and #38
  consultation UI were not modified.

## Restored device state

After qualification the physical device was restored to automatic rotation
(`accelerometer_rotation=1`, `user_rotation=0`), light night mode (`night
no`), `font_scale=1.0`, no accessibility service enabled, and app profile
removed (`no_backup` empty). The synthetic test backup remains untouched and
the temporary exported CSV was removed. The app was left after a fresh
launch with no saved operator profile. The disposable API 26 emulator was
stopped and its AVD deleted; the physical device was not changed during the
API 26 rerun.
