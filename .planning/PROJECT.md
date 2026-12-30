# Ham Config

## What This Is

Ham Config is an open-source Android application for configuring amateur radios
from a phone. It connects through USB OTG to a USB-to-radio programming cable,
reads and writes configurations, and supports the Baofeng UV-5R family
(including UV-5RA and UV-S9) and Retevis RT-85.

## Core Value

A radio operator can safely back up, inspect, edit, and restore a radio without
needing a desktop computer.

## Requirements

### Validated

(None yet — hardware testing is required.)

### Active

- [ ] Detect and authorize a supported USB programming cable.
- [x] Identify UV-5R/UV-S9 and RT-85 radios and read their complete configuration.
- [x] Display and edit channel and radio settings.
- [x] Write a validated configuration back to the radio with clear safety steps.
- [x] Save and restore portable configuration backups.
- [x] Import and export CHIRP-compatible CSV channel files.
- [ ] Support common cable chipsets without root access.

### Out of Scope

- Digital radio, APRS, voice, or live radio control — programming is the core use case.
- Cloud sync or accounts — local files keep the first release private and simple.
- iOS support — Android USB Host is the initial platform boundary.

## Context

Android USB Host can enumerate and communicate with USB serial devices. The
`usb-serial-for-android` project provides drivers for common FTDI, CH34x,
CP210x, PL2303, and CDC devices. CHIRP is an open-source reference for both
radio families, but firmware and cable differences require real-device tests.
Ham Config will use CHIRP's CSV memory format for portable interchange; radio
image files remain model-specific backups.

## Constraints

- **Platform**: Android with USB Host/OTG support — the phone is the USB host.
- **Hardware**: USB-to-radio programming cable — no Bluetooth dependency in v1.
- **Safety**: Never write without an explicit confirmation and a recoverable backup.
- **License**: Open-source — dependency and protocol-license compatibility must be checked.

## Technology Baseline

- **Language/UI**: Kotlin with Jetpack Compose.
- **Minimum Android**: API 26 (Android 8.0).
- **Initial structure**: One `app` module using Android USB Host APIs and
  `usb-serial-for-android`.
- **Phase 1 diagnostic surface**: Show connected USB devices, permission state,
  selected serial driver, and transport read/write status.

## Key Decisions

| Decision | Rationale | Outcome |
|----------|-----------|---------|
| Android first | Direct USB Host APIs fit the cable workflow | — Pending |
| Use CHIRP as protocol reference | Both target radios are supported there | — Pending |
| Local-first backups | Avoid accounts and protect radio configurations | — Pending |
| Kotlin + Jetpack Compose | Small, current Android baseline with a focused UI stack | — Pending |
| API 26 minimum | Covers modern USB Host devices while keeping the initial baseline simple | — Pending |

---
*Last updated: 2026-12-29 after initial project definition*
