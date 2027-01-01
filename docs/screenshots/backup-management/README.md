# Backup management UI evidence (#25)

## Context and provenance

- Issue: #25 (Phase 6.5, refs #20).
- Branch: `feat/25-backup-management`.
- Application UI revision captured: `5f529ea8b85499e7ae5926c3b4da8918388ec5bc`.
  Final review-fix implementation revision verified: `2a755e7df9b7b71a3f3be0986e83a801776d58fa`
  (store/ViewModel-comment/tests only; rendered UI states unchanged).
- Build used for captures: debug APK `app/build/outputs/apk/debug/app-debug.apk`
  built and installed from that revision tree.
- Date: 2027-01-01.
- Device: Redmi Note 9S (`curtana`), Android 12 / API 31, ADB serial
  `192.168.1.12:37007`. Native compact PNG 1080×2400; wide landscape
  2400×1080. Device system locale was pt-BR; English captures used the
  debug-only simulation locale override. Device system theme was light; dark
  captures used the debug-only simulation dark flag. Orientation, rotation
  settings and system locale were restored after capture.

## Verification

- `./scripts/verify.sh` at final implementation `2a755e7`: **301 debug JVM
  tests** and **301 release JVM tests**, 0 failures, 0 errors, 0 skipped;
  debug/release APKs built and release lint passed.
- `python3 -m unittest discover -s scripts/tests -p 'test_capture_ui.py'`:
  **9 tests passed**.
- `adb -s 192.168.1.12:37007 install -r app/build/outputs/apk/debug/app-debug.apk`
  succeeded.
- Debug-only `DiagnosticSimulationActivity` rendered synthetic backup list
  states. No real backup files, SIM/radio data, active images or radio writes
  were involved. Each dialog/action was exercised locally in the debug harness;
  selection and confirmation taps did not delete real files, and export
  launchers were not given real storage targets.

## Capture method

`scripts/capture-ui.sh capture` verified the focused Ham Config window, exact
screen/dialog title, stable UIAutomator hierarchy before/after, contextual
markers and PNG integrity. Every provisional candidate was opened and visually
inspected for state, locale, theme, layout, overflow/clipping and legibility
before `scripts/capture-ui.sh publish ... --visual-confirmed`. A rejected
portrait-mislabeled wide candidate and an earlier clipped landscape delete
dialog candidate were discarded; the delete dialog was widened and recaptured.

## Matrix

| Layout / theme / locale | Confirmed state | Evidence |
| --- | --- | --- |
| Compact light en | Grouped backup list, active/original/protected markers, actions and protected delete-disabled reason | [compact-light-backups-list-en.png](compact-light-backups-list-en.png) |
| Compact light en | Lower list showing local edit, legacy backup, unprotected original and RT-85 group | [compact-light-backups-list-lower-en.png](compact-light-backups-list-lower-en.png) |
| Compact dark en | Selection mode: eligible-only select-all selected 2, active/protected ineligible reason, delete-selected action | [compact-dark-backups-selection-en.png](compact-dark-backups-selection-en.png) |
| Compact light pt-BR | Multi-delete confirmation listing selected entries and original-provenance warning | [compact-light-backups-dialog-delete-confirm-pt-br.png](compact-light-backups-dialog-delete-confirm-pt-br.png) |
| Compact dark pt-BR | Unprotect confirmation for protected original backup | [compact-dark-backups-dialog-unprotect-confirm-pt-br.png](compact-dark-backups-dialog-unprotect-confirm-pt-br.png) |
| Wide light en | Navigation rail and grouped backup header/actions; model section visible | [wide-light-backups-list-en.png](wide-light-backups-list-en.png) |
| Wide dark pt-BR | Rename dialog showing metadata-only explanation and existing name | [wide-dark-backups-dialog-rename-pt-br.png](wide-dark-backups-dialog-rename-pt-br.png) |
| Wide light pt-BR | Selection mode with eligible-only count, clear/cancel and delete-selected actions | [wide-light-backups-selection-pt-br.png](wide-light-backups-selection-pt-br.png) |
| Wide dark pt-BR | Multi-delete confirmation with full warning text readable after landscape width fix | [wide-dark-backups-dialog-delete-confirm-pt-br.png](wide-dark-backups-dialog-delete-confirm-pt-br.png) |

## Remaining gaps

- English/Portuguese dialog copies were visually sampled across the matrix;
  the locale override is debug-only because switching the physical device's
  system locale required reboot and was not performed.
- SAF document picker UI, real export file creation, local backup deletion and
  rename/protect operations against real app storage were not performed on the
  device; their semantics are covered by JVM backup-store/archive tests and
  the debug harness only rendered synthetic states.
- No USB/radio read, write, deduplication on physical hardware or RF test was
  performed for this issue.
