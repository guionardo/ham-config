package org.hamconfig.simplex

import org.hamconfig.config.ChannelMode
import java.security.MessageDigest
import java.time.LocalDate
import java.util.Locale

object SimplexFixtures {
    const val TEST_DATE: String = "2026-12-15"
    val testDate: LocalDate = LocalDate.parse(TEST_DATE)

    fun payloadBytes(): ByteArray = resource("/test-data/simplex/test-x-payload.json")

    fun manifestBytes(): ByteArray = resource("/test-data/simplex/test-x-manifest.json")

    fun payloadText(): String = payloadBytes().toString(Charsets.UTF_8)

    fun manifestText(): String = manifestBytes().toString(Charsets.UTF_8)

    fun snapshot(): PolicySnapshot {
        val result = SimplexPolicyLoader.loadTestFixture(payloadBytes(), manifestBytes())
        return when (result) {
            is PolicyLoadResult.Loaded -> result.snapshot
            is PolicyLoadResult.Rejected -> error("fixture rejected: ${result.issues}")
        }
    }

    fun defaultOperator(
        issuer: String = "TEST.X",
        operating: String = "TEST.X",
        qualification: String = "Q1",
        evidenceKind: EvidenceKind = EvidenceKind.DECLARED,
        status: CredentialStatus = CredentialStatus.DECLARED_VALID,
        validity: ValidityKnowledge = ValidityKnowledge.Indeterminate,
        presence: OperatingPresence = OperatingPresence.DOMESTIC,
        stationAuthorization: StationAuthorizationStatus = StationAuthorizationStatus.DECLARED_CURRENT,
        declaredConditions: Map<String, Boolean> = emptyMap(),
        contextRevision: String = "ctx-1",
    ): OperatorContextSnapshot = OperatorContextSnapshot(
        contextRevision = contextRevision,
        issuingJurisdictionId = issuer,
        operatingJurisdictionId = operating,
        presence = presence,
        stationAuthorization = stationAuthorization,
        qualifications = listOf(
            QualificationDeclaration(
                issuerJurisdictionId = issuer,
                qualificationId = qualification,
                evidenceKind = evidenceKind,
                status = status,
                validity = validity,
            ),
        ),
        declaredConditions = declaredConditions,
    )

    fun evaluationContext(
        date: LocalDate = testDate,
        purpose: EvaluationPurpose = EvaluationPurpose.TEST,
    ): EvaluationContext = EvaluationContext(date, purpose)

    fun request(
        frequencyHz: Long,
        emission: EmissionClass = EmissionClass.ANALOG_FM,
        application: ApplicationPurpose = ApplicationPurpose.SIMPLEX_CONVERSATION,
        operator: OperatorContextSnapshot? = defaultOperator(),
        adapter: SimplexConfigurationAdapter = SyntheticConfigurationAdapter(),
        context: EvaluationContext = evaluationContext(),
        simplex: Boolean = true,
        txHz: Long? = frequencyHz,
        radioMode: ChannelMode? = ChannelMode.FM,
    ): SimplexEvaluationRequest = SimplexEvaluationRequest(
        context = context,
        operator = operator,
        adapter = adapter,
        intent = ChannelIntent(
            simplex = simplex,
            rxHz = frequencyHz,
            txHz = txHz,
            emission = emission,
            application = application,
            radioMode = radioMode,
        ),
    )

    fun query(
        range: FrequencyInterval = FrequencyInterval(1100, true, 1600, false),
        grid: SearchGrid = SearchGrid(1000, 10),
        pageSize: Int = 7,
        maxEvaluations: Int = 100,
        cursor: SimplexSearchCursor? = null,
        operator: OperatorContextSnapshot? = defaultOperator(),
        adapter: SimplexConfigurationAdapter = SyntheticConfigurationAdapter(),
        emission: EmissionClass = EmissionClass.ANALOG_FM,
        application: ApplicationPurpose = ApplicationPurpose.SIMPLEX_CONVERSATION,
        radioMode: ChannelMode? = ChannelMode.FM,
        context: EvaluationContext = evaluationContext(),
    ): SimplexSuggestQuery = SimplexSuggestQuery(
        context = context,
        operator = operator,
        adapter = adapter,
        emission = emission,
        application = application,
        radioMode = radioMode,
        range = range,
        technicalGrid = grid,
        pageSize = pageSize,
        maxEvaluations = maxEvaluations,
        cursor = cursor,
    )

