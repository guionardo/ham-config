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

- [ ] **RADIO-01**: User can select or confirm Baofeng UV-5R or Retevis RT-85. (Model selector implemented for UV-5R/UV-5RA and RT-85; RT-85 hardware validation pending.)
- [ ] **RADIO-02**: App reads a complete radio image and identifies the radio/firmware when available. (UV-5R/UV-5RA read validated on physical hardware with `HN5RV011` firmware; RT-85 read implemented and deterministically tested, hardware validation pending.)
- [ ] **RADIO-03**: App writes a validated image back to the matching radio model. (UV-5R/UV-5RA write validated on physical hardware; RT-85 write implemented with protected-region handling and read-back verification, hardware validation pending.)
- [ ] **RADIO-04**: Protocol handling isolates model-specific behavior and rejects incompatible images. (UV-5R/UV-5RA hardware-validated; RT-85 implemented with UV88 fingerprint, checksum, cross-model, and metadata checks; RT-85 hardware validation pending.)

### Configuration

- [ ] **CONFIG-01**: User can view and edit supported memory-channel fields.
- [ ] **CONFIG-02**: User can view and edit supported radio/menu settings.
- [ ] **CONFIG-03**: User can save a local backup before editing or writing. (Complete image backup with metadata sidecar and backup-before-write flow implemented and physically validated for UV-5R; editor pending.)
- [ ] **CONFIG-04**: User can restore a saved backup to the same compatible radio model.
- [ ] **CONFIG-05**: App validates frequencies, tones, power, bandwidth, and model limits before writing.
- [ ] **CONFIG-06**: User can import CHIRP-compatible CSV memory files using CHIRP's header and field conventions.
- [ ] **CONFIG-07**: User can export edited memory channels as CHIRP-compatible CSV files.

### Safety and Usability

- [x] **SAFE-01**: App warns that writing can overwrite the radio and requires explicit confirmation. (UV-5R write confirmation validated on physical hardware.)
- [x] **SAFE-02**: App shows progress and does not claim success until the write completes and can be verified. (UV-5R progress and read-back verification validated on physical hardware.)
- [ ] **SAFE-03**: App supports offline use after installation.
- [ ] **SAFE-04**: App documents supported cables, connection steps, and known firmware limitations.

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
| RADIO-01–04 | Phases 2–3 | UV-5R/UV-5RA read/write hardware-validated; RT-85 read/write implemented, hardware validation pending; UV-S9 planned |
| CONFIG-01–07 | Phase 4 | Backup-before-write validated for UV-5R; editor, CSV, and restore pending |
| SAFE-01–04 | Phase 5 | SAFE-01/02 hardware-validated for UV-5R; offline/release documentation pending |

**Coverage:** 19 v1 requirements; all mapped to phases.

---
*Requirements defined: 2026-12-29*
