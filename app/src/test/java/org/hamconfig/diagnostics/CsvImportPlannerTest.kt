package org.hamconfig.diagnostics

import org.hamconfig.config.RadioCapabilitiesCatalog
import org.hamconfig.config.RadioChannel
import org.hamconfig.config.RadioConfiguration
import org.hamconfig.config.RadioSettingField
import org.hamconfig.radio.RadioModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CsvImportPlannerTest {
    private fun configuration(channelName: String, squelch: Int) = RadioConfiguration(
        model = RadioModel.BAOFENG_UV5R,
        capabilities = RadioCapabilitiesCatalog.forModel(RadioModel.BAOFENG_UV5R),
        channels = listOf(
            RadioChannel(
                location = 1,
                name = channelName,
                rxFrequencyHz = 462_125_000L,
            ),
        ),
        settings = listOf(
            RadioSettingField("squelch", "Squelch", squelch, 0, 9),
        ),
    )

    @Test
    fun `discard and continue uses clean source settings when replacing channels`() {
        val source = configuration("SOURCE01", 2)
        val dirty = configuration("EDIT001", 8)
        val csv = "Location,Name,Frequency,Duplex,Offset,Tone,rToneFreq,cToneFreq,DtcsCode,DtcsPolarity,Mode,TStep,Skip,Power,Comment\n" +
            "1,IMPORT1,462.600000,,0.000000,,88.5,88.5,23,NN,FM,5.00,,High,imported\n"

        val base = CsvImportPlanner.baseConfigurationForDecision(
            decision = DraftDecision.DISCARD_AND_CONTINUE,
            current = dirty,
            source = source,
        )
        val imported = CsvImportPlanner.buildImportedConfiguration(csv, base)

        assertEquals("IMPORT1", imported.channels.single().name)
        assertEquals(462_600_000L, imported.channels.single().rxFrequencyHz)
        assertEquals(2, imported.settings.single().value)
    }

    @Test
    fun `normal or saved draft import keeps current saved settings`() {
        val source = configuration("SOURCE01", 2)
        val current = configuration("EDIT001", 8)

        val base = CsvImportPlanner.baseConfigurationForDecision(
            decision = null,
            current = current,
            source = source,
        )

        assertEquals(8, base.settings.single().value)
        assertEquals("EDIT001", base.channels.single().name)
    }

    @Test
    fun `failed CSV replacement leaves existing dirty draft untouched`() {
        val dirty = configuration("EDIT001", 8)
        val beforeChannels = dirty.channels.toList()
        val beforeSettings = dirty.settings.toList()
        val invalidCsv = "not,a,valid,header\n1,2,3\n"

        assertThrows(Exception::class.java) {
            CsvImportPlanner.buildImportedConfiguration(invalidCsv, dirty)
        }

        assertEquals(beforeChannels, dirty.channels)
        assertEquals(beforeSettings, dirty.settings)
    }
}
