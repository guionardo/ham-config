# #37 test-only encoding contract and schema gap analysis

**Research note for 2026-12-31.2. No policy JSON, engine change, trust entry or
production activation is created.** Reviewed against the actual contract at
base main commit `9cf19378cabee9f1703369b062dc506ecbc0e98c`
(`SimplexDomain.kt`, `SimplexPolicyLoader.kt`, `SimplexEvaluator.kt`, schema
version 1). Statements below are from code inspection, not a tested engine
replay; any synthetic contract proof belongs to future contract work.

## What the #37 schema already can express

* Strict integer-Hz `FrequencyInterval` values with explicit
  `lowInclusive`/`highInclusive` booleans in both coverage declarations and
  rule scopes.
* Separate `CoverageDeclaration` entries with jurisdiction/subarea, modes
  (`ANALOG_FM`), applications (`SIMPLEX_CONVERSATION`, `CALLING`),
  qualification selectors, territorial condition, dimensions (including
  `RASTER`), completeness (`PARTIAL`/`UNKNOWN`) and absence semantics.
* Per-dimension rules with `ALLOW`, `DENY` or `REQUIRE`, binding force,
  source references, namespaced qualification requirements, arbitrary
  non-blank `requiredConditions` tokens, `dependsOnFootprint`, and separate
  `ADVICE` rules for calling, priority, avoid or recommend.
* `#36` projects `Territory.BR` to jurisdiction `BR`, and manual `COER.A/B/C`
  to namespaced qualification IDs `BR` + `COER.A/B/C`; unknown remains unknown.
* Test fixtures load as a sealed `TEST_ONLY` snapshot; production requires an
  allowlist entry in `SimplexProductionTrust`, which intentionally remains
  empty.

## What is missing or not yet agreed

1. **Derived product scope cannot be distinguished from normative boundary
   meaning.** The same `FrequencyInterval` fields are used for coverage and
   normative rule scopes. Encoding `lowInclusive=false, highInclusive=false`
   could express the approved strict-interior cut technically, but only if
   every consumer were also told in prose that this is not a legal
   interpretation. The schema has no field for
   `normativeInclusivity=UNKNOWN` or reason `BOUNDARY_UNRESOLVED`, and the
   generic no-match path would report `OUTSIDE_SCOPE` rather than the required
   unresolved-boundary reason. Forcing the interval in now risks turning
   "unresolved boundary" into "prohibited endpoint". Retain TSV/reference data
   until scope metadata and a precise boundary reason are agreed and supported.
2. **Unresolved raster applicability lacks a dedicated reason, not a generic
   UNKNOWN mechanism.** A `RASTER` rule requires a concrete `originHz`/`stepHz`;
   inventing one would violate N04. However, a `CoverageDeclaration` may
   include `RASTER` without any raster rule. When matched coverage includes
   the `RASTER` dimension, `SimplexEvaluator` evaluates that dimension even
   without raster rules; `PARTIAL` coverage with no applicable rule yields
   `UNKNOWN` with `COVERAGE_CURRENT_PARTIAL` (not the
   `NORMATIVE_NO_NORMATIVE_RASTER`/`NOT_APPLICABLE` path used when raster is
   absent from both rules and coverage). Thus a conservative generic `UNKNOWN`
   is already expressible without fabricating a raster. What is missing is an
   agreed dedicated reason distinguishing unresolved raster applicability from
   ordinary partial coverage; that may warrant a contract improvement. Where
   applicability is material and unresolved, positive findings must be
   suppressed rather than silently passed.
3. **Conditional priority and calling need agreed projection and condition
   semantics.** The contract already has `requiredConditions` accepting
   arbitrary nonblank tokens, `declaredConditions` evaluated as
   true/false/unknown, `ApplicationPurpose.CALLING`, calling/priority advice
   and `dependsOnFootprint`. It is therefore not categorically unable to
   express priority or calling. Missing are agreed condition identifiers and
   evidence semantics, including how non-interference evidence is declared and
   how the exact 146.520 MHz calling point inside V22 is projected without
   becoming an ordinary conversation recommendation. `CH FM 146.520` is an
   exact point inside V22, not the whole line.
4. **Unknown qualification/context must fail closed.** #37 already treats
   missing context/qualification as unknown/no positive eligibility. This
   snapshot must not add callsign hints, verified credentials, or inferred
   class from #36; manual declaration remains the MVP input.
5. **Legal status/provenance metadata is not in the policy manifest.**
   `reviewedAt`, `reviewDueAt`, `effectiveFrom/To` do not capture artifact
   hashes and subjects, maintainer authentication claims, editorial/supersession
   chains or pending applicability. Keeping the ledger in `sources.tsv` avoids
   presenting a self-declared fixture flag as qualified grounding.

## Why this snapshot is still test-only

The blockers are agreed projection/metadata and precise reasons, not a claim
that the engine cannot encode intervals, `CALLING` or conservative `UNKNOWN`.
This snapshot therefore stays TSV/reference-only: **No policy JSON, no engine
change, no loader trust entry, no production asset.**

## Proposed mapping for a future approved fixture (not created now)

* `jurisdictionId = BR`; classification refs `BR` + `COER.A/B/C`; emission
  `ANALOG_FM`; applications `SIMPLEX_CONVERSATION` and `CALLING`; territorial
  condition `DOMESTIC`; source locators to Ato 926 table XV/XVII rows and
  revision.
* Each of the 40 segment interiors would use the approved strict product cut
  explicitly labelled as derived scope, never as legal endpoint inclusivity.
  Exact 42 boundaries would carry an agreed unresolved-boundary reason, not
  generic outside-scope or a legal prohibition.
* States would preserve `OPEN` as only FM-marked/no listed conflict, `MODE`,
  `PRIORITY` with agreed required non-interference condition evidence, `GUARD`,
  `REPEATER`, `SATELLITE`, explicit `CALLING` at 146.520 MHz, and unknown
  footprint/raster/qualification conditions as unknown, with no positive
  suggestion until resolved. Raster unknown can start as partial RASTER
  coverage returning generic `UNKNOWN` until a dedicated reason is agreed.
* Power and occupied-spectrum dimensions remain `NOT_EVALUATED`; no TX
  authorization or full conformity claim.

## Prerequisites before export/activation

Independent human N08 sign-off of N01-N04/N06 interpretations and oracle,
agreed projection/metadata for derived scope, precise unresolved-boundary and
raster applicability reasons, condition identifiers/evidence semantics aligned
with #36/#38, and the #39 integrated qualification/publication gate. Only then
may a separate activation change add a reviewed policy package and trust entry.
A synthetic contract proof, if needed, is future contract work and is not
claimed as a tested engine replay in this snapshot.
