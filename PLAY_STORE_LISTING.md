# Google Play store listing copy

## App identity

- **App name:** Ham Config
- **Package name:** `org.hamconfig`
- **Category:** Tools (alternative: Communication)
- **Developer:** Guionardo Furlan (PU5AGE)
- **Developer location:** Blumenau, Santa Catarina, Brazil
- **Privacy policy URL:** https://github.com/guionardo/ham-config/blob/main/PRIVACY.md
- **Source code / license:** https://github.com/guionardo/ham-config — GNU GPL v3.0
- **Support / contact:** add your Play Console developer email; issue tracker:
  https://github.com/guionardo/ham-config/issues

## Short description (max 80 characters)

Back up, edit, and restore supported radio configs over USB.

## Full description (max 4000 characters)

Ham Config is an offline Android utility for backing up, inspecting, editing,
and safely restoring configurations of VHF/UHF handheld radios (HTs) over a USB programming cable
and OTG adapter.

Designed for radio operators who want to configure a handheld without a desktop
computer, Ham Config is configuration-only. It does not provide voice, audio,
PTT, live radio control, digital/DMR features, or cloud sync.

Features:
- Read and identify supported radios, then save a complete local backup with a
  SHA-256 checksum and metadata.
- Edit memory channels: frequency, duplex/offset/split, CTCSS/TSQL/DTCS tones,
  cross modes, bandwidth, tuning step, skip, power, and channel names.
- Repeater helper: enter a repeater output frequency and get IARU Region 2
  shift suggestions, offset presets, and access-tone fields for CTCSS, TSQL,
  or DTCS.
- Optional on-device GPS Maidenhead grid locator for repeater comments. Location
  permission is optional and never leaves your device.
- Import and export CHIRP-compatible CSV channel files.
- Write only after explicit confirmation, matching radio checks, progress
  reporting, and read-back verification. Keep a known-good backup before every
  write.
- Manage saved backups and remove old backups with a confirmation form.
- Works offline with no network permission, no accounts, no ads, and no
  telemetry.

Supported and physically validated hardware:
- Baofeng UV-5R / UV-5RA / UV-S9 family (HN5RV011 firmware validated)
- Retevis RT-85 (UV88 firmware validated)
- CH340 USB programming cable validated; other cable chipsets are supported by
  the serial library but should be checked against the project hardware matrix.

Other radio models and firmware variants may be rejected until they are
validated. Always verify model/firmware compatibility and keep a known-good
backup before writing.

Ham Config is open source under GNU GPL v3.0. Source code, detailed supported
hardware notes, and issue tracking are available at
https://github.com/guionardo/ham-config.

Ham Config is not affiliated with or endorsed by Baofeng, Retevis, TYT, CHIRP,
or Android device manufacturers. Radio names and trademarks belong to their
respective owners.

Privacy policy: https://github.com/guionardo/ham-config/blob/main/PRIVACY.md

## Release notes template (for Play Console, max 500 characters)

Ham Config 0.1.0: initial offline release with Baofeng UV-5R/UV-5RA/UV-S9 and
Retevis RT-85 support, backup/restore, safe verified writes, channel and
settings editor, repeater helper with optional GPS Maidenhead grid locator,
CHIRP CSV import/export, and backup cleanup. Configuration-only; no network
access.

## Store listing assets to prepare

- [x] App icon prepared: [512×512 RGBA PNG](docs/branding/ham-config-icon.png), full-square sRGB artwork; upload and store preview still require Play Console review.
- [ ] Feature graphic: 1024×500 PNG/JPEG, no transparent background.
- [ ] Phone screenshots: at least 2; capture Radio, Editor, Repeater helper,
      Backups, and About tabs. Use portrait 16:9 or 9:16, minimum 320 px,
      maximum 3840 px.
- [ ] Optional tablet screenshots for larger screen layouts.
- [ ] Short description (80-char limit) and full description above.
- [ ] Privacy policy URL live and publicly accessible.
- [ ] Support contact email entered in Play Console.
- [ ] App content declarations, Data safety, and content rating completed.

## Data safety summary

- No accounts, no ads, no analytics, no crash-reporting SDK, no data sharing.
- No network permission in the APK; no data collected or transmitted.
- USB permission/data is processed locally for radio configuration.
- Optional foreground location is processed on-device only to produce a
  Maidenhead grid locator and is not transmitted.
- CSV import/export uses Android's document picker at the user's request.

Confirm the final Data safety answers in Play Console against the built AAB.
