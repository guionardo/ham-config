package org.hamconfig.debug

import org.hamconfig.config.ChannelMode
import org.hamconfig.config.Duplex
import org.hamconfig.config.PowerLevel
import org.hamconfig.config.RadioCapabilities
import org.hamconfig.config.RadioCapabilitiesCatalog
import org.hamconfig.config.RadioChannel
import org.hamconfig.config.RadioConfiguration
import org.hamconfig.config.RadioSettingField
import org.hamconfig.config.ToneMode
import org.hamconfig.radio.RadioModel
import org.hamconfig.simplex.CredentialStatus
import org.hamconfig.simplex.EvaluationPurpose
import org.hamconfig.simplex.EvidenceKind
import org.hamconfig.simplex.ExistingRadioConfigurationAdapter
import org.hamconfig.simplex.OperatingPresence
import org.hamconfig.simplex.OperatorContextSnapshot
import org.hamconfig.simplex.PolicyLoadResult
import org.hamconfig.simplex.QualificationDeclaration
import org.hamconfig.simplex.SimplexAssistantEnvironment
import org.hamconfig.simplex.SimplexPolicyLoader
import org.hamconfig.simplex.SimplexPolicySupply
import org.hamconfig.simplex.StationAuthorizationStatus
import org.hamconfig.simplex.TestPolicySnapshot
import org.hamconfig.simplex.ValidityKnowledge
import java.time.LocalDate
import java.util.Base64

/**
 * Debug-only synthetic simplex fixture supply. Never included in release builds.
 * The payload is the validated TEST.X test fixture from app/src/test/resources;
 * it is embedded here only so the debug simulation harness can exercise the
 * test-only flow without shipping synthetic rules in production artifacts.
 */
object SimplexDebugFixture {
    val evaluationDate: LocalDate = LocalDate.parse("2026-12-15")

    val snapshot: TestPolicySnapshot by lazy {
        val result = SimplexPolicyLoader.loadTestFixture(payloadBytes(), manifestBytes())
        when (result) {
            is PolicyLoadResult.Loaded -> result.snapshot as TestPolicySnapshot
            is PolicyLoadResult.Rejected -> error("debug fixture rejected: ${result.issues}")
        }
    }

    val operator: OperatorContextSnapshot = OperatorContextSnapshot(
        contextRevision = "debug-fixture-ctx-1",
        issuingJurisdictionId = "TEST.X",
        operatingJurisdictionId = "TEST.X",
        presence = OperatingPresence.DOMESTIC,
        stationAuthorization = StationAuthorizationStatus.DECLARED_CURRENT,
        qualifications = listOf(
            QualificationDeclaration(
                issuerJurisdictionId = "TEST.X",
                qualificationId = "Q1",
                evidenceKind = EvidenceKind.DECLARED,
                status = CredentialStatus.DECLARED_VALID,
                validity = ValidityKnowledge.Indeterminate,
            ),
        ),
    )

    val capabilities: RadioCapabilities by lazy {
        val base = RadioCapabilitiesCatalog.forModel(RadioModel.BAOFENG_UV5R)
        base.copy(
            frequencyBandsHz = listOf(10L..2_000_000_000L),
            tuningStepsKhz = listOf(0.01, 5.0),
        )
    }

    fun configuration(): RadioConfiguration = RadioConfiguration(
        model = capabilities.model,
        capabilities = capabilities,
        channels = listOf(
            RadioChannel(
                location = 0,
                name = "TEST1",
                rxFrequencyHz = 1400L,
                duplex = Duplex.SIMPLEX,
                toneMode = ToneMode.NONE,
                mode = ChannelMode.FM,
                tuningStepKhz = 0.01,
                power = PowerLevel.HIGH,
                comment = "Synthetic test fixture",
            ),
            RadioChannel(
                location = 3,
                name = "CALL",
                rxFrequencyHz = 1200L,
                duplex = Duplex.SIMPLEX,
                toneMode = ToneMode.TONE,
                txToneHz = 100.0,
                mode = ChannelMode.FM,
                tuningStepKhz = 0.01,
                power = PowerLevel.LOW,
                comment = "Calling fixture",
            ),
            RadioChannel(
                location = 5,
                name = "RPT",
                rxFrequencyHz = 1300L,
                duplex = Duplex.PLUS,
                offsetHz = 100L,
                toneMode = ToneMode.NONE,
                mode = ChannelMode.FM,
                tuningStepKhz = 0.01,
                power = PowerLevel.LOW,
            ),
        ),
        settings = listOf(RadioSettingField("squelch", "Squelch", 3, 0, 9)),
    )

