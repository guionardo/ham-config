# Repository Guidelines

## Project Structure & Module Organization

The repository currently contains project planning in `.planning/`; Android
source, tests, and build configuration will be added in later phases. Keep
runtime code under the Android module's conventional `app/src/` layout, tests
near the code they cover, and protocol fixtures in a clearly named test-data
directory. Update this guide when the Android module is created.

The agreed initial stack is Kotlin with Jetpack Compose, Android API 26+, and a
single `app` module.

## Build, Test, and Development Commands

No Android build or test commands are defined yet. Once Gradle configuration is
committed, document and use the exact project tasks, for example:

```sh
./gradlew assembleDebug       # build the debug APK
./gradlew test                # run JVM tests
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
