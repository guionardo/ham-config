# BR nominal research snapshot 2026-12-31.1

**Unqualified, test only. Zero active coverage.** First edition, curated 2026-12-31.
Independent reviewer, review date, validity window and sign-off are absent.
[Scope v0.3](https://github.com/guionardo/ham-config/issues/32#issuecomment-8252489521)
and [G0](https://github.com/guionardo/ham-config/issues/32#issuecomment-8252660820)
authorize research. G1–G5 remain pending.

## Manifest and reconciliation

[sources.tsv](sources.tsv) identifies the official documents retrieved on the
curation date. SHA-256 covers the downloaded HTML bytes before parsing, including
dynamic markup. No remote files are redistributed. A matching hash identifies
bytes only. A changed page requires a content diff. For the two DOU entries
the local download returned a verification page. The PDF text was checked
separately through web access, so no PDF digests are recorded.

* **BR-N01** DOU section 1, 2024-02-05 p. 5 (dou826), process
  53500.061627/2023-67, extract effective on publication per art. 3.
  DOU 2024-02-07 p. 16 (dou926) corrects the number to 926.
  Recovered BSE 2024-02-06, SEI 11471596. Its second replacement removes
  IDG 6.10 and renumbers encryption, hopping/spreading and temporary NSS
  from 6.11–13 to 6.10–12. The consolidated HTML includes struck text.
  The first replacement concerns table XX (13 cm). Neither replacement
  edits XV/XVII. Retain the NSS exceptions for exclusives, calls and guards
  outside this use case. Original signed annex and archival verification pending.
* **BR-N02** PDFF 789 art. 1 and annex, DOU 2026-07-13 plus 30 days
  (art. 5). Brazilian columns for 144–146 and 146–148 MHz reference 926.
  Note 5.217 lists other countries. For 430–432, 432–435, 435–438 and
  438–440 MHz use the Brazil column and note 5.278 (primary amateur
  allocation in Brazil). Preserve shared radiolocation and satellite
  conditions including 5.282 at 435–438. Allocation alone cannot override
  table XVII. Resolution 792 art. 1 LX revokes 789 art. 3 (the repeal of
  772), not its allocation table. Do not infer reinstatement. Art. 4 edits
  RGST art. 251 on virtual networks. Confirm publication trigger for art. 7
  (30 days, portal cites service bulletin 2026-10-14), subsequent amendments,
  shared-use obligations and consolidated effect before assigning validity.
* RUE 793 arts. 7 II and 8 replace 671 on DOU publication 2026-11-09.
  Annex arts. 8–10, 12 and 71–73 retain compatibility, equipment and use
  constraints. Art. 73 §1 concerns the specific case in its caput.
  No determination of equipment approval or individual authorization.
* **BR-N03** ato926 §§4.1–2 table I lists all COER classes for both bands.
  §§3.1.3, 3.1.10, 6.1, 7.1 and 8.1 table XXXVI (F3E) govern the reading
  below. Emergency priority (§6.4) remains applicable. Pilot, ACDS and
  IVG conditions (§§6.5–9.1) do not expand ordinary simplex.
* **BR-N04** Exact nominal Hz only. §§6.8–9 and 9–10 specify repeater
  and IVG channelization. No general simplex raster or endpoint ownership
  established by this review. Never infer either from typography, spacing
  or a codec. Keep raster applicability and exact edges unknown. Where
  a condition needs an emission footprint, its nominal result stays unknown.
* **BR-N05** Deferred. ato926 §§5.1–5.2.1 and RUE annex arts. 9, 12
  remain obligations. Power, occupied spectrum and RF are unevaluated.
* **BR-N06** RGST 777 (DOU 2025-04-30, art. 28 plus 180 days, check
  extensions including Acórdãos 202 and 321) annex arts. 274–276, 278–279.
  COER duration does not establish current station licensing. Ato 3448
  art. 2 uses BSE publication, still to confirm separately from DOU
  2026-03-13. Item 12.2 excludes suffix groups. Table II São Paulo has
  PV2 KAA–YZZ alongside PU2 despite 12.10.3, and PR2 AA e ZZ. Leave
  these and table III vs 12.10.6 Antarctic lengths unresolved. No hints,
  inference from A/B ranges, visitors, reciprocity or special stations.
* **BR-N07** National requirements take precedence. IARU Region 2 plans
  and local coordination are advisory inputs only, absent from this snapshot.
  The explicit calling filter is product guidance. No live occupancy check.
* **BR-N08** A second human must compare primary originals, resolve the
  above questions, record discrepancies, date, scope and approval, and
  independently sign expected findings. Block packaging until then.
  Publish corrections as new immutable directories with new hashes and
  changelog. Withdraw stale or disputed coverage before requalification.

## Row audit and changelog

[segments.tsv](segments.tsv) uses V/U plus one-based data row in ato926
XV/XVII. Compare each HTML row after the three header rows, converting
decimal MHz to integer Hz and reading the seven x columns in order
(CW, SSB, AM, FM, DV, digital, other = C S A F V D O). '-' means none.
The 26 + 14 pairs of limits and mode masks matched in a direct DOM comparison
after applying the [errata](https://github.com/guionardo/ham-config/issues/34#issuecomment-8234143408)
to the [matrix](https://github.com/guionardo/ham-config/issues/32#issuecomment-8232094610).
V04 and U07 changed CS to CSD. Observations checked against the last column.
P marks priority subject to non-interference, X exclusive, CH calling in MHz,
RPT direction plus paired offset, SAT satellite, EME lunar reflection,
BEACON pilot, dash no listed application. V01 note 6 allows special satellite
modes and advises avoiding below 144002500 Hz. V09 note 7 concerns ISS uplink
at 144490000 Hz. U05 note 3 concerns propagation research networks.
None extends terrestrial FM. Visual comparison to an authenticated original
and independent review remain open.

## Reproduction and handoff

Run `./gradlew test`. BrazilNominalEvidenceTest pins all three TSV files.
[expectations.tsv](expectations.tsv) is a separately authored row oracle
from the FM column and observations, independent of engine output. Each row
has one strict interior. The separate edge list takes the left/right row
finding at ±1 Hz, UNKNOWN at the exact edge and OUTSIDE beyond the band.
For each declared class A/B/C the same table I result applies. This yields
378 boundary and 120 interior probes, plus separate exception checks.
These are documentary tests, pending human validation and #39 engine replay.

MODE lacks FM. GUARD, REPEATER and SATELLITE exclude ordinary simplex.
PRIORITY needs non-interference evidence (5 rows). OPEN means only an FM
mark without a conflicting listed use at the probe (8 rows). The other
27 rows are incompatible. V22 at 146520000 Hz requires explicit CALLING.
No finding is a recommendation, free channel or authorization.

For #36 require separate BR issuer and operating jurisdiction, domestic
context and explicitly declared qualification. For #37 (contract e7db7df)
use ANALOG_FM and SIMPLEX_CONVERSATION or CALLING, DOMESTIC, sourceRefs
to document/revision/table/row, PARTIAL coverage and UNKNOWN absence.
Keep ATTRIBUTION, PRIVILEGE, EMISSION, APPLICATION and CONDITIONS distinct.
Unresolved lowInclusive/highInclusive values prevent interval export.
These TSVs are deliberately outside the policy loader. No trust entry.
#38/#39 must retain unknown conditions, separate radio representability
and show unevaluated dimensions. No dependency on #35.
