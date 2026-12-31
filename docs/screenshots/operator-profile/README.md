# Operator profile – #36

Branch `feat/36-operator`, app commit `c74d48edea616f6c72691295fb568270f404a0a6`.
Clean build and install. Only documentation and screenshots added during
qualification. Debug 0.1.0 (1), Android SDK built for x86, Android 10 API 29,
dedicated AVD ham36. Synthetic declarations only, no callsign or radio.

`./gradlew --offline --max-workers=1 test assembleDebug` passed, 163 tests in
each variant, zero failed, errors or skipped. Seven new JVM tests per variant.
Nine host capture tests passed. Installed with `adb -s emulator-5636 install -r`.
APK SHA-256 `834ed7c18fce1ffb6bd444e4cc3b484a5c4a52744b6baf5fad43d3d1dd9ba9b1`.

Each linked PNG passed scripts/capture-ui.sh focus and stable hierarchy
checks before and after capture, followed by visual inspection and publish.
Opened from Radio via More options. Compact portrait 540×960 at 240 dpi,
wide landscape 1024×920 at 160 dpi using display overrides.

| Layout and theme | Confirmed state | Evidence | Result |
|---|---|---|---|
| Compact light | English, absent profile, issuer unspecified | [Initial](compact-light-operator-empty.png) | Pass |
| Compact dark | English, saved foreign issuer, Brazil, visitor after cold launch | [Visitor](compact-dark-operator-visitor.png) | Pass |
| Wide dark | English, edited BR/BR domestic class B, both statuses unspecified, unsaved | [Declaration](wide-dark-operator-declaration.png) | Pass |
| Wide light | pt-BR at 1.15 font scale, persisted visitor | [Visitante](wide-light-operator-visitante.png) | Pass |

The emulator session ended twice and the same AVD was restarted. Rechecked
state after each restart. A candidate taken while the theme remained light
was excluded. Confirmed the saved file via run-as in no_backup after Save.
After cancelling clear the visitor selection remained. Confirming clear
returned to the original navigation and no_backup was empty. Verified the
original light theme, display size, density, font scale and auto-rotation
before shutting down the disposable AVD. No physical device changes.

Not tested with TalkBack, API 26, real D2D/cloud restore, hardware, a live
channel draft or the future assistant. The host tests cover the storage
failure paths. UIAutomator labels were checked, not spoken announcements.
The surrounding existing navigation remains English. The form and menu
entry are localized. No credential hint dataset is active.
