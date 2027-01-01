# Backup history, protection and read deduplication (#25)

Offline/JVM evidence for issue #25. No physical radio write, USB operation,
RF qualification or release was performed. Existing backup-before-write,
recovery barriers, draft journal and CHIRP/editor behavior are preserved.

## Existing identity assessment and deduplication boundary

The existing identification path was evaluated before implementing reuse:

- Baofeng UV-5R stores an 8-byte ident response (`AA <base/version> DD`) and a
  14-byte firmware marker; the existing driver rejects unsupported/ambiguous
  families and validates the image contents against the parsed identity.
- Retevis RT-85 uses the 36-byte UV88 handshake response (fixed header,
  `UV88` model tag and terminator) and a 4-byte firmware tag. The existing
  driver rejects other UV88 family tags.
- Neither protocol exposes a documented unique hardware serial in the current
  implementation, and no new identification operation was added. The existing
  fields form only a **compatibility fingerprint** (model, `identHex`,
  `firmwareLabel`, `firmwareHex`, `baseType`, original-firmware flag and
  expected image size); it is not proof of per-unit physical identity. Two
  UV-5RA/UV-S9 units or two same-model units can report the same fingerprint
  and even contain identical bytes, so production automatic reads fail closed
  and always persist a separate backup. They never merge histories or mutate
  another unit's metadata based on the fingerprint.
