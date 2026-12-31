package org.hamconfig.simplex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SimplexPolicySemanticsTest {
    private val operator = SimplexContractFixtures.brOperator()
    private val sourceId = "TEST.SRC.BR.REALHZ"

    private fun brScope(rule: PolicyRule, interval: FrequencyInterval, basis: ScopeBasis = ScopeBasis.DERIVED_PRODUCT_STRICT_INTERIOR): PolicyRule =
        rule.copy(
            scope = rule.scope.copy(
                jurisdictionId = "BR",
                frequencyIntervalsHz = listOf(interval),
                scopeBasis = basis,
            ),
        )

    private fun adviceRule(
        id: String,
        effect: RuleEffect,
        interval: FrequencyInterval,
        applications: Set<ApplicationPurpose> = setOf(ApplicationPurpose.SIMPLEX_CONVERSATION, ApplicationPurpose.CALLING),
        requiredConditions: Set<String> = emptySet(),
        dependsOnFootprint: Boolean = false,
        basis: ScopeBasis = ScopeBasis.DERIVED_PRODUCT_STRICT_INTERIOR,
    ): PolicyRule = SimplexFixtures.rule(
        id = id,
        dimension = RuleDimension.ADVICE,
        effect = effect,
        binding = BindingForce.ADVISORY,
        intervals = listOf(interval),
        applications = applications,
        requiredConditions = requiredConditions,
        dependsOnFootprint = dependsOnFootprint,
        sourceRefs = listOf(sourceId),
        jurisdictionId = "BR",
    ).copy(
        scope = SimplexFixtures.rule("tmp", RuleDimension.ADVICE, effect).scope.copy(
            jurisdictionId = "BR",
            frequencyIntervalsHz = listOf(interval),
            applications = applications,
            requiredConditions = requiredConditions,
            scopeBasis = basis,
        ),
    )

    private fun applicationDenySnapshot(
        interval: FrequencyInterval,
        ruleId: String,
        advice: PolicyRule? = null,
    ): TestPolicySnapshot {
        val base = SimplexContractFixtures.realHzSnapshot(
            interval = interval,
            boundaries = listOf(interval.lowHz, interval.highHz),
            extraRules = listOfNotNull(advice),
        )
        val deny = brScope(
            SimplexFixtures.rule(
                id = ruleId,
                dimension = RuleDimension.APPLICATION,
                effect = RuleEffect.DENY,
                intervals = listOf(interval),
                applications = setOf(ApplicationPurpose.SIMPLEX_CONVERSATION),
                sourceRefs = listOf(sourceId),
                jurisdictionId = "BR",
            ),
            interval,
        )
        return base.copy(
            rules = base.rules.filterNot { it.id == "REAL.APPLICATION" } + deny,
        )
    }

    @Test
    fun unresolvedRasterApplicabilityIsDedicatedUnknownDistinctFromPartialCoverage() {
        val interval = FrequencyInterval(146_390_000, false, 146_600_000, false)
        val unresolved = SimplexContractFixtures.realHzSnapshot(
            interval = interval,
            boundaries = listOf(146_390_000, 146_600_000),
            includeRasterDimension = true,
            rasterApplicability = RasterApplicability.UNRESOLVED,
        )
        val result = SimplexEngine.evaluate(
            SimplexContractFixtures.brRequest(146_500_000, operator = operator),
            unresolved,
        )
        assertEquals(CoverageStatus.CURRENT_QUALIFIED, result.coverage.status)
        val raster = result.findings.single { it.dimension == RuleDimension.RASTER }
        assertEquals(FindingStatus.UNKNOWN, raster.status)
        assertEquals(ReasonCode.NORMATIVE_RASTER_APPLICABILITY_UNKNOWN, raster.reasonCode)
        assertEquals(NormativeSummary.UNKNOWN, result.normativeSummary)
        assertEquals(SuggestionEligibility.NEEDS_INFORMATION, result.eligibility)
        assertTrue(ReasonCode.NORMATIVE_RASTER_APPLICABILITY_UNKNOWN in result.reasons)
        assertTrue(result.findings.none {
            it.dimension == RuleDimension.RASTER &&
                (it.status == FindingStatus.PASS || it.status == FindingStatus.NOT_APPLICABLE)
        })

        val genericPartial = unresolved.copy(
            coverage = unresolved.coverage.map {
                it.copy(completeness = CoverageCompleteness.PARTIAL, rasterApplicability = RasterApplicability.KNOWN)
            },
        )
        val partialResult = SimplexEngine.evaluate(
            SimplexContractFixtures.brRequest(146_500_000, operator = operator),
            genericPartial,
        )
        val partialRaster = partialResult.findings.single { it.dimension == RuleDimension.RASTER }
        assertEquals(FindingStatus.UNKNOWN, partialRaster.status)
        assertEquals(ReasonCode.COVERAGE_CURRENT_PARTIAL, partialRaster.reasonCode)
        assertFalse(ReasonCode.NORMATIVE_RASTER_APPLICABILITY_UNKNOWN in partialResult.reasons)
    }

    @Test
    fun knownRasterRemainsDistinctAndSuggestMatchesPointEvaluation() {
        val interval = FrequencyInterval(146_390_000, false, 146_600_000, false)
        val raster = brScope(
            SimplexFixtures.rule(
                id = "REAL.RASTER.KNOWN",
                dimension = RuleDimension.RASTER,
                effect = RuleEffect.REQUIRE,
                intervals = listOf(interval),
                applications = setOf(ApplicationPurpose.SIMPLEX_CONVERSATION, ApplicationPurpose.CALLING),
                sourceRefs = listOf(sourceId),
                nominalRaster = NominalRaster(146_390_000, 10_000),
                jurisdictionId = "BR",
            ),
            interval,
        )
        val known = SimplexContractFixtures.realHzSnapshot(
            interval = interval,
            boundaries = listOf(146_390_000, 146_600_000),
            includeRasterDimension = true,
            rasterApplicability = RasterApplicability.KNOWN,
            extraRules = listOf(raster),
        )
        val onRaster = SimplexEngine.evaluate(
            SimplexContractFixtures.brRequest(146_400_000, operator = operator),
            known,
        )
        assertEquals(FindingStatus.PASS, onRaster.findings.single {
            it.dimension == RuleDimension.RASTER
        }.status)
        assertEquals(SuggestionEligibility.ELIGIBLE, onRaster.eligibility)

        val offRaster = SimplexEngine.evaluate(
            SimplexContractFixtures.brRequest(146_400_010, operator = operator),
            known,
        )
        val offFinding = offRaster.findings.single { it.dimension == RuleDimension.RASTER }
        assertEquals(FindingStatus.DENY, offFinding.status)
        assertEquals(ReasonCode.NORMATIVE_RASTER_NOT_SATISFIED, offFinding.reasonCode)
        assertFalse(ReasonCode.NORMATIVE_RASTER_APPLICABILITY_UNKNOWN in offRaster.reasons)

        val page = SimplexEngine.suggest(
            SimplexFixtures.query(
                range = FrequencyInterval(146_400_000, true, 146_400_030, false),
                grid = SearchGrid(146_400_000, 10),
                operator = operator,
            ),
            known,
        )
        assertEquals(SearchStatus.COMPLETE, page.status)
        assertEquals(listOf(146_400_000L), page.candidates.map { it.frequencyHz })
    }

    @Test
    fun unknownRasterSearchSuppressesCandidatesAndCursorsFollowContext() {
        val interval = FrequencyInterval(146_390_000, false, 146_600_000, false)
        val unresolved = SimplexContractFixtures.realHzSnapshot(
            interval = interval,
            boundaries = listOf(146_390_000, 146_600_000),
            includeRasterDimension = true,
            rasterApplicability = RasterApplicability.UNRESOLVED,
        )
        val query = SimplexFixtures.query(
            range = FrequencyInterval(146_400_000, true, 146_400_030, false),
            grid = SearchGrid(146_400_000, 10),
            pageSize = 7,
            maxEvaluations = 1,
            operator = operator,
        )
        val first = SimplexEngine.suggest(query, unresolved)
        assertEquals(SearchStatus.PARTIAL, first.status)
        assertTrue(first.candidates.isEmpty())
        assertNotNull(first.nextCursor)
        assertEquals(1, first.evaluationsUsed)
        assertTrue(ReasonCode.SEARCH_PARTIAL_BUDGET in first.reasons)
        assertTrue(ReasonCode.SEARCH_BUDGET_EXHAUSTED in first.reasons)

        val changed = SimplexEngine.suggest(
            query.copy(
                cursor = first.nextCursor,
                operator = SimplexContractFixtures.brOperator(contextRevision = "ctx-test-2"),
            ),
            unresolved,
        )
        assertEquals(SearchStatus.INVALID_CURSOR, changed.status)
        assertTrue(ReasonCode.SEARCH_CURSOR_CONTEXT_CHANGED in changed.reasons)
        assertTrue(changed.candidates.isEmpty())

        val second = SimplexEngine.suggest(query.copy(cursor = first.nextCursor), unresolved)
        assertEquals(SearchStatus.PARTIAL, second.status)
        assertTrue(second.candidates.isEmpty())
        assertEquals(146_400_010L, second.nextCursor!!.lastExaminedHz)
        val third = SimplexEngine.suggest(query.copy(cursor = second.nextCursor), unresolved)
        assertEquals(SearchStatus.COMPLETE, third.status)
        assertTrue(third.candidates.isEmpty())
        assertTrue(ReasonCode.SEARCH_NO_ELIGIBLE_CANDIDATES in third.reasons)
    }

    @Test
    fun priorityWithoutNonInterferenceEvidenceNeverProducesOrdinaryCandidate() {
        val interval = FrequencyInterval(146_390_000, false, 146_600_000, false)
        val priority = adviceRule(
            id = "ADV.PRIORITY.NON_INTERFERENCE",
            effect = RuleEffect.PRIORITY,
            interval = interval,
            requiredConditions = setOf(SimplexConditionId.NON_INTERFERENCE_EVIDENCE.wireId),
        )
        val policy = SimplexContractFixtures.realHzSnapshot(
            interval = interval,
            boundaries = listOf(146_390_000, 146_600_000),
            extraRules = listOf(priority),
        )
        val missing = SimplexEngine.evaluate(
            SimplexContractFixtures.brRequest(146_500_000, operator = operator),
            policy,
        )
        assertEquals(NormativeSummary.ALLOWED, missing.normativeSummary)
        assertEquals(AdviceKind.UNKNOWN, missing.advice.kind)
        assertTrue(missing.advice.suppressesOrdinary)
        assertTrue(ReasonCode.NORMATIVE_CONDITION_UNKNOWN in missing.reasons)
        assertEquals(SuggestionEligibility.NEEDS_INFORMATION, missing.eligibility)
        assertTrue(missing.reasons.any { it == ReasonCode.PRIORITY_SUPPRESSED } || missing.eligibility != SuggestionEligibility.ELIGIBLE)

        val declaredFalse = SimplexEngine.evaluate(
            SimplexContractFixtures.brRequest(
                146_500_000,
                operator = SimplexContractFixtures.brOperator().copy(
                    declaredConditions = mapOf(
                        SimplexConditionId.NON_INTERFERENCE_EVIDENCE.wireId to false,
                    ),
                ),
            ),
            policy,
        )
        assertEquals(AdviceKind.UNKNOWN, declaredFalse.advice.kind)
        assertTrue(declaredFalse.advice.suppressesOrdinary)
        assertTrue(declaredFalse.eligibility != SuggestionEligibility.ELIGIBLE)

        val declaredTrue = SimplexEngine.evaluate(
            SimplexContractFixtures.brRequest(
                146_500_000,
                operator = SimplexContractFixtures.brOperator().copy(
                    declaredConditions = mapOf(
                        SimplexConditionId.NON_INTERFERENCE_EVIDENCE.wireId to true,
                    ),
                ),
            ),
            policy,
        )
        assertEquals(NormativeSummary.ALLOWED, declaredTrue.normativeSummary)
        assertEquals(AdviceKind.PRIORITY, declaredTrue.advice.kind)
        assertTrue(declaredTrue.advice.suppressesOrdinary)
        assertEquals(SuggestionEligibility.NOT_ELIGIBLE, declaredTrue.eligibility)
        assertTrue(ReasonCode.PRIORITY_SUPPRESSED in declaredTrue.reasons)
        val finding = declaredTrue.advice.findings.single()
        assertEquals(listOf("ADV.PRIORITY.NON_INTERFERENCE"), finding.ruleIds)
        assertEquals(listOf("$sourceId@v1"), finding.evidenceRevisions)
        assertEquals(BindingForce.ADVISORY, finding.binding)

        val page = SimplexEngine.suggest(
            SimplexFixtures.query(
                range = FrequencyInterval(146_500_000, true, 146_500_030, false),
                grid = SearchGrid(146_500_000, 10),
                operator = SimplexContractFixtures.brOperator().copy(
                    declaredConditions = mapOf(
                        SimplexConditionId.NON_INTERFERENCE_EVIDENCE.wireId to true,
                    ),
                ),
            ),
            policy,
        )
        assertEquals(SearchStatus.COMPLETE, page.status)
        assertTrue(page.candidates.isEmpty())
        assertTrue(ReasonCode.SEARCH_NO_ELIGIBLE_CANDIDATES in page.reasons)
    }

    @Test
    fun footprintDependentPriorityRemainsUnknownEvenWithDeclaredCondition() {
        val interval = FrequencyInterval(146_390_000, false, 146_600_000, false)
        val priority = adviceRule(
            id = "ADV.PRIORITY.FOOTPRINT",
            effect = RuleEffect.PRIORITY,
            interval = interval,
            requiredConditions = setOf(SimplexConditionId.NON_INTERFERENCE_EVIDENCE.wireId),
            dependsOnFootprint = true,
        )
        val policy = SimplexContractFixtures.realHzSnapshot(
            interval = interval,
            boundaries = listOf(146_390_000, 146_600_000),
            extraRules = listOf(priority),
        )
        val result = SimplexEngine.evaluate(
            SimplexContractFixtures.brRequest(
                146_500_000,
                operator = SimplexContractFixtures.brOperator().copy(
                    declaredConditions = mapOf(
                        SimplexConditionId.NON_INTERFERENCE_EVIDENCE.wireId to true,
                    ),
                ),
            ),
            policy,
        )
        assertEquals(AdviceKind.UNKNOWN, result.advice.kind)
        assertTrue(result.advice.suppressesOrdinary)
        assertEquals(SuggestionEligibility.NEEDS_INFORMATION, result.eligibility)
        assertTrue(ReasonCode.NORMATIVE_FOOTPRINT_DEPENDENT_UNKNOWN in result.reasons)
    }

    @Test
    fun exactCallingPointIsIsolatedFromNeighborsAndOrdinaryConversation() {
        val interval = FrequencyInterval(146_390_000, false, 146_600_000, false)
        val callingHz = 146_520_000L
        val base = SimplexContractFixtures.realHzSnapshot(
            interval = interval,
            boundaries = listOf(146_390_000, 146_600_000),
        )
        val originalApplication = base.rules.single { it.id == "REAL.APPLICATION" }
        val applicationExcludingCallingPoint = originalApplication.copy(
            scope = originalApplication.scope.copy(
                frequencyIntervalsHz = listOf(
                    FrequencyInterval(146_390_000, false, callingHz, false),
                    FrequencyInterval(callingHz, false, 146_600_000, false),
                ),
            ),
        )
        val denyConversationAtPoint = brScope(
            SimplexFixtures.rule(
                id = "REAL.APPLICATION.DENY.CALLING_POINT.CONVERSATION",
                dimension = RuleDimension.APPLICATION,
                effect = RuleEffect.DENY,
                intervals = listOf(FrequencyInterval(callingHz, true, callingHz, true)),
                applications = setOf(ApplicationPurpose.SIMPLEX_CONVERSATION),
                sourceRefs = listOf(sourceId),
                jurisdictionId = "BR",
            ),
            FrequencyInterval(callingHz, true, callingHz, true),
            basis = ScopeBasis.NORMATIVE_INTERVAL,
        )
        val allowCallingAtPoint = brScope(
            SimplexFixtures.rule(
                id = "REAL.APPLICATION.ALLOW.CALLING_POINT.CALLING",
                dimension = RuleDimension.APPLICATION,
                effect = RuleEffect.ALLOW,
                intervals = listOf(FrequencyInterval(callingHz, true, callingHz, true)),
                applications = setOf(ApplicationPurpose.CALLING),
                sourceRefs = listOf(sourceId),
                jurisdictionId = "BR",
            ),
            FrequencyInterval(callingHz, true, callingHz, true),
            basis = ScopeBasis.NORMATIVE_INTERVAL,
        )
        val callingAdvice = adviceRule(
            id = "ADV.CALLING.EXACT_146_520",
            effect = RuleEffect.CALLING,
            interval = FrequencyInterval(callingHz, true, callingHz, true),
            basis = ScopeBasis.NORMATIVE_INTERVAL,
        )
        val policy = base.copy(
            rules = base.rules.filterNot { it.id == "REAL.APPLICATION" } +
                applicationExcludingCallingPoint +
                denyConversationAtPoint +
                allowCallingAtPoint +
                callingAdvice,
        )

        val ordinaryAtPoint = SimplexEngine.evaluate(
            SimplexContractFixtures.brRequest(callingHz, operator = operator),
            policy,
        )
        val applicationAtPoint = ordinaryAtPoint.findings.single {
            it.dimension == RuleDimension.APPLICATION
        }
        assertEquals(FindingStatus.DENY, applicationAtPoint.status)
        assertEquals(listOf("REAL.APPLICATION.DENY.CALLING_POINT.CONVERSATION"), applicationAtPoint.ruleIds)
        assertEquals(AdviceKind.CALLING, ordinaryAtPoint.advice.kind)
        assertTrue(ordinaryAtPoint.advice.suppressesOrdinary)
        assertEquals(SuggestionEligibility.NOT_ELIGIBLE, ordinaryAtPoint.eligibility)
        assertTrue(ReasonCode.CALLING_REQUIRES_EXPLICIT_SELECTION in ordinaryAtPoint.reasons)

        val explicitCalling = SimplexEngine.evaluate(
            SimplexContractFixtures.brRequest(
                callingHz,
                operator = operator,
                application = ApplicationPurpose.CALLING,
            ),
            policy,
        )
        assertEquals(AdviceKind.CALLING, explicitCalling.advice.kind)
        assertEquals(NormativeSummary.ALLOWED, explicitCalling.normativeSummary)
        assertEquals(SuggestionEligibility.ELIGIBLE, explicitCalling.eligibility)
        assertTrue(explicitCalling.advice.findings.single().ruleIds.contains("ADV.CALLING.EXACT_146_520"))
        assertTrue(explicitCalling.notEvaluated.any { it.dimension == RuleDimension.POWER })
        assertTrue(explicitCalling.notEvaluated.any { it.dimension == RuleDimension.OCCUPIED_SPECTRUM })

        for (neighbor in listOf(146_519_990L, 146_520_010L)) {
            val result = SimplexEngine.evaluate(
                SimplexContractFixtures.brRequest(neighbor, operator = operator),
                policy,
            )
            assertEquals(AdviceKind.ORDINARY, result.advice.kind)
            assertEquals(NormativeSummary.ALLOWED, result.normativeSummary)
            assertEquals(SuggestionEligibility.ELIGIBLE, result.eligibility)
            assertFalse(result.advice.findings.any { it.ruleIds.contains("ADV.CALLING.EXACT_146_520") })
        }

        val page = SimplexEngine.suggest(
            SimplexFixtures.query(
                range = FrequencyInterval(146_519_980, true, 146_520_020, true),
                grid = SearchGrid(146_519_980, 10),
                operator = operator,
            ),
            policy,
        )
        assertEquals(SearchStatus.COMPLETE, page.status)
        assertEquals(
            listOf(146_519_980L, 146_519_990L, 146_520_010L, 146_520_020L),
            page.candidates.map { it.frequencyHz },
        )
        assertFalse(page.candidates.any { it.frequencyHz == callingHz })
        // Point evaluation and suggest agree on every grid point.
        for (hz in listOf(146_519_980L, 146_519_990L, callingHz, 146_520_010L, 146_520_020L)) {
            val pointEligible = SimplexEngine.evaluate(
                SimplexContractFixtures.brRequest(hz, operator = operator),
                policy,
            ).eligibility == SuggestionEligibility.ELIGIBLE
            assertEquals(hz == callingHz, !pointEligible)
        }
    }

    @Test
    fun guardSatelliteAndRepeaterIntervalsSuppressOrdinaryCandidates() {
        data class Case(val name: String, val low: Long, val high: Long, val probe: Long, val fulfill: PolicyRule?)
        fun interval(low: Long, high: Long) = FrequencyInterval(low, false, high, false)
        val guardInterval = interval(145_790_000, 145_800_000)
        val satelliteInterval = interval(145_800_000, 146_000_000)
        val repeaterInterval = interval(146_000_000, 146_390_000)
        val guardAdvice = adviceRule(
            id = "ADV.GUARD.AVOID",
            effect = RuleEffect.AVOID,
            interval = guardInterval,
        )
        val cases = listOf(
            Case("guard", 145_790_000, 145_800_000, 145_795_000, guardAdvice),
            Case("satellite", 145_800_000, 146_000_000, 145_900_000, null),
            Case("repeater", 146_000_000, 146_390_000, 146_100_000, null),
        )
        for (case in cases) {
            val policy = applicationDenySnapshot(
                interval = interval(case.low, case.high),
                ruleId = "REAL.APPLICATION.DENY.${case.name.uppercase()}",
                advice = case.fulfill,
            )
            val result = SimplexEngine.evaluate(
                SimplexContractFixtures.brRequest(case.probe, operator = operator),
                policy,
            )
            val application = result.findings.single { it.dimension == RuleDimension.APPLICATION }
            assertEquals(case.name, FindingStatus.DENY, application.status)
            assertEquals(case.name, NormativeSummary.DENIED, result.normativeSummary)
            assertEquals(case.name, SuggestionEligibility.NOT_ELIGIBLE, result.eligibility)
            if (case.fulfill != null) {
                assertEquals(case.name, AdviceKind.AVOID, result.advice.kind)
                assertTrue(case.name, result.advice.suppressesOrdinary)
                assertTrue(case.name, ReasonCode.AVOID_SUPPRESSED in result.reasons)
            }
            val page = SimplexEngine.suggest(
                SimplexFixtures.query(
                    range = FrequencyInterval(case.probe, true, case.probe + 30, false),
                    grid = SearchGrid(case.probe, 10),
                    operator = operator,
                ),
                policy,
            )
            assertEquals(case.name, SearchStatus.COMPLETE, page.status)
            assertTrue(case.name, page.candidates.isEmpty())
        }
    }
}
