# Ham Config

<img src="docs/branding/ham-config-icon.png" alt="Ham Config radio-and-controls icon" width="112" align="right" />

Ham Config is an open-source Android application for backing up, editing, and
restoring configurations on VHF/UHF handheld radios (HTs) over USB.

Initial targets:

- Baofeng UV-5R / UV-5RA / UV-S9 (UV-5R family selection)
- Retevis RT-85
- USB-to-radio programming cables connected through Android USB OTG

The project is configuration-only. Voice, audio, PTT, and live radio operation
are intentionally out of scope.

Ham Config uses CHIRP-compatible CSV for portable channel import/export. Radio
image backups remain specific to the radio model and firmware.

The initial implementation uses Kotlin, Jetpack Compose, Android API 26+, and a
single `app` module.

## Project status

Phase 1 USB transport is complete: the single `app` module has a Compose USB
diagnostics screen, USB device enumeration and permission flow, and a serial
transport abstraction with deterministic unit tests. The CH340 cable path and
loopback test were validated on a physical Android device; remaining cable
chipsets are tracked in the hardware validation matrix.

Phase 2 read support is implemented and physically validated for the Baofeng
UV-5R/UV-5RA/UV-S9 family: the driver performs the clone-mode handshake, reads
and validates the complete image, identifies the firmware, and saves a local
backup with SHA-256 metadata. Physical UV-5RA and UV-S9 units with `HN5RV011`
firmware were read successfully over a CH340 cable; the UV-S9 probe includes
CHIRP's A58 magic candidate used by BF-F8HP-style UV-5R variants.

UV-5R write support is also implemented and physically validated: writing
requires a backup read in the same session, an explicit confirmation warning,
matching identity, firmware, and auxiliary memory checks, progress reporting,
and read-back verification in the active clone session. The physical UV-5RA
and UV-S9 units with `HN5RV011` firmware were written from fresh backups and
verified; follow-up reads matched their original SHA-256 checksums.

Phase 3 Retevis RT-85 read/write support is implemented from CHIRP's `th_uv88`
protocol and physically validated over a CH340 cable: the diagnostics screen
lets you select UV-5R or RT-85 before reading, rejects other UV88-family
fingerprints and cross-model images, reads the complete 8864-byte image, skips
the RT-85 protected memory range on writes, and verifies writes by reopening
the transport and reading the image back. A physical RT-85 write completed and
verified with the same SHA-256 on follow-up read. The driver tolerates the
RT-85's observed reserved work-mode bit (`0x20` at offset `0x1140`) during
read-back verification. See [`AGENTS.md`](AGENTS.md) and
[`.planning/ROADMAP.md`](.planning/ROADMAP.md).

Phase 4 configuration support is implemented: the diagnostics screen decodes
the validated radio image into editable channels and supported radio settings,
validates frequencies, tones, DTCS, duplex/offset, power, bandwidth, tuning
steps, names, and model limits, and preserves unknown image bytes when applying
edits. Applying changes creates a new backup image while keeping the original
backup; saved backups can be listed and loaded for restore to a compatible
radio. CHIRP-compatible CSV import/export supports the modern CHIRP header,
legacy/minimal files, quoted fields, comments, and validation of imported
values. UV-5R-family and RT-85 images are covered by deterministic round-trip
tests. The channel editor includes a repeater helper for shift/offset and
access-tone setup (with IARU Region 2 shift suggestions) and can calculate a
Maidenhead grid locator from on-device GPS to include in the channel comment.
The Radio tab shows the mobile's current location as a Maidenhead grid locator;
location permission is optional and the app remains offline.

Phase 5 release support is complete: write confirmation, progress reporting,
and read-back verification are integrated, the app has no network permission
and works offline after installation, and the repository includes supported
hardware/limitations documentation, a release verification checklist,
synthetic protocol fixtures, licensing notices, and repeatable debug/release
builds.

Phase 6 refines the user experience incrementally, without changing the radio
protocol or write-safety contracts. The plan is tracked in
[#20](https://github.com/guionardo/ham-config/issues/20) and the
[roadmap](.planning/ROADMAP.md).

New contributors should start with [`DEVELOPMENT.md`](DEVELOPMENT.md). It
explains the Android setup, building and testing commands, physical-device
testing, and the small amount of Kotlin/Compose vocabulary needed for this
project.

```sh
./gradlew test                              # run JVM unit tests
./gradlew assembleDebug                     # build the debug APK
./gradlew assembleRelease                   # build the unsigned release APK
./gradlew installDebug                      # install on a connected device
./scripts/verify.sh                         # clean test + debug/release build
```

See [`SUPPORTED_HARDWARE.md`](SUPPORTED_HARDWARE.md) for cables, radio models,
firmware limits, and connection steps, [`RELEASE.md`](RELEASE.md) for release
verification, [`PLAY_STORE_LISTING.md`](PLAY_STORE_LISTING.md) and
[`PLAY_CONSOLE_CHECKLIST.md`](PLAY_CONSOLE_CHECKLIST.md) for Google Play
submission, [`PRIVACY.md`](PRIVACY.md) for the privacy policy,
[`CHANGELOG.md`](CHANGELOG.md) for 0.1.0 notes, and [`NOTICE.md`](NOTICE.md)
for licensing. Ham Config is licensed under GNU GPL
v3.0; see [`LICENSE`](LICENSE).

## Safety

Writing a radio can overwrite its existing configuration. Always keep a known-
good backup and verify model/firmware compatibility before writing.

## Author

Created by **Guionardo Furlan (PU5AGE)** — Blumenau, Santa Catarina, Brazil.
