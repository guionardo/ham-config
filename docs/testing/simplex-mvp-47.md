# Simplex MVP #47 — test-only contract, profile integration and G2 evidence

**Status:** intermediate test-only engineering round. No production ruleset,
trust entry, app UI, radio protocol, write guard, backup, CHIRP or hardware/RF
behavior is activated or changed. G0 scope v0.3 remains authoritative; G1–G5
remain pending. No legal review, license verification, TX authorization,
power, occupied-spectrum, RF footprint or physical radio claim is made.

## Contract additions (schema v2, legacy v1 compatible)

Implemented in `org.hamconfig.simplex`:

- `ScopeBasis.NORMATIVE_INTERVAL` vs
  `ScopeBasis.DERIVED_PRODUCT_STRICT_INTERIOR`. A derived coverage/rule scope
  must declare both endpoint flags `false`, so it expresses only the product
  recorte `lo < f < hi`, never legal endpoint inclusivity.
- `CoverageDeclaration.unresolvedBoundaryHz`: exact positive integer-Hz
  points that remain `UNKNOWN`/`BOUNDARY_UNRESOLVED` (`ReasonCode.
  COVERAGE_BOUNDARY_UNRESOLVED`). A boundary-only derived declaration is not
  exhaustive positive coverage for any dimension: broad or exact ALLOW/REQUIRE
  rules matching the endpoint remain `UNKNOWN`/`COVERAGE_BOUNDARY_UNRESOLVED`.
  Independently applicable explicit findings (for example proven deny,
  restriction, or a separate non-boundary coverage declaration covering
  privilege/attribution) are preserved. Frequencies outside the declared
  intervals remain a distinct `OUTSIDE_SCOPE` result. Exact singleton boundary
  search returns no candidate and preserves `COVERAGE_BOUNDARY_UNRESOLVED` in
  the page reasons. Canonical scope intervals are retained as exact Hz.
- `RasterApplicability.KNOWN` vs `RasterApplicability.UNRESOLVED`. Material
  unresolved raster applicability returns a dedicated
  `FindingStatus.UNKNOWN`/`ReasonCode.NORMATIVE_RASTER_APPLICABILITY_UNKNOWN`,
  distinct from proven raster pass/deny, proven absence and generic
  `COVERAGE_CURRENT_PARTIAL`. No origin/step is invented; radio tuning steps
  remain technical grids only.
- Typed test condition `SimplexConditionId.NON_INTERFERENCE_EVIDENCE` with
  wire ID `NON_INTERFERENCE_EVIDENCE`. Missing/unknown or explicitly false
  declaration for a priority/calling/avoid condition suppresses ordinary
  candidates; declared conditions are operator declarations, not measurements
  or verification, and a declared true priority condition still only suppresses
  ordinary candidates rather than granting a permission.
- Loader schema `SUPPORTED_POLICY_SCHEMA_VERSION = 2`; genuine legacy v1
  payloads remain readable with conservative defaults (`NORMATIVE_INTERVAL`, no
  unresolved boundaries, `KNOWN` raster), but v1 rejects every v2-only field
  (`scopeBasis`, `unresolvedBoundaryHz`, `rasterApplicability` and rule-scope
  `scopeBasis`). V2 requires those fields; schema versions outside 1..2 are
  rejected. V2 validates derived intervals/finite boundary metadata,
  contradictory boundaries inside covered intervals, unresolved raster without
  the `RASTER` dimension or conflicting with explicit raster rules,
  duplicate/unknown condition IDs and the existing digest/source/enum/cycle/
  trust gates. Production loading still
  requires the empty allowlist in `SimplexProductionTrust`; LIVE evaluation of
  any test snapshot remains `PACKAGE_UNAVAILABLE`/`POLICY_UNAVAILABLE_TEST_ONLY`.
  Existing test fixtures, package integrity and trust-gate tests remain green.

The immutable BR snapshot directories `2026-12-31.1` and `2026-12-31.2` are
unchanged. No BR policy JSON or production asset was added.

## Fixture provenance and independent expected findings

- Existing synthetic `TEST.X` v1 fixture (`app/src/test/resources/test-data/
  simplex/test-x-*.json`) is unchanged and still loads as `TEST_ONLY`.
- `SimplexContractFixtures.derivedBoundarySnapshot()` builds an in-memory,
  test-only v2 package from the **immutable documentary inputs** in
  `2026-12-31.2/segments.tsv` and `coverage.tsv`: 40 strict-interior intervals
  and all 42 exact documentary boundary points. Rules are synthetic `TEST.*`
  test evidence, not a qualified BR policy. Expected values are taken from the
  independently authored documentary columns: all 42 exact boundaries are
  `UNKNOWN`/`BOUNDARY_UNRESOLVED` and must not be denied or positively
  eligible; frequencies outside the product intervals are `OUTSIDE_SCOPE`;
  `14.200 MHz` stays a separate HF out-of-scope comparison and is never
  corrected to 144.200 MHz.
- Synthetic real-Hz fixtures exercise calling, priority, guard/satellite/
  repeater, raster unknown/known and operator integration. They are labelled
  test-only and never loaded for production. Expected evaluator outcomes are
  authored from the contract, not generated from evaluator output.

