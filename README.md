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

Phase 1 implementation has started: a single `app` module with a Compose USB
diagnostics screen, USB device enumeration and permission flow, and a serial
transport abstraction with deterministic unit tests. See
[`AGENTS.md`](AGENTS.md) and [`.planning/ROADMAP.md`](.planning/ROADMAP.md).

New contributors should start with [`DEVELOPMENT.md`](DEVELOPMENT.md). It
explains the Android setup, building and testing commands, physical-device
testing, and the small amount of Kotlin/Compose vocabulary needed for this
project.

```sh
./gradlew assembleDebug                     # build the debug APK
./gradlew test                              # run JVM unit tests
./gradlew installDebug                      # install on a connected device
```

## Safety

Writing a radio can overwrite its existing configuration. Always keep a known-
good backup and verify model/firmware compatibility before writing.
