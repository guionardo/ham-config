# Guided simplex assistant in the contextual channel editor (#38)

The implementation revision verified after review corrections was
`1252a2cb45f71b40b4e05f6c1e7241576292605d` on
`feat/38-simplex-assistant`, which includes the merged `origin/main` changes
from #25 (`a67bba5`). The UI screenshots in this directory were captured from
the debug APK built on the preceding revision
`4ca106972213c35f654e16af69dae32ebb3e4717`; the review-fix commit changed the
pagination cap handling and final-empty search presentation (plus tests), which
does not alter the captured visual states.

## Environment and verification

- Android emulator `emulator-5564` (AVD `ham24`), Android SDK built for x86,
  Android 8.0.0 / API 26. Ham Config 0.1.0 debug, version code 1, package
  `org.hamconfig`.
- Compact captures used 1080 × 1920 native pixels at 420 dpi (411 dp wide).
  Wide captures used 1920 × 1080 native pixels at the 240 dpi debug override
  (1280 × 720 dp landscape). The system locale was `en-US` or `pt-BR`; the
  simulator's `dark` flag selected the dark palette.
- `./scripts/verify.sh` passed on `1252a2cb45f71b40b4e05f6c1e7241576292605d`
  with 320 JVM tests in each of debug and release, zero failures, zero errors
  and zero skips. Both APKs built and release lint passed.
  `python3 -m unittest discover -s scripts/tests -p 'test_capture_ui.py'`
  passed (9 tests).
- Static resource check: all 327 new simplex string keys match between
  `values/simplex.xml` and `values-pt-rBR/simplex.xml`, with matching
  positional placeholders.
- The release APK was inspected and does not contain `TEST.X`, `TEST.SRC`,
  `SimplexDebugFixture` or the embedded synthetic fixture payload. Synthetic
  positive candidates exist only in debug simulation and are labelled
  `TEST FIXTURE` / `FIXTURE DE TESTE` in the UI.
- `scripts/capture-ui.sh` checked focus, title and contextual labels in stable
  UIAutomator hierarchies before and after each capture. Each original PNG was
  inspected at native resolution for the active step, controls, theme, layout,
  clipping and legibility before publication.
- Installed `app/build/outputs/apk/debug/app-debug.apk` built by
  `verify.sh` on the capture revision. Used debug simulation scenarios
  `simplex-assistant-entry`, `simplex-assistant-unavailable`,
  `simplex-assistant`, `simplex-assistant-full` and
  `simplex-assistant-conversion`. The radio data, operator context and radio
  capabilities were synthetic. No physical radio, backup or draft storage was
  accessed.

## Capture matrix

| Layout and locale | Observed state | Evidence | Validation | Result |
| --- | --- | --- | --- | --- |
| Compact light, en | Channels list with Simplex assistant entry | [Entry](compact-light-simplex-entry-en.png) | Hierarchy + visual | Pass |
| Compact light, en | 146.520 MHz evaluated with unavailable/unqualified policy and reasons | [Unavailable](compact-light-simplex-unavailable-en.png) | Hierarchy + visual | Pass |
| Compact dark, en | Explicit review for 0.0011 MHz; RX/TX before → after; Use frequency (does not save) | [Review](compact-dark-simplex-review-en.png) | Hierarchy + visual | Pass |
| Wide light, en | 5 eligible candidates, continuable page, Load more | [Candidates](wide-light-simplex-candidates-en.png) | Hierarchy + visual | Pass |
| Wide dark, en | Channel memory full warning; read-only inspection still available | [Memory full](wide-dark-simplex-memory-full-en.png) | Hierarchy + visual | Pass |
| Compact light, pt-BR | 146,520 MHz evaluated with unavailable/unqualified policy and reasons | [Indisponível](compact-light-simplex-unavailable-pt-br.png) | Hierarchy + visual | Pass |
| Compact dark, pt-BR | Explicit review for 0,0011 MHz with decimal comma and no-save action | [Revisão](compact-dark-simplex-review-pt-br.png) | Hierarchy + visual | Pass |
| Wide light, pt-BR | 5 eligible candidates in localized pt-BR copy | [Candidatos](wide-light-simplex-candidates-pt-br.png) | Hierarchy + visual | Pass |
| Wide dark, pt-BR | Non-simplex target explains duplex offset/RX/TX and requires explicit conversion opt-in | [Conversão](wide-dark-simplex-conversion-pt-br.png) | Hierarchy + visual | Pass |