    fun environment(): SimplexAssistantEnvironment = SimplexAssistantEnvironment(
        policy = SimplexPolicySupply.Available(
            snapshot = snapshot,
            purpose = EvaluationPurpose.TEST,
            testOnly = true,
        ),
        evaluationDate = evaluationDate,
        adapterFactory = { capabilities -> ExistingRadioConfigurationAdapter(capabilities) },
        testFixture = true,
        profileSetupEnabled = false,
        fixedOperator = operator,
    )

    fun unavailableEnvironment(): SimplexAssistantEnvironment = SimplexAssistantEnvironment(
        policy = SimplexPolicySupply.Unavailable(
            listOf(
                org.hamconfig.simplex.ReasonCode.SEARCH_POLICY_UNAVAILABLE,
                org.hamconfig.simplex.ReasonCode.POLICY_NOT_QUALIFIED,
            ),
        ),
        evaluationDate = evaluationDate,
        adapterFactory = { capabilities -> ExistingRadioConfigurationAdapter(capabilities) },
        testFixture = false,
        profileSetupEnabled = false,
        fixedOperator = operator,
    )

    private fun payloadBytes(): ByteArray = Base64.getDecoder().decode(PAYLOAD_BASE64)

    private fun manifestBytes(): ByteArray = Base64.getDecoder().decode(MANIFEST_BASE64)

