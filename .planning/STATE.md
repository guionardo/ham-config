# Project State

## Project Reference

See: `.planning/PROJECT.md` (updated 2026-12-29)

**Core value:** A radio operator can safely back up, inspect, edit, and restore a radio without needing a desktop computer.
**Current focus:** v0.1.0 release ready — remaining hardware cable-chipset matrix

## Current Position

- Phase 1 USB transport complete: CH340 enumeration, permission flow, open/close,
  and TX/RX loopback validated on a Redmi Note 9S (`curtana`, Android 12).
- Remaining cable-chipset validation (FTDI, CP210x, PL2303, CDC) is tracked in
  issue #7 with `needs-hardware`.
- Phase 2 UV-5R read path implemented: clone handshake, firmware probe with
  dropped-byte workaround, complete 0x1948-byte image download, firmware/model
  validation, and local backup plus metadata with SHA-256.
- Physical UV-5RA and UV-S9 read validated on a Redmi Note 9S with CH340
  cable: firmware `HN5RV011`, 6472-byte images. UV-5RA SHA-256
  `ec6c85166587711133f410a9e4a60d4159b67d9257f2587e73b2cb2fd55dcc8d`; UV-S9
  SHA-256 `ce0cd1829a1d1e77328a7fb58bc65bcb2b536c83e4db521adfd70ef06d7c364f`.
  The UV-S9 handshake probe includes CHIRP's A58 ident magic for BF-F8HP-style
  UV-S9 variants.
- Phase 2 UV-5R write path implemented and physical-hardware validated:
  requires a backup read in the same session, explicit confirmation, matching
  identity/firmware/auxiliary memory, CHIRP write ranges, progress reporting,
  and read-back verification in the active clone session.
- Physical UV-5RA write validated on a Redmi Note 9S with CH340 cable: fresh
  backup SHA-256 `ec6c85166587711133f410a9e4a60d4159b67d9257f2587e73b2cb2fd55dcc8d`
  was written in 402 blocks, verified by read-back, and a follow-up read
  produced the same checksum.
- Physical UV-S9 write validated on a Redmi Note 9S with CH340 cable: fresh
  backup SHA-256 `ce0cd1829a1d1e77328a7fb58bc65bcb2b536c83e4db521adfd70ef06d7c364f`
  was written in 402 blocks and verified; a follow-up read produced the same
  checksum.
- Phase 3 RT-85 read/write implemented from CHIRP's `th_uv88` protocol:
  57,600-baud UV88 handshake, 277-block image download, protected-region-aware
  255-block upload, checksum validation, read-back verification, and rejection
  of other UV88-family fingerprints (UV99/UV78/UV29/UV98) and cross-model
  images. The diagnostics UI now lets the user select Baofeng UV-5R or Retevis
  RT-85 before reading; writes dispatch from the backup's model.
- Physical RT-85 read validated on a Redmi Note 9S with CH340 cable: UV88
  handshake, 8864-byte image (`0x22A0`) saved, initial SHA-256
  `ef7924582cd9f874094d193bc2867092f76bfe2a7274c604760f2d1e9673f113`.
- Physical RT-85 write validated: 255 writable blocks were sent with the
  protected range skipped, the transport was reopened and read-back
  verification passed, and a follow-up read produced the same image and
  SHA-256 `8679e6733d06561ae6a9e8d5035585c850fb747232b9e4c22cc3265d75fffc80`.
- Hardware observations incorporated into the RT-85 driver: stale exit ACKs
  may remain in the cable buffer before the next handshake, the radio needs a
  transport reopen and retry window before read-back, and the radio sets
  reserved work-mode bit `0x20` at image offset `0x1140` when leaving write
  mode (verification tolerates only that bit).
- Phase 4 configuration editor implemented for UV-5R-family and RT-85:
  model-aware channel and settings editing, validation, unknown-byte
  preservation, new-image backup on apply, saved-backup listing/loading for
  restore, and CHIRP-compatible CSV import/export (modern/legacy/minimal,
  quoted fields, comments, and value validation).
- Phase 5 release work complete for v0.1.0: explicit confirmation and
  verification flows, offline app with no network permission (manifest test),
  supported cables/connection/firmware limitations documentation, release
  verification checklist, licensing notices (GPL-3.0 plus third-party MIT/
  Apache/EPL notices), synthetic fixtures, and repeatable debug/release builds
  verified with Gradle `assembleRelease`.
- Firmware marker classification now explicitly accepts validated `HN5RV011`
  as UV-5R-family and rejects exact `HN5RV01` as UV-82X3, with ambiguous
  `HN5RV01`-prefixed strings rejected instead of falling through to `N5RV`.
  Other BF-F8HP/UV-82HP markers are reported clearly.
- Deterministic JVM tests cover protocol commands, ident normalization, normal
  and dropped-byte downloads, HN5RV011 firmware, UV-82X3/ambiguous firmware
  rejection, UV-5R writes with verification, original-firmware write ranges,
  unsupported firmware rejection, mismatches, timeouts, RT-85
  framing/checksum/protocol tags, RT-85 write ranges, read-back retries and
  volatile-bit tolerance, channel/settings round trips, unknown byte
  preservation, CSV parsing/formatting/validation, backup storage/loading,
  offline manifest permissions, and serial buffering (83 tests).

## Next Actions

1. Validate additional USB cable chipsets (FTDI/CP210x/PL2303/CDC) as hardware
   becomes available; track in issue #7.
2. Sign and publish v0.1.0 release artifacts using a local/CI secret keystore;
   never commit signing material.

## Open Follow-ups

- The validated physical unit is a Baofeng UV-5RA, which CHIRP configures as a
  UV-5R; the driver labels it under the UV-5R family.
- Retevis RT-85 shares the UV88 protocol with TYT TH-88; only the UV88
  fingerprint is accepted. The RT-85 sets reserved work-mode bit `0x20` at
  offset `0x1140` after writes; verification tolerates only that observed bit.
- Baofeng UV-S9 reports `HN5RV011`/`N5RV` and is stored under the UV-5R-family
  selection; its image is compatible with the validated UV-5R layout.
- Editor changes are validated and round-tripped in JVM tests; physical radio
  read/write validation covers the underlying image write paths, while a full
  edit-then-write hardware test remains optional follow-up.
- USB-03 remains open for FTDI/CP210x/PL2303/CDC physical validation in #7.
- Release APK is unsigned by default; signing material must remain outside the
  repository.

## Key Risks

- UV-5R firmware variants and dropped-byte behavior require real-hardware
  confirmation beyond the synthetic fixture.
- UV-5R, RT-85, and future UV-S9 firmware variants may not be interchangeable;
  each model's image length and protocol fingerprint must be validated.
- Remaining USB cable chipsets need physical validation.
- A failed write can corrupt a radio; writes must wait for backup and recovery
  procedures.

---
*Last updated: 2026-12-30 after refining UV-5R/UV-82X3 firmware classification*
