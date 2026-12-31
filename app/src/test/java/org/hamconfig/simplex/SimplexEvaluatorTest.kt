package org.hamconfig.simplex

import org.hamconfig.config.ChannelMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SimplexEvaluatorTest {
    private val snapshot = SimplexFixtures.snapshot()

    @Test
    fun positiveNominalResultDisclosesScopeAndLimitations() {
        val result = evaluate(1200)
        assertEquals(CoverageStatus.CURRENT_QUALIFIED, result.coverage.status)
        assertEquals(NormativeSummary.ALLOWED, result.normativeSummary)
        assertEquals(SuggestionEligibility.ELIGIBLE, result.eligibility)
        assertEquals(OccupancyState.UNKNOWN, result.occupancy)
        assertEquals(CredentialConfidence.DECLARED, result.credentialContext.confidence)
        assertEquals(ConfigurationStatus.SUPPORTED, result.configuration.status)
        assertTrue(ReasonCode.ELIGIBLE_UNDER_DECLARED_INFORMATION in result.reasons)
        assertTrue(ReasonCode.OCCUPANCY_UNKNOWN in result.limitations)
        assertTrue(ReasonCode.POWER_NOT_EVALUATED in result.limitations)
        assertTrue(ReasonCode.OCCUPIED_SPECTRUM_NOT_EVALUATED in result.limitations)
        assertTrue(ReasonCode.LIMITATION_NOT_TX_AUTHORIZATION in result.limitations)
        assertTrue(ReasonCode.LIMITATION_NOT_FULL_CONFORMITY in result.limitations)
        assertEquals(2, result.notEvaluated.size)
        assertEquals(RuleDimension.POWER, result.notEvaluated[0].dimension)
        assertEquals(ReasonCode.POWER_NOT_EVALUATED, result.notEvaluated[0].reasonCode)
        assertEquals(RuleDimension.OCCUPIED_SPECTRUM, result.notEvaluated[1].dimension)
        assertEquals(ReasonCode.OCCUPIED_SPECTRUM_NOT_EVALUATED, result.notEvaluated[1].reasonCode)

        val powerFinding = result.findings.single { it.dimension == RuleDimension.POWER }
        assertEquals(FindingStatus.NOT_EVALUATED, powerFinding.status)
        assertEquals(listOf("R.POWER.REQUIRE"), powerFinding.ruleIds)
        val spectrumFinding = result.findings.single { it.dimension == RuleDimension.OCCUPIED_SPECTRUM }
        assertEquals(FindingStatus.NOT_EVALUATED, spectrumFinding.status)
        assertEquals(listOf("R.SPECTRUM.REQUIRE"), spectrumFinding.ruleIds)
        assertTrue(result.findings.none {
            (it.dimension == RuleDimension.POWER || it.dimension == RuleDimension.OCCUPIED_SPECTRUM) &&
                (it.status == FindingStatus.PASS || it.status == FindingStatus.NOT_APPLICABLE)
        })
        val nominalFindings = result.findings.filter {
            it.dimension in setOf(
                RuleDimension.ATTRIBUTION,
                RuleDimension.PRIVILEGE,
                RuleDimension.EMISSION,
                RuleDimension.APPLICATION,
                RuleDimension.CONDITIONS,
            )
        }
        assertEquals(5, nominalFindings.size)
        assertTrue(nominalFindings.all { it.status == FindingStatus.PASS })
        assertTrue(
            result.findings.first { it.dimension == RuleDimension.ATTRIBUTION }
                .evidenceRevisions.contains("TEST.SRC.NOMINAL@v1"),
        )
        assertEquals(
            result.findings.sortedWith(
                compareBy({ it.dimension.ordinal }, { it.status.ordinal }, { it.reasonCode.ordinal }),
            ),
            result.findings,
        )
    }

    @Test
    fun physicalOccupancyIsAlwaysUnknownAndNeverUsedForRanking() {
        val result = evaluate(1200)
        assertEquals(OccupancyState.UNKNOWN, result.occupancy)
        assertTrue(ReasonCode.OCCUPANCY_UNKNOWN in result.limitations)
        assertTrue(result.findings.none { it.reasonCode == ReasonCode.OCCUPANCY_UNKNOWN })
    }

    @Test
    fun nominalBoundariesUseExactIntegerHzInclusiveExclusiveSemantics() {
        assertEquals(SuggestionEligibility.NEEDS_INFORMATION, evaluate(1099).eligibility)
        assertEquals(NormativeSummary.UNKNOWN, evaluate(1099).normativeSummary)

        for (allowed in listOf(1100L, 1299L, 1300L, 1301L, 1490L, 1499L)) {
            val result = evaluate(allowed)
            assertEquals("expected eligible at $allowed", SuggestionEligibility.ELIGIBLE, result.eligibility)
            assertEquals(NormativeSummary.ALLOWED, result.normativeSummary)
            assertTrue(result.findings.none { it.status == FindingStatus.DENY })
        }

        for (denied in listOf(1500L, 1509L, 1510L, 1550L, 1599L)) {
            val result = evaluate(denied)
            assertEquals("expected denied at $denied", NormativeSummary.DENIED, result.normativeSummary)
            assertEquals(SuggestionEligibility.NOT_ELIGIBLE, result.eligibility)
            val application = result.findings.single { it.dimension == RuleDimension.APPLICATION }
            assertEquals(FindingStatus.DENY, application.status)
            assertEquals(ReasonCode.NORMATIVE_DENY_RULE, application.reasonCode)
        }

        val partialStart = evaluate(1600)
        assertEquals(CoverageStatus.CURRENT_PARTIAL, partialStart.coverage.status)
        assertEquals(NormativeSummary.UNKNOWN, partialStart.normativeSummary)
        assertEquals(SuggestionEligibility.NEEDS_INFORMATION, partialStart.eligibility)

        val partialMiddle = evaluate(1700)
        assertEquals(CoverageStatus.CURRENT_PARTIAL, partialMiddle.coverage.status)
        assertEquals(NormativeSummary.UNKNOWN, partialMiddle.normativeSummary)
        assertTrue(partialMiddle.findings.none { it.status == FindingStatus.DENY })
        assertEquals(SuggestionEligibility.NEEDS_INFORMATION, partialMiddle.eligibility)

        val outside = evaluate(2000)
        assertEquals(CoverageStatus.OUTSIDE_SCOPE, outside.coverage.status)
        assertTrue(ReasonCode.COVERAGE_OUTSIDE_SCOPE_FREQUENCY in outside.reasons)
        assertEquals(NormativeSummary.OUTSIDE_SCOPE, outside.normativeSummary)
        assertEquals(SuggestionEligibility.OUTSIDE_SCOPE, outside.eligibility)
    }

    @Test
    fun satelliteSegmentPassesPrivilegeButDeniesOrdinaryApplication() {
        val result = evaluate(1550)
        val privilege = result.findings.single { it.dimension == RuleDimension.PRIVILEGE }
        val emission = result.findings.single { it.dimension == RuleDimension.EMISSION }
        val application = result.findings.single { it.dimension == RuleDimension.APPLICATION }
        assertEquals(FindingStatus.PASS, privilege.status)
        assertEquals(FindingStatus.PASS, emission.status)
        assertEquals(FindingStatus.DENY, application.status)
        assertEquals(listOf("R.APPS.DENY.SATELLITE"), application.ruleIds)
        assertEquals(SuggestionEligibility.NOT_ELIGIBLE, result.eligibility)
    }

    @Test
    fun independentDenyPreservesOtherUnknownDiagnostics() {
        val operator = SimplexFixtures.defaultOperator(qualification = "Q2")
        val result = evaluate(1550, operator = operator)
        assertEquals(NormativeSummary.DENIED, result.normativeSummary)
        assertEquals(SuggestionEligibility.NOT_ELIGIBLE, result.eligibility)
        assertTrue(result.findings.any {
            it.dimension == RuleDimension.PRIVILEGE && it.status == FindingStatus.UNKNOWN
        })
        assertTrue(result.findings.any {
            it.dimension == RuleDimension.APPLICATION && it.status == FindingStatus.DENY
        })
    }

    @Test
    fun missingProfileAndUnknownCoverageNeverYieldPositiveSuggestion() {
        val missing = evaluate(1200, operator = null)
        assertEquals(CoverageStatus.UNKNOWN, missing.coverage.status)
        assertTrue(ReasonCode.CONTEXT_MISSING in missing.reasons)
        assertEquals(SuggestionEligibility.NEEDS_INFORMATION, missing.eligibility)
        assertTrue(missing.findings.none { it.status == FindingStatus.PASS })

        val baseCoverage = snapshot.coverage.map { coverage ->
            coverage.copy(subareaId = "SUB.1")
        }
        val subareaPolicy = snapshot.copy(coverage = baseCoverage)
        val unknownSubarea = SimplexEngine.evaluate(
            SimplexFixtures.request(1200, operator = SimplexFixtures.defaultOperator()),
            subareaPolicy,
        )
        assertEquals(CoverageStatus.UNKNOWN, unknownSubarea.coverage.status)
        assertTrue(ReasonCode.COVERAGE_OUTSIDE_SCOPE_SUBAREA in unknownSubarea.reasons)
        assertEquals(SuggestionEligibility.NEEDS_INFORMATION, unknownSubarea.eligibility)
        assertTrue(unknownSubarea.findings.none { it.status == FindingStatus.PASS })
    }

    @Test
    fun credentialsAndContextAreTriStateAndNeverInferredAsVerified() {
        val inferred = evaluate(
            1200,
            operator = SimplexFixtures.defaultOperator(
                evidenceKind = EvidenceKind.INFERRED,
                status = CredentialStatus.DECLARED_VALID,
            ),
        )
        assertEquals(CredentialConfidence.INFERRED, inferred.credentialContext.confidence)
        assertFalse(inferred.credentialContext.credentialSufficient)
        assertEquals(SuggestionEligibility.NEEDS_INFORMATION, inferred.eligibility)
        assertTrue(inferred.findings.any { it.reasonCode == ReasonCode.NORMATIVE_QUALIFICATION_UNKNOWN })
        assertTrue(inferred.findings.none { it.status == FindingStatus.PASS && it.dimension == RuleDimension.PRIVILEGE })

        val expiredStatus = evaluate(
            1200,
            operator = SimplexFixtures.defaultOperator(status = CredentialStatus.EXPIRED),
        )
        assertEquals(CredentialConfidence.EXPIRED, expiredStatus.credentialContext.confidence)
        assertEquals(SuggestionEligibility.NOT_ELIGIBLE, expiredStatus.eligibility)

        val expiredDate = evaluate(
            1200,
            operator = SimplexFixtures.defaultOperator(
                validity = ValidityKnowledge.Until(LocalDate.parse("2026-01-01")),
            ),
        )
        assertEquals(CredentialConfidence.EXPIRED, expiredDate.credentialContext.confidence)
        assertEquals(SuggestionEligibility.NOT_ELIGIBLE, expiredDate.eligibility)

        val unknownValidity = evaluate(
            1200,
            operator = SimplexFixtures.defaultOperator(validity = ValidityKnowledge.Unknown),
        )
        assertEquals(CredentialConfidence.UNKNOWN, unknownValidity.credentialContext.confidence)
        assertEquals(SuggestionEligibility.NEEDS_INFORMATION, unknownValidity.eligibility)

        val invalid = evaluate(
            1200,
            operator = SimplexFixtures.defaultOperator(status = CredentialStatus.INVALID),
        )
        assertEquals(CredentialConfidence.INVALID, invalid.credentialContext.confidence)
        assertEquals(SuggestionEligibility.NOT_ELIGIBLE, invalid.eligibility)

        val validDeclaration = QualificationDeclaration(
            issuerJurisdictionId = "TEST.X",
            qualificationId = "Q1",
            evidenceKind = EvidenceKind.DECLARED,
            status = CredentialStatus.DECLARED_VALID,
            validity = ValidityKnowledge.Indeterminate,
        )
        val invalidDeclaration = validDeclaration.copy(status = CredentialStatus.INVALID)
        val conflicting = SimplexFixtures.defaultOperator().copy(
            qualifications = listOf(validDeclaration, invalidDeclaration),
        )
        val conflictResult = evaluate(1200, operator = conflicting)
        assertEquals(CredentialConfidence.UNKNOWN, conflictResult.credentialContext.confidence)
        assertFalse(conflictResult.credentialContext.credentialSufficient)
        assertTrue(ReasonCode.CREDENTIAL_DECLARATION_CONFLICT in conflictResult.reasons)
        assertTrue(conflictResult.eligibility != SuggestionEligibility.ELIGIBLE)
        assertTrue(conflictResult.findings.none {
            it.dimension == RuleDimension.PRIVILEGE && it.status == FindingStatus.PASS
        })
        val conflictingExpired = SimplexFixtures.defaultOperator().copy(
            qualifications = listOf(
                validDeclaration,
                validDeclaration.copy(status = CredentialStatus.EXPIRED),
            ),
        )
        val conflictExpiredResult = evaluate(1200, operator = conflictingExpired)
        assertEquals(CredentialConfidence.UNKNOWN, conflictExpiredResult.credentialContext.confidence)
        assertTrue(ReasonCode.CREDENTIAL_DECLARATION_CONFLICT in conflictExpiredResult.reasons)
        assertTrue(conflictExpiredResult.eligibility != SuggestionEligibility.ELIGIBLE)
        val conflictingSuggest = SimplexEngine.suggest(
            SimplexFixtures.query(operator = conflicting),
            snapshot,
        )
        assertEquals(SearchStatus.UNAVAILABLE, conflictingSuggest.status)
        assertTrue(conflictingSuggest.candidates.isEmpty())
        assertTrue(ReasonCode.CREDENTIAL_DECLARATION_CONFLICT in conflictingSuggest.reasons)
        assertTrue(ReasonCode.SEARCH_CREDENTIAL_OR_CONTEXT_INSUFFICIENT in conflictingSuggest.reasons)

        val stationUnknown = evaluate(
            1200,
            operator = SimplexFixtures.defaultOperator(
                stationAuthorization = StationAuthorizationStatus.UNKNOWN,
            ),
        )
        assertEquals(SuggestionEligibility.NEEDS_INFORMATION, stationUnknown.eligibility)
        assertTrue(ReasonCode.CONTEXT_STATION_AUTHORIZATION_UNKNOWN in stationUnknown.reasons)

        val stationNotCurrent = evaluate(
            1200,
            operator = SimplexFixtures.defaultOperator(
                stationAuthorization = StationAuthorizationStatus.DECLARED_NOT_CURRENT,
            ),
        )
        assertEquals(SuggestionEligibility.NOT_ELIGIBLE, stationNotCurrent.eligibility)
        assertTrue(ReasonCode.CONTEXT_STATION_AUTHORIZATION_NOT_CURRENT in stationNotCurrent.reasons)

        val presenceUnknown = evaluate(
            1200,
            operator = SimplexFixtures.defaultOperator(presence = OperatingPresence.UNKNOWN),
        )
        assertEquals(SuggestionEligibility.NEEDS_INFORMATION, presenceUnknown.eligibility)
        assertTrue(ReasonCode.CONTEXT_PRESENCE_UNKNOWN in presenceUnknown.reasons)

        val visitor = evaluate(
            1200,
            operator = SimplexFixtures.defaultOperator(presence = OperatingPresence.VISITOR),
        )
        assertEquals(CoverageStatus.OUTSIDE_SCOPE, visitor.coverage.status)
        assertEquals(SuggestionEligibility.OUTSIDE_SCOPE, visitor.eligibility)
        assertTrue(ReasonCode.COVERAGE_OUTSIDE_SCOPE_TERRITORY in visitor.reasons)
    }

    @Test
    fun homonymousForeignQualificationDoesNotSatisfyNamespacedRequirement() {
        val operator = SimplexFixtures.defaultOperator().copy(
            qualifications = listOf(
                QualificationDeclaration(
                    issuerJurisdictionId = "TEST.Y",
                    qualificationId = "Q1",
                    evidenceKind = EvidenceKind.DECLARED,
                    status = CredentialStatus.DECLARED_VALID,
                    validity = ValidityKnowledge.Indeterminate,
                ),
            ),
        )
        val result = evaluate(1200, operator = operator)
        assertEquals(SuggestionEligibility.NEEDS_INFORMATION, result.eligibility)
        val privilege = result.findings.single { it.dimension == RuleDimension.PRIVILEGE }
        assertEquals(FindingStatus.UNKNOWN, privilege.status)
        assertTrue(result.findings.none { it.dimension == RuleDimension.PRIVILEGE && it.status == FindingStatus.PASS })
    }

    @Test
    fun visitingOperatorDoesNotInheritDomesticTerritory() {
        val visitor = SimplexFixtures.defaultOperator(issuer = "TEST.Y", operating = "TEST.X")
            .copy(presence = OperatingPresence.VISITOR)
        val result = evaluate(1200, operator = visitor)
        assertEquals(CoverageStatus.OUTSIDE_SCOPE, result.coverage.status)
        assertTrue(ReasonCode.COVERAGE_OUTSIDE_SCOPE_TERRITORY in result.reasons)
        assertEquals(SuggestionEligibility.OUTSIDE_SCOPE, result.eligibility)
    }

    @Test
    fun multiJurisdictionSyntheticRulesStayNamespacedWithoutProductionData() {
        val secondCoverage = CoverageDeclaration(
            id = "COV.Y",
            jurisdictionId = "TEST.Y",
            subareaId = null,
            frequencyIntervalsHz = listOf(FrequencyInterval(2000, true, 2500, false)),
            modes = setOf(EmissionClass.ANALOG_FM),
            applications = setOf(ApplicationPurpose.SIMPLEX_CONVERSATION),
            qualificationSelector = QualificationSelector(QualificationSelectorKind.ANY, emptyList()),
            territorialCondition = TerritorialCondition.DOMESTIC,
            dimensions = setOf(
                RuleDimension.ATTRIBUTION,
                RuleDimension.PRIVILEGE,
                RuleDimension.EMISSION,
                RuleDimension.APPLICATION,
                RuleDimension.CONDITIONS,
            ),
            completeness = CoverageCompleteness.EXHAUSTIVE,
            absenceSemantics = AbsenceSemantics.UNKNOWN,
            sourceRefs = listOf("TEST.SRC.NOMINAL"),
        )
        val rules = snapshot.rules
            .filter {
                it.dimension !in setOf(RuleDimension.POWER, RuleDimension.OCCUPIED_SPECTRUM) &&
                    it.id !in setOf("R.APPS.DENY.GUARD", "R.APPS.DENY.SATELLITE")
            }
            .map { rule ->
                rule.copy(
                    id = "Y.${rule.id}",
                    scope = rule.scope.copy(
                        jurisdictionId = "TEST.Y",
                        frequencyIntervalsHz = listOf(FrequencyInterval(2000, true, 2500, false)),
                        qualificationRequirement = if (
                            rule.scope.qualificationRequirement is QualificationRequirement.AnyOf
                        ) {
                            QualificationRequirement.AnyOf(
                                listOf(QualificationRef("TEST.Y", "Y1")),
                            )
                        } else {
                            rule.scope.qualificationRequirement
                        },
                    ),
                )
            }
        val multi = snapshot.copy(
            manifest = snapshot.manifest.copy(jurisdictionIds = listOf("TEST.X", "TEST.Y")),
            coverage = listOf(secondCoverage),
            rules = rules,
        )
        val operator = SimplexFixtures.defaultOperator(
            issuer = "TEST.Y",
            operating = "TEST.Y",
            qualification = "Y1",
        )
        val result = SimplexEngine.evaluate(
            SimplexFixtures.request(2200, operator = operator),
            multi,
        )
        assertEquals(NormativeSummary.ALLOWED, result.normativeSummary)
        assertEquals(SuggestionEligibility.ELIGIBLE, result.eligibility)

        val wrongJurisdiction = SimplexFixtures.defaultOperator(
            issuer = "TEST.Y",
            operating = "TEST.Y",
            qualification = "Q1",
        )
        val denied = SimplexEngine.evaluate(
            SimplexFixtures.request(2200, operator = wrongJurisdiction),
            multi,
        )
        assertEquals(NormativeSummary.UNKNOWN, denied.normativeSummary)
        assertEquals(SuggestionEligibility.NEEDS_INFORMATION, denied.eligibility)
        assertTrue(denied.findings.none { it.status == FindingStatus.PASS && it.dimension == RuleDimension.PRIVILEGE })
    }

    @Test
    fun qualificationAnyOfAllOfCompositionIsTriState() {
        fun privilegeRule(requirement: QualificationRequirement) = SimplexFixtures.rule(
            id = "R.PRIV.CUSTOM",
            dimension = RuleDimension.PRIVILEGE,
            effect = RuleEffect.ALLOW,
            intervals = listOf(FrequencyInterval(1000, true, 1600, false)),
            qualificationRequirement = requirement,
        )
        val baseRules = snapshot.rules.filterNot { it.id == "R.PRIV.ALLOW.Q1" }
        val q1 = QualificationDeclaration(
            "TEST.X", "Q1", EvidenceKind.DECLARED, CredentialStatus.DECLARED_VALID,
            ValidityKnowledge.Indeterminate,
        )
        val q2Declared = QualificationDeclaration(
            "TEST.X", "Q2", EvidenceKind.DECLARED, CredentialStatus.DECLARED_VALID,
            ValidityKnowledge.Indeterminate,
        )
        val q2Inferred = QualificationDeclaration(
            "TEST.X", "Q2", EvidenceKind.INFERRED, CredentialStatus.DECLARED_VALID,
            ValidityKnowledge.Indeterminate,
        )

        val anyPolicy = snapshot.copy(
            rules = baseRules + privilegeRule(
                QualificationRequirement.AnyOf(
                    listOf(QualificationRef("TEST.X", "Q1"), QualificationRef("TEST.X", "Q2")),
                ),
            ),
        )
        val anyOperator = SimplexFixtures.defaultOperator().copy(qualifications = listOf(q2Declared))
        assertEquals(
            SuggestionEligibility.ELIGIBLE,
            SimplexEngine.evaluate(SimplexFixtures.request(1200, operator = anyOperator), anyPolicy).eligibility,
        )

        val allPolicy = snapshot.copy(
            rules = baseRules + privilegeRule(
                QualificationRequirement.AllOf(
                    listOf(QualificationRef("TEST.X", "Q1"), QualificationRef("TEST.X", "Q2")),
                ),
            ),
        )
        val missing = SimplexFixtures.defaultOperator().copy(qualifications = listOf(q1))
        val missingResult = SimplexEngine.evaluate(SimplexFixtures.request(1200, operator = missing), allPolicy)
        assertEquals(SuggestionEligibility.NEEDS_INFORMATION, missingResult.eligibility)
        val unknown = SimplexFixtures.defaultOperator().copy(qualifications = listOf(q1, q2Inferred))
        val unknownResult = SimplexEngine.evaluate(SimplexFixtures.request(1200, operator = unknown), allPolicy)
        assertEquals(SuggestionEligibility.NEEDS_INFORMATION, unknownResult.eligibility)
        assertTrue(
            unknownResult.findings.any {
                it.dimension == RuleDimension.PRIVILEGE &&
                    it.reasonCode == ReasonCode.NORMATIVE_QUALIFICATION_UNKNOWN
            },
        )
        val complete = SimplexFixtures.defaultOperator().copy(qualifications = listOf(q1, q2Declared))
        assertEquals(
            SuggestionEligibility.ELIGIBLE,
            SimplexEngine.evaluate(SimplexFixtures.request(1200, operator = complete), allPolicy).eligibility,
        )
    }

    @Test
    fun absenceDeniesOnlyWithExplicitExhaustiveSemantics() {
        val rulesWithoutPrivilege = snapshot.rules.filterNot { it.id == "R.PRIV.ALLOW.Q1" }
        val exhaustiveDeny = snapshot.copy(
            rules = rulesWithoutPrivilege,
            coverage = snapshot.coverage.map {
                if (it.id == "COV.MAIN") it.copy(absenceSemantics = AbsenceSemantics.DENY) else it
            },
        )
        val denied = SimplexEngine.evaluate(SimplexFixtures.request(1200), exhaustiveDeny)
        assertEquals(NormativeSummary.DENIED, denied.normativeSummary)
        assertEquals(SuggestionEligibility.NOT_ELIGIBLE, denied.eligibility)
        assertTrue(denied.findings.any {
            it.dimension == RuleDimension.PRIVILEGE &&
                it.reasonCode == ReasonCode.NORMATIVE_NO_RULE_IN_EXHAUSTIVE_SCOPE
        })

        val partial = snapshot.copy(
            rules = rulesWithoutPrivilege,
            coverage = snapshot.coverage.map {
                if (it.id == "COV.MAIN") it.copy(completeness = CoverageCompleteness.PARTIAL) else it
            },
        )
        val unknown = SimplexEngine.evaluate(SimplexFixtures.request(1200), partial)
        assertEquals(NormativeSummary.UNKNOWN, unknown.normativeSummary)
        assertEquals(SuggestionEligibility.NEEDS_INFORMATION, unknown.eligibility)
        assertTrue(unknown.findings.none { it.status == FindingStatus.DENY })
    }

    @Test
    fun restrictedConditionsAndFootprintDependentRulesNeverYieldSuggestions() {
        val conditionRule = SimplexFixtures.rule(
            id = "R.COND.DECLARED",
            dimension = RuleDimension.CONDITIONS,
            effect = RuleEffect.REQUIRE,
            intervals = listOf(FrequencyInterval(1000, true, 1600, false)),
            requiredConditions = setOf("COND.A"),
        )
        val conditionalPolicy = snapshot.copy(rules = snapshot.rules + conditionRule)
        val missing = SimplexEngine.evaluate(SimplexFixtures.request(1200), conditionalPolicy)
        assertEquals(NormativeSummary.UNKNOWN, missing.normativeSummary)
        assertEquals(SuggestionEligibility.NEEDS_INFORMATION, missing.eligibility)
        assertTrue(missing.findings.any { it.reasonCode == ReasonCode.NORMATIVE_CONDITION_UNKNOWN })

        val falseCondition = SimplexEngine.evaluate(
            SimplexFixtures.request(
                1200,
                operator = SimplexFixtures.defaultOperator(declaredConditions = mapOf("COND.A" to false)),
            ),
            conditionalPolicy,
        )
        assertEquals(NormativeSummary.RESTRICTED, falseCondition.normativeSummary)
        assertEquals(SuggestionEligibility.NOT_ELIGIBLE, falseCondition.eligibility)
        assertTrue(ReasonCode.RESTRICTED_SUPPRESSED in falseCondition.reasons)

        val satisfied = SimplexEngine.evaluate(
            SimplexFixtures.request(
                1200,
                operator = SimplexFixtures.defaultOperator(declaredConditions = mapOf("COND.A" to true)),
            ),
            conditionalPolicy,
        )
        assertEquals(SuggestionEligibility.ELIGIBLE, satisfied.eligibility)

        val footprintDependent = SimplexFixtures.rule(
            id = "R.APPS.FOOTPRINT",
            dimension = RuleDimension.APPLICATION,
            effect = RuleEffect.DENY,
            intervals = listOf(FrequencyInterval(1000, true, 1600, false)),
            dependsOnFootprint = true,
        )
        val footprintPolicy = snapshot.copy(rules = snapshot.rules + footprintDependent)
        val footprintResult = SimplexEngine.evaluate(SimplexFixtures.request(1200), footprintPolicy)
        assertEquals(NormativeSummary.UNKNOWN, footprintResult.normativeSummary)
        assertEquals(SuggestionEligibility.NEEDS_INFORMATION, footprintResult.eligibility)
        assertTrue(
            footprintResult.findings.any {
                it.dimension == RuleDimension.APPLICATION &&
                    it.reasonCode == ReasonCode.NORMATIVE_FOOTPRINT_DEPENDENT_UNKNOWN &&
                    it.status == FindingStatus.UNKNOWN
            },
        )
        assertTrue(footprintResult.findings.none {
            it.dimension == RuleDimension.APPLICATION && it.status == FindingStatus.DENY
        })
        assertTrue(
            footprintResult.findings.any {
                it.status == FindingStatus.NOT_EVALUATED && it.dimension == RuleDimension.POWER
            },
        )
    }

    @Test
    fun conflictingBindingRulesAreOrderIndependentAndNotResolvedByPrecedenceGuess() {
        val denyAll = SimplexFixtures.rule(
            id = "R.APPS.DENY.ALL",
            dimension = RuleDimension.APPLICATION,
            effect = RuleEffect.DENY,
            intervals = listOf(FrequencyInterval(1000, true, 1700, false)),
            sourceRefs = listOf("TEST.SRC.GUARD"),
        )
        val forward = snapshot.copy(rules = snapshot.rules + denyAll)
        val reversed = snapshot.copy(rules = (snapshot.rules + denyAll).reversed())
        val resultForward = SimplexEngine.evaluate(SimplexFixtures.request(1200), forward)
        val resultReversed = SimplexEngine.evaluate(SimplexFixtures.request(1200), reversed)
        assertEquals(resultForward, resultReversed)
        assertEquals(NormativeSummary.UNKNOWN, resultForward.normativeSummary)
        assertEquals(SuggestionEligibility.NEEDS_INFORMATION, resultForward.eligibility)
        val conflict = resultForward.findings.single {
            it.dimension == RuleDimension.APPLICATION && it.status == FindingStatus.CONFLICT
        }
        assertEquals(ReasonCode.NORMATIVE_CONFLICT, conflict.reasonCode)
        assertTrue(conflict.ruleIds.containsAll(listOf("R.APPS.ALLOW", "R.APPS.DENY.ALL")))
        assertTrue(conflict.sourceRefs.containsAll(listOf("TEST.SRC.NOMINAL", "TEST.SRC.GUARD")))
        assertTrue(resultForward.findings.none {
            it.dimension == RuleDimension.APPLICATION && it.status == FindingStatus.DENY
        })
    }

    @Test
    fun explicitExceptionOnlyChangesItsScopeWhenProven() {
        val baseDeny = SimplexFixtures.rule(
            id = "R.APPS.BASE.DENY",
            dimension = RuleDimension.APPLICATION,
            effect = RuleEffect.DENY,
            intervals = listOf(FrequencyInterval(1000, true, 1700, false)),
        )
        val exceptionAllow = SimplexFixtures.rule(
            id = "R.APPS.EXCEPTION",
            dimension = RuleDimension.APPLICATION,
            effect = RuleEffect.ALLOW,
            intervals = listOf(FrequencyInterval(1000, true, 1700, false)),
            qualificationRequirement = QualificationRequirement.AnyOf(
                listOf(QualificationRef("TEST.X", "Z1")),
            ),
            sourceRefs = listOf("TEST.SRC.GUARD"),
            relations = listOf(RuleRelation(RuleRelationType.EXCEPTION_TO, "R.APPS.BASE.DENY")),
        )
        val policy = snapshot.copy(
            rules = snapshot.rules.filterNot { it.id == "R.APPS.ALLOW" } + baseDeny + exceptionAllow,
        )
        val z1Declared = QualificationDeclaration(
            "TEST.X", "Z1", EvidenceKind.DECLARED, CredentialStatus.DECLARED_VALID,
            ValidityKnowledge.Indeterminate,
        )
        val provenOperator = SimplexFixtures.defaultOperator().let {
            it.copy(qualifications = it.qualifications + z1Declared)
        }
        val proven = SimplexEngine.evaluate(
            SimplexFixtures.request(1200, operator = provenOperator),
            policy,
        )
        assertEquals(SuggestionEligibility.ELIGIBLE, proven.eligibility)
        assertTrue(proven.findings.none { it.ruleIds.contains("R.APPS.BASE.DENY") && it.status == FindingStatus.DENY })

        val absent = SimplexEngine.evaluate(SimplexFixtures.request(1200), policy)
        assertEquals(NormativeSummary.DENIED, absent.normativeSummary)
        assertEquals(SuggestionEligibility.NOT_ELIGIBLE, absent.eligibility)

        val z1Inferred = QualificationDeclaration(
            "TEST.X", "Z1", EvidenceKind.INFERRED, CredentialStatus.DECLARED_VALID,
            ValidityKnowledge.Indeterminate,
        )
        val unknownOperator = SimplexFixtures.defaultOperator().let {
            it.copy(qualifications = it.qualifications + z1Inferred)
        }
        val unknown = SimplexEngine.evaluate(
            SimplexFixtures.request(1200, operator = unknownOperator),
            policy,
        )
        assertEquals(NormativeSummary.UNKNOWN, unknown.normativeSummary)
        assertEquals(SuggestionEligibility.NEEDS_INFORMATION, unknown.eligibility)
        assertTrue(unknown.findings.any { it.reasonCode == ReasonCode.NORMATIVE_EXCEPTION_UNKNOWN })
    }

    @Test
    fun adviceIsSeparateFromNormativeConclusionAndSuppressesByDefault() {
        val calling = SimplexFixtures.rule(
            id = "ADV.CALLING",
            dimension = RuleDimension.ADVICE,
            effect = RuleEffect.CALLING,
            binding = BindingForce.ADVISORY,
            intervals = listOf(FrequencyInterval(1100, true, 1500, false)),
        )
        val callingPolicy = snapshot.copy(rules = snapshot.rules + calling)
        val ordinary = SimplexEngine.evaluate(SimplexFixtures.request(1200), callingPolicy)
        assertEquals(NormativeSummary.ALLOWED, ordinary.normativeSummary)
        assertEquals(AdviceKind.CALLING, ordinary.advice.kind)
        assertTrue(ordinary.advice.suppressesOrdinary)
        assertEquals(SuggestionEligibility.NOT_ELIGIBLE, ordinary.eligibility)
        assertTrue(ReasonCode.CALLING_REQUIRES_EXPLICIT_SELECTION in ordinary.reasons)

        val explicitCalling = SimplexEngine.evaluate(
            SimplexFixtures.request(1200, application = ApplicationPurpose.CALLING),
            callingPolicy,
        )
        assertEquals(AdviceKind.CALLING, explicitCalling.advice.kind)
        assertFalse(explicitCalling.advice.suppressesOrdinary)
        assertEquals(SuggestionEligibility.ELIGIBLE, explicitCalling.eligibility)

        val priority = SimplexFixtures.rule(
            id = "ADV.PRIORITY",
            dimension = RuleDimension.ADVICE,
            effect = RuleEffect.PRIORITY,
            binding = BindingForce.ADVISORY,
            intervals = listOf(FrequencyInterval(1100, true, 1500, false)),
        )
        val priorityResult = SimplexEngine.evaluate(
            SimplexFixtures.request(1200),
            snapshot.copy(rules = snapshot.rules + priority),
        )
        assertEquals(NormativeSummary.ALLOWED, priorityResult.normativeSummary)
        assertEquals(AdviceKind.PRIORITY, priorityResult.advice.kind)
        assertTrue(priorityResult.advice.suppressesOrdinary)
        assertEquals(SuggestionEligibility.NOT_ELIGIBLE, priorityResult.eligibility)
        assertTrue(ReasonCode.PRIORITY_SUPPRESSED in priorityResult.reasons)
        assertEquals(BindingForce.ADVISORY, priorityResult.advice.findings.single().binding)

        val bindingPriority = SimplexFixtures.rule(
            id = "ADV.PRIORITY.BINDING",
            dimension = RuleDimension.ADVICE,
            effect = RuleEffect.PRIORITY,
            binding = BindingForce.BINDING,
            intervals = listOf(FrequencyInterval(1100, true, 1500, false)),
            sourceRefs = listOf("TEST.SRC.GUARD"),
        )
        val bindingPriorityResult = SimplexEngine.evaluate(
            SimplexFixtures.request(1200),
            snapshot.copy(rules = snapshot.rules + bindingPriority),
        )
        assertEquals(NormativeSummary.ALLOWED, bindingPriorityResult.normativeSummary)
        assertEquals(BindingForce.BINDING, bindingPriorityResult.advice.findings.single().binding)
        assertEquals(SuggestionEligibility.NOT_ELIGIBLE, bindingPriorityResult.eligibility)

        val avoid = SimplexFixtures.rule(
            id = "ADV.AVOID",
            dimension = RuleDimension.ADVICE,
            effect = RuleEffect.AVOID,
            binding = BindingForce.ADVISORY,
            intervals = listOf(FrequencyInterval(1100, true, 1500, false)),
        )
        val avoidResult = SimplexEngine.evaluate(
            SimplexFixtures.request(1200),
            snapshot.copy(rules = snapshot.rules + avoid),
        )
        assertEquals(NormativeSummary.ALLOWED, avoidResult.normativeSummary)
        assertEquals(AdviceKind.AVOID, avoidResult.advice.kind)
        assertEquals(SuggestionEligibility.NOT_ELIGIBLE, avoidResult.eligibility)
        assertTrue(ReasonCode.AVOID_SUPPRESSED in avoidResult.reasons)
    }

    @Test
    fun conflictingAdvisorySourcesDoNotChangeBindingNormativeConclusion() {
        val recommend = SimplexFixtures.rule(
            id = "ADV.RECOMMEND",
            dimension = RuleDimension.ADVICE,
            effect = RuleEffect.RECOMMEND,
            binding = BindingForce.ADVISORY,
            intervals = listOf(FrequencyInterval(1100, true, 1500, false)),
            sourceRefs = listOf("TEST.SRC.NOMINAL"),
        )
        val avoid = SimplexFixtures.rule(
            id = "ADV.AVOID.OTHER",
            dimension = RuleDimension.ADVICE,
            effect = RuleEffect.AVOID,
            binding = BindingForce.ADVISORY,
            intervals = listOf(FrequencyInterval(1100, true, 1500, false)),
            sourceRefs = listOf("TEST.SRC.GUARD"),
        )
        val policy = snapshot.copy(rules = snapshot.rules + recommend + avoid)
        val result = SimplexEngine.evaluate(SimplexFixtures.request(1200), policy)
        assertEquals(NormativeSummary.ALLOWED, result.normativeSummary)
        assertEquals(AdviceKind.AVOID, result.advice.kind)
        assertEquals(2, result.advice.findings.size)
        assertTrue(result.advice.findings.any {
            it.kind == AdviceKind.RECOMMENDED && it.sourceRefs == listOf("TEST.SRC.NOMINAL")
        })
        assertTrue(result.advice.findings.any {
            it.kind == AdviceKind.AVOID && it.sourceRefs == listOf("TEST.SRC.GUARD")
        })
        assertTrue(result.advice.suppressesOrdinary)
        assertEquals(SuggestionEligibility.NOT_ELIGIBLE, result.eligibility)
        assertTrue(result.findings.none { it.dimension == RuleDimension.ADVICE })
    }

    @Test
    fun metamorphicRuleAndSourcePermutationPreservesResultAndOrdering() {
        val baseResult = evaluate(1200)
        val permuted = snapshot.copy(
            rules = snapshot.rules.reversed(),
            sources = snapshot.sources.reversed(),
            coverage = snapshot.coverage.reversed(),
        )
        val permutedResult = SimplexEngine.evaluate(SimplexFixtures.request(1200), permuted)
        assertEquals(baseResult, permutedResult)
        assertTrue(permutedResult.findings.containsAll(baseResult.findings))
    }

    @Test
    fun semanticallyIdenticalFindingsMergeProvenance() {
        val duplicateAllow = SimplexFixtures.rule(
            id = "R.ATTR.ALLOW.SECOND",
            dimension = RuleDimension.ATTRIBUTION,
            effect = RuleEffect.ALLOW,
            intervals = listOf(FrequencyInterval(1000, true, 1600, false)),
            sourceRefs = listOf("TEST.SRC.GUARD"),
        )
        val result = SimplexEngine.evaluate(
            SimplexFixtures.request(1200),
            snapshot.copy(rules = snapshot.rules + duplicateAllow),
        )
        val attributionFindings = result.findings.filter { it.dimension == RuleDimension.ATTRIBUTION }
        assertEquals(1, attributionFindings.size)
        val merged = attributionFindings.single()
        assertEquals(FindingStatus.PASS, merged.status)
        assertEquals(listOf("R.ATTR.ALLOW", "R.ATTR.ALLOW.SECOND"), merged.ruleIds)
        assertEquals(listOf("TEST.SRC.GUARD", "TEST.SRC.NOMINAL"), merged.sourceRefs)
        assertEquals(
            listOf("TEST.SRC.GUARD@v1", "TEST.SRC.NOMINAL@v1"),
            merged.evidenceRevisions,
        )
    }

    @Test
    fun invalidIntentIsNotReclassifiedOrEvaluatedAsBandJudgement() {
        val mismatch = evaluate(1200, txHz = 1300)
        assertFalse(mismatch.inputValid)
        assertTrue(ReasonCode.INPUT_SIMPLEX_RX_TX_MISMATCH in mismatch.inputReasons)
        assertEquals(SuggestionEligibility.NOT_ELIGIBLE, mismatch.eligibility)
        assertTrue(mismatch.findings.none { it.status == FindingStatus.PASS })
        assertTrue(ReasonCode.CONFIG_INVALID_SIMPLEX_INTENT in mismatch.reasons)

        val missingTx = evaluate(1200, txHz = null)
        assertFalse(missingTx.inputValid)
        assertTrue(ReasonCode.INPUT_SIMPLEX_RX_TX_MISMATCH in missingTx.inputReasons)

        val nonSimplex = evaluate(1200, simplex = false, txHz = 1300)
        assertFalse(nonSimplex.inputValid)
        assertTrue(ReasonCode.INPUT_UNSUPPORTED_OPERATION in nonSimplex.inputReasons)
        assertTrue(nonSimplex.findings.none { it.status == FindingStatus.PASS })

        val zero = evaluate(0)
        assertFalse(zero.inputValid)
        assertTrue(ReasonCode.INPUT_INVALID_FREQUENCY in zero.inputReasons)
        assertTrue(zero.findings.none { it.status == FindingStatus.PASS })
    }

    @Test
    fun policyStatesFailClosedWithoutFallback() {
        val base = snapshot
        fun evaluateWith(
            policy: PolicySnapshot,
            date: LocalDate = SimplexFixtures.testDate,
        ) = SimplexEngine.evaluate(
            SimplexFixtures.request(1200, context = SimplexFixtures.evaluationContext(date = date)),
            policy,
        )

        val research = base.copy(
            manifest = base.manifest.copy(qualificationStatus = PolicyQualificationStatus.RESEARCH),
        )
        assertEquals(CoverageStatus.RESEARCH_ONLY, evaluateWith(research).coverage.status)
        assertEquals(SuggestionEligibility.UNAVAILABLE, evaluateWith(research).eligibility)

        val unqualified = base.copy(
            manifest = base.manifest.copy(qualificationStatus = PolicyQualificationStatus.UNQUALIFIED),
        )
        assertEquals(CoverageStatus.NOT_QUALIFIED, evaluateWith(unqualified).coverage.status)

        val editorialStale = base.copy(
            manifest = base.manifest.copy(editorialStatus = PolicyEditorialStatus.STALE),
        )
        assertEquals(CoverageStatus.STALE, evaluateWith(editorialStale).coverage.status)

        val overdue = evaluateWith(base, date = LocalDate.parse("2028-01-01"))
        assertEquals(CoverageStatus.STALE, overdue.coverage.status)
        assertTrue(ReasonCode.POLICY_REVIEW_OVERDUE in overdue.reasons)
        assertEquals(SuggestionEligibility.UNAVAILABLE, overdue.eligibility)

        val withdrawn = base.copy(
            manifest = base.manifest.copy(editorialStatus = PolicyEditorialStatus.WITHDRAWN),
        )
        val withdrawnResult = evaluateWith(withdrawn)
        assertEquals(CoverageStatus.WITHDRAWN, withdrawnResult.coverage.status)
        assertEquals(SuggestionEligibility.UNAVAILABLE, withdrawnResult.eligibility)
        assertTrue(withdrawnResult.findings.none { it.status == FindingStatus.PASS })

        val beforeEffective = evaluateWith(base, date = LocalDate.parse("2025-12-31"))
        assertEquals(CoverageStatus.NOT_YET_EFFECTIVE, beforeEffective.coverage.status)
        assertEquals(SuggestionEligibility.UNAVAILABLE, beforeEffective.eligibility)

        val ended = base.copy(
            manifest = base.manifest.copy(effectiveTo = LocalDate.parse("2026-06-01")),
        )
        val endedResult = evaluateWith(ended, date = LocalDate.parse("2026-12-20"))
        assertEquals(CoverageStatus.EFFECTIVE_ENDED, endedResult.coverage.status)
        assertEquals(SuggestionEligibility.UNAVAILABLE, endedResult.eligibility)
    }

    @Test
    fun replayPreservesOriginalSnapshotWhileWithdrawalBlocksTestAndPastDateUse() {
        val original = SimplexEngine.evaluate(
            SimplexFixtures.request(
                1200,
                context = SimplexFixtures.evaluationContext(purpose = EvaluationPurpose.TEST),
            ),
            snapshot,
        )
        val replay = SimplexEngine.evaluate(
            SimplexFixtures.request(
                1200,
                context = SimplexFixtures.evaluationContext(purpose = EvaluationPurpose.REPLAY),
            ),
            snapshot,
        )
        assertEquals(original.findings, replay.findings)
        assertEquals(original.normativeSummary, replay.normativeSummary)
        assertEquals(original.eligibility, replay.eligibility)
        assertEquals(EvaluationPurpose.REPLAY, replay.purpose)

        val withdrawn = snapshot.copy(
            manifest = snapshot.manifest.copy(editorialStatus = PolicyEditorialStatus.WITHDRAWN),
        )
        val withdrawnTest = SimplexEngine.evaluate(
            SimplexFixtures.request(
                1200,
                context = SimplexFixtures.evaluationContext(purpose = EvaluationPurpose.TEST),
            ),
            withdrawn,
        )
        assertEquals(CoverageStatus.WITHDRAWN, withdrawnTest.coverage.status)
        assertEquals(SuggestionEligibility.UNAVAILABLE, withdrawnTest.eligibility)
        assertTrue(withdrawnTest.findings.none { it.status == FindingStatus.PASS })

        val pastDateWithdrawn = SimplexEngine.evaluate(
            SimplexFixtures.request(
                1200,
                context = SimplexFixtures.evaluationContext(
                    date = LocalDate.parse("2026-06-01"),
                    purpose = EvaluationPurpose.TEST,
                ),
            ),
            withdrawn,
        )
        assertEquals(CoverageStatus.WITHDRAWN, pastDateWithdrawn.coverage.status)
        assertEquals(SuggestionEligibility.UNAVAILABLE, pastDateWithdrawn.eligibility)
    }

    @Test
    fun promotedTestSnapshotCannotProduceLiveEligibilityOrRecommendations() {
        val promoted = snapshot.copy(
            manifest = snapshot.manifest.copy(
                releaseChannel = PolicyReleaseChannel.PRODUCTION,
                qualificationStatus = PolicyQualificationStatus.QUALIFIED,
                editorialStatus = PolicyEditorialStatus.CURRENT,
            ),
        )
        assertEquals(PolicyActivation.TEST_ONLY, promoted.activation)
        val live = SimplexEngine.evaluate(
            SimplexFixtures.request(
                1200,
                context = SimplexFixtures.evaluationContext(purpose = EvaluationPurpose.LIVE),
            ),
            promoted,
        )
        assertEquals(CoverageStatus.PACKAGE_UNAVAILABLE, live.coverage.status)
        assertEquals(SuggestionEligibility.UNAVAILABLE, live.eligibility)
        assertTrue(ReasonCode.POLICY_UNAVAILABLE_TEST_ONLY in live.reasons)
        assertTrue(live.findings.none { it.status == FindingStatus.PASS })

        val liveSuggest = SimplexEngine.suggest(
            SimplexFixtures.query(
                context = SimplexFixtures.evaluationContext(purpose = EvaluationPurpose.LIVE),
            ),
            promoted,
        )
        assertEquals(SearchStatus.UNAVAILABLE, liveSuggest.status)
        assertTrue(liveSuggest.candidates.isEmpty())
        assertTrue(ReasonCode.SEARCH_POLICY_UNAVAILABLE in liveSuggest.reasons)
    }

    @Test
    fun emptyQualificationContextIsUnknownWhileConfirmedDifferentClassIsMismatch() {
        val exhaustiveDenyPrivilege = snapshot.copy(
            coverage = snapshot.coverage.map { coverage ->
                if (coverage.id == "COV.MAIN") coverage.copy(absenceSemantics = AbsenceSemantics.DENY) else coverage
            },
        )
        val missingContext = SimplexFixtures.defaultOperator().copy(qualifications = emptyList())
        val missing = evaluate(
            1200,
            operator = missingContext,
            policy = exhaustiveDenyPrivilege,
        )
        val missingPrivilege = missing.findings.single { it.dimension == RuleDimension.PRIVILEGE }
        assertEquals(FindingStatus.UNKNOWN, missingPrivilege.status)
        assertTrue(missing.findings.any {
            it.dimension == RuleDimension.PRIVILEGE &&
                it.reasonCode == ReasonCode.NORMATIVE_QUALIFICATION_UNKNOWN
        })
        assertTrue(missing.eligibility != SuggestionEligibility.ELIGIBLE)
        assertTrue(missing.eligibility != SuggestionEligibility.NOT_ELIGIBLE)

        val differentClass = SimplexFixtures.defaultOperator(qualification = "Q2")
        val mismatch = evaluate(
            1200,
            operator = differentClass,
            policy = exhaustiveDenyPrivilege,
        )
        val mismatchPrivilege = mismatch.findings.single { it.dimension == RuleDimension.PRIVILEGE }
        assertEquals(FindingStatus.DENY, mismatchPrivilege.status)
        assertEquals(ReasonCode.NORMATIVE_NO_RULE_IN_EXHAUSTIVE_SCOPE, mismatchPrivilege.reasonCode)
        assertEquals(NormativeSummary.DENIED, mismatch.normativeSummary)
        assertEquals(SuggestionEligibility.NOT_ELIGIBLE, mismatch.eligibility)
    }

    @Test
    fun historicalHfFixtureIsClassOnlyAndOutsideHtMvpScope() {
        val hfCoverage = CoverageDeclaration(
            id = "HF.COV",
            jurisdictionId = "TEST.HF",
            subareaId = null,
            frequencyIntervalsHz = listOf(FrequencyInterval(14_200_000, true, 14_201_000, false)),
            modes = setOf(EmissionClass.ANALOG_FM),
            applications = setOf(ApplicationPurpose.SIMPLEX_CONVERSATION),
            qualificationSelector = QualificationSelector(QualificationSelectorKind.ANY, emptyList()),
            territorialCondition = TerritorialCondition.ANY,
            dimensions = setOf(RuleDimension.PRIVILEGE),
            completeness = CoverageCompleteness.EXHAUSTIVE,
            absenceSemantics = AbsenceSemantics.DENY,
            sourceRefs = listOf("HF.SRC"),
        )
        val classARule = PolicyRule(
            id = "HF.CLASS.A",
            dimension = RuleDimension.PRIVILEGE,
            effect = RuleEffect.ALLOW,
            binding = BindingForce.BINDING,
            sourceRefs = listOf("HF.SRC"),
            scope = RuleScope(
                jurisdictionId = "TEST.HF",
                subareaId = null,
                frequencyIntervalsHz = listOf(FrequencyInterval(14_200_000, true, 14_201_000, false)),
                modes = setOf(EmissionClass.ANALOG_FM),
                applications = setOf(ApplicationPurpose.SIMPLEX_CONVERSATION),
                qualificationRequirement = QualificationRequirement.AnyOf(
                    listOf(QualificationRef("TEST.HF", "A")),
                ),
                territorialCondition = TerritorialCondition.ANY,
                requiredConditions = emptySet(),
            ),
        )
        val hfManifest = PolicyManifest(
            schemaVersion = 1,
            rulesetId = "TEST.HF",
            revision = "1",
            releaseChannel = PolicyReleaseChannel.TEST_FIXTURE,
            qualificationStatus = PolicyQualificationStatus.QUALIFIED,
            editorialStatus = PolicyEditorialStatus.CURRENT,
            jurisdictionIds = listOf("TEST.HF"),
            effectiveFrom = LocalDate.parse("2026-01-01"),
            effectiveTo = null,
            reviewedAt = LocalDate.parse("2026-12-31"),
            reviewDueAt = LocalDate.parse("2027-12-31"),
            sourceRefs = listOf("HF.SRC"),
            payloadSha256 = "0".repeat(64),
        )
        val hfSnapshot = TestPolicySnapshot(
            manifest = hfManifest,
            sources = listOf(PolicySource("HF.SRC", "Synthetic HF class fixture", "v1", "test-only")),
            coverage = listOf(hfCoverage),
            rules = listOf(classARule),
        )
        val classA = SimplexFixtures.defaultOperator(
            issuer = "TEST.HF",
            operating = "TEST.HF",
            qualification = "A",
        )
        val aResult = SimplexEngine.evaluate(
            SimplexFixtures.request(14_200_000, operator = classA),
            hfSnapshot,
        )
        assertEquals(
            FindingStatus.PASS,
            aResult.findings.single { it.dimension == RuleDimension.PRIVILEGE }.status,
        )
        val classB = SimplexFixtures.defaultOperator(
            issuer = "TEST.HF",
            operating = "TEST.HF",
            qualification = "B",
        )
        val bResult = SimplexEngine.evaluate(
            SimplexFixtures.request(14_200_000, operator = classB),
            hfSnapshot,
        )
        assertEquals(
            FindingStatus.DENY,
            bResult.findings.single { it.dimension == RuleDimension.PRIVILEGE }.status,
        )
        val aPrivilege = aResult.findings.single { it.dimension == RuleDimension.PRIVILEGE }
        assertEquals(listOf("HF.CLASS.A"), aPrivilege.ruleIds)
        val bPrivilege = bResult.findings.single { it.dimension == RuleDimension.PRIVILEGE }
        assertTrue(bPrivilege.ruleIds.isEmpty())

        val mvpResult = evaluate(14_200_000)
        assertEquals(CoverageStatus.OUTSIDE_SCOPE, mvpResult.coverage.status)
        assertTrue(ReasonCode.COVERAGE_OUTSIDE_SCOPE_FREQUENCY in mvpResult.reasons)
        assertEquals(SuggestionEligibility.OUTSIDE_SCOPE, mvpResult.eligibility)
        assertTrue(mvpResult.findings.none { it.status == FindingStatus.PASS })
    }

    private fun evaluate(
        frequencyHz: Long,
        operator: OperatorContextSnapshot? = SimplexFixtures.defaultOperator(),
        context: EvaluationContext = SimplexFixtures.evaluationContext(),
        txHz: Long? = frequencyHz,
        simplex: Boolean = true,
        radioMode: ChannelMode? = ChannelMode.FM,
        adapter: SimplexConfigurationAdapter = SyntheticConfigurationAdapter(),
        policy: PolicySnapshot = snapshot,
    ): EvaluationResult = SimplexEngine.evaluate(
        SimplexFixtures.request(
            frequencyHz = frequencyHz,
            operator = operator,
            context = context,
            adapter = adapter,
            txHz = txHz,
            simplex = simplex,
            radioMode = radioMode,
        ),
        policy,
    )
}
