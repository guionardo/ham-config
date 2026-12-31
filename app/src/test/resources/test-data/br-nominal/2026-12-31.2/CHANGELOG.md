# Changelog: BR nominal research snapshot 2026-12-31.2

**Status: unqualified research snapshot, test only, zero active coverage. Not G1
approval and not a production dataset.** Date: 2026-12-31.

## Preservation from 2026-12-31.1

* `2026-12-31.1` directory and all its bytes are untouched.
* `segments.tsv` copied byte-for-byte:
  `37c65a431a03acec160162eb9262767339702cc1651936cb05c6444c80ecef36`.
* `expectations.tsv` copied byte-for-byte:
  `0ca64320cf4672cdc945e54d8ffea7660b130f16f24226c23de75077de951492`.
* All 498 basic document probes and adjacent ±1 Hz boundary/edge behavior are
  preserved unchanged; both editions are exercised by regression tests.
* Prior HTML-byte hashes and missing DOU PDF hashes are carried forward with
  their original artifact subjects. No missing digest was fabricated.

## Added or clarified

* Expanded `sources.tsv` source ledger with separate artifact type, identity,
  URL, byte count where actually known, hash subject, retrieval, authenticator,
  authentication claim, review status, effective/editorial status, status and
  evidence URL. Added maintainer-confirmed transcription records for original
  Ato 926 (SEI 11458378), BSE rectification (SEI 11471596) and Ato 3448 (SEI
  15307586); auxiliary PDF records; and CP 39/2026 monitoring.
* Added `reconciliation.md` with the N01/N02/N03/N04/N05/N06/N07/N08 source
  reconciliation, effective chain, confirmed facts and pending questions.
* Added `coverage.tsv` for the 42 distinct exact boundaries (38 internal,
  4 external), encoding the maintainer-approved derived product scope
  `lo < f < hi` with explicit `UNKNOWN`/`BOUNDARY_UNRESOLVED` status and no
  claim of legal endpoint inclusivity or prohibition.
* Added `cases.tsv` with 19 additional documentary cases beyond the 498 basic
  probes: approved edge/external cases, V04/U07 mode errata, conversation vs
  explicit calling at 146.520 MHz, priority without non-interference evidence,
  guard, repeater, satellite, unknown qualification/context, raster
  applicability unknown, and outside-scope 14.200 MHz.
* Added `review-status.tsv` with pending independent review/sign-off fields for
  N01-N08, all 40 rows and all 16 source ledger entries, plus
  `reviewer-checklist.md` with the human-readable N01-N08 table, material
  sign-off questions and out-of-scope/non-blocking exclusions (including
  normative endpoint inclusivity and callsign-hint ambiguities).
* Added `encoding-contract.md` documenting what the actual #37 schema already
  expresses (including generic UNKNOWN raster via partial RASTER coverage and
  arbitrary condition tokens/CALLING), the remaining agreed projection/metadata
  and precise-reason gaps, why the snapshot is not loaded as policy JSON, and
  prerequisites before a future export/activation.
* Added `checksums.sha256` covering all sibling snapshot files; tests pin its
  digest and verify each entry.

## Explicit non-changes

* No production Kotlin code, production resource, dependency, build config or
  UI change.
* No `SimplexProductionTrust` allowlist entry, active policy, qualification,
  G1-G5 approval or #34 closure.
* No radio/RF operation, power/occupied-spectrum/footprint evaluation, live
  occupancy check, IARU advisory activation, callsign inference, or #35/#38/#39
  work.
* No changes to CHIRP, editor, operator profile, backup, journal or write-safety
  behavior.