- The conservative reuse mechanism remains testable only for an explicitly
  established unit identity (`EstablishedUnitIdentity`, internal synthetic
  test-only factory). No production driver currently establishes one; enabling
  per-unit reuse awaits the separate identity design (#58), which is out of
  scope here. Reuse additionally requires exact compatibility fingerprint and
  full-image SHA-256 match. No serial number was invented.

## Metadata migration and storage safety

`RadioBackupStore` keeps the legacy sidecar fields (`model`, `model_id`,
`firmware`, `base_type`, `ident_hex`, `firmware_hex`,
`is_original_firmware`, `size`, `sha256`, `saved_at`, `image_file`) and adds
backward-compatible optional fields:

- `name` (display-only friendly name; 1–64 printable characters)
- `protected` (legacy/missing defaults to `true`; new radio reads default
  protected; local edits default unprotected)
- `origin` (`RADIO_READ`, `CONFIGURATION_EDIT` or `LEGACY_UNKNOWN`; legacy
  defaults to `LEGACY_UNKNOWN`)
- `last_read_at`, `read_count` (separate read-event metadata)
- `sequence` (monotonic persisted chronological order; authoritative for
  modern automatic-read ordering and baseline selection even if wall-clock time
  rolls back)
- `metadata_version=2`
- `established_identity` (opaque synthetic-test-only established-unit token;
  blank in production reads and never derived from the compatibility
  fingerprint)

The image file remains the authoritative content and its SHA-256 checksum is
always verified before load/export/metadata rewrite. Rename and protect/
unprotect rewrite only the sidecar via temporary file + atomic replace; image
bytes/checksum and unknown legacy sidecar fields are preserved. Legacy
metadata without new fields loads with conservative defaults and remains
exportable/renamable/protectable.

Production `saveAutomaticRead(image)` receives no independently established
unit identity and therefore always creates a new backup (fail closed). The
internal synthetic mechanism accepts an explicitly established unit identity
and selects the latest successfully persisted automatic `RADIO_READ` record for
that unit first, then verifies its compatibility fingerprint, format, image
integrity and full-image SHA-256. If that latest record is incompatible,
unknown or corrupt it creates a new chronological backup instead of searching
backwards to an older compatible entry. On an exact full-image match it updates
only `last_read_at`/`read_count` atomically and returns the existing intact
image; creation time, name, provenance, protection and sequence are preserved. Changed binary content, including unparsed bytes, creates a new
chronological backup; reverting to an older image after an intervening change
creates a new backup entry. Local edits are never a comparison baseline.
Persisted sequence is authoritative, including when wall-clock time rolls back;
legacy or ambiguous automatic-read sequences fail closed to a new backup.
Missing/corrupt latest backup, corrupted metadata, unknown identity or
incomplete image also fall back to a new backup instead of reusing an older
entry. Failed or incomplete reads and metadata persistence failures do not
create a valid backup or update the last successful read timestamp; existing
backups stay intact and the failure is reported. New backup allocation reserves
both image and sidecar names (plus temporary names) so an orphaned legacy
sidecar is never overwritten. `save(image)` remains compatible for
callers/tests and creates a new non-deduplicated read backup; production read
flow uses `saveAutomaticRead`, and local configuration saves use
`saveLocalEdit`.

## Management, export and deletion behavior

- Backups are grouped by radio model with friendly name/fallback title,
  saved/read dates, file/size/hash summary and separate markers for active,
  original provenance, local edit, legacy, protected/unprotected.
- Contextual actions: open/load, rename, export archive (actual `.img` bytes +
  path-sanitized metadata sidecar through Android SAF `CreateDocument`
  `application/zip`), protect/unprotect, delete; active image can be closed
  with the existing dirty-draft save/discard/cancel flow.
- Protected or active backups cannot be selected or deleted. Unprotect shows a
  confirmation explaining that protection is separate from original
  provenance. Selection mode offers eligible-only select-all, clear and
  multi-delete confirmation listing selected entries with an extra warning
  when selected entries have original radio-read provenance.
- Delete re-reads fresh store metadata inside the operation and rechecks every
  selected entry for existence/protection/active/recovery/draft-journal state
  before deleting any. Partial delete failures report removed/requested counts
  and refresh the list; export failures report explicitly without modifying
  local image/metadata.

## Automated tests

- `RadioBackupManagementTest`: legacy migration/defaults, rename/protection
  metadata-only integrity, production fail-closed distinct histories for
  identical protocol tuple/bytes, explicit synthetic established-unit reuse
  plus separate last-read metadata, fresh backup after an intervening
  incompatible/unknown reading for the same unit, changed/reverted chronological versions,
  clock rollback ordering by persisted sequence, ambiguous/legacy automatic
  sequences failing closed, orphan sidecar name reservation, cross-unit
  separation/unknown identity/local-edit exclusion/RT-85 format, corrupt/
  missing latest fallback, metadata corruption, reuse/new-save persistence
  failures, incomplete image rejection, explicit partial delete failure and ZIP
  export exact-bytes/sanitized-metadata/output failure.
- `BackupManagementRulesTest`: protected/active/recovery/unresolved eligibility,
  selection eligible-only, unprotect confirmation and original warning,
  deterministic grouping.
- `BackupLocalizationTest`: every new/changed backup string exists in English
  and pt-BR with equivalent format placeholders.
- Existing `RadioBackupStoreTest`, recovery/write/draft tests, editor/CHIRP and
  full Gradle suite remain green (see verification below).

## Verification

Implementation revision verified by `./scripts/verify.sh`:
`bc9a179ec0269631b1308bdebefdd7bc5a29fd3f`.

```sh
./gradlew testDebugUnitTest
./scripts/verify.sh
```

Results at that revision: debug **302 tests, 0 failures, 0 errors, 0 skipped**;
release **302 tests, 0 failures, 0 errors, 0 skipped**; debug and release APKs
built; release lint passed. Host capture helper tests: **9 tests passed**
(`python3 -m unittest discover -s scripts/tests -p 'test_capture_ui.py'`).

## UI evidence and limitations

Screenshots in [screenshots README](../screenshots/backup-management/README.md)
were captured from the debug APK built/installed at `5f529ea` using the
debug-only synthetic simulation activity. The later review-fix commits
`2a755e7` and `bc9a179` changed only backup-store identity/sequence/sidecar-
allocation/latest-record logic, a ViewModel comment and tests; rendered UI
states are unchanged. Synthetic backup states cover
grouping/markers/actions, selection mode with eligible-only selection,
unprotect confirmation, rename dialog and multi-delete confirmation with
original warning. No real backup deletion, export or radio operation was
performed by the simulation harness. English/pt-BR strings were exercised via
the debug-only locale override because the physical device system locale could
not be switched without reboot; device system locale was restored to pt-BR.
SAF document picker/export interaction and physical-device storage permission
flows were not interactively exercised; archive semantics, exact bytes and
failure reporting are covered by JVM tests. Physical USB/radio reads and
deduplication against real hardware are not claimed.
