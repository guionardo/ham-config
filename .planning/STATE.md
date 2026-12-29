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
- Physical UV-5R read validated on a Redmi Note 9S with CH340 cable: firmware
  `HN5RV011`, 6472-byte image saved, SHA-256
  `ec6c85166587711133f410a9e4a60d4159b67d9257f2587e73b2cb2fd55dcc8d`.
- Deterministic JVM tests cover protocol commands, ident normalization, normal
  and dropped-byte downloads, HN5RV011 firmware, unsupported firmware rejection,
  timeouts, backup saving, and serial buffering.
- No radio writes are enabled yet; only safe read and backup operations are
  exposed in the UI.

## Next Actions

1. Implement UV-5R write support with explicit backup/confirmation gates, then
   validate on physical hardware against the known-good backup.
2. Start Phase 3 Retevis RT-85 support after UV-5R read/write behavior is
   proven.
3. Track remaining USB cable-chipset validation in issue #7.

## Key Risks

- UV-5R firmware variants and dropped-byte behavior require real-hardware
  confirmation beyond the synthetic fixture.
- UV-5R and RT-85 firmware variants may not be interchangeable.
- Remaining USB cable chipsets need physical validation.
- A failed write can corrupt a radio; writes must wait for backup and recovery
  procedures.

---
*Last updated: 2026-12-29 after physical UV-5R read validation*