    fun rule(
        id: String,
        dimension: RuleDimension,
        effect: RuleEffect,
        binding: BindingForce = BindingForce.BINDING,
        intervals: List<FrequencyInterval> = listOf(FrequencyInterval(1000, true, 1700, false)),
        modes: Set<EmissionClass> = setOf(EmissionClass.ANALOG_FM),
        applications: Set<ApplicationPurpose> = setOf(
            ApplicationPurpose.SIMPLEX_CONVERSATION,
            ApplicationPurpose.CALLING,
        ),
        qualificationRequirement: QualificationRequirement = QualificationRequirement.Unrestricted,
        territorialCondition: TerritorialCondition = TerritorialCondition.DOMESTIC,
        requiredConditions: Set<String> = emptySet(),
        sourceRefs: List<String> = listOf("TEST.SRC.NOMINAL"),
        nominalRaster: NominalRaster? = null,
        dependsOnFootprint: Boolean = false,
        relations: List<RuleRelation> = emptyList(),
        jurisdictionId: String = "TEST.X",
        subareaId: String? = null,
    ): PolicyRule = PolicyRule(
        id = id,
        dimension = dimension,
        effect = effect,
        binding = binding,
        sourceRefs = sourceRefs,
        scope = RuleScope(
            jurisdictionId = jurisdictionId,
            subareaId = subareaId,
            frequencyIntervalsHz = intervals,
            modes = modes,
            applications = applications,
            qualificationRequirement = qualificationRequirement,
            territorialCondition = territorialCondition,
            requiredConditions = requiredConditions,
        ),
        nominalRaster = nominalRaster,
        dependsOnFootprint = dependsOnFootprint,
        relations = relations,
    )

    fun snapshotWith(
        base: PolicySnapshot = snapshot(),
        rules: List<PolicyRule>? = null,
        coverage: List<CoverageDeclaration>? = null,
        manifest: PolicyManifest? = null,
        sources: List<PolicySource>? = null,
        activation: PolicyActivation? = null,
    ): PolicySnapshot = base.copy(
        manifest = manifest ?: base.manifest,
        activation = activation ?: base.activation,
        sources = sources ?: base.sources,
        coverage = coverage ?: base.coverage,
        rules = rules ?: base.rules,
    )

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(Locale.ROOT, it) }

    fun replacePayloadDigest(manifestText: String, payloadBytes: ByteArray): String =
        manifestText.replace(
            Regex("\"payloadSha256\"\\s*:\\s*\"[0-9a-f]{64}\""),
            "\"payloadSha256\": \"${sha256Hex(payloadBytes)}\"",
        )

    private fun resource(path: String): ByteArray =
        SimplexFixtures::class.java.getResourceAsStream(path)?.use { it.readBytes() }
            ?: error("missing resource $path")
}

open class SyntheticConfigurationAdapter(
    override val revision: String = "synthetic-adapter:1",
    private val supportedBands: List<FrequencyInterval> = listOf(
        FrequencyInterval(1, true, 2_000_000_000L, true),
    ),
    private val supportedModes: Set<ChannelMode> = setOf(
        ChannelMode.FM,
        ChannelMode.NFM,
        ChannelMode.WFM,
    ),
    private val resolutionHz: Long = 1L,
    private val supportedGridSteps: Set<Long> = setOf(1L, 10L, 20L, 30L, 100L),
) : SimplexConfigurationAdapter {
    override fun check(intent: ChannelIntent): ConfigurationRepresentation {
        if (!intent.simplex || intent.txHz == null || intent.txHz != intent.rxHz) {
            return ConfigurationRepresentation(
                ConfigurationStatus.UNSUPPORTED,
                listOf(ReasonCode.CONFIG_INVALID_SIMPLEX_INTENT),
            )
        }
        if (intent.rxHz <= 0L || intent.rxHz % resolutionHz != 0L) {
            return ConfigurationRepresentation(
                ConfigurationStatus.UNSUPPORTED,
                listOf(ReasonCode.CONFIG_INVALID_RESOLUTION),
            )
        }
        if (supportedBands.none { it.contains(intent.rxHz) }) {
            return ConfigurationRepresentation(
                ConfigurationStatus.UNSUPPORTED,
                listOf(ReasonCode.CONFIG_UNSUPPORTED_BAND),
            )
        }
        val mode = intent.radioMode ?: return ConfigurationRepresentation(
            ConfigurationStatus.UNKNOWN,
            listOf(ReasonCode.CONFIG_UNKNOWN),
        )
        if (mode !in supportedModes) {
            return ConfigurationRepresentation(
                ConfigurationStatus.UNSUPPORTED,
                listOf(ReasonCode.CONFIG_UNSUPPORTED_MODE),
            )
        }
        return ConfigurationRepresentation(
            ConfigurationStatus.SUPPORTED,
            listOf(ReasonCode.CONFIG_SUPPORTED),
        )
    }

    override fun validateSearchGrid(grid: SearchGrid): GridSupport {
        if (!grid.isValid()) {
            return GridSupport(false, listOf(ReasonCode.SEARCH_GRID_INVALID))
        }
        if (grid.stepHz !in supportedGridSteps) {
            return GridSupport(false, listOf(ReasonCode.SEARCH_GRID_STEP_UNSUPPORTED))
        }
        return GridSupport(true, emptyList())
    }
}
