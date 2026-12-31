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
| BR-N01 | `sources.tsv`: `ato926-transcription`, `bse11471596-transcription`, `sei11471596`, `dou826`, `dou926`, `ato926-html` | Maintainer authentication recorded; independent review pending | Confirm original SEI 11458378 / CRC 70776DC2 and BSE SEI 11471596 / CRC BBD9345D; verify DOU 05/02 p.5 (826), DOU 07/02 p.16 (926) and that XV/XVII are unchanged. Do not treat transcription/HTML hashes as PDF/signature hashes. | _(blank / pending)_ |
| BR-N02 | `pdff789`, `res792`, `rgst777`, `rue793`, `ato3448-html`, `ato3448-transcription`, `ato3448-official-pdf`, `cp39-2026`; [reconciliation.md](reconciliation.md) | Source facts reconciled; current applicability and validity window pending | Confirm publication/effect triggers, later amendments, Res. 792 art.1 LX vs PDFF annex, RGST extension scope, RUE 793 replacement and Ato 3448 BSE date; determine current applicability without inferring reinstatement of 772. | _(blank / pending)_ |
| BR-N03 | `ato926-transcription`, `ato926-arpa-pdf`, `ato926-sei-preview-pdf`, `segments.tsv`, `expectations.tsv`, `cases.tsv` | Agent fidelity check and visual checks done; independent human row review pending | Independently compare all 26 VHF + 14 UHF rows: 80 limits (42 distinct), 280 mode cells, observations/notes 3/6/7 and V04/U07 `CSD` errata; sign each row in `review-status.tsv`. | _(blank / pending)_ |
| BR-N04 | [coverage.tsv](coverage.tsv), [cases.tsv](cases.tsv), [encoding-contract.md](encoding-contract.md), [README.md](README.md) | Product strict-interior scope approved by maintainer; normative inclusivity and raster applicability pending | Confirm product scope cut `lo < f < hi` remains distinct from legal inclusivity; decide legal endpoint semantics if needed; confirm no universal simplex raster or identify applicable rule; 42 exact endpoints stay `UNKNOWN`/`BOUNDARY_UNRESOLVED`, no positive suggestion where unresolved. | _(blank / pending)_ |
| BR-N05 | [reconciliation.md](reconciliation.md) | Deferred / not evaluated (documented out-of-scope exclusion) | None for MVP nominal scope; confirm power, occupied spectrum, RF/footprint remain documented exclusions and never silently allowed; future #35 only. | _(blank / pending)_ |
| BR-N06 | `ato3448-transcription`, `ato3448-html`, `ato3448-official-pdf`, `cp39-2026`, `rgst777` | Maintainer-authenticated transcription recorded; interpretation pending | Confirm manual class declaration remains the only input; resolve or keep unresolved SP PV2, PR2 AA/ZZ, Antarctica table III vs text, suffix exclusions, foreigners/special stations; verify CP 39/2026 remains proposal/monitoring. | _(blank / pending)_ |
| BR-N07 | [reconciliation.md](reconciliation.md) | Advisory absent | Confirm no IARU/local advisory activation and no live occupancy check; explicit calling filter is product guidance only. | _(blank / pending)_ |
| BR-N08 | [review-status.tsv](review-status.tsv), [cases.tsv](cases.tsv), [expectations.tsv](expectations.tsv), [coverage.tsv](coverage.tsv), [README.md](README.md) | Pending independent oracle and sign-off | Independently compare primary originals, resolve material questions above, record date/scope/approval and sign authored expected document findings/decisions; block G1 and production until complete. | _(blank / pending)_ |

## Questions that prevent positive coverage

These are unresolved blockers, not silent allowances:

1. Independent human authentication/review of the Ato 926 original/BSE chain
   and source reconciliation (N01/N02) with dated sign-off.
2. Independent human validation of all 40 table rows, mode masks, notes and
   V04/U07 errata (N03).
3. Legal/normative interpretation of the 42 exact boundaries; product scope is
   approved only as strict interior (N04).
4. Whether any simplex raster applies, and how unresolved raster applicability
   is surfaced without pretending absence (N04; see #37 mismatch).
5. Current applicability/validity chain of PDFF 789, Res. 792, RGST 777, RUE 793
   and Ato 3448, including shared-use obligations and amendments (N02).
6. Qualification/class interpretation questions for table II/III and CP 39/2026
   monitoring; manual declaration only, no inference (N06).
7. Independent review and sign-off of the authored documentary oracle
   (`expectations.tsv` + `cases.tsv`) and the decision/scope contract (N08).

## Out-of-scope exclusions (not positive coverage inputs)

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
