# Reviewer checklist and pending sign-off (2026-12-31.2)

**No independent reviewer has signed this snapshot. G1-G5 remain pending.**
`reviewer`, `reviewedAt` and `decision` columns are intentionally blank in
[review-status.tsv](review-status.tsv), which contains per-N01-N08, per-source
(16 entries) and per-row (V01-V26, U01-U14 = 40 rows) pending sign-off records.
This file is the human-readable companion; recording a sign-off requires a new
immutable version or amendment record, never an in-place edit of this snapshot.

## Per-N01-N08 reviewer table

| Item | Evidence | Current status | Material questions for independent reviewer | Independent reviewer / date / decision |
| --- | --- | --- | --- | --- |
| BR-N01 | `sources.tsv`: `ato926-transcription`, `bse11471596-transcription`, `sei11471596`, `dou826`, `dou926`, `ato926` | Maintainer authentication recorded; independent review pending | Confirm original SEI 11458378 / CRC 70776DC2 and BSE SEI 11471596 / CRC BBD9345D; verify DOU 05/02 p.5 (826), DOU 07/02 p.16 (926) and that XV/XVII are unchanged. Do not treat transcription/HTML hashes as PDF/signature hashes. | _(blank / pending)_ |
| BR-N02 | `pdff789`, `res792`, `rgst777`, `rue793`, `ato3448`, `ato3448-transcription`, `ato3448-official-pdf`, `cp39-2026`; [reconciliation.md](reconciliation.md) | Source facts reconciled; current applicability and validity window pending | Confirm publication/effect triggers, later amendments, Res. 792 art.1 LX vs PDFF annex, RGST extension scope, RUE 793 replacement and Ato 3448 BSE date; determine current applicability without inferring reinstatement of 772. | _(blank / pending)_ |
| BR-N03 | `ato926-transcription`, `ato926-arpa-pdf`, `ato926-sei-preview-pdf`, `segments.tsv`, `expectations.tsv`, `cases.tsv` | Agent fidelity check and visual checks done; independent human row review pending | Independently compare all 26 VHF + 14 UHF rows: 80 limits (42 distinct), 280 mode cells, observations/notes 3/6/7 and V04/U07 `CSD` errata; sign each row in `review-status.tsv`. | _(blank / pending)_ |
| BR-N04 | [coverage.tsv](coverage.tsv), [cases.tsv](cases.tsv), [encoding-contract.md](encoding-contract.md), [README.md](README.md) | Maintainer-approved strict-interior product scope; independent review of derived scope pending; legal inclusivity may remain unresolved | Confirm independent review accepts the derived product scope `lo < f < hi` with all 42 exact boundaries excluded as `UNKNOWN`/`BOUNDARY_UNRESOLVED` (no positive suggestion and not labelled prohibited). Legal/normative endpoint inclusivity may remain unresolved and is not a prerequisite to accept derived coverage. Identify any material simplex-raster question; unresolved applicability must suppress positive findings for affected probes without inventing a raster. Exact Hz only, no margin or rounding. | _(blank / pending)_ |
| BR-N05 | [reconciliation.md](reconciliation.md) | Deferred / not evaluated (documented out-of-scope exclusion) | None for MVP nominal scope; confirm power, occupied spectrum, RF/footprint remain documented exclusions and never silently allowed; future #35 only. | _(blank / pending)_ |
| BR-N06 | `ato3448-transcription`, `ato3448`, `ato3448-official-pdf`, `cp39-2026`, `rgst777` | Maintainer-authenticated transcription; declared-class/territory review pending; hint ambiguities excluded | Confirm manual class declaration remains the only input and independently verify domestic declared-class/territory rules. SP `PV2`/`PR2 AA e ZZ`, Antarctic table III vs text, suffix exclusions and foreigner/special-station hint ambiguities are excluded from MVP hints and are not prerequisites for domestic declared-class coverage. Verify CP 39/2026 remains proposal/monitoring and no inference is used. | _(blank / pending)_ |
| BR-N07 | [reconciliation.md](reconciliation.md) | Advisory absent | Confirm no IARU/local advisory activation and no live occupancy check; explicit calling filter is product guidance only. | _(blank / pending)_ |
| BR-N08 | [review-status.tsv](review-status.tsv), [cases.tsv](cases.tsv), [expectations.tsv](expectations.tsv), [coverage.tsv](coverage.tsv), [README.md](README.md) | Pending independent oracle and sign-off | Independently compare primary originals, review the material questions above, record date/scope/approval and sign authored expected document findings/decisions; block G1 and production until complete. | _(blank / pending)_ |

## Material questions and sign-off before G1

These items require independent review/sign-off or suppression of affected
positive findings. They do not demand resolution of deliberately excluded
scope:

1. Independent human authentication/review of the Ato 926 original/BSE chain
   and source reconciliation (N01/N02) with dated sign-off.
2. Independent human validation of all 40 table rows, mode masks, notes and
   V04/U07 errata (N03).
3. Independent acceptance of the derived strict-interior product scope (N04).
   Legal/normative endpoint inclusivity may remain unresolved if that derived
   scope is accepted; the 42 exact boundaries stay excluded from positive
   findings as `UNKNOWN`/`BOUNDARY_UNRESOLVED`, never labelled prohibited.
4. Whether simplex raster applicability is material for an affected probe (N04).
   Where it is material and unresolved, positive findings are suppressed.
   Resolving a dedicated raster-unknown reason is contract follow-up, not a
   requirement to invent a raster here.
5. Current applicability/validity chain of PDFF 789, Res. 792, RGST 777, RUE 793
   and Ato 3448, including shared-use obligations and amendments (N02).
6. Independent review of domestic declared-class/territory rules, manual class
   declaration only, and CP 39/2026 monitoring (N06). Callsign-hint ambiguities
   are excluded and need not be resolved for declared-class coverage.
7. Independent review and sign-off of the authored documentary oracle
   (`expectations.tsv` + `cases.tsv`) and the decision/scope contract (N08).

## Out-of-scope exclusions and non-blocking ambiguities

* Legal/normative endpoint inclusivity and border ownership may remain
  unresolved when the derived strict-interior scope is accepted; the 42 exact
  boundary points never produce positive findings.
* Callsign-hint ambiguities in Ato 3448 table II/III — including SP `PV2` and
  SP `PR2 AA e ZZ` (the literal `PR2` prefix is São Paulo, not Paraná), Antarctic
  `PU0` length, suffix exclusions and foreigners/special stations — are excluded
  from MVP hints and are not prerequisites for domestic declared-class coverage.
* Power, occupied spectrum, RF characterization and footprint evaluation
  (N05; future #35). They remain unevaluated, not passed.
* Actual station license validity, authority to transmit, full TX conformity
  and live occupancy verification are not evaluated or claimed.
* Callsign-based identity/class/location hints, visitor/reciprocity equivalence,
  special-station and IARU advisory activation.
* 14.200 MHz HF is a separate engine class fixture outside the 2m/70cm product
  scope; never change it to 144.200 MHz.
* UI/guided flow (#38), integrated qualification/release (#39), hardware/radio
  writes/RF transmission and production dataset activation.
