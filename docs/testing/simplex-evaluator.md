# Simplex evaluator (issue #37)

Pure, offline Kotlin nominal simplex contract for MVP scope v0.3. This work
does not add UI, activate a regulatory dataset or change radio/CHIRP/backup/write
flows.

## Implemented contract

Package: `org.hamconfig.simplex`.

- `SimplexDomain.kt`: typed immutable manifest/schema, sources, coverage,
  rules, operator context snapshot, channel intent, evaluation result and
  search query/cursor/page types.
- `SimpleJson.kt` and `SimplexPolicyLoader.kt`: strict JSON loader with exact
  payload-byte and manifest-byte SHA-256 verification, schema version guard,
  unique IDs, source references, temporal/review dates, scope consistency,
  relation target and cycle validation. Unknown fields/enums/types are rejected.
  Test fixtures load as a sealed `TestPolicySnapshot` which is always
  `TEST_ONLY` and cannot be copied or promoted into a production snapshot.
  Production activation requires an entry in
  `SimplexProductionTrust.approvedReleases` pinning ruleset, revision, payload
  digest and manifest digest; the allowlist is intentionally empty until a
  reviewed #34/#39 release is published. Validated production snapshots are
  private loader-owned classes with defensive deep-frozen contents and a
  recomputed integrity digest checked before LIVE evaluation. A `QUALIFIED` flag
  in JSON alone is not sufficient for production activation.
- `SimplexEvaluator.kt`: pure `SimplexEngine.evaluate(request, snapshot)` and
  `SimplexEngine.suggest(query, snapshot)`. Search calls the same `evaluate`
  for every candidate. Inputs carry an explicit evaluation date and purpose;
  no clock, Android, I/O, radio, USB, storage or network access is used.
- `SimplexConfigurationAdapter.kt`: `ExistingRadioConfigurationAdapter`
  delegates candidate representability to existing
  `RadioConfigurationValidator.validateChannels` and reads existing
  `RadioCapabilities` bands/modes/tuning steps. It never selects or changes
  power/step. Search grids are explicit; a grid step must match a supported
  capability tuning step and remain on the 10 Hz codec resolution.

## Result semantics

- Separate output sections for input validity, coverage/freshness,
  credential/context, per-dimension nominal findings, normative summary,
  advice, configuration representability, occupancy and scoped eligibility.
- Nominal dimensions: attribution, privilege, emission, application,
  conditions and optional raster. `POWER` and `OCCUPIED_SPECTRUM` are always
  `NOT_EVALUATED`, never pass/not-applicable, and never block nominal
  compatibility as if they had passed.
- Findings carry stable reason codes, rule IDs, source refs and
  source-id@revision evidence. Ordering is deterministic and semantically
  identical findings merge provenance.
- Unknown/missing coverage is distinct from an explicit deny. Deny by absence
  requires an explicitly exhaustive coverage declaration with `DENY` absence
  semantics. A proven independent deny is preserved with other unknown
  diagnostics.
- Rules are scoped by exact integer-Hz nominal intervals with explicit
  inclusive/exclusive boundaries, modes/applications, namespaced
  qualifications (`anyOf`/`allOf` tri-state), territorial conditions and
  declared conditions. Exception/replacement relations are explicit, validated
  and order-independent; unresolved exceptions produce unknown.
- Contradictory declarations for the same issuer/qualification (simultaneously
  valid and invalid/expired) fail closed to UNKNOWN with
  `CREDENTIAL_DECLARATION_CONFLICT` and cannot produce positive eligibility.
  An empty operator qualification set is a missing context (UNKNOWN), distinct
  from a non-empty declaration set proving a different class is held (FALSE),
  so exhaustive privilege absence is not inferred from missing context.
- Rules can be marked `dependsOnFootprint`; because footprint is not evaluated
  in v0.3, matching rules produce unknown instead of an allow/deny conclusion.
- Binding versus advisory force is preserved. Calling, priority and avoid
  advice do not change binding findings and suppress ordinary suggestions by
  default; calling requires explicit `CALLING` application selection.
