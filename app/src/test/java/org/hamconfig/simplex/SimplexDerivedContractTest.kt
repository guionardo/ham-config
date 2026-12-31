package org.hamconfig.simplex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SimplexDerivedContractTest {
    private val snapshot = SimplexContractFixtures.derivedBoundarySnapshot()
    private val operator = SimplexContractFixtures.brOperator()

    @Test
    fun derivedFixtureLoadsAsTestOnlyWithAll42DocumentaryBoundaries() {
        assertEquals(PolicyActivation.TEST_ONLY, snapshot.activation)
        assertEquals("BR", snapshot.manifest.jurisdictionIds.single())
        val boundary = snapshot.coverage.single().unresolvedBoundaryHz
        assertEquals(42, boundary.size)
        assertEquals(SimplexContractFixtures.documentaryBoundaries().toSet(), boundary.toSet())
        assertTrue(snapshot.coverage.single().frequencyIntervalsHz.all {
            !it.lowInclusive && !it.highInclusive
        })
        assertEquals(40, snapshot.coverage.single().frequencyIntervalsHz.size)
    }

    @Test
    fun all42DocumentaryBoundariesAreUnknownBoundaryUnresolvedWithoutPositiveOrDeny() {
        val boundaries = SimplexContractFixtures.documentaryBoundaries()
        assertEquals(42, boundaries.size)
        for (hz in boundaries) {
            val result = SimplexEngine.evaluate(
                SimplexContractFixtures.brRequest(hz, operator = operator),
                snapshot,
            )
            assertEquals("boundary $hz", CoverageStatus.UNKNOWN, result.coverage.status)
            assertTrue("boundary $hz", ReasonCode.COVERAGE_BOUNDARY_UNRESOLVED in result.reasons)
            assertEquals("boundary $hz", NormativeSummary.UNKNOWN, result.normativeSummary)
            assertEquals("boundary $hz", SuggestionEligibility.NEEDS_INFORMATION, result.eligibility)
            val core = result.findings.filter {
                it.dimension in setOf(
                    RuleDimension.ATTRIBUTION,
                    RuleDimension.PRIVILEGE,
                    RuleDimension.EMISSION,
                    RuleDimension.APPLICATION,
                    RuleDimension.CONDITIONS,
                )
            }
            assertEquals("boundary $hz core findings", 5, core.size)
            assertTrue("boundary $hz core unknown", core.all {
                it.status == FindingStatus.UNKNOWN &&
                    it.reasonCode == ReasonCode.COVERAGE_BOUNDARY_UNRESOLVED
            })
            assertTrue("boundary $hz no deny", result.findings.none { it.status == FindingStatus.DENY })
            assertTrue("boundary $hz no pass", result.findings.none { it.status == FindingStatus.PASS })
            assertFalse("boundary $hz not denied by absence", result.reasons.contains(ReasonCode.NORMATIVE_NO_RULE_IN_EXHAUSTIVE_SCOPE))
            assertEquals(OccupancyState.UNKNOWN, result.occupancy)
            assertEquals(2, result.notEvaluated.size)
            assertTrue(result.limitations.contains(ReasonCode.LIMITATION_NOT_TX_AUTHORIZATION))
        }
    }

    @Test
    fun boundaryPointSearchSuppressesOrdinaryCandidates() {
        val boundary = SimplexContractFixtures.documentaryBoundaries().first()
        val page = SimplexEngine.suggest(
            SimplexFixtures.query(
                range = FrequencyInterval(boundary, true, boundary, true),
                grid = SearchGrid(boundary, 10),
                operator = operator,
            ),
            snapshot,
        )
        assertEquals(SearchStatus.COMPLETE, page.status)
        assertTrue(page.candidates.isEmpty())
        assertTrue(ReasonCode.SEARCH_NO_ELIGIBLE_CANDIDATES in page.reasons)
        assertFalse(ReasonCode.SEARCH_OUTSIDE_SCOPE in page.reasons)
    }

    @Test
    fun outsideScopeFrequenciesAreDistinctFromExactBoundaries() {
        val outOfScope = listOf(143_999_990L, 148_000_010L, 429_999_990L, 440_000_010L, 14_200_000L)
        for (hz in outOfScope) {
            val result = SimplexEngine.evaluate(
                SimplexContractFixtures.brRequest(hz, operator = operator),
                snapshot,
            )
            assertEquals("hz $hz", CoverageStatus.OUTSIDE_SCOPE, result.coverage.status)
            assertTrue("hz $hz", ReasonCode.COVERAGE_OUTSIDE_SCOPE_FREQUENCY in result.reasons)
            assertFalse("hz $hz", ReasonCode.COVERAGE_BOUNDARY_UNRESOLVED in result.reasons)
            assertEquals("hz $hz", NormativeSummary.OUTSIDE_SCOPE, result.normativeSummary)
            assertEquals("hz $hz", SuggestionEligibility.OUTSIDE_SCOPE, result.eligibility)
            assertTrue("hz $hz", result.findings.none { it.status == FindingStatus.DENY })
        }
    }

    @Test
    fun interiorNeighborsResolveNormallyAndAreNotClassifiedAsBoundary() {
        for (hz in listOf(144_000_010L, 144_499_990L, 144_500_010L, 147_999_990L, 439_999_990L)) {
            val result = SimplexEngine.evaluate(
                SimplexContractFixtures.brRequest(hz, operator = operator),
                snapshot,
            )
            assertEquals("hz $hz", CoverageStatus.CURRENT_QUALIFIED, result.coverage.status)
            assertEquals("hz $hz", NormativeSummary.ALLOWED, result.normativeSummary)
            assertEquals("hz $hz", SuggestionEligibility.ELIGIBLE, result.eligibility)
            assertFalse("hz $hz", ReasonCode.COVERAGE_BOUNDARY_UNRESOLVED in result.reasons)
        }
    }

    @Test
    fun independentApplicableDenyIsPreservedAtBoundaryPoint() {
        val boundary = 144_500_000L
        val deny = SimplexFixtures.rule(
            id = "TEST.BR.BOUNDARY.APPLICATION.DENY",
            dimension = RuleDimension.APPLICATION,
            effect = RuleEffect.DENY,
            intervals = listOf(FrequencyInterval(boundary, true, boundary, true)),
            applications = setOf(ApplicationPurpose.SIMPLEX_CONVERSATION),
            sourceRefs = listOf(SimplexContractFixtures.BR_SOURCE_ID),
            jurisdictionId = "BR",
        )
        val policy = (snapshot as TestPolicySnapshot).copy(rules = snapshot.rules + deny)
        val result = SimplexEngine.evaluate(
            SimplexContractFixtures.brRequest(boundary, operator = operator),
            policy,
        )
        assertEquals(CoverageStatus.UNKNOWN, result.coverage.status)
        assertTrue(ReasonCode.COVERAGE_BOUNDARY_UNRESOLVED in result.reasons)
        val application = result.findings.single { it.dimension == RuleDimension.APPLICATION }
        assertEquals(FindingStatus.DENY, application.status)
        assertEquals(ReasonCode.NORMATIVE_DENY_RULE, application.reasonCode)
        assertEquals(listOf("TEST.BR.BOUNDARY.APPLICATION.DENY"), application.ruleIds)
        assertEquals(listOf("TEST.BR.BOUNDARY.APPLICATION.DENY"), result.findings
            .filter { it.dimension == RuleDimension.APPLICATION }.flatMap { it.ruleIds })
        assertTrue(result.findings.filter { it.dimension == RuleDimension.ATTRIBUTION }
            .all { it.status == FindingStatus.UNKNOWN && it.reasonCode == ReasonCode.COVERAGE_BOUNDARY_UNRESOLVED })
        assertEquals(NormativeSummary.DENIED, result.normativeSummary)
        assertEquals(SuggestionEligibility.NOT_ELIGIBLE, result.eligibility)
    }

    @Test
    fun documentaryHf14200RemainsASeparateOutOfScopeComparison() {
        val hf = SimplexEngine.evaluate(
            SimplexContractFixtures.brRequest(14_200_000L, operator = operator),
            snapshot,
        )
        assertEquals(CoverageStatus.OUTSIDE_SCOPE, hf.coverage.status)
        assertEquals(NormativeSummary.OUTSIDE_SCOPE, hf.normativeSummary)
        assertEquals(SuggestionEligibility.OUTSIDE_SCOPE, hf.eligibility)
        assertTrue(ReasonCode.COVERAGE_OUTSIDE_SCOPE_FREQUENCY in hf.reasons)

        val vhf144200 = SimplexEngine.evaluate(
            SimplexContractFixtures.brRequest(144_200_000L, operator = operator),
            snapshot,
        )
        assertEquals(CoverageStatus.CURRENT_QUALIFIED, vhf144200.coverage.status)
        assertFalse(ReasonCode.COVERAGE_OUTSIDE_SCOPE_FREQUENCY in vhf144200.reasons)
    }

    @Test
    fun liveEvaluationOfDerivedTestFixtureStaysUnavailable() {
        val result = SimplexEngine.evaluate(
            SimplexContractFixtures.brRequest(
                144_500_010L,
                operator = operator,
                context = SimplexFixtures.evaluationContext(purpose = EvaluationPurpose.LIVE),
            ),
            snapshot,
        )
        assertEquals(CoverageStatus.PACKAGE_UNAVAILABLE, result.coverage.status)
        assertEquals(SuggestionEligibility.UNAVAILABLE, result.eligibility)
        assertTrue(ReasonCode.POLICY_UNAVAILABLE_TEST_ONLY in result.reasons)
        assertTrue(result.findings.none { it.status == FindingStatus.PASS })
    }
}
