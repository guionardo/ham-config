package org.hamconfig.config

import org.hamconfig.config.ChannelChange.Kind
import org.hamconfig.radio.RadioModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigurationDiffTest {
    private val model = RadioModel.BAOFENG_UV5R
    private val first = RadioChannel(1, "CALL", 146_520_000L)
    private val second = RadioChannel(2, "RPT", 147_000_000L, Duplex.PLUS, 600_000L)
    private val third = RadioChannel(3, "OLD", 440_000_000L)
    private val original = RadioConfiguration(
        model,
        RadioCapabilitiesCatalog.forModel(model),
        listOf(first, second, third),
        listOf(RadioSettingField("squelch", "Squelch", 3, 0, 9)),
    )

    @Test
    fun `review includes exact old and new channels and settings without counting moves twice`() {
        val moved = first.copy(location = 5)
        val modified = second.copy(offsetHz = 12_510L, comment = "edited")
        val added = RadioChannel(4, "NEW", 146_940_010L)
        val candidate = original.copy(channels = listOf(added, moved, modified)).withSettingValue("squelch", 8)!!
        val diff = checkNotNull(ConfigurationDiff.between(original, candidate))
        assertEquals(
            listOf(
                ChannelChange(first, moved),
                ChannelChange(second, modified),
                ChannelChange(third, null),
                ChannelChange(null, added),
            ),
            diff.channels,
        )
        assertEquals(listOf(Kind.MOVED, Kind.MODIFIED, Kind.DELETED, Kind.ADDED), diff.channels.map { it.kind })
        assertEquals(3, diff.settings.single().before.value)
        assertEquals(8, diff.settings.single().after.value)
        assertEquals(diff, ConfigurationDiff.between(original, candidate.copy(channels = candidate.channels.reversed())))
    }

    @Test
    fun `swaps use the full channel payload and identical copies do not imply a move`() {
        val swap = original.copy(channels = listOf(first.copy(location = 2), second.copy(location = 1), third))
        val diff = checkNotNull(ConfigurationDiff.between(original, swap))
        assertEquals(listOf(Kind.MOVED, Kind.MOVED), diff.channels.map { it.kind })
        val copies = original.copy(channels = listOf(first, first.copy(location = 2)))
        val changed = copies.copy(channels = listOf(first, first.copy(location = 3)))
        assertEquals(
            listOf(Kind.DELETED, Kind.ADDED),
            checkNotNull(ConfigurationDiff.between(copies, changed)).channels.map { it.kind },
        )
    }

    @Test
    fun `unavailable or incompatible originals differ from an unchanged configuration`() {
        assertNull(ConfigurationDiff.between(null, original))
        assertNull(ConfigurationDiff.between(original.copy(model = RadioModel.RETE_VIS_RT85), original))
        assertNull(ConfigurationDiff.between(original.copy(settings = emptyList()), original))
        assertNull(ConfigurationDiff.between(original.copy(channels = listOf(first, first)), original))
        val empty = checkNotNull(ConfigurationDiff.between(original, original))
        assertTrue(empty.channels.isEmpty())
        assertTrue(empty.settings.isEmpty())
    }
}
