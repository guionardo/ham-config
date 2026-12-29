# Repository Guidelines

## Project Structure & Module Organization

The repository contains project planning in `.planning/` and a single Android
`app` module under `app/src/`. Runtime code lives in
`app/src/main/java/org/hamconfig/` (USB discovery in `usb/`, serial transport in
`transport/`, diagnostics UI/state in `ui/` and `diagnostics/`). JVM unit tests
are in `app/src/test/`; place future protocol fixtures in a clearly named
test-data directory.

The agreed stack is Kotlin with Jetpack Compose, Android API 26+, and a single
`app` module.

## Build, Test, and Development Commands

Requires a JDK 17+ and the Android SDK with platform/build tools (see
`DEVELOPMENT.md`).

```sh
./gradlew assembleDebug       # build the debug APK
./gradlew test                # run JVM unit tests
./gradlew installDebug        # install on a connected device or emulator
```

## Coding Style & Naming Conventions

Follow the formatter and linter selected for the project; formatting should be
automated rather than enforced by personal editor settings. Use descriptive,
lowercase names for files and directories, and match the conventions of the
chosen language for symbols. Keep modules focused and avoid introducing
abstractions before they are needed.

## Testing Guidelines

Every new protocol behavior should gain a focused deterministic test using a
captured image or byte fixture. Hardware tests should be clearly marked and
must preserve a known-good backup. Run the full Gradle test suite before a pull
request.

## Commit & Pull Request Guidelines

There is no Git history in this workspace, so no existing commit convention can
be inferred. Use short, imperative commit subjects (for example,
`Add initial project structure`) and keep each commit focused. Pull requests
should explain the change, describe validation performed, link the relevant
issue when one exists, and include screenshots or other evidence for visible
behavior changes.

## Security & Configuration Tips

Do not commit credentials, private keys, generated secrets, or local machine
configuration. Add required environment variables to a documented example
file, such as `.env.example`, with safe placeholder values.