## Documentary mapping ledger (498 basic probes + 19 additional cases)

Counts below distinguish documentary assertions from actual engine replay. No
actual BR policy package was encoded; human approvals are now recorded in #34
and amendment PR #50 is merged, while formal G1 assessment and actual BR replay
remain pending and belong to #39.

- **498 basic probes** (378 boundary/±1 Hz + 120 interiors across declared
  COER A/B/C): **498 documentary probe assertions executed** by the existing
  `BrazilNominalEvidenceTest`/`BrazilNominalSnapshotTest` static oracle across
  both editions (498 unique probes, not 498 engine runs). **0 engine runs**
  against a qualified BR policy. Unencodable/review-pending: all actual BR row
  and condition encoding remains pending formal G1 assessment/#39, not
  reinterpreted here.
- **19 additional cases** in `cases.tsv`: **17 mapped to synthetic test-only
  contract evidence** (not BR oracle replay) and **2 not executed** (deferred
  mode-errata cases). All 19 remain pending actual BR policy encoding; the
  documentary human review is recorded in #34/#50, not claimed as evaluator
  replay here.

| Case | Independent documentary expectation | Implemented synthetic/contract evidence | Status |
| --- | --- | --- | --- |
| EDGE_V01_EXTERNAL_LOW | UNKNOWN / BOUNDARY_UNRESOLVED | `SimplexDerivedContractTest` all-42-boundary + boundary search | Synthetic contract covered |
| EDGE_V09_V10 | UNKNOWN / BOUNDARY_UNRESOLVED | same all-42-boundary + independent deny preservation | Synthetic contract covered |
| EDGE_V18_V19 | UNKNOWN / BOUNDARY_UNRESOLVED | same all-42-boundary | Synthetic contract covered |
| EDGE_V26_EXTERNAL_HIGH | UNKNOWN / BOUNDARY_UNRESOLVED | same all-42-boundary + out-of-scope neighbor | Synthetic contract covered |
| EDGE_U01_EXTERNAL_LOW | UNKNOWN / BOUNDARY_UNRESOLVED | same all-42-boundary | Synthetic contract covered |
| EDGE_U11_U12 | UNKNOWN / BOUNDARY_UNRESOLVED | same all-42-boundary | Synthetic contract covered |
| EDGE_U14_EXTERNAL_HIGH | UNKNOWN / BOUNDARY_UNRESOLVED | same all-42-boundary + out-of-scope neighbor | Synthetic contract covered |
| INTERIOR_V04_NO_FM | MODE / no ordinary simplex | not executed in engine contract (no BR mode policy) | Deferred / review-pending |
| INTERIOR_V09_PRIORITY | CONDITIONAL_NO_POSITIVE_NON_INTERFERENCE_EVIDENCE_MISSING | `SimplexPolicySemanticsTest` typed condition unknown/false/true/footprint | Synthetic contract covered |
| INTERIOR_V11_REPEATER | REPEATER_NOT_SIMPLEX | `SimplexPolicySemanticsTest` application deny + page suppression | Synthetic contract covered |
| INTERIOR_V18_OPEN_KNOWN | OPEN_FM_NO_LISTED_CONFLICT | `SimplexDerivedContractTest` derived interior neighbors | Synthetic contract covered |
| INTERIOR_V18_OPEN_UNKNOWN_CONTEXT | NEEDS_INFORMATION_NO_POSITIVE | `OperatorSimplexIntegrationTest` missing/unknown context | Synthetic contract covered |
| INTERIOR_V18_RASTER_UNKNOWN | NO_POSITIVE_RASTER_APPLICABILITY_UNKNOWN | `SimplexPolicySemanticsTest` unresolved vs known/generic partial raster | Synthetic contract covered |
| INTERIOR_V19_GUARD | GUARD_EXCLUDED | `SimplexPolicySemanticsTest` application deny + avoid advice | Synthetic contract covered |
| INTERIOR_V22_CALL_CONVERSATION | NOT_COMPATIBLE_ORDINARY_CONVERSATION_NO_POSITIVE | `SimplexPolicySemanticsTest` exact-point conversation deny/search exclusion | Synthetic contract covered |
| INTERIOR_V22_CALL_EXPLICIT | CALLING_RESTRICTED_NO_ORDINARY_SUGGESTION | `SimplexPolicySemanticsTest` exact-point explicit CALLING + calling advice | Synthetic contract covered* |
| INTERIOR_U07_NO_FM | MODE / no ordinary simplex | not executed in engine contract (no BR mode policy) | Deferred / review-pending |
| INTERIOR_U12_SATELLITE | SATELLITE_EXCLUSIVE | `SimplexPolicySemanticsTest` application deny + page suppression | Synthetic contract covered |
| OUTSIDE_HF_14200 | OUTSIDE_SCOPE_NO_POSITIVE | `SimplexDerivedContractTest` out-of-scope/HF separation, G2 adapter band rejection | Synthetic contract covered |