- Cursors are bound by an opaque SHA-256 fingerprint of snapshot/revision/
  digest, adapter revision, intention, grid/range/limits, evaluation date and
  semantic operator context (no callsign/personal fields exist in the model).
  Cursor position is the last examined grid point, not last eligible point.
- Empty budget-exhausted pages are `PARTIAL` with a continuation cursor;
  complete searches with no eligible points are `COMPLETE`.
- Search always enumerates the explicit technical grid and delegates every
  candidate to the shared point evaluator; there is no whole-range normative
  raster prefilter. Raster `REPLACES`/exception precedence and scoped rasters
  therefore match point evaluation at every endpoint.

## Independent synthetic fixture

`app/src/test/resources/test-data/simplex/test-x-payload.json` and
`test-x-manifest.json` are test-only `TEST.X` data (arbitrary 1000–2000 Hz
units), never production rules. Expected results are derived independently:

- Ordinary nominal simplex allowed on `[1100,1300) ∪ [1300,1500)`, guard
  `[1500,1510)`, satellite `[1510,1600)`, partial coverage `[1600,2000)`.
- Query range `[1100,1600)`, technical grid origin 1000/step 10 Hz yields
  centers 1100,1110,…,1490 = **40** eligible centers (nominal-only fixture:
  centers 1100 and 1490 are included; 1300 joins without a gap; 1500 is denied).
- Page size 7 gives five full pages plus five on the final complete page.
- The old footprint-dependent 38-center expectation is not marked passed; it
  remains future RF/footprint work.

The historical 14.200 MHz = 14,200,000 Hz HF fixture is a separate test-only
class comparison. The VHF/UHF MVP fixture treats that frequency as outside
scope, and the existing UV5R/RT-85 configuration adapter reports it outside the
radio bands independently.

## Schema v2 additions (issue #47)

The additive test-only contract round documents `scopeBasis` /
`unresolvedBoundaryHz` for derived strict-interior product coverage,
`RasterApplicability` for dedicated unresolved-raster reasons and typed
`SimplexConditionId` test conditions. Schema v2 keeps legacy v1 fixtures
readable with conservative defaults, validates contradictory metadata, and
preserves the empty production trust allowlist. See
[simplex-mvp-47.md](simplex-mvp-47.md) for the fixture provenance, documentary
mapping ledger, profile/adapter integration and G2 configuration evidence.

## Coverage and deferred scope

Covered deterministically in JVM tests:

- loader integrity/schema/unknowns/cycles/scope/dates/activation trust;
- deterministic evaluation, nominal boundaries, explicit scope, evidence
  version, restricted conditions, footprint-dependent unknown, conflict,
  explicit exception precedence, credential/context provenance including
  contradictory declarations and missing-vs-confirmed-different qualification
  context, namespaced qualifications/any-all composition,
  domestic/visitor/territory behavior, multi-jurisdiction synthetic rules,
  invalid/mismatched simplex RX/TX;
- search pagination, evaluation budgets, cursor invalidation and resumption,
  bounded shared-evaluator enumeration matching point evaluation across raster
  replacement and scoped exception endpoints, stable ordering;
- existing adapter reuse for UV5R/RT-85 exact Hz, bands, FM/NFM/WFM
  representability, simplex intent, technical search grids, unchanged manual
  power/step CSV values;
- invalid package does not affect existing channel editing or CHIRP export.

Explicitly deferred and **not counted as passed**: power evaluation, nominal
watt conversion, occupied-spectrum/footprint comparison, RF profile/variant
characterization, RX-only TX-inhibit qualification, real legal source review,
qualified Brazilian dataset activation, UI integration (#38), integrated
qualification/release (#39), physical radio/hardware tests. No UI is changed
by this issue, so no UI screenshot qualification is claimed.

## Verification

```sh
./gradlew testDebugUnitTest --tests 'org.hamconfig.simplex.*'
./scripts/verify.sh
```

The fixture tests are deterministic JVM tests with no network or radio
access. Research/fixture data is confined to `app/src/test/resources`; no
production asset or active ruleset is bundled.
