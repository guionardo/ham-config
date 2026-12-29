# Ham Config

Ham Config is an open-source Android application for backing up, editing, and
restoring configurations on amateur radios over USB.

Initial targets:

- Baofeng UV-5R
- Retevis RT-85
- USB-to-radio programming cables connected through Android USB OTG

The project is configuration-only. Voice, audio, PTT, and live radio operation
are intentionally out of scope.

Ham Config uses CHIRP-compatible CSV for portable channel import/export. Radio
image backups remain specific to the radio model and firmware.

The initial implementation uses Kotlin, Jetpack Compose, Android API 26+, and a
single `app` module. Phase 1 focuses on USB discovery, permission handling, and
serial transport diagnostics before radio protocols are added.

## Project status

Planning is complete and implementation starts with Android USB transport.
See [`AGENTS.md`](AGENTS.md) and [`.planning/ROADMAP.md`](.planning/ROADMAP.md).

New contributors should start with [`DEVELOPMENT.md`](DEVELOPMENT.md). It
explains the Android setup, physical-device testing, and the small amount of
Kotlin/Compose vocabulary needed for this project.

## Safety

Writing a radio can overwrite its existing configuration. Always keep a known-
good backup and verify model/firmware compatibility before writing.