\*Divergence/limitation: the synthetic fixture keeps explicit `CALLING`
selection eligible with calling advice while denying ordinary conversation at
the exact 146.520 MHz point and excluding it from conversation search. The
documentary `CALLING_RESTRICTED_NO_ORDINARY_SUGGESTION` decision is not claimed
as actual BR replay; formal G1 assessment/actual BR encoding remain pending
(#39).

## Operator projection + existing configuration adapter integration

`OperatorSimplexIntegrationTest` uses the actual
`OperatorProfile/OperatorSnapshot.toSimplexContext()` projection, the pure
evaluator and `ExistingRadioConfigurationAdapter` (UV-5R capabilities):

- declared COER A, B and C with current station/domestic BR cover eligibility,
  provenance (`ruleIds`, `sourceRefs`, `sourceId@revision`) and independent
  power/occupied-spectrum `NOT_EVALUATED` findings;
- mismatched class, inferred/unknown/invalid credential, missing profile,
  unknown/not-current station, issuer/operation mismatch and visitor fail
  closed without positive candidates;
- revision changes invalidate old candidate cursors
  (`SEARCH_CURSOR_CONTEXT_CHANGED`/`SEARCH_CURSOR_INVALID`) and produce a new
  binding fingerprint;
- callsign and profile ID do not appear in projected snapshots, evaluation
  results or candidate pages; only the revision token is carried;
- manual channel power/step and CHIRP CSV values remain unchanged by
  evaluation. No profile UI or hints were added.

## G2 offline configuration-representability matrix (partial G2 evidence)

`G2ConfigurationRepresentabilityTest` exercises existing implementations only;
this is configuration representability, **not** actual TX capability or RF
characterization.

| Area | UV-5R family | RT-85 family | Evidence / limitation |
| --- | --- | --- | --- |
| Exact Hz / simplex RX=TX | Tested via validator/adapter | Tested via validator/adapter | `ExistingRadioConfigurationAdapter` + `RadioConfigurationValidator`; invalid TX mismatch/ duplex rejected |
| Bands / out-of-range | 136–174 MHz, 400–520 MHz incl. endpoints tested; ±10 Hz and 14.2 MHz rejected | 136–174 MHz, 400–480 MHz incl. endpoints tested; ±10 Hz and 14.2 MHz rejected | Configuration scope only; no USB/radio access |
| Modes | FM, NFM supported; WFM rejected | WFM, FM, NFM supported | Existing capabilities/validator |
| 10 Hz resolution | 146.520000/146.520010 accepted; 146.520005 rejected | same | Existing 10 Hz validation; codec BCD/10 Hz units |
| Technical grids | All declared tuning steps accepted; unknown/5 Hz-offset/invalid origins rejected | All declared tuning steps accepted; same | Search grids remain technical, not regulatory rasters |
| Codec encode/decode round-trip | Tested with deterministic blank synthetic image; modes/power/10 Hz/unknown bytes stable | Tested with deterministic blank synthetic image; modes/power/steps/10 Hz/bitmaps/unknown bytes stable | Existing codecs; protocol fixture files `uv5r-bfb291.img`/`rt85-uv88.img` are deterministic protocol fixtures, not valid channel-memory configs and are not used as decode input |
| Manual power/step + CSV/editor | LOW/HIGH and steps validated; manual CSV and `ChannelListRules.saveChannel` preserved | HIGH/MEDIUM/LOW and steps validated; manual CSV/save preserved | No recommendation/auto-change; existing UV-5R codec decodes tuning step as fixed 5.0 kHz (pre-existing limitation, not changed); RT-85 persists step index |
| Power / occupied spectrum | NOT_EVALUATED / occupancy UNKNOWN | NOT_EVALUATED / occupancy UNKNOWN | No watt conversion, spectral width, RF margin or TX authorization claim |

## Verification record

Implementation/test revision verified: `b08e922d026666ccc941dea553781fb2f9b9b4db`.
Commands executed from `/home/guionardo/dev/ham-config-worktrees/issue-47-simplex-contract-integration`:

```sh
./gradlew testDebugUnitTest --tests 'org.hamconfig.simplex.*'
./gradlew testDebugUnitTest --tests 'org.hamconfig.simplex.*' \
  --tests 'org.hamconfig.operator.*' --tests 'org.hamconfig.curation.*' \
  --tests 'org.hamconfig.config.*'
./scripts/verify.sh
```

Results: targeted JVM suites passed. `./scripts/verify.sh` (`clean test
assembleDebug assembleRelease`) passed: debug **276 tests, 0 failures, 0 errors,
0 skipped**; release **276 tests, 0 failures, 0 errors, 0 skipped**; debug and
release APKs assembled. No Android UI or physical device test was run or
claimed for this issue.

Remaining limitations/gates: immutable `.1`/`.2` snapshots untouched; human
approvals are recorded in #34 and amendment PR #50 is merged, but formal G1
assessment and actual BR policy encoding/replay remain pending/deferred to
#39; G2 is partial offline configuration
evidence only; G3 deterministic synthetic contract tests are green; G4
integration regressions green for existing manual editor/CSV/codec only; G5
release/publication review pending. No production dataset, trust entry, UI
(#38), upstream radio behavior, write guard, backup or CHIRP semantics changed.
