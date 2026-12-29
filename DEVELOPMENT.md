# Development Setup

This guide is for contributors who are new to Java, Kotlin, or Android
development.

## Current repository state

Ham Config is currently planning-only. The Android module and Gradle build do
not exist yet, so there is no build command to run today. The first
implementation phase will add a Kotlin Android project using Jetpack Compose
with a minimum Android version of API 26.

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

## First-run workflow

Once the Android module exists:

1. Open the project in Android Studio.
2. Let Gradle finish syncing.
3. Select the connected physical Android device.
4. Run the `app` configuration.
5. Open the USB diagnostic screen.
6. Connect a supported programming cable and grant USB permission when Android
   asks.
7. Check the device, driver, permission, and transport status shown by the app.

Expected command-line checks will be documented here when the build exists. The
planned commands are:

```sh
./gradlew assembleDebug
./gradlew test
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
