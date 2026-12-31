# BR nominal research snapshot 2026-12-31.2

**Unqualified, test only. Zero active coverage.** Immutable sibling of
`2026-12-31.1`, curated 2026-12-31. `2026-12-31.1` is preserved unchanged.
Independent human review, review date, qualified validity window and G1
sign-off are absent. [Scope v0.3](https://github.com/guionardo/ham-config/issues/32#issuecomment-8252489521)
and [G0](https://github.com/guionardo/ham-config/issues/32#issuecomment-8252660820)
authorize research only. G1-G5 remain pending.

The [approved 2026-12-31 decision](https://github.com/guionardo/ham-config/issues/34#issuecomment-8259446136)
authorized this follow-up research snapshot and the conservative BR-N04 product
coverage cut. It did **not** approve legal endpoint inclusivity, a universal
simplex raster, G1, production activation or expansion of G0.

## Snapshot files

| File | Purpose |
| --- | --- |
| [segments.tsv](segments.tsv) | 26 VHF + 14 UHF rows, byte-identical to `2026-12-31.1`. |
| [expectations.tsv](expectations.tsv) | 40 interior oracle findings, byte-identical to `2026-12-31.1`. |
| [sources.tsv](sources.tsv) | Expanded source/evidence ledger preserving prior hashes and artifact types. |
| [coverage.tsv](coverage.tsv) | All 42 distinct exact boundary points and their unresolved status. |
| [cases.tsv](cases.tsv) | Additional documentary purpose, condition, edge and external cases. |
| [review-status.tsv](review-status.tsv) | Per-N01-N08, per-source and per-row pending sign-off records. |
| [reviewer-checklist.md](reviewer-checklist.md) | Human-readable N01-N08 reviewer table, questions and exclusions. |
| [reconciliation.md](reconciliation.md) | Source reconciliation, amendments, effective chain and unresolved questions. |
| [encoding-contract.md](encoding-contract.md) | #37 schema compatibility and blocking mismatch report. |
| [CHANGELOG.md](CHANGELOG.md) | Exact delta from `2026-12-31.1`. |
| [checksums.sha256](checksums.sha256) | SHA-256 digests of the snapshot's own data and documentation bytes. |

The inherited immutable files keep their prior digests:
`segments.tsv` = `37c65a431a03acec160162eb9262767339702cc1651936cb05c6444c80ecef36`
and `expectations.tsv` =
`0ca64320cf4672cdc945e54d8ffea7660b130f16f24226c23de75077de951492`.
Checksums in `sources.tsv` identify the artifact named in `sha256Subject`; a
transcription or HTML digest is never presented as a PDF/signature digest.

## Source and reconciliation summary

* **BR-N01** The 05/02/2024 DOU extract was first numbered 826; the 07/02/2024
  DOU notice corrected it to 926. The original act is SEI 11458378, CRC
  70776DC2, process 53500.061627/2023-67, signature indicated 02/02/2024.
  Maintainer authentication of the original is recorded with the supplied
  `Texto colado.txt` transcription (53,200 bytes, SHA-256
  `08ac63bf7e5c283bc8efbd270241b36caa90f7b2b2af2dcc27109d59c6e0d55a`; digest
  of the transcription only). The separate BSE 06/02/2024 rectification is SEI
  11471596, CRC BBD9345D, also confirmed by the maintainer; it corrects table
  XX (13 cm) and deletes/renumbers IDG provisions, leaving tables XV/XVII
  untouched. No PDF digest was invented.
* **BR-N02/N06** PDFF 789, Resolution 792, RUE 793, RGST 777 and Ato 3448 are
  carried with exact locators, publication/effect triggers, supersession versus
  editorial corrections and shared-use conditions in
  [reconciliation.md](reconciliation.md). The confirmed source facts remain
  distinct from pending current-applicability review. Ato 3448's maintainer
  transcription `Markdown colado.md` is 58,448 bytes, SHA-256
  `5ebd8d9311b816ab6bf8f000b5b9f635aadd22f71bace6cc9621848fce75fb32`.
  CP 39/2026 remains a proposal/monitoring item; no final act was located.
* **BR-N03** The maintained transcription comparison and visual checks found
  26 VHF + 14 UHF rows, 80 endpoint cells (42 distinct values), 280 mode cells
  and zero differences from `2026-12-31.1`. V04 and U07 remain `CSD` after
  errata. Comparison by an agent is not independent human review of each
  interpretation.

## Approved BR-N04 coverage contract

Published boundaries remain exact integer Hz in `segments.tsv`. The maintainer
approved a **derived product scope** limited to the strict interior
`lo < f < hi` of each of the 40 published segments. This is a product coverage
cut, not a determination that the legal intervals are open.

* All 42 distinct exact boundary values (38 internal, 4 external) are
  unresolved (`UNKNOWN`, reason `BOUNDARY_UNRESOLVED`) and excluded from any
  positive segment finding. They are not labelled legally prohibited.
  Class/attribution dimensions may resolve independently only where actually
  supported by evidence. Beyond the bands is `OUTSIDE_SCOPE`; 14.200 MHz
  remains a separate engine class fixture, never corrected to 144.200 MHz.
* No universal simplex raster is established. Repeater and IVG channelization
  do not define simplex conversation grids. No RF margin, rounding to a channel
  raster or endpoint ownership is inferred from table formatting or radio
  tuning steps. Where raster applicability is material and undemonstrated,
  the result remains `UNKNOWN` without positive suggestion.
* Nominal line findings count **8** FM interiors with no listed conflicting use
  (V10, V16, V18, V22, V25, U01, U10, U13; V22 carries the explicit
  146.520 MHz calling exception), **5** priority rows requiring non-interference
  evidence (V09, V12, V13, V14, U09), and **27** lines incompatible with
  ordinary terrestrial FM simplex (16 MODE, 8 REPEATER, 2 SATELLITE, 1 GUARD).
  Counts are lines, not channels or authorizations.
* No power, occupied-spectrum, RF or footprint evaluation; no occupancy
  determination, free-channel claim or TX authorization. No IARU advisory data
  activation. N05 remains deferred.

## Documentary oracle and evaluator decision

[expectations.tsv](expectations.tsv) remains the independently authored
documentary row oracle for the 40 interior lines. The existing 498 basic probes
(378 boundary/±1 Hz probes and 120 interiors across declared classes A/B/C)
are reproducible unchanged from both editions. [cases.tsv](cases.tsv) adds 19
separate purpose/condition cases beyond those 498: all 42-boundary families are
represented by internal/external edge cases plus the approved table cases
(144.500, 145.600, 145.790, 145.795, 146.520 conversation vs explicit calling,
435.000, 436.000, 440.000), mode errata, priority without evidence, guard,
repeater, satellite, unknown qualification/context, raster applicability
unknown and outside-scope 14.200 MHz.

A **document finding** classifies only the nominal line at the probe (for
example `OPEN`, `PRIORITY`, `CALL_ONLY`, `GUARD`). It is not a complete
evaluator decision and never a recommendation. A complete #37 decision also
requires qualified policy coverage, declared jurisdiction/presence and
qualification context, interpretation of conditions such as non-interference
evidence, explicit calling purpose where applicable, raster resolution and
separate power/occupied-spectrum `NOT_EVALUATED` findings. `cases.tsv` records
both columns independently from evaluator output.

## #37 contract check and activation boundary

The actual `9cf19378` `SimplexPolicyLoader` contract (schema version 1) can
store integer-Hz intervals with `lowInclusive`/`highInclusive` flags and
separate coverage/rules for `ANALOG_FM`, `SIMPLEX_CONVERSATION`/`CALLING` and
`BR` projected from #36. It can already express conservative generic raster
`UNKNOWN` through matched `PARTIAL` coverage that includes the `RASTER`
dimension without raster rules (no invented origin/step), and it has arbitrary
`requiredConditions` tokens, `declaredConditions` true/false/unknown,
`dependsOnFootprint`, `ApplicationPurpose.CALLING` and calling advice.

Remaining gaps are agreed projection/metadata and precise reasons: it cannot
reliably distinguish this **derived product scope** from normative boundary
semantics, lacks a dedicated unresolved raster-applicability reason, and needs
agreed condition identifiers/evidence semantics for priority non-interference,
explicit calling at 146.520 MHz and footprint-dependent restrictions. Therefore
this snapshot stays TSV/reference-only: **no policy JSON, no engine change, no
loader trust entry, no production asset**. Details and the export prerequisites
are in [encoding-contract.md](encoding-contract.md).

## Reproduction and handoff

Run the focused evidence tests, then the full required suite:

```sh
./gradlew testDebugUnitTest --tests 'org.hamconfig.curation.BrazilNominal*'
./gradlew test
```

`BrazilNominalSnapshotTest` verifies the snapshot checksums, inherited bytes,
source ledger preservation, 40-row/42-boundary/8-5-27 counts, 498 probes across
both editions, 19 additional cases, pending sign-off records and absence of
production activation. `BrazilNominalEvidenceTest` still verifies the untouched
`2026-12-31.1` edition. No UI, hardware, radio write or RF transmission is
claimed or performed.

G1 remains pending until an independent human reviews the sources,
interpretations, derived product scope, material raster/condition suppression
and oracle in [reviewer-checklist.md](reviewer-checklist.md) and
[review-status.tsv](review-status.tsv). Legal endpoint inclusivity and
callsign-hint ambiguities may remain excluded if independent review accepts the
derived scope and manual declared-class coverage. #34 stays open. Corrections
require a new immutable snapshot directory with new hashes and changelog.
