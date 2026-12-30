# Changelog

## 0.1.0 — 2026-12-30

First open-source release.

### Added

- Android USB diagnostics with cable enumeration, permission handling, serial
  transport checks, and loopback testing.
- Baofeng UV-5R/UV-5RA/UV-S9 read, backup, write, and read-back verification
  using the UV-5R clone protocol, including the A58 magic candidate used by
  UV-S9/BF-F8HP-style variants.
- Retevis RT-85 read, write, protected-range skipping, and read-back
  verification using the RT-85/UV88 protocol.
- Model-aware configuration editor for channels and supported radio settings,
  with validation and preservation of unknown image bytes.
- CHIRP-compatible CSV import/export (modern, legacy, minimal, quoted, and
  commented files) with value validation.
- Local backup metadata with SHA-256 checksums, automatic backup creation when
  applying edits, saved-backup listing/loading for restore, and a multi-select
  cleanup form to remove old backups with confirmation.
- Repeater helper for creating shifted channels with IARU Region 2 shift
  suggestions, CTCSS/TSQL/DTCS access tones, and optional on-device GPS
  Maidenhead grid locator in the CSV comment. The Radio tab also shows the
  current mobile location as a Maidenhead grid locator. Location permission is
  optional and used only when requested; no network access is used.
- Tabbed Radio / Editor / Backups / Diagnostics UI with edge-to-edge layout,
  adaptive navigation and multi-column channel grid on wide screens, and
  preserved tab/scroll state.
- Offline, configuration-only app with no network permission.
- Added an About tab with author information for Guionardo Furlan (PU5AGE),
  Blumenau, Santa Catarina, Brazil.
- GitHub Actions CI for pull requests and tag-triggered release workflow with
  optional release-keystore signing for APK and Android App Bundle (`.aab`),
  SHA-256 release checksums, and Sigstore build-provenance attestations.
- Google Play submission preparation: Gradle release signing from environment
  secrets, signed `bundleRelease` workflow output, privacy policy, store
  listing copy, and Play Console checklist.
- Deterministic JVM tests, synthetic protocol fixtures, hardware validation
  reports, supported-hardware documentation, release checklist, and licensing
  notices.

### Safety

- Writes require explicit confirmation and matching radio identity/firmware
  checks, show progress, and report success only after read-back verification.
- Original backups are retained when applying editor changes; failed writes
  instruct the operator to preserve details and restore the known-good backup.

### Known limitations

- Additional cable chipsets (FTDI, CP210x, PL2303, CDC) are supported by the
  serial library but still need physical validation (issue #7).
- Other radio models and firmware variants require dedicated captures and
  fixtures before support is claimed.
- CSV comments are portable CSV/editor data and are not stored in the
  supported radio images.
- Live radio control, voice/audio, PTT, DMR/digital modes, and cloud sync are
  out of scope for v1.
