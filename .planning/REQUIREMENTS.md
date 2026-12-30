# Requirements: Ham Config

**Defined:** 2026-12-29
**Core Value:** A radio operator can safely back up, inspect, edit, and restore a radio without needing a desktop computer.

## v1 Requirements

### USB Connection

- [x] **USB-01**: User can see when a USB programming cable is connected.
- [x] **USB-02**: App requests and retains Android USB permission for the selected cable.
- [ ] **USB-03**: App communicates with common FTDI, CH34x, CP210x, PL2303, and CDC serial cables. (CH340 validated; remaining chipsets tracked in #7.)
- [x] **USB-04**: App reports actionable connection and transport errors without silently retrying writes.

### Radio Support

- [x] **RADIO-01**: User can select or confirm Baofeng UV-5R or Retevis RT-85. (Model selector validated with UV-5R/UV-5RA/UV-S9 family and RT-85 hardware.)
- [x] **RADIO-02**: App reads a complete radio image and identifies the radio/firmware when available. (UV-5R/UV-5RA/UV-S9 read validated with `HN5RV011`; RT-85 read validated with `UV88` fingerprint and 8864-byte image.)
- [x] **RADIO-03**: App writes a validated image back to the matching radio model. (UV-5R/UV-5RA/UV-S9 and RT-85 writes validated on physical hardware with compatibility checks and read-back verification.)
- [x] **RADIO-04**: Protocol handling isolates model-specific behavior and rejects incompatible images. (UV-5R/UV-5RA/UV-S9 and RT-85 hardware-validated; UV-5R rejects UV-82X3 `HN5RV01` and ambiguous HN5RV01-prefixed firmware; RT-85 rejects other UV88-family fingerprints, checksums, cross-model images, and metadata mismatches.)

### Configuration

- [x] **CONFIG-01**: User can view and edit supported memory-channel fields. (UV-5R-family and RT-85 channel editor with frequency, duplex/offset, tones, DTCS, mode, step, skip, power, name, and CSV comment.)
- [x] **CONFIG-02**: User can view and edit supported radio/menu settings. (UV-5R-family squelch/backlight/beep and RT-85 squelch/beep editor fields.)
- [x] **CONFIG-03**: User can save a local backup before editing or writing. (Complete image backup with metadata sidecar, original backup retention, and backup-before-write flow implemented and physically validated.)
- [x] **CONFIG-04**: User can restore a saved backup to the same compatible radio model. (Saved backups can be listed and loaded into the editor; writes retain compatibility, confirmation, and read-back gates.)
- [x] **CONFIG-05**: App validates frequencies, tones, power, bandwidth, and model limits before writing. (Model-aware validation covers channels, tones/DTCS/cross modes, duplex/offset, names, power, modes, tuning steps, and settings.)
- [x] **CONFIG-06**: User can import CHIRP-compatible CSV memory files using CHIRP's header and field conventions. (Modern, legacy, minimal, quoted, and commented CHIRP CSV input validated.)
- [x] **CONFIG-07**: User can export edited memory channels as CHIRP-compatible CSV files. (Modern CHIRP 21-column header with model-aware power/step/tone formatting.)

### Safety and Usability

- [x] **SAFE-01**: App warns that writing can overwrite the radio and requires explicit confirmation. (UV-5R/UV-5RA/UV-S9 and RT-85 write confirmation validated on physical hardware.)
- [x] **SAFE-02**: App shows progress and does not claim success until the write completes and can be verified. (UV-5R/UV-5RA/UV-S9 and RT-85 progress and read-back verification validated on physical hardware.)
- [x] **SAFE-03**: App supports offline use after installation. (No INTERNET/network permission; manifest guarded by `OfflineManifestTest`; all runtime dependencies bundled; release checklist includes airplane-mode verification.)
- [x] **SAFE-04**: App documents supported cables, connection steps, and known firmware limitations. (`README.md`, `SUPPORTED_HARDWARE.md`, `RELEASE.md`, and hardware test issues #8/#9/#12/#13.)

## v2 Requirements

- **V2-01**: Preserve and exchange model-specific CHIRP settings beyond the portable CSV fields.
- **V2-02**: Support additional radios through a pluggable driver catalog.
- **V2-03**: Optional encrypted cloud backup.

## Out of Scope

| Feature | Reason |
|---------|--------|
| iOS app | USB workflow and platform support are deferred until Android is proven |
| Live radio control | Not required for configuration programming |
| DMR/digital protocols | Target radios are analog and this would expand protocol scope |

## Traceability

| Requirement Group | Phase | Status |
|-------------------|-------|--------|
| USB-01–04 | Phase 1 | Complete for CH340; other chipsets tracked in #7 |
| RADIO-01–04 | Phases 2–3 | Complete for UV-5R/UV-5RA/UV-S9 and RT-85 |
| CONFIG-01–07 | Phase 4 | Complete: editor, validation, CHIRP CSV, backup retention, and saved-backup loading for UV-5R/UV-5RA/UV-S9 and RT-85 |
| SAFE-01–04 | Phase 5 | Complete for v0.1.0: confirmed verified writes, offline app, supported-hardware docs, release checklist, tests, and notices |

| UI/UX refinement of existing CONFIG, USB and SAFE requirements | Phase 6 (#20–#27) | Incremental follow-up; see roadmap and issue acceptance criteria |

Phase 6 improves the presentation and discoverability of the listed
requirements without redefining or reopening the v1 protocol and safety
requirements. Track its implementation and qualification separately in
the linked issues.

**Coverage:** 19 v1 requirements; 18 complete, with USB-03 remaining open for unvalidated cable chipsets in #7.

---
*Requirements defined: 2026-12-29*
