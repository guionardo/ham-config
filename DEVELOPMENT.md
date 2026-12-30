# Development Setup

This guide is for contributors who are new to Java, Kotlin, or Android
development.

## Current repository state

Phase 1 provides the Android app shell and USB diagnostics screen. Phase 2 adds
Baofeng UV-5R/UV-5RA/UV-S9 read and write support, and Phase 3 adds Retevis RT-85
support using the RT-85/UV88 protocol: the complete radio image is downloaded,
validated, identified, and saved as a local backup. Writes are enabled only for
the backup just read in the same session, behind an explicit confirmation and
matching identity/firmware/auxiliary checks, with progress and read-back
verification. Both UV-5R/UV-5RA/UV-S9 and RT-85 write flows have been validated
on physical hardware. Phase 4 adds a local channel/settings editor with
validation, CHIRP-compatible CSV import/export, backup image creation on apply,
and saved-backup loading for restore. The project is a single `app` module using
Kotlin, Jetpack Compose, and a minimum Android version
of API 26. Gradle wrapper files
are committed, so no separate Gradle installation is required. You do need JDK
17 or newer (with `javac`) and the Android SDK platform, build tools, and
platform tools.

## Install the tools

Install the current stable version of [Android Studio](https://developer.android.com/studio).
During setup, allow it to install:

- Android SDK
- Android SDK Platform for the project
- Android SDK Build-Tools
- Android SDK Platform-Tools (`adb`)

Use Android Studio's default JDK. Do not install a separate Java version unless
the project build later asks for one.

Then clone the repository and open its directory in Android Studio. When the
Gradle project is added, Android Studio will offer to sync and download the
project dependencies.

### Resource-light alternative: command-line tools on macOS

Android Studio is not required. On an Apple Silicon Mac with Homebrew, install
the Java runtime and Android command-line tools instead:

```sh
brew install openjdk
brew install --cask android-commandlinetools
```

Add the tools to the current shell:

```sh
export JAVA_HOME="$(brew --prefix openjdk)/libexec/openjdk.jdk/Contents/Home"
export ANDROID_HOME="$(brew --prefix)/share/android-commandlinetools"
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"
```

Install ADB (Android Debug Bridge):

```sh
sdkmanager --sdk_root="$ANDROID_HOME" "platform-tools"
```

To keep these variables for future terminal sessions, add the three `export`
lines to `~/.zshrc`. The Android SDK command-line tools are enough for building
and installing the app once the Gradle project exists; they do not provide a
graphical editor.

## Use a physical device for testing

Use a physical Android phone or tablet with USB Host/OTG support. This avoids
the memory and CPU cost of running an Android Emulator and is required for USB
radio programming anyway.

For a physical device:

1. Enable Developer options by tapping **Build number** seven times in Android
   settings.
2. Enable **USB debugging** in Developer options.
3. Connect the device to the development computer and accept the debugging
   authorization prompt.
4. Confirm that Android Studio lists the device as a run target.

The radio programming cable connects to the Android device through USB OTG. A
second device or an OTG hub may be needed when the phone has only one USB-C
port and must also remain connected to a computer.

## Contributing changes

`main` is protected. Create a feature/fix branch, push it, open a pull request,
and merge through the pull request after the CI check (`Build and test`) passes.
Direct commits and force-pushes to `main` are blocked. Release versions are
published from semantic version tags (`vMAJOR.MINOR.PATCH`, starting with
`v0.1.0`); see [`RELEASE.md`](RELEASE.md).

## First-run workflow

1. Open the project in Android Studio and let Gradle finish syncing, or use the
   command-line tools below.
2. Select the connected physical Android device.
3. Build and install the debug APK.
4. Open the **USB Diagnostics** screen.
5. Connect a supported programming cable and grant USB permission when Android
   asks.
6. Check the device, driver, permission, and transport status shown by the app.
7. Use **Check transport** to open and close the serial port.
8. To verify TX/RX, disconnect the radio, short the cable plug's TX and RX pins,
   and run **Loopback test**.
9. To back up a radio, disconnect the loopback jumper, connect the radio to the
   cable, switch it on, select the matching radio family (Baofeng UV-5R for
   UV-5R/UV-5RA/UV-S9, or Retevis RT-85), select a working channel, and use
   **Read radio and save
   backup**. The backup image and metadata are stored in the app's external
   files directory under `backups/`.
10. After a read, scroll to **Configuration editor** to inspect or edit
    channels and supported radio settings. **Import CSV…** / **Export CSV…**
    use CHIRP's portable channel CSV format. **Apply changes** validates the
    configuration, creates a new backup image, and keeps the original backup.
    **Discard changes** restores the editor from the current image.
11. Saved backups are listed below the editor; **Load** loads a saved backup
    image for restore. It still requires a compatible connected radio before
    writing.
12. To write, keep the radio connected, apply or discard editor changes, use
    **Write backup to radio…**, read the warning carefully, and confirm. The
    app refuses mismatched radios or images and verifies the written image by
    reading it back in the clone session; keep the radio connected until
    verification finishes. The UV-5R write path was validated on a physical
    UV-5RA with `HN5RV011` firmware (handled by CHIRP as a UV-5R), a physical
    UV-S9 (`HN5RV011`, handled by the UV-5R family selection), and the RT-85
    write path was validated on a physical RT-85 with `UV88` firmware.

Command-line checks:

```sh
./gradlew test
./gradlew assembleDebug
./gradlew assembleRelease
./gradlew installDebug
./scripts/verify.sh   # clean test + debug/release build
```

See [`RELEASE.md`](RELEASE.md) for the release/offline verification checklist
and [`SUPPORTED_HARDWARE.md`](SUPPORTED_HARDWARE.md) for supported cables,
radio firmware scope, connection steps, and limitations.

If you have both wired and wireless ADB transports to the same phone, select
one with `ANDROID_SERIAL` or `adb -s`.

Note for MIUI/Xiaomi phones: if installation fails with
`INSTALL_FAILED_USER_RESTRICTED`, enable **Install via USB** (and, if present,
**USB debugging (Security settings)**) in Developer options. Some MIUI versions
also require a signed-in Mi account and SIM for that toggle.

## Android UI qualification

For visible UI changes, follow the
[Android UI validation protocol](docs/testing/android-ui-validation.md). The
capture helper requires ADB and Python 3.9+ on the development machine.
It checks the UI hierarchy and produces a provisional PNG for visual review,
without changing device settings or app data.

Run its host-only tests with:

```sh
python3 -m unittest discover -s scripts/tests -p 'test_capture_ui.py'
```

## USB and radio testing

Start with USB transport testing before connecting a radio. A loopback or test
device is safer than testing writes against a real radio.

When radio testing begins:

- Keep a known-good backup of the radio before every write test.
- Record the radio model, firmware if visible, cable chipset, Android device,
  and test result.
- Treat read tests and write tests as separate activities.
- Never test a write on the only copy of a configuration.

## Small Kotlin and Compose vocabulary

- **Kotlin** is the programming language used by the app.
- **Activity** is an Android entry point that hosts a screen.
- **Composable** is a Kotlin function that describes part of the UI.
- **State** is data the UI observes, such as whether USB permission was granted.
- **Gradle** is the build system used to compile, test, and package the app.
- **ADB** is Android's command-line bridge for installing and inspecting an app.

You do not need to learn all of Kotlin before contributing. The useful first
steps are reading functions, data classes, nullable values, and simple
coroutines. Android Studio's compiler errors and the existing tests should be
treated as the source of truth for the project's exact APIs.

## Suggested learning path

1. Complete the official [Android Basics with Compose](https://developer.android.com/courses/android-basics-compose/course).
2. Read the [Android USB Host documentation](https://developer.android.com/develop/connectivity/usb/host).
3. Review the `usb-serial-for-android` examples before changing transport code.
4. Make a small UI-only change before working on radio protocols.

## Useful troubleshooting

If Android Studio cannot see a device, try a different cable or USB port,
unlock the device, accept the RSA authorization dialog, and run `adb devices`.
If the phone sees no programming cable, verify that the phone supports USB Host
mode and that the OTG adapter is connected in the correct direction.

Do not commit local Android Studio settings, generated build output, APKs,
credentials, or radio backups unless a future test fixture explicitly requires
one and it contains no private configuration.
