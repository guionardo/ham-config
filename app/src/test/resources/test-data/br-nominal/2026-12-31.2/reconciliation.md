# Brazilian nominal source reconciliation (2026-12-31.2)

**Research evidence only. Not a qualified validity determination, not legal
advice and not G1 sign-off.** Confirmed source facts below are separated from
pending applicability and interpretation questions.

## BR-N01 — Ato 926/2024 identity, publication and rectification

Three distinct events are preserved:

1. **DOU extract 05/02/2024, edition 25, section 1, p. 5** (`dou826`): printed
   authenticity code 05152024020500005; process 53500.061627/2023-67; initially
   numbered **826**; publication extract and remittance to the Anatel portal
   for the full text. PDF bytes were read separately and not retained; no PDF
   digest is recorded.
2. **DOU correction 07/02/2024, edition 27, section 1, p. 16** (`dou926`):
   printed authenticity code 05152024020700016; corrects the number from 826 to
   **926** without another change in the brief notice. No PDF digest recorded.
3. **BSE rectification 06/02/2024** (`sei11471596`): process
   53500.061627/2023-67, SEI **11471596**, CRC **BBD9345D**, signature indicated
   05/02/2024. Two blocks: table XX (13 cm) row 2304.1-2304.3 changes modes;
   old IDG 6.10 is deleted and old 6.11-13 renumbered 6.10-12. Tables XV/XVII
   are untouched. One later automated retry returned a consultation error, but
   a subsequent direct browser opening of the SEI publication succeeded and
   the whole document/signature block were read ([retrieval evidence](https://github.com/guionardo/ham-config/issues/34#issuecomment-8259253529)).
   Prior HTML hash
   `d474b5ce8215997bf65a15b330349a3b035d19dc14301b2971adbf3c490d96d1`
   remains an HTML-byte hash only; maintainer also confirmed authentication
   through a separate chat transcription, and no new remote-byte digest was
   calculated.

The original act is SEI **11458378**, CRC **70776DC2**, process
53500.061627/2023-67, signature indicated 02/02/2024. The maintainer reported
successful authenticity verification and supplied `Texto colado.txt` (53,200
bytes; SHA-256
`08ac63bf7e5c283bc8efbd270241b36caa90f7b2b2af2dcc27109d59c6e0d55a`). That digest
identifies the supplied transcription, not the SEI PDF/HTML; the text contains
the original IDG 6.10 and 6.11-13 sequence, so it does not replace the BSE.
Agent comparisons are recorded; independent human review remains pending.

## BR-N02 — allocation, operational and licensing chain

* **PDFF Resolution 789/2026** (`pdff789`): Brazilian columns for 144-146 and
  146-148 MHz reference Ato 926; notes 5.217 and 5.278 and shared 5.282
  radiolocation/satellite condition at 435-438 MHz are preserved. Allocation is
  not permission for any mode and cannot override table XVII. Publication
  2026-07-13 plus 30 days per art. 5; art. 3 repeal must not be read as
  revoking its allocation annex.
* **Resolution 792/2026** (`res792`): art. 1 LX revokes Resolution 789 art. 3,
  not the allocation table; art. 4 edits RGST art. 251 on virtual networks;
  art. 7 uses a 30-day publication trigger. Do not infer reinstatement of
  Resolution 772. Confirm subsequent amendments and consolidated effect before
  assigning any validity window.
* **RGST Resolution 777/2025** (`rgst777`): DOU 2025-04-30, art. 28 plus 180
  days. The consolidated header updated 14/12/2026 lists Acordaos 202/321
  extensions for specific devices (arts. 6-8, 10, 21-23 of the resolution;
  arts. 17-18 and art. 60 sec. 1 of the annex; art. 315 of the annex). Annex
  arts. 274-285 do not appear in that extension list. COER duration does not
  establish current station licensing.
* **RUE Resolution 793/2026** (`rue793`): arts. 7 II and 8 replace Resolution
  671 on DOU publication 2026-11-09. Annex arts. 8-10, 12 and 71-73 retain
  compatibility, equipment and use constraints; art. 73 sec. 1 refers to its
  caput case. No equipment approval or individual authorization is determined.
* **Ato 3448/2026** (`ato3448`, `ato3448-official-pdf`,
  `ato3448-transcription`): BSE 13/03/2026; DOU 13/03/2026 section 1 p. 19;
  process 53500.080254/2025-95; SEI 15307586; CRC A2F1D36F; signature indicated
  11/03/2026. Art. 2 uses BSE publication. Portal HTML metadata 13/02/2026 is
  inconsistent with the document; use BSE/DOU. The maintainer authenticated the
  supplied `Markdown colado.md` transcription (58,448 bytes; SHA-256
  `5ebd8d9311b816ab6bf8f000b5b9f635aadd22f71bace6cc9621848fce75fb32`; digest
  of transcription only). Table II extraction has 27 UFs, 56 A/B entries and
  28 C entries.
* **CP 39/2026** (`cp39-2026`): proposal minuta SEI 16108700 to alter 12.8 and
  insert 12.5.1; no final act located. Monitoring only, not an active rule.

**Pending current-applicability review:** human sign-off is required on
publication/effect triggers, later amendments, shared-use obligations and the
question of whether any current rule changes the nominal 2m/70cm scope. No
repristination or qualified validity window is declared here.

## BR-N03 — 40-row table fidelity

`segments.tsv` preserves 26 VHF (table XV) and 14 UHF (table XVII) rows,
byte-for-byte from `2026-12-31.1`. Compared artifacts: maintainer-authenticated
original transcription, ARPA auxiliary reproduction (pp. 12-15 PDF indices
11-14), 12-page SEI preview reproduction (pp. 7-8), and prior visual checks.

* 80 endpoint cells, 42 distinct values, zero differences.
* 280 mode cells across CW/SSB/AM/FM/DV/digital/other, zero differences.
* V04 (`144150000-144180000`) and U07 (`432420000-433000000`) remain `CSD`
  after errata; the historical matrix is left untouched for audit.
* Notes 3, 6 and 7 and application/guard/priority/calling/offset observations
  remain preserved. Table I lists classes A/B/C for both bands; sections 3.1.3,
  3.1.10, 6.1, 7.1 and 8.1 table XXXVI (F3E) govern reading; emergency
  priority 6.4 remains; pilot/ACDS/IVG 6.5-9.1 do not expand ordinary simplex.

Agent comparison and visual inspection do not substitute for independent
human review of each interpretation and row sign-off.

## BR-N04 — approved product coverage cut and unresolved law/raster

The maintainer approved strict-interior product coverage `lo < f < hi` for the
40 published segments, preserved as exact integer Hz. All 42 distinct exact
boundaries (38 internal, 4 external) are excluded from positive segment
findings with explicit `UNKNOWN`/`BOUNDARY_UNRESOLVED`; this is not a statement
that the law excludes them. `coverage.tsv` records each boundary, adjacent
rows and locator. Outside the bands is `OUTSIDE_SCOPE`; the 14.200 MHz HF
fixture remains separate.

Nominal line count: 8 `OPEN` FM interiors without listed conflicting use (V10,
V16, V18, V22, V25, U01, U10, U13; V22 has the explicit 146.520 MHz calling
exception), 5 `PRIORITY` rows (V09, V12, V13, V14, U09), and 27 incompatible
rows (16 MODE, 8 REPEATER, 2 SATELLITE, 1 GUARD). Conditions/exclusivity/
calling/guard/note references/footprint dependencies are preserved.

No universal simplex raster is demonstrated. Sections 6.8-9 and 9-10 concern
repeater/IVG channelization; table formatting, radio tuning steps and
enumeration grids do not create a regulatory raster. Where raster applicability
is material and unresolved, result remains `UNKNOWN` with no positive
suggestion. Exact Hz only; no RF margin or rounding. Legal/normative endpoint
inclusivity may remain unresolved if independent review accepts the derived
strict-interior product scope; it is not required to convert excluded exact
edges into positive or legally prohibited findings.

## BR-N05 — deferred

Power, occupied spectrum, RF characterization and footprint comparison remain
deferred/not evaluated per ato926 sections 5.1-5.2.1 and RUE annex arts. 9, 12.
They are documented exclusions, never silently allowed; future #35 work.

## BR-N06 — class/identity evidence

RGST 777 and Ato 3448 establish manual declared class A/B/C as the MVP input.
The transcription confirms unresolved table II items: SP `PV2 KAA-YZZ` under
column C alongside `PU2` (12.10.3 tension); SP `PR2 AA e ZZ` (the literal
`PR2` prefix is São Paulo, not Paraná, in authenticated Table II); table III
Antarctic `PU0` three-letter limit versus textual two-or-three; suffix-group
exclusion 12.2 including QAA-QZZ; foreigners/special stations and table IV/V
not ordinary domestic hints. No callsign inference, identity verification or
location inference is activated. These hint-case ambiguities are excluded from
MVP hints and are not prerequisites for domestic declared-class coverage.
CP 39/2026 remains monitored separately.

## BR-N07 — advisory inputs

National requirements take precedence. IARU Region 2 plans and local
coordination remain advisory and absent from this snapshot. Explicit calling
selection is product guidance, not a live occupancy check.

## BR-N08 — independent review and qualification gate

Independent human review must compare primary originals, review the material
N01/N02/N03/N04/N06 questions, record review date/scope/approval and
independently sign the expected findings and rows. Deliberately excluded scope
(legal endpoint inclusivity if the derived interior scope is accepted, and
callsign-hint ambiguities) may remain unresolved without blocking declared-class
coverage. Material unresolved raster/priority/footprint conditions must
suppress affected positive findings. Until the required sign-off exists, G1 and
production publication remain blocked. Corrections are published only as new
immutable snapshot directories with new hashes and changelog; stale or disputed
coverage is withdrawn before requalification.
