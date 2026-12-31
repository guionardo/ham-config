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
  payload-byte SHA-256 verification, schema version guard, unique IDs, source
  references, temporal/review dates, scope consistency, relation target and
  cycle validation. Unknown fields/enums/types are rejected. Test fixtures load
  as `TEST_ONLY`; production activation requires an entry in
  `SimplexProductionTrust.approvedReleases`, which is intentionally empty until
  a reviewed #34/#39 release is published. A `QUALIFIED` flag in JSON alone is
  not sufficient for production activation.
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

## Coverage and deferred scope

Covered deterministically in JVM tests:

- loader integrity/schema/unknowns/cycles/scope/dates/activation trust;
- deterministic evaluation, nominal boundaries, explicit scope, evidence
  version, restricted conditions, footprint-dependent unknown, conflict,
  explicit exception precedence, credential/context provenance, namespaced
  qualifications/any-all composition, domestic/visitor/territory behavior,
  multi-jurisdiction synthetic rules, invalid/mismatched simplex RX/TX;
- search pagination, evaluation budgets, cursor invalidation and resumption,
  nominal exact grid intersection/incompatibility/overflow, stable ordering;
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
