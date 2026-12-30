# Release and verification checklist

Ham Config 0.1.0 is the first open-source release. The app is configuration-only
and works offline after installation; its manifest requests no network
permission.

## Build prerequisites

- JDK 17 or newer with `javac` available.
- Android SDK with platform 35, build tools, and platform-tools (`adb`).
- A checkout of this repository with the committed Gradle wrapper.

Example environment on Linux:

```sh
export JAVA_HOME="$HOME/.jdks/temurin-21"
export ANDROID_HOME="$HOME/Android/Sdk"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH"
```

## Repeatable verification builds

From the repository root:

```sh
./gradlew --no-daemon clean test assembleDebug assembleRelease
```

Or use the repository helper, which runs the same verification command:

```sh
./scripts/verify.sh
```

Expected outputs:

- `app/build/outputs/apk/debug/app-debug.apk` — installable debug APK.
- `app/build/outputs/apk/release/app-release-unsigned.apk` — unsigned release
  APK for signing outside the repository.
- With release signing environment variables configured:
  `app/build/outputs/apk/release/app-release.apk` and
  `app/build/outputs/bundle/release/app-release.aab` — signed APK and Android
  App Bundle for Google Play upload.

Record checksums for release evidence:

```sh
sha256sum app/build/outputs/apk/debug/app-debug.apk
sha256sum app/build/outputs/apk/release/app-release-unsigned.apk
```

Install the debug build on a connected device:

```sh
./gradlew installDebug
# or:
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Release signing

Debug builds use the Android debug keystore generated on the developer machine.
Release APKs must be signed with a private release keystore before distribution.
Do **not** commit keystores, signing passwords, or private keys. Keep release
signing material in a local/CI secret store and sign a verified unsigned APK
with `apksigner` or a local Gradle signing configuration.

### GitHub release workflow

Releases are triggered by pushing a semantic version tag such as `v0.1.0`.
`.github/workflows/release.yml` validates the tag format, derives `versionName`
and `versionCode`, runs the JVM tests, builds the APK, and publishes a GitHub
Release with the installable APK and `SHA256SUMS.txt`.

If these repository secrets are configured, the release APK and Android App
Bundle (`.aab`) are signed with the release/upload keystore:

- `RELEASE_KEYSTORE_BASE64` — base64-encoded PKCS12/JKS keystore
- `RELEASE_KEYSTORE_PASSWORD`
- `RELEASE_KEY_ALIAS`
- `RELEASE_KEY_PASSWORD`

The workflow maps these secrets to `RELEASE_KEYSTORE_FILE`,
`RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS`, and `RELEASE_KEY_PASSWORD`
for Gradle, builds `bundleRelease` as well as `assembleRelease`, and publishes
`ham-config-<tag>.aab` with the signed APK. Without those secrets, the workflow
still publishes an installable debug-signed APK named
`ham-config-<tag>-debug.apk` and marks the release notes accordingly. Configure
the secrets before publishing production-signed builds or uploading to Play.
See [`PLAY_CONSOLE_CHECKLIST.md`](PLAY_CONSOLE_CHECKLIST.md) for Play submission
steps and [`PRIVACY.md`](PRIVACY.md) for the privacy policy.

The workflow also creates a Sigstore-backed GitHub artifact attestation
(`actions/attest@v4`) binding the APK digest to the repository, workflow, and
commit. Verify a downloaded APK with:

```sh
gh attestation verify ham-config-v0.1.1.apk --repo guionardo/ham-config
```

The attestation proves build provenance; it does not replace Android APK
signing by the release keystore.

Create and push a release tag from `main` after the PR checks pass:

```sh
git checkout main
git pull --ff-only
git tag -a v0.2.0 -m "Ham Config v0.2.0"
git push origin v0.2.0
```

### Pull requests and main branch protection

`main` is protected against direct commits. Development branches should be
pushed and merged through pull requests; `.github/workflows/ci.yml` runs
`./gradlew --no-daemon test assembleDebug` for pull requests. Do not force-push
or delete `main`.

## Offline and permission verification

- Confirm the merged app manifest requests no `android.permission.INTERNET`.
  The JVM test `OfflineManifestTest` checks the source manifest; an optional
  APK check is:

  ```sh
  "$ANDROID_HOME/build-tools/<version>/aapt2" dump permissions \
      app/build/outputs/apk/release/app-release-unsigned.apk
  ```

- On a physical device, put the phone in airplane mode after installation and
  verify USB diagnostics, radio read, editor, backup loading, CSV import/export
  through the local document picker, and radio write verification still work.
  Location permission is optional and only requested by **Get GPS grid locator**;
  GPS coordinates are converted on-device to a Maidenhead locator.
- Backups, metadata, and editor state stay on the local device under the app's
  external files directory (`backups/`). No account or cloud service is used.

## Hardware validation checklist

Before publishing a build, confirm the physical results referenced by issues:

- [ ] USB enumeration, permission, transport open/close, and CH340 loopback
      (#8/#9/#12/#13 evidence on Redmi Note 9S, Android 12).
- [ ] Baofeng UV-5R/UV-5RA/UV-S9 read, backup, write, and follow-up checksum
      (#8, #9, #13).
- [ ] Retevis RT-85 read, write, protected-range handling, read-back
      verification, and follow-up checksum (#12).
- [ ] Editor/CSV round-trip and validation tests (`./gradlew test`); optional
      full edit-then-write hardware confirmation with a known-good backup.
- [ ] Additional cable chipsets (FTDI/CP210x/PL2303/CDC) remain tracked in #7
      until physical reports are recorded.

## Release notes and artifacts

- `CHANGELOG.md` summarizes user-visible changes and known limitations.
- `SUPPORTED_HARDWARE.md` documents cables, radio firmware scope, connection
  steps, and safety limitations.
- `NOTICE.md` documents project and third-party licensing. The project license
  is GNU GPL v3.0 in `LICENSE`.
- Attach only signed release APKs and their SHA-256 checksums; never attach
  private radio configuration images or personal data.
