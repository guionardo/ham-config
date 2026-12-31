# #37 test-only encoding contract and blocking mismatch

**Research note for 2026-12-31.2. No policy JSON, engine change, trust entry or
production activation is created.** Reviewed against the actual contract at
main commit `e7db7df` (`SimplexDomain.kt`, `SimplexPolicyLoader.kt`,
`SimplexEvaluator.kt`, schema version 1).

## What the #37 schema can express

* Strict integer-Hz `FrequencyInterval` values with explicit
  `lowInclusive`/`highInclusive` booleans in both coverage declarations and
  rule scopes.
* Separate `CoverageDeclaration` entries with jurisdiction/subarea, modes
  (`ANALOG_FM`), applications (`SIMPLEX_CONVERSATION`, `CALLING`),
  qualification selectors, territorial condition, dimensions, completeness and
  absence semantics.
* Per-dimension rules with `ALLOW`, `DENY` or `REQUIRE`, binding force,
  source references, namespaced qualification requirements, required-condition
  tokens, `dependsOnFootprint`, and separate `ADVICE` rules for calling,
  priority, avoid or recommend.
* `#36` projects `Territory.BR` to jurisdiction `BR`, and manual `COER.A/B/C`
  to namespaced qualification IDs `BR` + `COER.A/B/C`; unknown remains unknown.
* Test fixtures load as a sealed `TEST_ONLY` snapshot; production requires an
  allowlist entry in `SimplexProductionTrust`, which intentionally remains
  empty.

## Why this snapshot is not exported as policy JSON

1. **Derived product scope cannot be distinguished from normative boundary
   meaning.** The same `FrequencyInterval` fields are used for coverage and
   normative rule scopes. Encoding `lowInclusive=false, highInclusive=false`
   would express the approved product cut only if every consumer were also told
   in prose that this is not a legal interpretation. The schema has no field
   for `normativeInclusivity=UNKNOWN` or reason `BOUNDARY_UNRESOLVED`, and its
   generic no-match path would report `OUTSIDE_SCOPE` rather than the required
   unresolved-boundary reason. Forcing the interval in now risks turning
   "unresolved boundary" into "prohibited endpoint". Retain TSV/reference data
   until the contract can separate scope metadata from normative meaning.
2. **Unresolved raster applicability has no representation.** A `RASTER` rule
   requires a concrete `originHz`/`stepHz`; inventing one would violate N04.
   Omitting `RASTER` rules and coverage dimensions makes the evaluator emit
   `NOT_APPLICABLE` with `NORMATIVE_NO_NORMATIVE_RASTER`, which reads as proof
   that no raster applies. There is no `UNKNOWN_RASTER_APPLICABILITY` state.
   Where applicable, the product must return `UNKNOWN` and suppress positive
   suggestions, not silently pass.
3. **Conditional priority and calling need explicit condition semantics.** A
   `PRIORITY` row requires non-interference evidence; `dependsOnFootprint`
   covers unresolved footprint-dependent restrictions but there is no declared
   condition vocabulary for non-interference evidence or explicit calling
   purpose. `CH FM 146.520` is an exact point inside V22, not the whole line;
   an encoding must not turn it into an ordinary conversation recommendation.
4. **Unknown qualification/context must fail closed.** #37 already treats
   missing context/qualification as unknown/no positive eligibility. This
   snapshot must not add callsign hints, verified credentials, or inferred
   class from #36.
5. **Legal status/provenance metadata is not in the policy manifest.**
   `reviewedAt`, `reviewDueAt`, `effectiveFrom/To` do not capture artifact
   hashes and subjects, maintainer authentication claims, editorial/supersession
   chains or pending applicability. Keeping the ledger in `sources.tsv` avoids
   presenting a self-declared fixture flag as qualified grounding.

## Proposed mapping for a future approved fixture (not created now)

* `jurisdictionId = BR`; classification refs `BR` + `COER.A/B/C`; emission
  `ANALOG_FM`; applications `SIMPLEX_CONVERSATION` and `CALLING`; territorial
  condition `DOMESTIC`; source locators to Ato 926 table XV/XVII rows and
  revision.
* Each of the 40 segment interiors would use the approved strict product cut
  explicitly labelled as derived scope, never as legal endpoint inclusivity.
  Exact 42 boundaries would carry an unresolved-boundary reason, not generic
  outside-scope.
* States would preserve `OPEN` as only FM-marked/no listed conflict, `MODE`,
  `PRIORITY` with required non-interference evidence, `GUARD`, `REPEATER`,
  `SATELLITE`, explicit `CALLING` at 146.520 MHz, and unknown footprint/
  raster/qualification conditions as unknown, with no positive suggestion until
  resolved.
* Power and occupied-spectrum dimensions remain `NOT_EVALUATED`; no TX
  authorization or full conformity claim.

## Prerequisites before export/activation

Independent human N08 sign-off of N01-N04/N06 interpretations and oracle,
#37 schema extension (or documented product decision) for unresolved boundary
and raster-unknown semantics, condition vocabulary alignment with #36/#38, and
the #39 integrated qualification/publication gate. Only then may a separate
activation change add a reviewed policy package and trust entry.
