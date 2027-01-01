package org.hamconfig.diagnostics

import org.hamconfig.config.ChirpCsv
import org.hamconfig.config.RadioCapabilitiesCatalog
import org.hamconfig.config.RadioChannel
import org.hamconfig.config.RadioConfiguration
import org.hamconfig.config.RadioSettingField
import org.hamconfig.radio.RadioModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvImportPlannerTest {
    private val model = RadioModel.BAOFENG_UV5R
    private val current = RadioConfiguration(
        model = model,
        capabilities = RadioCapabilitiesCatalog.forModel(model),
        channels = listOf(
            RadioChannel(1, "EDIT001", 462_125_000L),
            RadioChannel(4, "KEEP", 146_520_000L),
        ),
        settings = listOf(RadioSettingField("squelch", "Squelch", 8, 0, 9)),
    )
    private val imported = listOf(
        RadioChannel(1, "IMPORT1", 462_600_000L, comment = "quoted, \"note\""),
        RadioChannel(2, "NEW", 146_940_010L),
    )
    private val csv = ChirpCsv.export(current.copy(channels = imported))

    @Test
    fun `preview identifies occupied slots without mutating the draft and modes retain edited settings`() {
        val previous = current.copy(channels = current.channels.toList(), settings = current.settings.toList())
        val preview = CsvImportPlanner.preview(csv, current, 4)
        assertTrue(preview.issues.isEmpty())
        assertEquals(imported, preview.imported)
        assertEquals(listOf(current.channels.first()), preview.conflicts)
        val merged = checkNotNull(preview.candidate(CsvImportMode.MERGE, current, 4))
        val replaced = checkNotNull(preview.candidate(CsvImportMode.REPLACE, current, 4))
        assertEquals(imported + current.channels.last(), merged.channels)
        assertEquals(imported, replaced.channels)
        assertEquals(previous.settings, merged.settings)
        assertEquals(previous.settings, replaced.settings)
        assertEquals(previous, current)
    }

    @Test
    fun `stale preview cannot replace a different draft or source revision`() {
        val preview = CsvImportPlanner.preview(csv, current, 4)
        for (mode in CsvImportMode.entries) {
            assertNull(preview.candidate(mode, current, 5))
            assertNull(preview.candidate(mode, current.copy(channels = emptyList()), 4))
            assertNull(preview.candidate(mode, null, 4))
        }
    }

    @Test
    fun `malformed duplicate and unsupported rows block both modes without partial import`() {
        val header = ChirpCsv.header.joinToString(",")
        for (text in listOf(
            "", "wrong,header\n1,2", header,
            "$header\n1,OK,146.520\n1,DUP,146.530",
            "$header\n1,OK,146.520\n2,BAD,1146.940",
            "$header\n1,OK,146.520\n2,BAD,136.1,-,0.600",
            "$header\n1,OK,146.520\n128,BAD,146.530",
            "$header\n1,OK,146.520\n2,BAD,146.530,,,,,,,,,,WFM",
            "$header\n1,OK,146.520\n2,\"unterminated",
        )) {
            val preview = CsvImportPlanner.preview(text, current, 4)
            assertTrue(text, preview.issues.isNotEmpty())
            assertTrue(preview.imported.isEmpty())
            for (mode in CsvImportMode.entries) assertNull(preview.candidate(mode, current, 4))
        }
        assertEquals("EDIT001", current.channels.first().name)
        assertEquals(8, current.settings.single().value)
    }

    @Test
    fun `RT85 preview validates its own frequency and memory limits`() {
        val rt = RadioModel.RETE_VIS_RT85
        val config = current.copy(model = rt, capabilities = RadioCapabilitiesCatalog.forModel(rt))
        val header = ChirpCsv.header.joinToString(",")
        val valid = CsvImportPlanner.preview("$header\n200,RT,480.000", config, 1)
        assertEquals(200, valid.imported.single().location)
        val invalid = CsvImportPlanner.preview("$header\n0,BAD,490.000", config, 1)
        assertTrue(invalid.issues.size >= 2)
        assertNull(invalid.candidate(CsvImportMode.MERGE, config, 1))
    }
}
