# Brazil nominal dataset — human review amendment 2026-12-31.1

**Documentary approval record; no production coverage, no engine qualification, no G1–G5 gate decision.** This amendment supplements, never replaces or modifies, the immutable research snapshot `2026-12-31.2` in [the pinned base commit](https://github.com/guionardo/ham-config/tree/ba3856d8e1e9fa0f0d4f185cfa78d152d92d9bb4/app/src/test/resources/test-data/br-nominal/2026-12-31.2). The ID here identifies an amendment, not a new policy/data version. Later revisions must use a new immutable amendment. The original pending-status table remains historically accurate for its creation time.

## Identity and applicability

- Reviewer: Guionardo Furlan (maintainer, human reviewer independent of the agent's dataset curation); explicit confirmations in the issue comments linked below, rather than a new cryptographically signed document.
- Reviewed on / applicability assessment as of: **2026-12-31**.
- Next review due: **2027-03-31** (quarterly governance); extraordinary review whenever relevant regulation changes.
- No legal expiration or future validity window is asserted. No independent cryptographic verification, source artifact retrieval, or effective date is invented by this amendment. The application remains unable to use this record as an activation/trust decision.
- Approved scope: [G0 v0.3](https://github.com/guionardo/ham-config/issues/32#issuecomment-8252489521), domestic Brazil, declared COER A/B/C, nominal carrier only, 2m/70cm terrestrial analog FM simplex conversation and explicit calling purpose. Conditions and dimensions remain separate; calling is purpose-specific product guidance. No visitor, reciprocity, callsign inference, spectrum/footprint, RF characterization, power or live occupancy evaluation. No implicit permission to transmit.

## Evidence of review

| Item | Decision | Explicit human record |
| --- | --- | --- |
| BR-N01 | Scoped approval of publication and retifications; keep original authentication claims/limitations | [N01/N03](https://github.com/guionardo/ham-config/issues/34#issuecomment-8266273425) |
| BR-N02 | Scoped approval of assessed applicability, complementary references and monitoring | [N02](https://github.com/guionardo/ham-config/issues/34#issuecomment-8266361074) |
| BR-N03 | All V01–V26 and U01–U14 checked, observations, priorities, exclusivities and notes 3/6/7 approved | [N01/N03](https://github.com/guionardo/ham-config/issues/34#issuecomment-8266273425) |
| BR-N04 | Strict-interior product scope accepted, all 42 exact boundaries indeterminate; no presumed universal simplex raster | [N04–N07](https://github.com/guionardo/ham-config/issues/34#issuecomment-8266410649) |
| BR-N05 | Deferred, NOT_EVALUATED for power/spectrum/RF/footprint; future #35 | [N04–N07](https://github.com/guionardo/ham-config/issues/34#issuecomment-8266410649) |
| BR-N06 | Declared domestic class matrix approved, distinct credential/station/callsign/jurisdiction; no inference | [N04–N07](https://github.com/guionardo/ham-config/issues/34#issuecomment-8266410649) |
| BR-N07 | Advisory absent, no occupancy check | [N04–N07](https://github.com/guionardo/ham-config/issues/34#issuecomment-8266410649), [N08](https://github.com/guionardo/ham-config/issues/34#issuecomment-8266445513) |
| BR-N08 | Authored expected documentary findings/decisions, source catalog limits, review cadence and amendment approved | [N08](https://github.com/guionardo/ham-config/issues/34#issuecomment-8266445513) |

The [review-status.tsv](review-status.tsv) contains 8 N-item records, 40 row records and 18 source records (16 base + 2 complementary). Each record traces to the explicit approval; row-level entries index the maintainer's collective verification of all rows and approval of expectations, not fabricated individual signatures. Source entries record catalog acceptance for the reviewed scope, not newly verified signatures or hashes.

## Immutable data anchor

Base commit: `ba3856d8e1e9fa0f0d4f185cfa78d152d92d9bb4`. Original [checksums.sha256](https://github.com/guionardo/ham-config/blob/ba3856d8e1e9fa0f0d4f185cfa78d152d92d9bb4/app/src/test/resources/test-data/br-nominal/2026-12-31.2/checksums.sha256) covers the original evidence files. The following recorded SHA-256 digests bind the reviewed oracle:

- `37c65a431a03acec160162eb9262767339702cc1651936cb05c6444c80ecef36  segments.tsv`
- `0ca64320cf4672cdc945e54d8ffea7660b130f16f24226c23de75077de951492  expectations.tsv`
- `673133d4bcb25dee3c996f1f755c87313c1c4222edfa05dad6ad870d6f042cbc  sources.tsv`
- `4b9b7c549c2bc915ea9da77cadff55842ea15fa09d3b251045d41265f47807e8  coverage.tsv`
- `19fe9b6ef88a471170ebc125627af39f5c4fd42805281acc67c5b86ffd53551f  cases.tsv`
- `611aad2a16bcc528ccc6afc6ca8c2e205042c18b95666c072b621354efc6c457  review-status.tsv`

Only the new amendment files are added. Do not overwrite the old pending-status file, regenerate its oracle, or package this record as a policy JSON.

## Source reconciliation and limitations

The [BR-N02 assisted applicability record](https://github.com/guionardo/ham-config/issues/34#issuecomment-8266311326) and [human decision](https://github.com/guionardo/ham-config/issues/34#issuecomment-8266361074) remain the detailed source basis. The scope uses PDFF 789, the limited effect of 792 (no automatic restoration of 772), RGST 777, Ato 3448 and RUE 793 as reviewed on the assessment date. New [sources-supplement.tsv](sources-supplement.tsv) adds RCUR 773/2025 and Ato 5171/2023 without altering original rows. Both are complementary, not additional simplex permissions or availability evidence.

Preserve these limitations from the base ledger and assisted review:
- Some official artifact bytes/signatures were not retained or independently cryptographically verified. Maintainer-authenticated originals/transcriptions remain distinct from their transcription/HTML hashes and auxiliary PDF reproductions.
- Official DOU viewer for 792 and original Ato 3448 PDF inaccessible in the latest applicable research round; do not assert a verified exact effective day for 792 or a new original-file digest.
- CP39/2026 remains proposal/monitoring evidence, not a final act; monitor changes to applicable instruments. No claim all possible amendments were exhaustively excluded.
- Shared-use, priority, material raster or other required conditions unresolved at a probe suppress positive findings. Strict interior is a derived product scope, not a determination of legal boundary inclusivity. The exact 42 boundaries are indeterminate, not prohibited.

## Approved documentary oracle

[Consistency check](https://github.com/guionardo/ham-config/issues/34#issuecomment-8266425439); human approval [N08](https://github.com/guionardo/ham-config/issues/34#issuecomment-8266445513).

- 40 interior reference samples: 8 OPEN, 5 PRIORITY, 16 MODE, 8 REPEATER, 2 SATELLITE, 1 GUARD. OPEN means FM marked without a listed conflicting use at the probe; it does not imply actual availability, successful conditions, or transmission authorization.
- 378 boundary-family probes across A/B/C: 126 exact boundaries UNKNOWN, 12 outside-band neighbors, 240 strict-interior neighbors; exact integer Hz, no rounding.
- 120 interior probes across A/B/C; 498 basic planned cases, plus 19 additional purpose/condition cases. 517 authored/planned entries, including edge cases repeated in the additional suite; not 517 distinct frequencies or engine runs.
- Exact calling point 146.520 MHz distinguished from ordinary simplex inside V22 (sample 146.500 MHz); preserve 14.200 MHz HF as separate outside-product scope fixture.
- No Kotlin evaluator execution in this amendment. #47 covers technical representation and test-only integration, #39 covers final actual-BR qualification.

## Review, withdrawal and gates

Quarterly review is a maximum scheduled cadence, not a warranty. Monitor official sources including CP39/2026; on a relevant change, loss of source applicability or overdue review, flag affected scope as stale/unknown and suppress positive recommendations. Reconcile source identities, affected rows/conditions and independent expected outcomes; obtain human review; publish a new immutable amendment/version and repeat affected engineering tests. A future qualified manifest must implement distinct effective/review dates and trust controls, and must not infer a legal expiration from the quarterly review date. If the scope cannot be supported, withdraw/disable affected coverage rather than silently retaining it.

**G1 assessment:** the requested human documentary decisions for N01–N08 are recorded within the limited scope, including explicit exclusions and unresolved-condition suppression. This is evidence for a separate G1 decision after review/merge of this amendment. No formal G1 approval, qualified validity window for an active policy, or closure of #34 is asserted by this PR. Contract encoding/replay remains separate (#47/#39); no #38 start, G2–G5, production dataset, trust allowlist entry, release or radio operation is authorized.

## Verification

The amendment is documentation only. Its rows are derived from the base pending checklist and explicit issue decisions, never from engine output. Verify the 8 + 18 + 40 entries, evidence URLs, base file digests, new file digests and added-only diff; Gradle/builds are not claimed here. The repository mandates a dedicated worktree when local Git is available; this amendment is prepared via the documented remote-API exception (dedicated branch and focused PR, no local checkout or worktree).
