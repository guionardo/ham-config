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
- Physical UV-5RA read validated on a Redmi Note 9S with CH340 cable: firmware
  `HN5RV011`, 6472-byte image saved, SHA-256
  `ec6c85166587711133f410a9e4a60d4159b67d9257f2587e73b2cb2fd55dcc8d`.
- Phase 2 UV-5R write path implemented and physical-hardware validated:
  requires a backup read in the same session, explicit confirmation, matching
  identity/firmware/auxiliary memory, CHIRP write ranges, progress reporting,
  and read-back verification in the active clone session.
- Physical UV-5RA write validated on a Redmi Note 9S with CH340 cable: fresh
  backup SHA-256 `ec6c85166587711133f410a9e4a60d4159b67d9257f2587e73b2cb2fd55dcc8d`
  was written in 402 blocks, verified by read-back, and a follow-up read
  produced the same checksum.
- Deterministic JVM tests cover protocol commands, ident normalization, normal
  and dropped-byte downloads, HN5RV011 firmware, writes with verification,
  original-firmware write ranges, unsupported firmware rejection, mismatches,
  timeouts, backup saving, and serial buffering (42 tests).

## Next Actions

1. Start Phase 3 Retevis RT-85 read support using CHIRP and hardware captures.
2. Track remaining USB cable-chipset validation in issue #7.
3. Refine firmware base-type classification and continue Phase 4 editor work.

## Open Follow-ups

- The validated physical unit is a Baofeng UV-5RA, which CHIRP configures as a
  UV-5R; the driver labels it under the UV-5R family.
- `HN5RV011` is accepted as a UV-5R variant, but `HN5RV01` is also listed as a
  UV-82X3 marker in CHIRP. Track stricter multi-model classification before
  broadening driver matching.
- Phase 5 still covers release documentation, licensing, offline checklist,
  and broader workflow polish.

## Key Risks

- UV-5R firmware variants and dropped-byte behavior require real-hardware
  confirmation beyond the synthetic fixture.
- UV-5R and RT-85 firmware variants may not be interchangeable.
- Remaining USB cable chipsets need physical validation.
- A failed write can corrupt a radio; writes must wait for backup and recovery
  procedures.

---
*Last updated: 2026-12-29 after physical UV-5R write validation*
