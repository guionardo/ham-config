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

## Phase 6: UI/UX Refinement

Refine the native Compose experience in incremental pull requests under
[#20](https://github.com/guionardo/ham-config/issues/20), preserving the
existing driver, image, validation, and write-safety contracts.

| Stage | Scope | Issue |
|-------|-------|-------|
| 6.1 | UI foundation, adaptive navigation, About | #21 |
| 6.2 | Operational state and pending edits | #22 |
| 6.3 | Searchable channels and contextual editor | #23 |
| 6.4 | Repeater assistant and radio settings | #24 |
| 6.5 | Backup management UX | #25 |
| 6.6 | CHIRP import preview and pre-write review | #26 |
| 6.7 | Accessibility, localization and release qualification | #27 |

**Terminology:** an amateur radio operator (radioamador) is the person.
The equipment is a radio, specifically a VHF/UHF handheld transceiver (HT)
in the current scope. In Brazilian Portuguese, use "Programação de rádios
HT VHF/UHF" to describe the project.

**Covers:** existing CONFIG-01–07, USB-01–04 and SAFE-01–04 usability and
verification; no change to their existing completion status.

## Dependencies and Risks

- Real UV-5R and RT-85 units plus several cable chipsets are required for
  trustworthy write validation.
- Firmware revisions may use different image layouts; model and firmware must
  be part of compatibility checks.
- A failed write can brick or corrupt a radio, so write tests require a known
  good backup and a recovery procedure.

---
*Roadmap defined: 2026-12-29*
