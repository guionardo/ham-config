# Optional operator declaration (#36)

Open **More options → Operator profile**. This activity-scoped dialog does
not change tabs or resolve any radio draft. Back and Cancel discard only
uncommitted profile edits. Changes survive configuration changes in the
ViewModel. Unsaved identity data is intentionally absent from saved-instance
state and is lost if the process dies. Confirm and save declares the visible
fields. Clear profile asks again and removes the whole record.

## Callsign and station reconfirmation

The original callsign text is preserved. Its comparison value is only outer
whitespace trimming plus uppercase with `Locale.ROOT`; internal spaces, slash
qualifiers, symbols and visually similar characters are not rewritten. The
callsign is never used to infer class, issuer, territory or credential status.

When the comparison value changes to a different value (including adding or
removing an omitted callsign once a value or declared station status exists),
the draft station license/authorization status resets to `UNKNOWN` and a
polite live-region warning offers reconfirmation to retain a known station
status; saving with status `UNKNOWN`/unspecified remains possible and does not
force a positive declaration. Case and outer-whitespace changes keep the
declared station status. Issuer, COER class, credential status, operating
territory and domestic/visitor context stay unchanged by a callsign edit. On
first use, entering a callsign while no saved profile and no declared station
status exist does not show the warning.

## Boundary for #34, #37 and #38

* The [G0 scope](https://github.com/guionardo/ham-config/issues/32#issuecomment-8252660820)
  permits manual declaration. No qualified #34 hint catalog exists. Never
  choose A/B, infer C, or use a callsign as a location or credential.
  The 64 UTF-16 unit cap and control character check are storage safeguards.
* Read FileOperatorStore on IO. Empty or failed reads supply no profile.
  Pass only OperatorProfile.snapshot() through the pure
  `OperatorSimplexProjection.kt` adapter. Retain `contextRevision` with
  queries and drafts. Reload before use, invalidate prior results after
  change, clear or read failure, then reevaluate. Never include the reference
  callsign or profile ID in evaluation or exports.
* Projection against the real `OperatorContextSnapshot` contract in
  `SimplexDomain.kt` (present in main baseline `55f0121`) maps
  `Territory.BR -> "BR"`, `OTHER -> "OTHER"` and `UNKNOWN -> null` separately
  for issuing and operating jurisdiction. `OTHER` is an explicit unsupported
  territory, never a shared issuer or evidence of equivalence. `subareaId` is
  null. `Presence` maps directly to `OperatingPresence` (UNKNOWN, DOMESTIC,
  VISITOR). Station `CURRENT -> DECLARED_CURRENT`, `NOT_CURRENT ->
  DECLARED_NOT_CURRENT`, `UNKNOWN -> UNKNOWN`. A declared COER class maps to
  one `QualificationDeclaration` with issuer `"BR"`, ID `"COER.A"`,
  `"COER.B"` or `"COER.C"`, evidence `DECLARED`, status `CURRENT ->
  DECLARED_VALID`, `NOT_CURRENT -> INVALID`, `UNKNOWN -> UNKNOWN`, validity
  `Indeterminate`, and `evidenceAsOf = confirmedOn`. `declaredConditions` is
  empty and `contextRevision` is the profile revision UUID string.
  Only `Evidence.DECLARED` produces a decidable credential status
  (`CURRENT -> DECLARED_VALID`, `NOT_CURRENT -> INVALID`, `UNKNOWN -> UNKNOWN`).
  Any non-`DECLARED` evidence maps to `CredentialStatus.UNKNOWN` while
  preserving provenance: `INFERRED -> EvidenceKind.INFERRED`, and
  `UNKNOWN`/`VERIFIED -> EvidenceKind.UNKNOWN` (never verified and never a
  definite negative). Regression tests cover every standing for inferred,
  unknown and verified evidence. COER duration remains indeterminate,
  independent of both standing fields. No positive decision follows from the
  profile alone; the #37 engine is unchanged and no live recommendations are
  introduced.
* The existing manual editor has no dependency on this feature. Reopening over
  an originating consultation and any UI integration remain future #38 work;
  that flow is not part of this revision. The profile stays out of CSV,
  CHIRP/radio backups, journal, diagnostics and logs (enforced by
  `OperatorPrivacyBoundaryTest` and verified on the device in the evidence
  matrix).

## Storage and recovery

Schema 1 is the first profile format. Upgrading an installation with no file
leaves the profile absent. There is no legacy identity import. Only explicit
declarations are serialized. Each save replaces the revision UUID and
confirmation date. Keep enum wire names stable within this schema.
CRC32 detects accidental damage only. A future reader must explicitly decode
v1 before any migration and require confirmation for newly introduced facts.
Unknown versions, invalid structures and checksum failures block replacement.
Retry reading or explicitly confirm removal. The same-directory staging file
is synced before atomic rename. It is discarded on the next access after an
interruption. Deletion is logical, without secure erasure guarantees.

The record and staging file use [Android noBackupFilesDir](https://developer.android.com/identity/data/autobackup).
No change to application-wide backup settings or permissions. The profile
store has no dependencies on CSV, radio images, diagnostics, journal,
location or network. Use only synthetic values for device qualification.

## Reproduction

Run `./scripts/verify.sh` (clean `test assembleDebug assembleRelease`). At
commit `f44fcbe` it passed 240 JVM tests in each debug and release variant with
zero failures, errors or skipped tests. `OperatorProfileTest` covers locale,
normalization, namespace, visitor and credential transitions, callsign
reconfirmation and preservation (including saving an unspecified station
status without forcing a positive declaration), revision invalidation, first
use, save, restart, cancel, failure, retry, incompatible data and clear;
`OperatorSimplexProjectionTest` covers the #37 mapping above; and
`OperatorPrivacyBoundaryTest` covers source/storage boundaries. The helper
tests pass with
`python3 -m unittest discover -s scripts/tests -p 'test_capture_ui.py'` (9
tests). Device and API 26 emulator scenarios, screenshots and real limitations
(TalkBack announcements, physical en-US locale, API 26 hardware scope,
cloud/D2D restore and IME/autofill) are recorded in the
[UI protocol](android-ui-validation.md) and
[evidence matrix](../screenshots/operator-profile/README.md).
