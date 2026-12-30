# Google Play Console submission checklist

## 1. Repository and build prerequisites

- [ ] Confirm `applicationId` is final: `org.hamconfig` (cannot change after first
      release).
- [ ] Check Google Play's current target API requirement in Play Console and
      update `compileSdk`/`targetSdk` if needed. The current project targets API
      35.
- [ ] Generate an upload keystore **outside the repository** and back it up
      securely. Do not commit the keystore or passwords.
- [ ] Add repository secrets for signing:
      `RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`,
      `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`.
- [ ] Confirm the keystore alias/key password and base64 encoding decode cleanly.
- [ ] Run `./gradlew test assembleDebug` and `./gradlew bundleRelease` locally
      with release signing environment variables.
- [ ] Confirm signed outputs:
      `app/build/outputs/apk/release/app-release.apk` and
      `app/build/outputs/bundle/release/app-release.aab`.
- [ ] Push a semantic version tag after PR/CI passes; the release workflow
      publishes the signed APK and AAB as GitHub Release assets and creates
      attestations.
- [ ] Verify artifacts with `apksigner verify --verbose`, `jarsigner -verify`,
      and `sha256sum`.

## 2. Play Console account

- [ ] Create/register Google Play developer account and complete identity
      verification.
- [ ] Accept current developer distribution agreement and policies.
- [ ] Verify personal-account testing requirements (new personal accounts may
      require closed testing with a minimum number of testers for 14 days before
      production; check current Play Console rules).
- [ ] If publishing as an organization, complete organization verification /
      D-U-N-S requirements.

## 3. Create the app in Play Console

- [ ] App name: `Ham Config`.
- [ ] Default language: English (add other languages later if desired).
- [ ] App or game: **App**.
- [ ] Free or paid: **Free**.
- [ ] Category: **Tools** (or Communication; choose based on current Play
      category guidance).
- [ ] Enter contact email and developer details for Guionardo Furlan (PU5AGE).
- [ ] Declare app is not designed for children if applicable; select target
      audience based on Play Console guidance.

## 4. App content and policy declarations

- [ ] **Privacy policy URL:**
      https://github.com/guionardo/ham-config/blob/main/PRIVACY.md (or host the
      same policy on a public site/GitHub Pages URL).
- [ ] **App access:** All features available without login; no credentials
      required. Enter no special instructions.
- [ ] **Ads:** No ads.
- [ ] **Data safety:** No data collected or shared; no analytics/telemetry; no
      network permission. Declare optional on-device location use for the
      Maidenhead grid locator and confirm whether Play classifies on-device
      processing as collection in the current form (it should not be
      transmitted or shared).
- [ ] **Content rating:** Complete the questionnaire; utility with no violence,
      ads, or user-generated content.
- [ ] **Target audience and content:** Select appropriate age group and confirm
      no ads.
- [ ] **News, government, financial, health declarations:** None.
- [ ] **Location permission declaration:** Foreground optional location used
      only for the grid locator; explain in declaration if Play Console asks.
- [ ] **USB host feature:** `android.hardware.usb.host` is required; explain
      radio programming via USB OTG in app access/notes if prompted.
- [ ] Confirm no `INTERNET` permission is present in the built AAB/APK.

## 5. Store listing

- [ ] Copy short/full description and release notes from
      `PLAY_STORE_LISTING.md`.
- [ ] Upload 512×512 PNG app icon.
- [ ] Upload 1024×500 feature graphic.
- [ ] Upload at least 2 phone screenshots (Radio, Editor, Repeater helper,
      Backups/About recommended).
- [ ] Optional: tablet screenshots and larger-screen assets.
- [ ] Add source repository and GPL-3.0 license notice in description/contact
      fields.
- [ ] Confirm privacy policy URL, support email, and developer contact are
      accessible.

## 6. Signing and Play App Signing

- [ ] Build an Android App Bundle (`.aab`), not an APK, for Play upload.
- [ ] Enroll in **Play App Signing** during initial release setup.
- [ ] Upload the `.aab` signed with the upload key. Google manages the app
      signing key; keep the upload key safe for future updates.
- [ ] Verify versionCode is monotonically increasing; semantic tags derive it
      as `major * 10000 + minor * 100 + patch` (e.g. `v0.1.0` → `100`).

## 7. Testing and rollout

- [ ] Upload signed AAB to **Internal testing** first.
- [ ] Add tester email list and install from the Play internal testing link on a
      physical Android device.
- [ ] Verify offline launch, USB permission, radio read/backup, editor, CSV
      import/export, backup cleanup, repeat/restore, and radio write
      confirmation/read-back on hardware.
- [ ] Review Play Console pre-launch report and resolve crashes/warnings.
- [ ] If required for a new personal account, run a closed test with the
      required testers/duration.
- [ ] Promote to production with staged rollout; monitor Android vitals and
      user feedback.
- [ ] Tag the matching `vX.Y.Z` release in GitHub and verify release assets,
      `SHA256SUMS.txt`, and provenance with `gh attestation verify`.

## 8. Open-source and ongoing release compliance

- [ ] Keep the public source repository and GPL-3.0 license available.
- [ ] Keep `NOTICE.md` and third-party notices accurate when dependencies
      change.
- [ ] Update `PRIVACY.md` if permissions, data handling, or services change.
- [ ] For each release, update `CHANGELOG.md`, bump semantic version tag, upload
      the signed AAB to Play, and verify the GitHub release APK/AAB.
