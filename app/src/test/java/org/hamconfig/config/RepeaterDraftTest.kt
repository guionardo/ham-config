package org.hamconfig.config

import org.hamconfig.radio.RadioModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class RepeaterDraftTest {
    private val pt = Locale.forLanguageTag("pt-BR")
    private val uv = configuration(RadioModel.BAOFENG_UV5R)
    private val rt = configuration(RadioModel.RETE_VIS_RT85)

    private fun configuration(model: RadioModel): RadioConfiguration {
        val caps = RadioCapabilitiesCatalog.forModel(model)
        val channel = RadioChannel(caps.locationRange.first, "CALL", 146_520_000L)
        return RadioConfiguration(model, caps, listOf(channel), emptyList())
    }

    @Test
    fun `manual shift survives frequency edits until suggestion is explicitly restored`() {
        val initial = checkNotNull(RepeaterDraft.start(uv, pt))
        val edited = initial.copy(automatic = false, direction = Duplex.PLUS, offset = "0,01251")
            .withFrequency("146,94001", pt)
        val result = edited.analyze(uv, pt)
        assertTrue(result.isValid)
        assertEquals(146_940_010L, result.candidate?.rxFrequencyHz)
        assertEquals(146_952_520L, result.candidate?.txFrequencyHz)
        assertEquals("146,95252", result.computedTxText)
        val suggested = edited.withSuggestion(pt)
        assertEquals(146_340_010L, suggested.analyze(uv, pt).candidate?.txFrequencyHz)
        val simplex = suggested.withFrequency("146,520", pt).analyze(uv, pt)
        assertEquals(0L, simplex.candidate?.offsetHz)
        assertEquals(simplex.candidate?.rxFrequencyHz, simplex.candidate?.txFrequencyHz)
    }

    @Test
    fun `invalid frequencies and occupied or out of range positions cannot pass review`() {
        val draft = checkNotNull(RepeaterDraft.start(rt, Locale.US))
        assertEquals("2", draft.position)
        for (position in listOf("", "1", "0", "201", "2.5")) {
            assertFalse(draft.copy(position = position).analyze(rt, Locale.US).isValid)
        }
        for (rx in listOf("146.940001", "500", "999999999999999999", "bad")) {
            assertFalse(draft.withFrequency(rx, Locale.US).analyze(rt, Locale.US).isValid)
        }
        val outOfBand = draft.withFrequency("1146.940", Locale.US).analyze(rt, Locale.US)
        assertFalse(outOfBand.isValid)
        assertTrue(outOfBand.issuesFor(ChannelEditorField.RX_FREQUENCY).isNotEmpty())
        assertTrue(outOfBand.issuesFor(ChannelEditorField.DUPLEX).isEmpty())
        val shifted = draft.copy(frequency = "136.1").analyze(rt, Locale.US)
        assertEquals(135_500_000L, shifted.candidate?.txFrequencyHz)
        assertFalse(shifted.isValid)
        assertTrue(shifted.issuesFor(ChannelEditorField.DUPLEX).isNotEmpty())
        assertTrue(shifted.issuesFor(ChannelEditorField.RX_FREQUENCY).isEmpty())
        assertFalse(draft.copy(offset = "0").analyze(rt, Locale.US).isValid)
        assertFalse(draft.copy(offset = "0.000001").analyze(rt, Locale.US).isValid)
        val full = rt.copy(channels = rt.capabilities.locationRange.map { rt.channels.first().copy(location = it) })
        assertNull(RepeaterDraft.start(full, Locale.US))
    }

    @Test
    fun `review respects model specific access options and clears unused values`() {
        val draft = checkNotNull(RepeaterDraft.start(uv, Locale.US))
            .copy(toneMode = ToneMode.DTCS, code = 645, polarity = "RN")
        assertTrue(draft.analyze(uv, Locale.US).isValid)
        assertFalse(draft.copy(position = "2").analyze(rt, Locale.US).isValid)
        val tone = draft.copy(toneMode = ToneMode.TSQL, tone = 62.5, position = "2")
        assertFalse(tone.analyze(uv, Locale.US).isValid)
        val result = tone.analyze(rt, Locale.US)
        assertTrue(result.isValid)
        val channel = checkNotNull(result.candidate)
        assertEquals(62.5, channel.rxToneHz, 0.0)
        assertEquals(62.5, channel.txToneHz, 0.0)
        assertEquals("NN", channel.dtcsPolarity)
        assertEquals(23, channel.dtcsCode)
    }

    @Test
    fun `preview and cancellation preserve previous draft and only opt in adds handset locator`() {
        val existing = uv.copy(channels = uv.channels.map { it.copy(comment = "previous edit") })
        val draft = checkNotNull(RepeaterDraft.start(existing, pt)).copy(comment = " hill ")
        assertEquals("hill", draft.analyze(existing, pt).candidate?.comment)
        val preview = draft.copy(handsetLocator = "GG66AA").analyze(existing, pt)
        assertEquals("GG66AA · hill", preview.candidate?.comment)
        assertEquals("previous edit", existing.channels.single().comment)
        val saved = ChannelListRules.saveChannel(existing, null, checkNotNull(preview.candidate))
            as ChannelSaveOutcome.Saved
        assertEquals(existing.channels.first(), saved.configuration.channels.first())
        assertEquals(2, saved.configuration.channels.size)
        assertTrue(ChannelListRules.saveChannel(saved.configuration, null, saved.channel) is ChannelSaveOutcome.Rejected)
    }
}
