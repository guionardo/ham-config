# Roadmap: Ham Config

## Phase 1: Android Foundation and USB Transport

Build the smallest Kotlin/Compose Android app shell as a single `app` module,
USB device discovery/permission flow, and serial transport abstraction using
`usb-serial-for-android`. Include a diagnostic screen showing the connected
device, permission state, selected driver, and transport status. Validate the
cable path with a loopback or test device before involving a radio.

**Baseline:** Android API 26 or newer.

**Covers:** USB-01, USB-02, USB-03, USB-04

## Phase 2: Radio Image Core and Baofeng UV-5R

Implement the radio-driver boundary and UV-5R read protocol using CHIRP and
hardware captures as references. Read, identify, validate, and save a complete
UV-5R image before attempting writes.

**Covers:** RADIO-01–04, CONFIG-03

## Phase 3: Retevis RT-85 Support

Add RT-85 protocol handling, including its image layout and firmware variations.
Prove read and write behavior on real hardware and reject cross-model images.

**Covers:** RADIO-01–04

## Phase 4: Configuration Editor

Present channel and radio-setting data in an Android editor, with validation
derived from each driver’s capabilities. Preserve unknown image fields during
round trips. Use CHIRP-compatible CSV as the portable channel interchange
format, while keeping radio image backups model-specific.

**Covers:** CONFIG-01, CONFIG-02, CONFIG-04, CONFIG-05, CONFIG-06, CONFIG-07

## Phase 5: Safe Write Workflow and Open-Source Release

Add explicit backup/confirmation gates, progress and post-write verification,
offline documentation, automated protocol tests, licensing notices, and a
repeatable debug/release build.

**Covers:** SAFE-01–04

## Dependencies and Risks

- Real UV-5R and RT-85 units plus several cable chipsets are required for
  trustworthy write validation.
- Firmware revisions may use different image layouts; model and firmware must
  be part of compatibility checks.
- A failed write can brick or corrupt a radio, so write tests require a known
  good backup and a recovery procedure.

---
*Roadmap defined: 2026-12-29*