    private const val PAYLOAD_BASE64 =
        "ewogICJzb3VyY2VzIjogWwogICAgewogICAgICAiaWQiOiAiVEVTVC5TUkMuTk9NSU5BTCIsCiAgICAgICJkb2N1bWVudCI6ICJT" +
        "eW50aGV0aWMgbm9taW5hbCBzaW1wbGV4IGZpeHR1cmUiLAogICAgICAicmV2aXNpb24iOiAidjEiLAogICAgICAibG9jYXRvciI6" +
        "ICJ0ZXN0LW9ubHkgZml4dHVyZSIKICAgIH0sCiAgICB7CiAgICAgICJpZCI6ICJURVNULlNSQy5HVUFSRCIsCiAgICAgICJkb2N1" +
        "bWVudCI6ICJTeW50aGV0aWMgZ3VhcmQgYW5kIGFwcGxpY2F0aW9uIGZpeHR1cmUiLAogICAgICAicmV2aXNpb24iOiAidjEiLAog" +
        "ICAgICAibG9jYXRvciI6ICJ0ZXN0LW9ubHkgZml4dHVyZSIKICAgIH0sCiAgICB7CiAgICAgICJpZCI6ICJURVNULlNSQy5QT1dF" +
        "UiIsCiAgICAgICJkb2N1bWVudCI6ICJTeW50aGV0aWMgcG93ZXIgb2JsaWdhdGlvbiBmaXh0dXJlIiwKICAgICAgInJldmlzaW9u" +
        "IjogInYxIiwKICAgICAgImxvY2F0b3IiOiAidGVzdC1vbmx5IGZpeHR1cmUiCiAgICB9LAogICAgewogICAgICAiaWQiOiAiVEVT" +
        "VC5TUkMuU1BFQ1RSVU0iLAogICAgICAiZG9jdW1lbnQiOiAiU3ludGhldGljIG9jY3VwaWVkLXNwZWN0cnVtIG9ibGlnYXRpb24g" +
        "Zml4dHVyZSIsCiAgICAgICJyZXZpc2lvbiI6ICJ2MSIsCiAgICAgICJsb2NhdG9yIjogInRlc3Qtb25seSBmaXh0dXJlIgogICAg" +
        "fQogIF0sCiAgImNvdmVyYWdlIjogWwogICAgewogICAgICAiaWQiOiAiQ09WLk1BSU4iLAogICAgICAianVyaXNkaWN0aW9uSWQi" +
        "OiAiVEVTVC5YIiwKICAgICAgInN1YmFyZWFJZCI6IG51bGwsCiAgICAgICJmcmVxdWVuY3lJbnRlcnZhbHMiOiBbCiAgICAgICAg" +
        "ewogICAgICAgICAgImxvd0h6IjogMTAwMCwKICAgICAgICAgICJsb3dJbmNsdXNpdmUiOiB0cnVlLAogICAgICAgICAgImhpZ2hI" +
        "eiI6IDE2MDAsCiAgICAgICAgICAiaGlnaEluY2x1c2l2ZSI6IGZhbHNlCiAgICAgICAgfQogICAgICBdLAogICAgICAibW9kZXMi" +
        "OiBbIkFOQUxPR19GTSJdLAogICAgICAiYXBwbGljYXRpb25zIjogWyJTSU1QTEVYX0NPTlZFUlNBVElPTiIsICJDQUxMSU5HIl0s" +
        "CiAgICAgICJxdWFsaWZpY2F0aW9uU2VsZWN0b3IiOiB7CiAgICAgICAgImtpbmQiOiAiQU5ZIiwKICAgICAgICAicmVmcyI6IFtd" +
        "CiAgICAgIH0sCiAgICAgICJ0ZXJyaXRvcmlhbENvbmRpdGlvbiI6ICJET01FU1RJQyIsCiAgICAgICJkaW1lbnNpb25zIjogWyJB" +
        "VFRSSUJVVElPTiIsICJQUklWSUxFR0UiLCAiRU1JU1NJT04iLCAiQVBQTElDQVRJT04iLCAiQ09ORElUSU9OUyJdLAogICAgICAi" +
        "Y29tcGxldGVuZXNzIjogIkVYSEFVU1RJVkUiLAogICAgICAiYWJzZW5jZVNlbWFudGljcyI6ICJVTktOT1dOIiwKICAgICAgInNv" +
        "dXJjZVJlZnMiOiBbIlRFU1QuU1JDLk5PTUlOQUwiXQogICAgfSwKICAgIHsKICAgICAgImlkIjogIkNPVi5QQVJUSUFMIiwKICAg" +
        "ICAgImp1cmlzZGljdGlvbklkIjogIlRFU1QuWCIsCiAgICAgICJzdWJhcmVhSWQiOiBudWxsLAogICAgICAiZnJlcXVlbmN5SW50" +
        "ZXJ2YWxzIjogWwogICAgICAgIHsKICAgICAgICAgICJsb3dIeiI6IDE2MDAsCiAgICAgICAgICAibG93SW5jbHVzaXZlIjogdHJ1" +
        "ZSwKICAgICAgICAgICJoaWdoSHoiOiAyMDAwLAogICAgICAgICAgImhpZ2hJbmNsdXNpdmUiOiBmYWxzZQogICAgICAgIH0KICAg" +
        "ICAgXSwKICAgICAgIm1vZGVzIjogWyJBTkFMT0dfRk0iXSwKICAgICAgImFwcGxpY2F0aW9ucyI6IFsiU0lNUExFWF9DT05WRVJT" +
        "QVRJT04iLCAiQ0FMTElORyJdLAogICAgICAicXVhbGlmaWNhdGlvblNlbGVjdG9yIjogewogICAgICAgICJraW5kIjogIkFOWSIs" +
        "CiAgICAgICAgInJlZnMiOiBbXQogICAgICB9LAogICAgICAidGVycml0b3JpYWxDb25kaXRpb24iOiAiRE9NRVNUSUMiLAogICAg" +
        "ICAiZGltZW5zaW9ucyI6IFsiQVRUUklCVVRJT04iLCAiUFJJVklMRUdFIiwgIkVNSVNTSU9OIiwgIkFQUExJQ0FUSU9OIiwgIkNP" +
        "TkRJVElPTlMiXSwKICAgICAgImNvbXBsZXRlbmVzcyI6ICJQQVJUSUFMIiwKICAgICAgImFic2VuY2VTZW1hbnRpY3MiOiAiVU5L" +
        "Tk9XTiIsCiAgICAgICJzb3VyY2VSZWZzIjogWyJURVNULlNSQy5OT01JTkFMIl0KICAgIH0KICBdLAogICJydWxlcyI6IFsKICAg" +
        "IHsKICAgICAgImlkIjogIlIuQVRUUi5BTExPVyIsCiAgICAgICJkaW1lbnNpb24iOiAiQVRUUklCVVRJT04iLAogICAgICAiZWZm" +
        "ZWN0IjogIkFMTE9XIiwKICAgICAgImJpbmRpbmciOiAiQklORElORyIsCiAgICAgICJzb3VyY2VSZWZzIjogWyJURVNULlNSQy5O" +
        "T01JTkFMIl0sCiAgICAgICJzY29wZSI6IHsKICAgICAgICAianVyaXNkaWN0aW9uSWQiOiAiVEVTVC5YIiwKICAgICAgICAic3Vi" +
        "YXJlYUlkIjogbnVsbCwKICAgICAgICAiZnJlcXVlbmN5SW50ZXJ2YWxzIjogWwogICAgICAgICAgewogICAgICAgICAgICAibG93" +
        "SHoiOiAxMDAwLAogICAgICAgICAgICAibG93SW5jbHVzaXZlIjogdHJ1ZSwKICAgICAgICAgICAgImhpZ2hIeiI6IDE2MDAsCiAg" +
        "ICAgICAgICAgICJoaWdoSW5jbHVzaXZlIjogZmFsc2UKICAgICAgICAgIH0KICAgICAgICBdLAogICAgICAgICJtb2RlcyI6IFsi" +
        "QU5BTE9HX0ZNIl0sCiAgICAgICAgImFwcGxpY2F0aW9ucyI6IFsiU0lNUExFWF9DT05WRVJTQVRJT04iLCAiQ0FMTElORyJdLAog" +
        "ICAgICAgICJxdWFsaWZpY2F0aW9uUmVxdWlyZW1lbnQiOiB7CiAgICAgICAgICAia2luZCI6ICJVTlJFU1RSSUNURUQiLAogICAg" +
        "ICAgICAgInJlZnMiOiBbXQogICAgICAgIH0sCiAgICAgICAgInRlcnJpdG9yaWFsQ29uZGl0aW9uIjogIkRPTUVTVElDIiwKICAg" +
        "ICAgICAicmVxdWlyZWRDb25kaXRpb25zIjogW10KICAgICAgfQogICAgfSwKICAgIHsKICAgICAgImlkIjogIlIuUFJJVi5BTExP" +
        "Vy5RMSIsCiAgICAgICJkaW1lbnNpb24iOiAiUFJJVklMRUdFIiwKICAgICAgImVmZmVjdCI6ICJBTExPVyIsCiAgICAgICJiaW5k" +
        "aW5nIjogIkJJTkRJTkciLAogICAgICAic291cmNlUmVmcyI6IFsiVEVTVC5TUkMuTk9NSU5BTCJdLAogICAgICAic2NvcGUiOiB7" +
        "CiAgICAgICAgImp1cmlzZGljdGlvbklkIjogIlRFU1QuWCIsCiAgICAgICAgInN1YmFyZWFJZCI6IG51bGwsCiAgICAgICAgImZy" +
        "ZXF1ZW5jeUludGVydmFscyI6IFsKICAgICAgICAgIHsKICAgICAgICAgICAgImxvd0h6IjogMTAwMCwKICAgICAgICAgICAgImxv" +
        "d0luY2x1c2l2ZSI6IHRydWUsCiAgICAgICAgICAgICJoaWdoSHoiOiAxNjAwLAogICAgICAgICAgICAiaGlnaEluY2x1c2l2ZSI6" +
        "IGZhbHNlCiAgICAgICAgICB9CiAgICAgICAgXSwKICAgICAgICAibW9kZXMiOiBbIkFOQUxPR19GTSJdLAogICAgICAgICJhcHBs" +
        "aWNhdGlvbnMiOiBbIlNJTVBMRVhfQ09OVkVSU0FUSU9OIiwgIkNBTExJTkciXSwKICAgICAgICAicXVhbGlmaWNhdGlvblJlcXVp" +
        "cmVtZW50IjogewogICAgICAgICAgImtpbmQiOiAiQU5ZX09GIiwKICAgICAgICAgICJyZWZzIjogWwogICAgICAgICAgICB7CiAg" +
        "ICAgICAgICAgICAgImlzc3Vlckp1cmlzZGljdGlvbklkIjogIlRFU1QuWCIsCiAgICAgICAgICAgICAgInF1YWxpZmljYXRpb25J" +
        "ZCI6ICJRMSIKICAgICAgICAgICAgfQogICAgICAgICAgXQogICAgICAgIH0sCiAgICAgICAgInRlcnJpdG9yaWFsQ29uZGl0aW9u" +
        "IjogIkRPTUVTVElDIiwKICAgICAgICAicmVxdWlyZWRDb25kaXRpb25zIjogW10KICAgICAgfQogICAgfSwKICAgIHsKICAgICAg" +
        "ImlkIjogIlIuRU1JVC5BTExPVyIsCiAgICAgICJkaW1lbnNpb24iOiAiRU1JU1NJT04iLAogICAgICAiZWZmZWN0IjogIkFMTE9X" +
        "IiwKICAgICAgImJpbmRpbmciOiAiQklORElORyIsCiAgICAgICJzb3VyY2VSZWZzIjogWyJURVNULlNSQy5OT01JTkFMIl0sCiAg" +
        "ICAgICJzY29wZSI6IHsKICAgICAgICAianVyaXNkaWN0aW9uSWQiOiAiVEVTVC5YIiwKICAgICAgICAic3ViYXJlYUlkIjogbnVs" +
        "bCwKICAgICAgICAiZnJlcXVlbmN5SW50ZXJ2YWxzIjogWwogICAgICAgICAgewogICAgICAgICAgICAibG93SHoiOiAxMDAwLAog" +
        "ICAgICAgICAgICAibG93SW5jbHVzaXZlIjogdHJ1ZSwKICAgICAgICAgICAgImhpZ2hIeiI6IDE2MDAsCiAgICAgICAgICAgICJo" +
        "aWdoSW5jbHVzaXZlIjogZmFsc2UKICAgICAgICAgIH0KICAgICAgICBdLAogICAgICAgICJtb2RlcyI6IFsiQU5BTE9HX0ZNIl0s" +
        "CiAgICAgICAgImFwcGxpY2F0aW9ucyI6IFsiU0lNUExFWF9DT05WRVJTQVRJT04iLCAiQ0FMTElORyJdLAogICAgICAgICJxdWFs" +
        "aWZpY2F0aW9uUmVxdWlyZW1lbnQiOiB7CiAgICAgICAgICAia2luZCI6ICJVTlJFU1RSSUNURUQiLAogICAgICAgICAgInJlZnMi" +
        "OiBbXQogICAgICAgIH0sCiAgICAgICAgInRlcnJpdG9yaWFsQ29uZGl0aW9uIjogIkRPTUVTVElDIiwKICAgICAgICAicmVxdWly" +
        "ZWRDb25kaXRpb25zIjogW10KICAgICAgfQogICAgfSwKICAgIHsKICAgICAgImlkIjogIlIuQVBQUy5BTExPVyIsCiAgICAgICJk" +
        "aW1lbnNpb24iOiAiQVBQTElDQVRJT04iLAogICAgICAiZWZmZWN0IjogIkFMTE9XIiwKICAgICAgImJpbmRpbmciOiAiQklORElO" +
        "RyIsCiAgICAgICJzb3VyY2VSZWZzIjogWyJURVNULlNSQy5OT01JTkFMIl0sCiAgICAgICJzY29wZSI6IHsKICAgICAgICAianVy" +
        "aXNkaWN0aW9uSWQiOiAiVEVTVC5YIiwKICAgICAgICAic3ViYXJlYUlkIjogbnVsbCwKICAgICAgICAiZnJlcXVlbmN5SW50ZXJ2" +
        "YWxzIjogWwogICAgICAgICAgewogICAgICAgICAgICAibG93SHoiOiAxMTAwLAogICAgICAgICAgICAibG93SW5jbHVzaXZlIjog" +
        "dHJ1ZSwKICAgICAgICAgICAgImhpZ2hIeiI6IDEzMDAsCiAgICAgICAgICAgICJoaWdoSW5jbHVzaXZlIjogZmFsc2UKICAgICAg" +
        "ICAgIH0sCiAgICAgICAgICB7CiAgICAgICAgICAgICJsb3dIeiI6IDEzMDAsCiAgICAgICAgICAgICJsb3dJbmNsdXNpdmUiOiB0" +
        "cnVlLAogICAgICAgICAgICAiaGlnaEh6IjogMTUwMCwKICAgICAgICAgICAgImhpZ2hJbmNsdXNpdmUiOiBmYWxzZQogICAgICAg" +
        "ICAgfQogICAgICAgIF0sCiAgICAgICAgIm1vZGVzIjogWyJBTkFMT0dfRk0iXSwKICAgICAgICAiYXBwbGljYXRpb25zIjogWyJT" +
        "SU1QTEVYX0NPTlZFUlNBVElPTiIsICJDQUxMSU5HIl0sCiAgICAgICAgInF1YWxpZmljYXRpb25SZXF1aXJlbWVudCI6IHsKICAg" +
        "ICAgICAgICJraW5kIjogIlVOUkVTVFJJQ1RFRCIsCiAgICAgICAgICAicmVmcyI6IFtdCiAgICAgICAgfSwKICAgICAgICAidGVy" +
        "cml0b3JpYWxDb25kaXRpb24iOiAiRE9NRVNUSUMiLAogICAgICAgICJyZXF1aXJlZENvbmRpdGlvbnMiOiBbXQogICAgICB9CiAg" +
        "ICB9LAogICAgewogICAgICAiaWQiOiAiUi5BUFBTLkRFTlkuR1VBUkQiLAogICAgICAiZGltZW5zaW9uIjogIkFQUExJQ0FUSU9O" +
        "IiwKICAgICAgImVmZmVjdCI6ICJERU5ZIiwKICAgICAgImJpbmRpbmciOiAiQklORElORyIsCiAgICAgICJzb3VyY2VSZWZzIjog" +
        "WyJURVNULlNSQy5HVUFSRCJdLAogICAgICAic2NvcGUiOiB7CiAgICAgICAgImp1cmlzZGljdGlvbklkIjogIlRFU1QuWCIsCiAg" +
        "ICAgICAgInN1YmFyZWFJZCI6IG51bGwsCiAgICAgICAgImZyZXF1ZW5jeUludGVydmFscyI6IFsKICAgICAgICAgIHsKICAgICAg" +
        "ICAgICAgImxvd0h6IjogMTUwMCwKICAgICAgICAgICAgImxvd0luY2x1c2l2ZSI6IHRydWUsCiAgICAgICAgICAgICJoaWdoSHoi" +
        "OiAxNTEwLAogICAgICAgICAgICAiaGlnaEluY2x1c2l2ZSI6IGZhbHNlCiAgICAgICAgICB9CiAgICAgICAgXSwKICAgICAgICAi" +
        "bW9kZXMiOiBbIkFOQUxPR19GTSJdLAogICAgICAgICJhcHBsaWNhdGlvbnMiOiBbIlNJTVBMRVhfQ09OVkVSU0FUSU9OIiwgIkNB" +
        "TExJTkciXSwKICAgICAgICAicXVhbGlmaWNhdGlvblJlcXVpcmVtZW50IjogewogICAgICAgICAgImtpbmQiOiAiVU5SRVNUUklD" +
        "VEVEIiwKICAgICAgICAgICJyZWZzIjogW10KICAgICAgICB9LAogICAgICAgICJ0ZXJyaXRvcmlhbENvbmRpdGlvbiI6ICJET01F" +
        "U1RJQyIsCiAgICAgICAgInJlcXVpcmVkQ29uZGl0aW9ucyI6IFtdCiAgICAgIH0KICAgIH0sCiAgICB7CiAgICAgICJpZCI6ICJS" +
        "LkFQUFMuREVOWS5TQVRFTExJVEUiLAogICAgICAiZGltZW5zaW9uIjogIkFQUExJQ0FUSU9OIiwKICAgICAgImVmZmVjdCI6ICJE" +
        "RU5ZIiwKICAgICAgImJpbmRpbmciOiAiQklORElORyIsCiAgICAgICJzb3VyY2VSZWZzIjogWyJURVNULlNSQy5HVUFSRCJdLAog" +
        "ICAgICAic2NvcGUiOiB7CiAgICAgICAgImp1cmlzZGljdGlvbklkIjogIlRFU1QuWCIsCiAgICAgICAgInN1YmFyZWFJZCI6IG51" +
        "bGwsCiAgICAgICAgImZyZXF1ZW5jeUludGVydmFscyI6IFsKICAgICAgICAgIHsKICAgICAgICAgICAgImxvd0h6IjogMTUxMCwK" +
        "ICAgICAgICAgICAgImxvd0luY2x1c2l2ZSI6IHRydWUsCiAgICAgICAgICAgICJoaWdoSHoiOiAxNjAwLAogICAgICAgICAgICAi" +
        "aGlnaEluY2x1c2l2ZSI6IGZhbHNlCiAgICAgICAgICB9CiAgICAgICAgXSwKICAgICAgICAibW9kZXMiOiBbIkFOQUxPR19GTSJd" +
        "LAogICAgICAgICJhcHBsaWNhdGlvbnMiOiBbIlNJTVBMRVhfQ09OVkVSU0FUSU9OIiwgIkNBTExJTkciXSwKICAgICAgICAicXVh" +
        "bGlmaWNhdGlvblJlcXVpcmVtZW50IjogewogICAgICAgICAgImtpbmQiOiAiVU5SRVNUUklDVEVEIiwKICAgICAgICAgICJyZWZz" +
        "IjogW10KICAgICAgICB9LAogICAgICAgICJ0ZXJyaXRvcmlhbENvbmRpdGlvbiI6ICJET01FU1RJQyIsCiAgICAgICAgInJlcXVp" +
        "cmVkQ29uZGl0aW9ucyI6IFtdCiAgICAgIH0KICAgIH0sCiAgICB7CiAgICAgICJpZCI6ICJSLkNPTkQuUkVRVUlSRSIsCiAgICAg" +
        "ICJkaW1lbnNpb24iOiAiQ09ORElUSU9OUyIsCiAgICAgICJlZmZlY3QiOiAiUkVRVUlSRSIsCiAgICAgICJiaW5kaW5nIjogIkJJ" +
        "TkRJTkciLAogICAgICAic291cmNlUmVmcyI6IFsiVEVTVC5TUkMuTk9NSU5BTCJdLAogICAgICAic2NvcGUiOiB7CiAgICAgICAg" +
        "Imp1cmlzZGljdGlvbklkIjogIlRFU1QuWCIsCiAgICAgICAgInN1YmFyZWFJZCI6IG51bGwsCiAgICAgICAgImZyZXF1ZW5jeUlu" +
        "dGVydmFscyI6IFsKICAgICAgICAgIHsKICAgICAgICAgICAgImxvd0h6IjogMTAwMCwKICAgICAgICAgICAgImxvd0luY2x1c2l2" +
        "ZSI6IHRydWUsCiAgICAgICAgICAgICJoaWdoSHoiOiAxNjAwLAogICAgICAgICAgICAiaGlnaEluY2x1c2l2ZSI6IGZhbHNlCiAg" +
        "ICAgICAgICB9CiAgICAgICAgXSwKICAgICAgICAibW9kZXMiOiBbIkFOQUxPR19GTSJdLAogICAgICAgICJhcHBsaWNhdGlvbnMi" +
        "OiBbIlNJTVBMRVhfQ09OVkVSU0FUSU9OIiwgIkNBTExJTkciXSwKICAgICAgICAicXVhbGlmaWNhdGlvblJlcXVpcmVtZW50Ijog" +
        "ewogICAgICAgICAgImtpbmQiOiAiVU5SRVNUUklDVEVEIiwKICAgICAgICAgICJyZWZzIjogW10KICAgICAgICB9LAogICAgICAg" +
        "ICJ0ZXJyaXRvcmlhbENvbmRpdGlvbiI6ICJET01FU1RJQyIsCiAgICAgICAgInJlcXVpcmVkQ29uZGl0aW9ucyI6IFtdCiAgICAg" +
        "IH0KICAgIH0sCiAgICB7CiAgICAgICJpZCI6ICJSLlBPV0VSLlJFUVVJUkUiLAogICAgICAiZGltZW5zaW9uIjogIlBPV0VSIiwK" +
        "ICAgICAgImVmZmVjdCI6ICJSRVFVSVJFIiwKICAgICAgImJpbmRpbmciOiAiQklORElORyIsCiAgICAgICJzb3VyY2VSZWZzIjog" +
        "WyJURVNULlNSQy5QT1dFUiJdLAogICAgICAic2NvcGUiOiB7CiAgICAgICAgImp1cmlzZGljdGlvbklkIjogIlRFU1QuWCIsCiAg" +
        "ICAgICAgInN1YmFyZWFJZCI6IG51bGwsCiAgICAgICAgImZyZXF1ZW5jeUludGVydmFscyI6IFsKICAgICAgICAgIHsKICAgICAg" +
        "ICAgICAgImxvd0h6IjogMTEwMCwKICAgICAgICAgICAgImxvd0luY2x1c2l2ZSI6IHRydWUsCiAgICAgICAgICAgICJoaWdoSHoi" +
        "OiAxNTAwLAogICAgICAgICAgICAiaGlnaEluY2x1c2l2ZSI6IGZhbHNlCiAgICAgICAgICB9CiAgICAgICAgXSwKICAgICAgICAi" +
        "bW9kZXMiOiBbIkFOQUxPR19GTSJdLAogICAgICAgICJhcHBsaWNhdGlvbnMiOiBbIlNJTVBMRVhfQ09OVkVSU0FUSU9OIiwgIkNB" +
        "TExJTkciXSwKICAgICAgICAicXVhbGlmaWNhdGlvblJlcXVpcmVtZW50IjogewogICAgICAgICAgImtpbmQiOiAiVU5SRVNUUklD" +
        "VEVEIiwKICAgICAgICAgICJyZWZzIjogW10KICAgICAgICB9LAogICAgICAgICJ0ZXJyaXRvcmlhbENvbmRpdGlvbiI6ICJET01F" +
        "U1RJQyIsCiAgICAgICAgInJlcXVpcmVkQ29uZGl0aW9ucyI6IFtdCiAgICAgIH0KICAgIH0sCiAgICB7CiAgICAgICJpZCI6ICJS" +
        "LlNQRUNUUlVNLlJFUVVJUkUiLAogICAgICAiZGltZW5zaW9uIjogIk9DQ1VQSUVEX1NQRUNUUlVNIiwKICAgICAgImVmZmVjdCI6" +
        "ICJSRVFVSVJFIiwKICAgICAgImJpbmRpbmciOiAiQklORElORyIsCiAgICAgICJzb3VyY2VSZWZzIjogWyJURVNULlNSQy5TUEVD" +
        "VFJVTSJdLAogICAgICAic2NvcGUiOiB7CiAgICAgICAgImp1cmlzZGljdGlvbklkIjogIlRFU1QuWCIsCiAgICAgICAgInN1YmFy" +
        "ZWFJZCI6IG51bGwsCiAgICAgICAgImZyZXF1ZW5jeUludGVydmFscyI6IFsKICAgICAgICAgIHsKICAgICAgICAgICAgImxvd0h6" +
        "IjogMTEwMCwKICAgICAgICAgICAgImxvd0luY2x1c2l2ZSI6IHRydWUsCiAgICAgICAgICAgICJoaWdoSHoiOiAxNTAwLAogICAg" +
        "ICAgICAgICAiaGlnaEluY2x1c2l2ZSI6IGZhbHNlCiAgICAgICAgICB9CiAgICAgICAgXSwKICAgICAgICAibW9kZXMiOiBbIkFO" +
        "QUxPR19GTSJdLAogICAgICAgICJhcHBsaWNhdGlvbnMiOiBbIlNJTVBMRVhfQ09OVkVSU0FUSU9OIiwgIkNBTExJTkciXSwKICAg" +
        "ICAgICAicXVhbGlmaWNhdGlvblJlcXVpcmVtZW50IjogewogICAgICAgICAgImtpbmQiOiAiVU5SRVNUUklDVEVEIiwKICAgICAg" +
        "ICAgICJyZWZzIjogW10KICAgICAgICB9LAogICAgICAgICJ0ZXJyaXRvcmlhbENvbmRpdGlvbiI6ICJET01FU1RJQyIsCiAgICAg" +
        "ICAgInJlcXVpcmVkQ29uZGl0aW9ucyI6IFtdCiAgICAgIH0KICAgIH0KICBdCn0K"

