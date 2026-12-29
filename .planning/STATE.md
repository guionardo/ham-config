# Project State

## Project Reference

See: `.planning/PROJECT.md` (updated 2026-12-29)

**Core value:** A radio operator can safely back up, inspect, edit, and restore a radio without needing a desktop computer.
**Current focus:** Phase 2 — Radio Image Core and Baofeng UV-5R

## Current Position

- Phase 1 USB transport complete: CH340 enumeration, permission flow, open/close,
  and TX/RX loopback validated on a Redmi Note 9S (`curtana`, Android 12).
- Remaining cable-chipset validation (FTDI, CP210x, PL2303, CDC) is tracked in
  issue #7 with `needs-hardware`.
- Phase 2 UV-5R read path implemented: clone handshake, firmware probe with
  dropped-byte workaround, complete 0x1948-byte image download, firmware/model
  validation, and local backup plus metadata with SHA-256.
- Deterministic JVM tests cover protocol commands, ident normalization, normal
  and dropped-byte downloads, unsupported firmware rejection, timeouts, backup
  saving, and serial buffering.
- No radio writes are enabled yet; only safe read and backup operations are
  exposed in the UI.

## Next Actions

1. Install the debug build on the Android device and validate a physical UV-5R
   read (record model, firmware, cable, and backup checksum in a hardware test
   report).
2. Implement and validate UV-5R write support only after a known-good backup
   and explicit confirmation workflow exists.
3. Start Phase 3 Retevis RT-85 support after UV-5R read/write behavior is
   proven.

## Key Risks

- UV-5R firmware variants and dropped-byte behavior require real-hardware
  confirmation beyond the synthetic fixture.
- UV-5R and RT-85 firmware variants may not be interchangeable.
- Remaining USB cable chipsets need physical validation.
- A failed write can corrupt a radio; writes must wait for backup and recovery
  procedures.

---
*Last updated: 2026-12-29 after implementing UV-5R read and backup pipeline*
