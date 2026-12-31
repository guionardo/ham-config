# Optional operator declaration (#36)

Open **More options → Operator profile**. This activity-scoped dialog does
not change tabs or resolve any radio draft. Back and Cancel discard only
uncommitted profile edits. Changes survive configuration changes in the
ViewModel. Unsaved identity data is intentionally absent from saved-instance
state and is lost if the process dies. Confirm and save declares the visible
fields. Clear profile asks again and removes the whole record.

## Boundary for #34, #37 and #38

* The [G0 scope](https://github.com/guionardo/ham-config/issues/32#issuecomment-8252660820)
  permits manual declaration. No qualified #34 hint catalog exists. Never
  choose A/B, infer C, or use a callsign as a location or credential.
  The 64 UTF-16 unit cap and control character check are storage safeguards.
* Read FileOperatorStore on IO. Empty or failed reads supply no profile.
  Pass only OperatorProfile.snapshot() to the future #37 adapter. Retain
  contextRevision with queries and drafts. Reload before use, invalidate
  prior results after change, clear or read failure, then reevaluate.
  Never include the reference callsign or profile ID in evaluation or exports.
* Against the e7db7df OperatorContextSnapshot contract, project BR as BR,
  UNKNOWN as missing. OTHER is an explicit unsupported territory, never a
  shared issuer or evidence of equivalence. Preserve visitor/unknown status.
  Only explicit domestic BR/BR is within v0.3. Map BR and COER.A/B/C as
  separate issuer and qualification ID fields. Map CURRENT to DECLARED_VALID
  for credentials and DECLARED_CURRENT for station. NOT_CURRENT is negative
  (INVALID or DECLARED_NOT_CURRENT), UNKNOWN remains UNKNOWN. Never produce
  verified evidence. COER duration is indeterminate, independent of both
  standing fields. No positive decision follows from the profile alone.
* Reopen this dialog over the originating consultation in #38. That screen
  and #37 are absent from the base revision. The existing manual editor
  has no dependency on this feature.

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

Run `./gradlew test assembleDebug`. OperatorProfileTest covers locale,
normalization, namespace, visitor and credential transitions, revision
invalidation, first use, save, restart, cancel, failure, retry, incompatible
data and clear. Device scenarios follow the [UI protocol](android-ui-validation.md)
and [evidence matrix](../screenshots/operator-profile/README.md).