All rows passed both hierarchy checks and visual review. Every compact and wide
screen was sampled in light and dark, with both English and pt-BR represented in
the matrix.

## Behavioral checks observed during capture

- Entered `146.520` (en) and `146,520` (pt-BR) manually and confirmed the raw
  value was preserved and the unavailable result offered no candidate action.
- Searched `0.0011`–`0.0016` MHz (en) and `0,0011`–`0,0016` MHz (pt-BR) with
  the technical step. The continuable page returned five eligible candidates;
  selecting `0.0011 MHz` / `0,0011 MHz` opened the explicit review showing
  before/after RX, TX, mode and free position.
- Confirmed the non-simplex target screen explains the current duplex, RX and
  TX and requires an explicit conversion toggle; no silent TX reinterpretation
  occurs.
- Confirmed the full-memory target keeps inspection available while creating a
  new channel is blocked.
- A runtime crash on API 26 (`java.math.BigInteger.longValueExact()` in
  `SimplexEngine.gridPoint`) was found during device qualification and fixed in
  `9c055e7`; search and candidate review then completed on API 26 in the
  capture revision and the corrected source is covered by the current tests.

## Qualification case reconciliation (U01–U18 and I01–I10)

`JVM` means unit tests in this repository. `Sim` means observations or captures
in the emulator pass. A case marked `Partial` or `Not run` is not claimed as
fully qualified.