    private const val MANIFEST_BASE64 =
        "ewogICJzY2hlbWFWZXJzaW9uIjogMSwKICAicnVsZXNldElkIjogIlRFU1QuWCIsCiAgInJldmlzaW9uIjogIjEiLAogICJyZWxl" +
        "YXNlQ2hhbm5lbCI6ICJURVNUX0ZJWFRVUkUiLAogICJxdWFsaWZpY2F0aW9uU3RhdHVzIjogIlFVQUxJRklFRCIsCiAgImVkaXRv" +
        "cmlhbFN0YXR1cyI6ICJDVVJSRU5UIiwKICAianVyaXNkaWN0aW9ucyI6IFsKICAgICJURVNULlgiCiAgXSwKICAiZWZmZWN0aXZl" +
        "RnJvbSI6ICIyMDI2LTAxLTAxIiwKICAiZWZmZWN0aXZlVG8iOiBudWxsLAogICJyZXZpZXdlZEF0IjogIjIwMjYtMTItMzEiLAog" +
        "ICJyZXZpZXdEdWVBdCI6ICIyMDI3LTEyLTMxIiwKICAic291cmNlUmVmcyI6IFsKICAgICJURVNULlNSQy5OT01JTkFMIiwKICAg" +
        "ICJURVNULlNSQy5HVUFSRCIsCiAgICAiVEVTVC5TUkMuUE9XRVIiLAogICAgIlRFU1QuU1JDLlNQRUNUUlVNIgogIF0sCiAgInBh" +
        "eWxvYWRTaGEyNTYiOiAiMWRiOWJkMjk2YWJmMzhmNWZkMzM2YjQwMDA3YmQxMzQzYTA3ZjFjMzRlYjg5ZDQ1YmJkZjZmZGU5NmM3" +
        "MThlZiIKfQo="
}
