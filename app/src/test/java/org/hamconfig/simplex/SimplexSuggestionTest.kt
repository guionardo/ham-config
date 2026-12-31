package org.hamconfig.simplex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SimplexSuggestionTest {
    private val snapshot = SimplexFixtures.snapshot()

    @Test
    fun nominalFixtureProducesExactFortyCentersAndSevenItemPages() {
        val expected = buildList {
            var frequency = 1100L
            while (frequency <= 1490L) {
                add(frequency)
                frequency += 10L
            }
        }
        assertEquals(40, expected.size)

        val pages = mutableListOf<CandidatePage>()
        val frequencies = mutableListOf<Long>()
        var cursor: SimplexSearchCursor? = null
        do {
            val page = SimplexEngine.suggest(
                SimplexFixtures.query(cursor = cursor, pageSize = 7, maxEvaluations = 100),
                snapshot,
            )
            pages += page
            frequencies += page.candidates.map { it.frequencyHz }
            page.candidates.forEach { candidate ->
                assertEquals(SuggestionEligibility.ELIGIBLE, candidate.evaluation.eligibility)
                assertEquals(snapshot.manifest.revision, candidate.evaluation.rulesetRevision)
                assertEquals(snapshot.manifest.payloadSha256, candidate.evaluation.payloadSha256)
                assertTrue(candidate.evaluation.findings.any {
                    it.dimension == RuleDimension.POWER && it.status == FindingStatus.NOT_EVALUATED
                })
                assertTrue(candidate.evaluation.limitations.contains(ReasonCode.POWER_NOT_EVALUATED))
                assertTrue(candidate.evaluation.limitations.contains(ReasonCode.OCCUPIED_SPECTRUM_NOT_EVALUATED))
            }
            cursor = page.nextCursor
            if (page.status == SearchStatus.COMPLETE) break
            assertNotNull(cursor)
        } while (pages.size < 10)

        assertEquals(expected, frequencies)
        assertEquals(frequencies.distinct().sorted(), frequencies)
        assertEquals(listOf(7, 7, 7, 7, 7, 5), pages.map { it.candidates.size })
        assertEquals(
            listOf(
                SearchStatus.CONTINUABLE,
                SearchStatus.CONTINUABLE,
                SearchStatus.CONTINUABLE,
                SearchStatus.CONTINUABLE,
                SearchStatus.CONTINUABLE,
                SearchStatus.COMPLETE,
            ),
            pages.map { it.status },
        )
        assertEquals(15, pages.last().examinedCount)
        assertEquals(15, pages.last().evaluationsUsed)
        assertNull(pages.last().nextCursor)
    }

    @Test
    fun emptyBudgetExhaustedPageIsPartialAndDistinctFromCompleteEmptySearch() {
        val query = SimplexFixtures.query(
            range = FrequencyInterval(1500, true, 1530, false),
            pageSize = 7,
            maxEvaluations = 2,
        )
        val first = SimplexEngine.suggest(query, snapshot)
        assertEquals(SearchStatus.PARTIAL, first.status)
        assertTrue(first.candidates.isEmpty())
        assertEquals(2, first.examinedCount)
        assertEquals(2, first.evaluationsUsed)
        assertEquals(1510L, first.nextCursor?.lastExaminedHz)
        assertTrue(ReasonCode.SEARCH_PARTIAL_BUDGET in first.reasons)
        assertTrue(ReasonCode.SEARCH_BUDGET_EXHAUSTED in first.reasons)

        val second = SimplexEngine.suggest(query.copy(cursor = first.nextCursor), snapshot)
        assertEquals(SearchStatus.COMPLETE, second.status)
        assertTrue(second.candidates.isEmpty())
        assertEquals(1, second.examinedCount)
        assertNull(second.nextCursor)
        assertTrue(ReasonCode.SEARCH_COMPLETE in second.reasons)
        assertTrue(ReasonCode.SEARCH_NO_ELIGIBLE_CANDIDATES in second.reasons)
        assertFalse(ReasonCode.SEARCH_PARTIAL_BUDGET in second.reasons)
    }

    @Test
    fun cursorTracksLastExaminedNotLastEligibleAndNeverSkipsEligiblePoints() {
        val allowLate = SimplexFixtures.rule(
            id = "R.APPS.ALLOW.LATE",
            dimension = RuleDimension.APPLICATION,
            effect = RuleEffect.ALLOW,
            intervals = listOf(FrequencyInterval(1520, true, 1540, false)),
        )
        val policy = snapshot.copy(
            rules = snapshot.rules.filterNot { it.id.contains("DENY") } + allowLate,
        )
        val query = SimplexFixtures.query(
            range = FrequencyInterval(1490, true, 1520, true),
            grid = SearchGrid(1000, 10),
            pageSize = 7,
            maxEvaluations = 2,
        )
        val first = SimplexEngine.suggest(query, policy)
        assertEquals(SearchStatus.CONTINUABLE, first.status)
        assertEquals(listOf(1490L), first.candidates.map { it.frequencyHz })
        assertEquals(1500L, first.nextCursor?.lastExaminedHz)
        assertEquals(2, first.evaluationsUsed)

        val second = SimplexEngine.suggest(query.copy(cursor = first.nextCursor), policy)
        assertEquals(SearchStatus.COMPLETE, second.status)
        assertEquals(listOf(1520L), second.candidates.map { it.frequencyHz })
        assertEquals(listOf(1490L, 1520L), first.candidates.map { it.frequencyHz } + second.candidates.map { it.frequencyHz })
        assertTrue(ReasonCode.SEARCH_BUDGET_EXHAUSTED in first.reasons)
    }

    @Test
    fun cursorIsInvalidatedByContextIntentionVersionOrTimeChange() {
        val query = SimplexFixtures.query(pageSize = 3, maxEvaluations = 10)
        val first = SimplexEngine.suggest(query, snapshot)
        assertEquals(SearchStatus.CONTINUABLE, first.status)
        val cursor = first.nextCursor!!
        assertEquals(64, cursor.bindingFingerprint.length)

        val changedContext = SimplexEngine.suggest(
            query.copy(
                cursor = cursor,
                operator = SimplexFixtures.defaultOperator(contextRevision = "ctx-2"),
            ),
            snapshot,
        )
        assertEquals(SearchStatus.INVALID_CURSOR, changedContext.status)
        assertTrue(ReasonCode.SEARCH_CURSOR_CONTEXT_CHANGED in changedContext.reasons)

        val changedIntention = SimplexEngine.suggest(
            query.copy(cursor = cursor, application = ApplicationPurpose.CALLING),
            snapshot,
        )
        assertEquals(SearchStatus.INVALID_CURSOR, changedIntention.status)

        val changedPolicy = snapshot.copy(
            manifest = snapshot.manifest.copy(revision = "2"),
        )
        val changedVersion = SimplexEngine.suggest(query.copy(cursor = cursor), changedPolicy)
        assertEquals(SearchStatus.INVALID_CURSOR, changedVersion.status)

        val changedTime = SimplexEngine.suggest(
            query.copy(
                cursor = cursor,
                context = SimplexFixtures.evaluationContext(
                    date = LocalDate.parse("2026-12-16"),
                ),
            ),
            snapshot,
        )
        assertEquals(SearchStatus.INVALID_CURSOR, changedTime.status)

        val changedLimits = SimplexEngine.suggest(query.copy(cursor = cursor, pageSize = 4), snapshot)
        assertEquals(SearchStatus.INVALID_CURSOR, changedLimits.status)

        val forged = cursor.copy(lastExaminedHz = 1105)
        val forgedResult = SimplexEngine.suggest(query.copy(cursor = forged), snapshot)
        assertEquals(SearchStatus.INVALID_CURSOR, forgedResult.status)
        assertTrue(ReasonCode.SEARCH_CURSOR_INVALID in forgedResult.reasons)
    }

    @Test
    fun suggestPreflightsPolicyTrustContextScopeAndLimits() {
        val live = SimplexEngine.suggest(
            SimplexFixtures.query(
                context = SimplexFixtures.evaluationContext(purpose = EvaluationPurpose.LIVE),
            ),
            snapshot,
        )
        assertEquals(SearchStatus.UNAVAILABLE, live.status)
        assertTrue(ReasonCode.SEARCH_POLICY_UNAVAILABLE in live.reasons)

        val replay = SimplexEngine.suggest(
            SimplexFixtures.query(
                context = SimplexFixtures.evaluationContext(purpose = EvaluationPurpose.REPLAY),
            ),
            snapshot,
        )
        assertEquals(SearchStatus.UNAVAILABLE, replay.status)

        val missingProfile = SimplexEngine.suggest(
            SimplexFixtures.query(operator = null),
            snapshot,
        )
        assertEquals(SearchStatus.UNAVAILABLE, missingProfile.status)
        assertTrue(ReasonCode.SEARCH_CREDENTIAL_OR_CONTEXT_INSUFFICIENT in missingProfile.reasons)

        val inferredProfile = SimplexEngine.suggest(
            SimplexFixtures.query(
                operator = SimplexFixtures.defaultOperator(
                    evidenceKind = EvidenceKind.INFERRED,
                    status = CredentialStatus.DECLARED_VALID,
                ),
            ),
            snapshot,
        )
        assertEquals(SearchStatus.UNAVAILABLE, inferredProfile.status)

        val visitor = SimplexEngine.suggest(
            SimplexFixtures.query(
                operator = SimplexFixtures.defaultOperator(presence = OperatingPresence.VISITOR),
            ),
            snapshot,
        )
        assertEquals(SearchStatus.OUTSIDE_SCOPE, visitor.status)
        assertTrue(ReasonCode.SEARCH_OUTSIDE_SCOPE in visitor.reasons)

        val hf = SimplexEngine.suggest(
            SimplexFixtures.query(
                range = FrequencyInterval(14_200_000, true, 14_201_000, false),
                grid = SearchGrid(14_200_000, 10),
            ),
            snapshot,
        )
        assertEquals(SearchStatus.OUTSIDE_SCOPE, hf.status)
        assertTrue(ReasonCode.COVERAGE_OUTSIDE_SCOPE_FREQUENCY in hf.reasons)

        val invalidLimit = SimplexEngine.suggest(SimplexFixtures.query(pageSize = 0), snapshot)
        assertEquals(SearchStatus.INVALID_QUERY, invalidLimit.status)
        assertTrue(ReasonCode.SEARCH_LIMIT_INVALID in invalidLimit.reasons)

        val excessiveBudget = SimplexEngine.suggest(
            SimplexFixtures.query(maxEvaluations = SimplexEngine.MAX_EVALUATIONS_PER_PAGE + 1),
            snapshot,
        )
        assertEquals(SearchStatus.INVALID_QUERY, excessiveBudget.status)
        assertTrue(ReasonCode.SEARCH_LIMIT_INVALID in excessiveBudget.reasons)

        val invalidRange = SimplexEngine.suggest(
            SimplexFixtures.query(range = FrequencyInterval(1600, true, 1100, true)),
            snapshot,
        )
        assertEquals(SearchStatus.INVALID_QUERY, invalidRange.status)
        assertTrue(ReasonCode.SEARCH_RANGE_INVALID in invalidRange.reasons)

        val unsupportedGrid = SimplexEngine.suggest(
            SimplexFixtures.query(grid = SearchGrid(1000, 15)),
            snapshot,
        )
        assertEquals(SearchStatus.INVALID_QUERY, unsupportedGrid.status)
        assertTrue(ReasonCode.SEARCH_GRID_STEP_UNSUPPORTED in unsupportedGrid.reasons)

        val unqualified = snapshot.copy(
            manifest = snapshot.manifest.copy(qualificationStatus = PolicyQualificationStatus.UNQUALIFIED),
        )
        val unqualifiedPage = SimplexEngine.suggest(SimplexFixtures.query(), unqualified)
        assertEquals(SearchStatus.UNAVAILABLE, unqualifiedPage.status)
        assertTrue(ReasonCode.POLICY_NOT_QUALIFIED in unqualifiedPage.reasons)

        val negativeRange = SimplexEngine.suggest(
            SimplexFixtures.query(range = FrequencyInterval(-5, true, 100, true)),
            snapshot,
        )
        assertEquals(SearchStatus.INVALID_QUERY, negativeRange.status)
        assertTrue(ReasonCode.SEARCH_RANGE_INVALID in negativeRange.reasons)
    }

    @Test
    fun extremeRasterStepIsBoundedByEvaluationBudget() {
        val enormousRaster = SimplexFixtures.rule(
            id = "R.RASTER.ENORMOUS",
            dimension = RuleDimension.RASTER,
            effect = RuleEffect.REQUIRE,
            intervals = listOf(FrequencyInterval(1000, true, 1600, false)),
            nominalRaster = NominalRaster(0, Long.MAX_VALUE),
        )
        val policy = snapshot.copy(
            rules = snapshot.rules + enormousRaster,
            coverage = snapshot.coverage.map {
                it.copy(dimensions = it.dimensions + RuleDimension.RASTER)
            },
        )
        val adapter = SyntheticConfigurationAdapter(
            supportedGridSteps = setOf(10L, Long.MAX_VALUE),
        )
        val page = SimplexEngine.suggest(
            SimplexFixtures.query(adapter = adapter, maxEvaluations = 10),
            policy,
        )
        assertEquals(SearchStatus.PARTIAL, page.status)
        assertTrue(page.candidates.isEmpty())
        assertEquals(10, page.evaluationsUsed)
        assertEquals(10, page.examinedCount)
        assertTrue(ReasonCode.SEARCH_PARTIAL_BUDGET in page.reasons)
        assertTrue(ReasonCode.SEARCH_RANGE_OVERFLOW !in page.reasons)

        val second = SimplexEngine.suggest(
            SimplexFixtures.query(
                adapter = adapter,
                maxEvaluations = 10,
                cursor = page.nextCursor,
            ),
            policy,
        )
        assertEquals(SearchStatus.PARTIAL, second.status)
        assertEquals(10, second.evaluationsUsed)
        assertTrue(second.nextCursor!!.lastExaminedHz > page.nextCursor!!.lastExaminedHz)
    }

    @Test
    fun gridRasterFilteringUsesSharedEvaluator() {
        val raster = SimplexFixtures.rule(
            id = "R.RASTER",
            dimension = RuleDimension.RASTER,
            effect = RuleEffect.REQUIRE,
            intervals = listOf(FrequencyInterval(1000, true, 1600, false)),
            nominalRaster = NominalRaster(1100, 20),
        )
        val rasterCoverage = snapshot.coverage.map { coverage ->
            coverage.copy(dimensions = coverage.dimensions + RuleDimension.RASTER)
        }
        val rasterPolicy = snapshot.copy(
            rules = snapshot.rules + raster,
            coverage = rasterCoverage,
        )

        val page = SimplexEngine.suggest(
            SimplexFixtures.query(
                range = FrequencyInterval(1100, true, 1500, false),
                grid = SearchGrid(1000, 10),
                pageSize = 100,
                maxEvaluations = 100,
            ),
            rasterPolicy,
        )
        assertEquals(SearchStatus.COMPLETE, page.status)
        val expected = buildList {
            var frequency = 1100L
            while (frequency < 1500L) {
                add(frequency)
                frequency += 20L
            }
        }
        assertEquals(expected, page.candidates.map { it.frequencyHz })
        assertEquals(20, page.candidates.size)
        assertEquals(40, page.evaluationsUsed)
        assertTrue(page.candidates.all { candidate ->
            candidate.evaluation.findings.any {
                it.dimension == RuleDimension.RASTER &&
                    it.status == FindingStatus.PASS &&
                    it.reasonCode == ReasonCode.NORMATIVE_RASTER_SATISFIED
            }
        })

        val offRaster = SimplexEngine.evaluate(
            SimplexFixtures.request(1110),
            rasterPolicy,
        )
        val rasterFinding = offRaster.findings.single { it.dimension == RuleDimension.RASTER }
        assertEquals(FindingStatus.DENY, rasterFinding.status)
        assertEquals(ReasonCode.NORMATIVE_RASTER_NOT_SATISFIED, rasterFinding.reasonCode)
        assertEquals(SuggestionEligibility.NOT_ELIGIBLE, offRaster.eligibility)

        val incompatible = SimplexEngine.suggest(
            SimplexFixtures.query(
                range = FrequencyInterval(1100, true, 1200, false),
                grid = SearchGrid(1005, 10),
                pageSize = 7,
                maxEvaluations = 100,
            ),
            rasterPolicy,
        )
        assertEquals(SearchStatus.COMPLETE, incompatible.status)
        assertTrue(incompatible.candidates.isEmpty())
        assertTrue(ReasonCode.SEARCH_INCOMPATIBLE_GRIDS !in incompatible.reasons)
        assertEquals(10, incompatible.evaluationsUsed)
        assertEquals(10, incompatible.examinedCount)
    }

    @Test
    fun conflictingNormativeRastersYieldNoCandidatesViaSharedEvaluator() {
        val firstRaster = SimplexFixtures.rule(
            id = "R.RASTER.1",
            dimension = RuleDimension.RASTER,
            effect = RuleEffect.REQUIRE,
            intervals = listOf(FrequencyInterval(1000, true, 1600, false)),
            nominalRaster = NominalRaster(1100, 20),
        )
        val secondRaster = SimplexFixtures.rule(
            id = "R.RASTER.2",
            dimension = RuleDimension.RASTER,
            effect = RuleEffect.REQUIRE,
            intervals = listOf(FrequencyInterval(1000, true, 1600, false)),
            nominalRaster = NominalRaster(1110, 20),
        )
        val policy = snapshot.copy(
            rules = snapshot.rules + firstRaster + secondRaster,
            coverage = snapshot.coverage.map {
                it.copy(dimensions = it.dimensions + RuleDimension.RASTER)
            },
        )
        val page = SimplexEngine.suggest(
            SimplexFixtures.query(
                range = FrequencyInterval(1100, true, 1140, false),
                pageSize = 100,
                maxEvaluations = 100,
            ),
            policy,
        )
        assertEquals(SearchStatus.COMPLETE, page.status)
        assertTrue(page.candidates.isEmpty())
        assertEquals(4, page.evaluationsUsed)
        assertTrue(ReasonCode.NORMATIVE_RASTER_CONFLICT !in page.reasons)

        val point = SimplexEngine.evaluate(SimplexFixtures.request(1120), policy)
        val conflict = point.findings.single { it.dimension == RuleDimension.RASTER }
        assertEquals(FindingStatus.CONFLICT, conflict.status)
        assertEquals(ReasonCode.NORMATIVE_RASTER_CONFLICT, conflict.reasonCode)
        assertEquals(SuggestionEligibility.NEEDS_INFORMATION, point.eligibility)
    }

    @Test
    fun suggestMatchesPointEvaluationAcrossRasterReplacementAndScopedExceptionEndpoints() {
        fun check(policy: PolicySnapshot, range: FrequencyInterval, expected: List<Long>) {
            val points = buildList {
                var frequency = range.lowHz
                while (frequency <= range.highHz) {
                    add(frequency)
                    frequency += 10L
                }
            }
            val pointEligible = points.filter { frequency ->
                SimplexEngine.evaluate(SimplexFixtures.request(frequency), policy)
                    .eligibility == SuggestionEligibility.ELIGIBLE
            }
            val page = SimplexEngine.suggest(
                SimplexFixtures.query(
                    range = range,
                    grid = SearchGrid(1000, 10),
                    pageSize = 100,
                    maxEvaluations = 100,
                ),
                policy,
            )
            assertEquals(SearchStatus.COMPLETE, page.status)
            assertEquals(expected, pointEligible)
            assertEquals(pointEligible, page.candidates.map { it.frequencyHz })
            assertEquals(points.size, page.evaluationsUsed)
        }

        val rasterCoverage = snapshot.coverage.map {
            it.copy(dimensions = it.dimensions + RuleDimension.RASTER)
        }
        val oldRaster = SimplexFixtures.rule(
            id = "R.RASTER.OLD",
            dimension = RuleDimension.RASTER,
            effect = RuleEffect.REQUIRE,
            intervals = listOf(FrequencyInterval(1000, true, 1600, false)),
            nominalRaster = NominalRaster(1100, 20),
        )
        val replacementRaster = SimplexFixtures.rule(
            id = "R.RASTER.NEW",
            dimension = RuleDimension.RASTER,
            effect = RuleEffect.REQUIRE,
            intervals = listOf(FrequencyInterval(1000, true, 1600, false)),
            nominalRaster = NominalRaster(1110, 20),
            relations = listOf(RuleRelation(RuleRelationType.REPLACES, "R.RASTER.OLD")),
        )
        val replacementPolicy = snapshot.copy(
            rules = snapshot.rules + oldRaster + replacementRaster,
            coverage = rasterCoverage,
        )
        check(
            replacementPolicy,
            FrequencyInterval(1100, true, 1130, true),
            listOf(1110L, 1130L),
        )

        val baseRaster = SimplexFixtures.rule(
            id = "R.RASTER.BASE",
            dimension = RuleDimension.RASTER,
            effect = RuleEffect.REQUIRE,
            intervals = listOf(FrequencyInterval(1000, true, 1600, false)),
            nominalRaster = NominalRaster(1100, 20),
        )
        val exceptionRaster = SimplexFixtures.rule(
            id = "R.RASTER.EXCEPTION",
            dimension = RuleDimension.RASTER,
            effect = RuleEffect.REQUIRE,
            intervals = listOf(FrequencyInterval(1130, true, 1160, false)),
            nominalRaster = NominalRaster(1110, 20),
            relations = listOf(RuleRelation(RuleRelationType.EXCEPTION_TO, "R.RASTER.BASE")),
        )
        val exceptionPolicy = snapshot.copy(
            rules = snapshot.rules + baseRaster + exceptionRaster,
            coverage = rasterCoverage,
        )
        check(
            exceptionPolicy,
            FrequencyInterval(1100, true, 1150, true),
            listOf(1100L, 1120L, 1130L, 1150L),
        )
    }

    @Test
    fun rangeBoundaryAtSingleInclusivePointIsHandledExactly() {
        val single = SimplexEngine.suggest(
            SimplexFixtures.query(
                range = FrequencyInterval(1100, true, 1100, true),
                grid = SearchGrid(1000, 10),
                pageSize = 7,
                maxEvaluations = 10,
            ),
            snapshot,
        )
        assertEquals(SearchStatus.COMPLETE, single.status)
        assertEquals(listOf(1100L), single.candidates.map { it.frequencyHz })

        val excluded = SimplexEngine.suggest(
            SimplexFixtures.query(
                range = FrequencyInterval(1100, true, 1100, false),
                grid = SearchGrid(1000, 10),
                pageSize = 7,
                maxEvaluations = 10,
            ),
            snapshot,
        )
        assertEquals(SearchStatus.INVALID_QUERY, excluded.status)
        assertTrue(ReasonCode.SEARCH_RANGE_INVALID in excluded.reasons)
    }
}