| Case | Actual evidence | Status |
| --- | --- | --- |
| U01 | `SimplexAssistantTest.productionSupplyFailsClosedForManualSearchAndSelection`; `SimplexAssistantSessionTest.profileSetupRoundTripPreservesQueryAndManualInspectionOnMemoryFull`; existing `ChannelEditingTest` manual-editor coverage; Sim unavailable capture shows no eligible action. | Partial: logic/editor tested; profile setup dialog cancel/return not exercised in simulator. |
| U02 | Existing `OperatorProfileTest` first-run/callsign comparison and `OperatorSimplexProjectionTest` cover class ambiguity without overwriting declaration; assistant only reads projected context. | JVM via #36/#42; not simulated in assistant. |
| U03 | `SimplexAssistantTest.fixtureManualEligibilityCarriesNotEvaluatedDisclosuresAndPreservesOtherFields`; `SimplexEvaluatorTest.credentialsAndContextAreTriStateAndNeverInferredAsVerified`; Sim candidate/review captures show declared synthetic context. | Covered (JVM + Sim). |
| U04 | Existing `OperatorSimplexIntegrationTest.issuerOperationMismatchAndVisitorDoNotInheritDomesticCoverage` and `SimplexEvaluatorTest.visitingOperatorDoesNotInheritDomesticTerritory`. | JVM; not simulated (fixture operator is domestic only). |
| U05 | `SimplexAssistantTest.productionSupplyFailsClosedForManualSearchAndSelection`; `SimplexPolicyLoaderTest`/`SimplexEvaluatorTest.policyStatesFailClosedWithoutFallback`; Sim unavailable captures in en and pt-BR. | Covered (JVM + Sim). |
| U06 | `SimplexAssistantTest.nonEligibleManualResultCannotBeSelectedAndCallingRequiresExplicitPurpose`; `SimplexEvaluatorTest.independentDenyPreservesOtherUnknownDiagnostics`; `SimplexPolicySemanticsTest` deny/guard/priority cases. | JVM; non-eligible manual screen not captured in simulator. |
| U07 | `SimplexConfigurationAdapterTest` unsupported mode/resolution/search-grid cases and `SimplexAssistantTest.invalidSearchInputsAreSeparatedFromUnavailablePolicy`. | JVM; hardware-incompatible UI state not captured. |
| U08 | `SimplexAssistantTest.nonEligibleManualResultCannotBeSelectedAndCallingRequiresExplicitPurpose`; `SimplexEvaluatorTest.adviceIsSeparateFromNormativeConclusionAndSuppressesByDefault`; `SimplexPolicySemanticsTest` priority/guard/calling cases; Sim candidate/review and persistent occupancy disclosure. | Covered (JVM + Sim). |
| U09 | `SimplexAssistantTest.invalidSearchInputsAreSeparatedFromUnavailablePolicy`; `SimplexConfigurationAdapterTest` supported-grid/step checks. Power and RF occupied-spectrum/width are deliberately not evaluated in this MVP. | Partial: step tests pass; power/RF width cases are out of scope. |
| U10 | `SimplexAssistantTest.selectionIsStaleAfterContextQueryOrTargetMutationAndBlocksUnsafeTargets` and `targetFingerprintIncludesFormSourceAndAdapterChanges`; `SimplexAssistantSessionTest.contextChangeInvalidatesResultsSelectionAndCursorButKeepsQuery` and `selectionRevalidationUsesStoredTokenAndClearsOnQueryChange`; existing `OperatorSimplexIntegrationTest.changedContextRevisionInvalidatesOldCandidatesAndCursors`; Sim candidate → review observed. | Covered JVM; context/profile change not simulated interactively. |
| U11 | `SimplexAssistantSessionTest.profileSetupRoundTripPreservesQueryAndManualInspectionOnMemoryFull`; existing `ChannelEditingTest`/`RepeaterDraftTest` cancel drafts; Sim review has no save/navigation mutation. | Partial: query preservation tested; setup/assistant/review cancel navigation not exercised in simulator. |
| U12 | `SimplexAssistantTest.selectionIsStaleAfterContextQueryOrTargetMutationAndBlocksUnsafeTargets` (memory full and position conflict); existing `ChannelEditingTest` occupied/full-slot tests; Sim full-memory capture. | Covered (JVM + Sim). |
| U13 | `SimplexAssistantTest.fixtureManualEligibilityCarriesNotEvaluatedDisclosuresAndPreservesOtherFields`; existing `ChannelEditingTest` move/import/CSV precision and `ChirpCsvTest`; Sim review shows preserved name/position/tones/step/skip/power/comment. | Covered (JVM + Sim). |
| U14 | `SimplexAssistantTest.selectionIsStaleAfterContextQueryOrTargetMutationAndBlocksUnsafeTargets`; `SimplexEvaluatorTest.replayPreservesOriginalSnapshotWhileWithdrawnBlocksTestAndPastDateUse`; `SimplexAssistantSessionTest.contextChangeInvalidatesResultsSelectionAndCursorButKeepsQuery`. | JVM; stale banner not captured in simulator. |
| U15 | No RX-only control is implemented in this slice; non-simplex targets require explicit conversion and no TX inhibit is asserted. | Not run/deferred: RX-only without TX-inhibit confirmation is outside this MVP flow. |
| U16 | Existing `DraftJournalCoordinatorTest` and `OperationalModelsTest.channel save outcomes preserve persisted unsaved and rejected journal semantics`; `ChannelEditingTest` save path; Sim preview is explicitly “Use frequency (does not save)” and no save was executed in the capture pass. | Partial: save/journal semantics tested in JVM; simulator interaction stopped at preview. |
| U17 | `SimplexEvaluatorTest` source/version/limitation assertions; `SimplexPolicyLoaderTest` offline load/reject cases; UI shows package revision/status/sources/details from evaluator results; Sim unavailable captures show reasons offline. | JVM + partial Sim; expanded details/sources view not captured. |
| U18 | Nine evidence captures cover compact/wide, light/dark, en/pt-BR; UIAutomator checks labels/content descriptions; `scripts/capture-ui.sh` protocol followed. | Partial: visual/localized/semantics checked; spoken TalkBack session, font scaling and physical tablet not run. |
| I01 | `SimplexAssistantSessionTest` start/update/sync and context invalidation; `profileSetupRoundTripPreservesQueryAndManualInspectionOnMemoryFull`; Sim entry capture. | Partial: logic + entry observed; filtered/dirty editor form and setup cancel/return not exercised in simulator. |
| I02 | `SimplexAssistantTest.productionSupplyFailsClosedForManualSearchAndSelection`; `profileSetupRoundTrip...` shows missing profile fails closed as needing information; Sim initial manual form and 146.520/146,520 unavailable captures. | Covered (JVM + Sim). |
| I03 | `SimplexAssistantTest.nonSimplexTargetRequiresExplicitConversionBeforePreview`; Sim conversion capture shows duplex/RX/TX and explicit opt-in. | Covered (JVM + Sim). |
| I04 | `fixtureManualEligibilityCarriesNotEvaluatedDisclosuresAndPreservesOtherFields` and `nonSimplexTargetRequiresExplicitConversionBeforePreview` compare affected/preserved fields without save; `targetFingerprint...` detects session/source changes; Sim review capture shows before/after. | JVM + review capture; opening the editor from the preview was observed on pre-merge `9c055e7`, not re-run in final capture pass. |
| I05 | `SimplexAssistantTest.selectionIsStaleAfterContextQueryOrTargetMutationAndBlocksUnsafeTargets`; `SimplexAssistantSessionTest.selectionRevalidationUsesStoredTokenAndClearsOnQueryChange`; `SimplexSuggestionTest.cursorIsInvalidatedByContextIntentionVersionOrTimeChange`; no sync bypass. | JVM; stale UI message not captured. |
| I06 | `SimplexAssistantTest` memory-full/position-conflict blocks; existing `ChannelEditingTest` occupied-slot rejection; Sim full-memory capture. | Covered (JVM + Sim). |
| I07 | Existing `DraftJournalCoordinatorTest` marker/Unsaved/retry/recovery cases; `OperationalModelsTest` outcome mapping; `DiagnosticsViewModel.saveChannelDetailed` maps journal outcomes without claiming durable save; no write/recovery calls added. | JVM; journal-failure UI interaction not run in simulator and #26 remains separate. |
| I08 | New `SimplexAssistantTest.searchEmptyPresentationDistinguishesFinalEmptyPageFromWholeEmptyAndPartial`; `SimplexSuggestionTest.emptyBudgetExhaustedPageIsPartialAndDistinctFromCompleteEmptySearch`; Sim unavailable captures show independent reasons. | JVM; final-empty and partial-empty UI text not captured. |
| I09 | `SimplexAssistantTest.exactHzLocaleInputIsParsedWithoutRoundingAndInvalidTextIsPreserved`; existing `ChannelEditingTest.localized decimal input...`, `FrequencyFormatTest`, `ChirpCsvTest` and `OperatorPrivacyBoundaryTest`; Sim exact localized input captures. | Covered (JVM + Sim). |
| I10 | Query fields use `rememberSaveable`/`LocalizedDecimal`; Simulator rotation was used only to switch layout for captures; no spoken TalkBack and no automated recreation/rotation-state assertion. Capture protocol/restoration documented here. | Partial: no rotation/background recreation or TalkBack qualification session. |

## Limits and restoration

- Positive candidates came only from the debug-only synthetic TEST.X fixture
  with synthetic radio capabilities and operator context. Production has no
  qualified dataset and fails closed with unavailable/unqualified status; the
  unavailable captures show that fail-closed state with the debug test badge.
- No physical radio writes, transmissions, backups, draft journal changes or
  CSV operations were performed during capture. No actual TalkBack spoken
  session was run; accessibility labels, live regions, headings and focus were
  checked through semantics/UIAutomator hierarchy and visual review only.
- The IME header-inset behavior was checked on API 26 during implementation
  before the merge; it was not re-opened interactively in the final merged
  capture pass.
- Wide two-column layout was qualified at 1280 × 720 dp landscape. A separate
  physical tablet profile was not available.
- Restored the emulator to `en-US`, portrait, `wm density reset` (420 dpi),
  automatic rotation enabled and rotation 0, and stopped it. Restored the
  connected phone (`192.168.1.12:37007`) to automatic rotation enabled,
  rotation 0 and removed the temporary notification-icon setting; left its
  system theme unchanged.
