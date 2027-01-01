package org.hamconfig.config

import org.hamconfig.diagnostics.DraftJournalStore
import org.hamconfig.diagnostics.DraftSnapshot
import org.hamconfig.diagnostics.DraftSource
import org.hamconfig.radio.RadioModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class ChannelEditingTest {
    private val uv5r = RadioCapabilitiesCatalog.forModel(RadioModel.BAOFENG_UV5R)
    private val rt85 = RadioCapabilitiesCatalog.forModel(RadioModel.RETE_VIS_RT85)

    private fun configuration(
        capabilities: RadioCapabilities = uv5r,
        channels: List<RadioChannel> = sampleChannels(),
    ) = RadioConfiguration(
        model = capabilities.model,
        capabilities = capabilities,
        channels = channels.sortedBy { it.location },
        settings = listOf(
            RadioSettingField(ConfigSettingIds.SQUELCH, "Squelch", 3, 0, 9),
        ),
    )

    private fun sampleChannels() = listOf(
        RadioChannel(
            location = 0,
            name = "CALL146",
            rxFrequencyHz = 146_520_000L,
            mode = ChannelMode.FM,
            tuningStepKhz = 5.0,
            power = PowerLevel.HIGH,
            comment = "calling",
        ),
        RadioChannel(
            location = 1,
            name = "RPT2M",
            rxFrequencyHz = 147_000_000L,
            duplex = Duplex.PLUS,
            offsetHz = 600_000L,
            toneMode = ToneMode.TONE,
            txToneHz = 100.0,
            mode = ChannelMode.NFM,
            tuningStepKhz = 5.0,
            power = PowerLevel.LOW,
            skip = true,
        ),
        RadioChannel(
            location = 4,
            name = "UHF446",
            rxFrequencyHz = 446_000_000L,
            duplex = Duplex.MINUS,
            offsetHz = 5_000_000L,
            toneMode = ToneMode.TSQL,
            txToneHz = 88.5,
            rxToneHz = 88.5,
            mode = ChannelMode.FM,
            tuningStepKhz = 12.5,
            power = PowerLevel.HIGH,
            comment = "repeater",
        ),
        RadioChannel(
            location = 12,
            name = "SPLIT",
            rxFrequencyHz = 145_500_000L,
            duplex = Duplex.SPLIT,
            offsetHz = 445_500_000L,
            toneMode = ToneMode.CROSS,
            crossMode = "Tone->DTCS",
            txToneHz = 88.5,
            dtcsCode = 23,
            rxDtcsCode = 25,
            dtcsPolarity = "NN",
            mode = ChannelMode.FM,
            tuningStepKhz = 5.0,
            power = PowerLevel.HIGH,
        ),
        RadioChannel(
            location = 127,
            name = "END",
            rxFrequencyHz = 439_000_000L,
            duplex = Duplex.OFF,
            mode = ChannelMode.NFM,
            tuningStepKhz = 5.0,
            power = PowerLevel.LOW,
        ),
    )

    @Test
    fun `manual editor distinguishes invalid RX from shifted and split TX errors`() {
        val config = configuration()
        val base = ChannelEditorForm.fromChannel(config.channels.first(), uv5r, Locale.US)
        val invalidRx = base.copy(rxFrequencyText = "1146.940")
        val shifted = base.copy(rxFrequencyText = "136.1", duplex = Duplex.MINUS, offsetFrequencyText = "0.600")
        val split = base.copy(duplex = Duplex.SPLIT, offsetFrequencyText = "520.010")
        for ((form, field) in listOf(
            invalidRx to ChannelEditorField.RX_FREQUENCY,
            shifted to ChannelEditorField.DUPLEX,
            split to ChannelEditorField.DUPLEX,
        )) {
            val analysis = ChannelEditorRules.analyze(form, config, originalLocation = 0, Locale.US)
            assertFalse(analysis.isValid)
            assertEquals(setOf(field), analysis.fieldIssues.keys)
            val candidate = checkNotNull(analysis.candidate)
            assertTrue(ChannelListRules.saveChannel(config, 0, candidate) is ChannelSaveOutcome.Rejected)
        }
    }

    @Test
    fun `model capabilities drive capacity position range and name length`() {
        assertEquals(128, ChannelListRules.capacity(uv5r))
        assertEquals(0..127, uv5r.locationRange)
        assertEquals(7, uv5r.maxNameLength)
        assertEquals("000", ChannelListRules.formatPosition(0, uv5r))
        assertEquals("127", ChannelListRules.formatPosition(127, uv5r))

        assertEquals(200, ChannelListRules.capacity(rt85))
        assertEquals(1..200, rt85.locationRange)
        assertEquals(10, rt85.maxNameLength)
        assertEquals("001", ChannelListRules.formatPosition(1, rt85))
        assertEquals("200", ChannelListRules.formatPosition(200, rt85))

        val uvDefault = ChannelListRules.defaultChannel(configuration(uv5r, emptyList()))!!
        assertEquals(0, uvDefault.location)
        assertEquals(PowerLevel.HIGH, uvDefault.power)
        assertEquals(ChannelMode.FM, uvDefault.mode)
        assertEquals(5.0, uvDefault.tuningStepKhz, 0.001)

        val rtDefault = ChannelListRules.defaultChannel(configuration(rt85, emptyList()))!!
        assertEquals(1, rtDefault.location)
        assertEquals(PowerLevel.HIGH, rtDefault.power)
        assertTrue(rt85.powerOptions.any { it.level == PowerLevel.MEDIUM })
        assertTrue(rt85.modes.contains(ChannelMode.WFM))
    }

    @Test
    fun `search matches position name frequency and localized decimal input`() {
        val config = configuration()
        fun query(text: String) = ChannelListRules.filterChannels(
            capabilities = uv5r,
            channels = config.channels,
            query = text,
            filter = ChannelFilter.ALL,
            sort = ChannelSort.POSITION,
            ascending = true,
        ).map { it.location }

        assertEquals(listOf(12), query("012"))
        assertEquals(listOf(12), query("12"))
        assertEquals(listOf(0), query("call146"))
        assertEquals(listOf(0), query("146.520"))
        assertEquals(listOf(0), query("146,52"))
        assertEquals(listOf(1), query("147.000"))
        assertTrue(query("146520000").isEmpty())
        assertTrue(query("does-not-exist").isEmpty())
        assertEquals(5, query("").size)
    }

    @Test
    fun `filters cover VHF UHF repeaters and edge frequencies`() {
        val channels = listOf(
            RadioChannel(location = 0, name = "VHFLO", rxFrequencyHz = 136_000_000L),
            RadioChannel(location = 1, name = "VHFHI", rxFrequencyHz = 174_000_000L),
            RadioChannel(location = 2, name = "UHFLO", rxFrequencyHz = 400_000_000L),
            RadioChannel(location = 3, name = "UHFHI", rxFrequencyHz = 520_000_000L),
            RadioChannel(
                location = 4,
                name = "RPT",
                rxFrequencyHz = 146_000_000L,
                duplex = Duplex.PLUS,
                offsetHz = 600_000L,
            ),
            RadioChannel(location = 5, name = "SIMP", rxFrequencyHz = 446_000_000L),
            RadioChannel(location = 6, name = "OFF", rxFrequencyHz = 439_000_000L, duplex = Duplex.OFF),
        )
        fun locations(filter: ChannelFilter) = ChannelListRules.filterChannels(
            capabilities = uv5r,
            channels = channels,
            query = "",
            filter = filter,
            sort = ChannelSort.POSITION,
            ascending = true,
        ).map { it.location }

        assertEquals(listOf(0, 1, 2, 3, 4, 5, 6), locations(ChannelFilter.ALL))
        assertEquals(listOf(0, 1, 4), locations(ChannelFilter.VHF))
        assertEquals(listOf(2, 3, 5, 6), locations(ChannelFilter.UHF))
        assertEquals(listOf(4), locations(ChannelFilter.REPEATER))
        assertTrue(ChannelListRules.isVhf(RadioChannel(0, "", 136_000_000L)))
        assertTrue(ChannelListRules.isVhf(RadioChannel(0, "", 174_000_000L)))
        assertTrue(ChannelListRules.isUhf(RadioChannel(0, "", 400_000_000L)))
        assertTrue(ChannelListRules.isUhf(RadioChannel(0, "", 520_000_000L)))
    }

    @Test
    fun `sort by position name and frequency with direction`() {
        val channels = listOf(
            RadioChannel(location = 10, name = "Zulu", rxFrequencyHz = 446_000_000L),
            RadioChannel(location = 2, name = "alpha", rxFrequencyHz = 146_520_000L),
            RadioChannel(location = 5, name = "Bravo", rxFrequencyHz = 147_000_000L),
        )
        fun sorted(sort: ChannelSort, ascending: Boolean) = ChannelListRules.filterChannels(
            capabilities = uv5r,
            channels = channels,
            query = "",
            filter = ChannelFilter.ALL,
            sort = sort,
            ascending = ascending,
        ).map { it.location }

        assertEquals(listOf(2, 5, 10), sorted(ChannelSort.POSITION, true))
        assertEquals(listOf(10, 5, 2), sorted(ChannelSort.POSITION, false))
        assertEquals(listOf(2, 5, 10), sorted(ChannelSort.NAME, true))
        assertEquals(listOf(10, 5, 2), sorted(ChannelSort.NAME, false))
        assertEquals(listOf(2, 5, 10), sorted(ChannelSort.FREQUENCY, true))
        assertEquals(listOf(10, 5, 2), sorted(ChannelSort.FREQUENCY, false))
    }

    @Test
    fun `moving a channel changes the source slot and preserves unmodified fields`() {
        val config = configuration()
        val original = config.channelByLocation.getValue(0)
        val moved = original.copy(location = 2, name = "MOVED")

        val outcome = ChannelListRules.saveChannel(config, originalLocation = 0, channel = moved)

        assertTrue(outcome is ChannelSaveOutcome.Saved)
        val saved = (outcome as ChannelSaveOutcome.Saved).configuration
        assertNull(saved.channelByLocation[0])
        assertEquals(moved, saved.channelByLocation[2])
        assertEquals(config.channelByLocation[1], saved.channelByLocation[1])
        assertEquals(config.channelByLocation[4], saved.channelByLocation[4])
        assertEquals(original.copy(location = 2), saved.channelByLocation.getValue(2).copy(name = original.name))
        assertEquals("calling", saved.channelByLocation.getValue(2).comment)
    }

    @Test
    fun `moving onto an occupied slot is rejected and leaves configuration unchanged`() {
        val config = configuration()
        val original = config.channelByLocation.getValue(0)
        val candidate = original.copy(location = 1, name = "CLASH")

        val outcome = ChannelListRules.saveChannel(config, originalLocation = 0, channel = candidate)

        assertTrue(outcome is ChannelSaveOutcome.Rejected)
        val issues = (outcome as ChannelSaveOutcome.Rejected).issues
        assertTrue(issues.any { it.message.contains("already occupied") })
        assertEquals(original, config.channelByLocation[0])
        assertEquals("RPT2M", config.channelByLocation.getValue(1).name)
    }

    @Test
    fun `editing same position updates once and validates names ascii tones and duplex`() {
        val config = configuration()
        val original = config.channelByLocation.getValue(1)
        val edited = original.copy(name = "NEWNAME")
        val updated = ChannelListRules.saveChannel(config, 1, edited)
        assertTrue(updated is ChannelSaveOutcome.Saved)
        val channels = (updated as ChannelSaveOutcome.Saved).configuration.channels
        assertEquals(1, channels.count { it.location == 1 })
        assertEquals("NEWNAME", channels.first { it.location == 1 }.name)

        val tooLong = original.copy(name = "12345678")
        assertTrue(
            (ChannelListRules.saveChannel(config, 1, tooLong) as ChannelSaveOutcome.Rejected)
                .issues.any { it.message.contains("maximum is 7") },
        )
        val nonAscii = original.copy(name = "RPTÇ")
        assertTrue(
            (ChannelListRules.saveChannel(config, 1, nonAscii) as ChannelSaveOutcome.Rejected)
                .issues.any { it.message.contains("printable ASCII") },
        )
        val badTsql = original.copy(
            toneMode = ToneMode.TSQL,
            txToneHz = 100.0,
            rxToneHz = 88.5,
        )
        assertTrue(
            (ChannelListRules.saveChannel(config, 1, badTsql) as ChannelSaveOutcome.Rejected)
                .issues.any { it.message.contains("TSQL requires matching") },
        )
        val badOff = original.copy(duplex = Duplex.OFF, offsetHz = 600_000L)
        assertTrue(
            (ChannelListRules.saveChannel(config, 1, badOff) as ChannelSaveOutcome.Rejected)
                .issues.any { it.message.contains("duplex off requires a zero offset") },
        )
    }

    @Test
    fun `duplicate copies all fields to first free position and full memory rejects`() {
        val config = configuration()
        val source = config.channelByLocation.getValue(1)

        val outcome = ChannelListRules.duplicateChannel(config, source)

        assertTrue(outcome is ChannelSaveOutcome.Saved)
        val saved = (outcome as ChannelSaveOutcome.Saved).configuration
        val duplicate = saved.channelByLocation.getValue(2)
        assertEquals(source.copy(location = 2), duplicate)
        assertEquals(source, saved.channelByLocation[1])
        assertEquals(config.channels.size + 1, saved.channels.size)

        val occupiedTarget = ChannelListRules.duplicateChannel(config, source, targetLocation = 4)
        assertTrue(occupiedTarget is ChannelSaveOutcome.Rejected)
        assertTrue((occupiedTarget as ChannelSaveOutcome.Rejected).issues.any { it.message.contains("occupied") })

        val fullChannels = uv5r.locationRange.map { location ->
            RadioChannel(location = location, name = "CH${location.toString().padStart(3, '0')}", rxFrequencyHz = 146_520_000L)
        }
        val fullConfig = configuration(uv5r, fullChannels)
        assertNull(ChannelListRules.firstFreeLocation(fullConfig))
        assertNull(ChannelListRules.defaultChannel(fullConfig))
        val fullOutcome = ChannelListRules.duplicateChannel(fullConfig, source)
        assertTrue(fullOutcome is ChannelSaveOutcome.Rejected)
        assertTrue((fullOutcome as ChannelSaveOutcome.Rejected).issues.any { it.message.contains("memory is full") })
    }

    @Test
    fun `delete removes only selected channel and edge indices validate`() {
        val config = configuration()
        val deleted = ChannelListRules.deleteChannel(config, 4)
        assertNull(deleted.channelByLocation[4])
        assertEquals(config.channels.size - 1, deleted.channels.size)
        assertEquals(config.channelByLocation[0], deleted.channelByLocation[0])

        val edgeOk = RadioChannel(location = 200, name = "TENCHARS10", rxFrequencyHz = 446_000_000L, mode = ChannelMode.WFM, power = PowerLevel.MEDIUM, tuningStepKhz = 12.5, toneMode = ToneMode.TONE, txToneHz = 69.3)
        assertEquals(10, edgeOk.name.length)
        assertTrue(
            RadioConfigurationValidator.validateChannels(rt85, listOf(edgeOk)).isEmpty(),
        )
        val rtConfig = configuration(rt85, emptyList())
        assertTrue(ChannelListRules.saveChannel(rtConfig, null, edgeOk) is ChannelSaveOutcome.Saved)
        val outOfRange = edgeOk.copy(location = 201)
        assertTrue(
            (ChannelListRules.saveChannel(rtConfig, null, outOfRange) as ChannelSaveOutcome.Rejected)
                .issues.any { it.message.contains("between 1 and 200") },
        )
    }

    @Test
    fun `editor form reports occupied position and name limits before saving`() {
        val config = configuration()
        val source = config.channelByLocation.getValue(0)
        val form = ChannelEditorForm.fromChannel(source, uv5r, Locale.US)

        val movedOntoOccupied = ChannelEditorRules.analyze(
            form = form.copy(locationText = "004"),
            configuration = config,
            originalLocation = 0,
            locale = Locale.US,
        )
        assertFalse(movedOntoOccupied.isValid)
        assertTrue(movedOntoOccupied.issuesFor(ChannelEditorField.POSITION).any { it.contains("occupied") })
        assertEquals("004", movedOntoOccupied.positionDisplay)
        assertEquals(4, movedOntoOccupied.candidate?.location)

        val tooLong = ChannelEditorRules.analyze(
            form = form.copy(name = "12345678"),
            configuration = config,
            originalLocation = 0,
            locale = Locale.US,
        )
        assertTrue(tooLong.issuesFor(ChannelEditorField.NAME).any { it.contains("maximum is 7") })
        assertEquals(8, tooLong.nameLength)
        assertEquals(7, tooLong.nameMaxLength)

        val nonAscii = ChannelEditorRules.analyze(
            form = form.copy(name = "CALLÇ"),
            configuration = config,
            originalLocation = 0,
            locale = Locale.US,
        )
        assertTrue(nonAscii.issuesFor(ChannelEditorField.NAME).any { it.contains("printable ASCII") })
        val badComment = ChannelEditorRules.analyze(
            form = form.copy(comment = "line1\nline2"),
            configuration = config,
            originalLocation = 0,
            locale = Locale.US,
        )
        assertTrue(badComment.issuesFor(ChannelEditorField.COMMENT).any { it.contains("single line") })
    }

    @Test
    fun `editor move preserves all unmodified channel fields exactly`() {
        val config = configuration()
        val source = config.channelByLocation.getValue(12)
        val form = ChannelEditorForm.fromChannel(source, uv5r, Locale.US)
        val analyzed = ChannelEditorRules.analyze(
            form = form.copy(locationText = "20", name = "MOVED"),
            configuration = config,
            originalLocation = 12,
            locale = Locale.US,
        )
        assertTrue(analyzed.isValid)
        val candidate = analyzed.candidate!!
        assertEquals(source.copy(location = 20, name = "MOVED"), candidate)

        val saved = (ChannelListRules.saveChannel(config, 12, candidate) as ChannelSaveOutcome.Saved).configuration
        assertNull(saved.channelByLocation[12])
        assertEquals(source.copy(location = 20, name = "MOVED"), saved.channelByLocation[20])
        assertEquals(config.channelByLocation[4], saved.channelByLocation[4])
    }

    @Test
    fun `contextual fields and computed frequencies follow duplex and tone mode`() {
        assertTrue(ChannelEditorRules.showsOffsetField(Duplex.PLUS))
        assertTrue(ChannelEditorRules.showsOffsetField(Duplex.MINUS))
        assertFalse(ChannelEditorRules.showsOffsetField(Duplex.SPLIT))
        assertFalse(ChannelEditorRules.showsOffsetField(Duplex.SIMPLEX))
        assertFalse(ChannelEditorRules.showsOffsetField(Duplex.OFF))
        assertTrue(ChannelEditorRules.showsSplitField(Duplex.SPLIT))

        assertEquals(ToneFieldVisibility(), ChannelEditorRules.toneFields(ToneMode.NONE, "Tone->Tone"))
        assertEquals(
            ToneFieldVisibility(showTxTone = true),
            ChannelEditorRules.toneFields(ToneMode.TONE, "Tone->Tone"),
        )
        assertEquals(
            ToneFieldVisibility(showTxTone = true, showRxTone = true),
            ChannelEditorRules.toneFields(ToneMode.TSQL, "Tone->Tone"),
        )
        assertEquals(
            ToneFieldVisibility(showTxDtcs = true, showRxDtcs = true, showPolarity = true),
            ChannelEditorRules.toneFields(ToneMode.DTCS, "Tone->Tone"),
        )
        assertEquals(
            ToneFieldVisibility(showTxTone = true, showRxDtcs = true, showPolarity = true),
            ChannelEditorRules.toneFields(ToneMode.CROSS, "Tone->DTCS"),
        )
        assertEquals(
            ToneFieldVisibility(showTxDtcs = true, showRxTone = true, showPolarity = true),
            ChannelEditorRules.toneFields(ToneMode.CROSS, "DTCS->Tone"),
        )

        val config = configuration()
        val base = ChannelEditorForm.fromChannel(config.channelByLocation.getValue(0), uv5r, Locale.US)
        val plus = ChannelEditorRules.analyze(
            form = base.copy(duplex = Duplex.PLUS, offsetFrequencyText = "0.600"),
            configuration = config,
            originalLocation = 0,
            locale = Locale.US,
        )
        assertTrue(plus.isValid)
        assertEquals("146.520", plus.computedRxText)
        assertEquals("147.120", plus.computedTxText)
        assertFalse(plus.txDisabled)

        val split = ChannelEditorRules.analyze(
            form = base.copy(duplex = Duplex.SPLIT, offsetFrequencyText = "445.700"),
            configuration = config,
            originalLocation = 0,
            locale = Locale.US,
        )
        assertTrue(split.isValid)
        assertEquals("445.700", split.computedTxText)

        val off = ChannelEditorRules.analyze(
            form = base.copy(duplex = Duplex.OFF, offsetFrequencyText = "0.600"),
            configuration = config,
            originalLocation = 0,
            locale = Locale.US,
        )
        assertTrue(off.isValid)
        assertTrue(off.txDisabled)
        assertNull(off.computedTxText)
    }

    @Test
    fun `localized decimal input preserves exact Hz while CSV remains dot decimal`() {
        val ptBr = Locale.forLanguageTag("pt-BR")
        val us = Locale.US
        assertEquals("145,2125", LocalizedDecimal.formatMhz(145_212_500L, ptBr))
        assertEquals("145.2125", LocalizedDecimal.formatMhz(145_212_500L, us))
        assertEquals("0,600", LocalizedDecimal.formatMhz(600_000L, ptBr))
        assertEquals(145_212_500L, LocalizedDecimal.parseMhz("145,2125", ptBr))
        assertEquals(145_212_500L, LocalizedDecimal.parseMhz("145.2125", ptBr))
        assertEquals(146_520_010L, LocalizedDecimal.parseMhz("146.52001", us))
        assertNull(LocalizedDecimal.parseMhz("145,21.25", ptBr))

        val config = configuration()
        val base = ChannelEditorForm.fromChannel(config.channelByLocation.getValue(0), uv5r, ptBr)
        val analyzed = ChannelEditorRules.analyze(
            form = base.copy(
                rxFrequencyText = "145,2125",
                duplex = Duplex.PLUS,
                offsetFrequencyText = "0,600",
            ),
            configuration = config,
            originalLocation = 0,
            locale = ptBr,
        )
        assertTrue(analyzed.isValid)
        assertEquals(145_212_500L, analyzed.candidate?.rxFrequencyHz)
        assertEquals(600_000L, analyzed.candidate?.offsetHz)
        assertEquals("145,2125", analyzed.computedRxText)
        assertEquals("145,8125", analyzed.computedTxText)

        val moved = (ChannelListRules.saveChannel(config, 0, analyzed.candidate!!) as ChannelSaveOutcome.Saved).configuration
        val csv = ChirpCsv.export(moved)
        assertTrue(csv.contains("0,CALL146,145.212500,+,0.600000,"))
        val parsed = ChirpCsv.parse(csv, uv5r)
        val restored = parsed.first { it.location == 0 }
        assertEquals(145_212_500L, restored.rxFrequencyHz)
        assertEquals(600_000L, restored.offsetHz)
        assertEquals(moved.channelByLocation[0], restored)
    }

    @Test
    fun `tone duplex mode power and step validation are reported in editor`() {
        val config = configuration()
        val base = ChannelEditorForm.fromChannel(config.channelByLocation.getValue(1), uv5r, Locale.US)

        val badTsql = ChannelEditorRules.analyze(
            form = base.copy(toneMode = ToneMode.TSQL, txToneHz = 100.0, rxToneHz = 88.5),
            configuration = config,
            originalLocation = 1,
            locale = Locale.US,
        )
        assertTrue(badTsql.issuesFor(ChannelEditorField.TONE).any { it.contains("TSQL requires matching") })

        val badDtcs = ChannelEditorRules.analyze(
            form = base.copy(toneMode = ToneMode.DTCS, dtcsCode = 999, rxDtcsCode = 999, dtcsPolarity = "NN"),
            configuration = config,
            originalLocation = 1,
            locale = Locale.US,
        )
        assertTrue(badDtcs.issuesFor(ChannelEditorField.TONE).any { it.contains("DTCS code 999 is not supported") })

        val badCross = ChannelEditorRules.analyze(
            form = base.copy(toneMode = ToneMode.CROSS, crossMode = "NotA->Mode"),
            configuration = config,
            originalLocation = 1,
            locale = Locale.US,
        )
        assertTrue(badCross.issuesFor(ChannelEditorField.TONE).any { it.contains("cross mode NotA->Mode is not supported") })

        val badDuplex = ChannelEditorRules.analyze(
            form = base.copy(duplex = Duplex.PLUS, offsetFrequencyText = "0.000"),
            configuration = config,
            originalLocation = 1,
            locale = Locale.US,
        )
        assertTrue(badDuplex.issuesFor(ChannelEditorField.DUPLEX).any { it.contains("offset must be a positive") })

        val badMode = ChannelEditorRules.analyze(
            form = base.copy(mode = ChannelMode.WFM),
            configuration = config,
            originalLocation = 1,
            locale = Locale.US,
        )
        assertTrue(badMode.issuesFor(ChannelEditorField.MODE).any { it.contains("mode WFM is not supported") })

        val badPower = ChannelEditorRules.analyze(
            form = base.copy(power = PowerLevel.MEDIUM),
            configuration = config,
            originalLocation = 1,
            locale = Locale.US,
        )
        assertTrue(badPower.issuesFor(ChannelEditorField.POWER).any { it.contains("power Mid is not supported") })

        val badStep = ChannelEditorRules.analyze(
            form = base.copy(tuningStepKhz = 3.0),
            configuration = config,
            originalLocation = 1,
            locale = Locale.US,
        )
        assertTrue(badStep.issuesFor(ChannelEditorField.STEP).any { it.contains("tuning step 3.0 kHz is not supported") })
    }

    @Test
    fun `RT-85 ten-character names and boundary positions validate while eleven characters fail`() {
        val rtConfig = configuration(rt85, emptyList())
        val form = ChannelEditorForm.fromChannel(
            RadioChannel(
                location = 1,
                name = "TENCHARS10",
                rxFrequencyHz = 446_000_000L,
                mode = ChannelMode.WFM,
                tuningStepKhz = 12.5,
                power = PowerLevel.MEDIUM,
                toneMode = ToneMode.TONE,
                txToneHz = 62.5,
            ),
            rt85,
            Locale.US,
        )
        val valid = ChannelEditorRules.analyze(form, rtConfig, null, Locale.US)
        assertTrue(valid.isValid)
        assertEquals("001", valid.positionDisplay)
        assertEquals(10, valid.nameLength)
        assertEquals(10, valid.nameMaxLength)
        assertTrue(
            ChannelListRules.saveChannel(rtConfig, null, valid.candidate!!) is ChannelSaveOutcome.Saved,
        )

        val tooLong = ChannelEditorRules.analyze(
            form = form.copy(name = "ELEVENCHARS"),
            configuration = rtConfig,
            originalLocation = null,
            locale = Locale.US,
        )
        assertFalse(tooLong.isValid)
        assertTrue(tooLong.issuesFor(ChannelEditorField.NAME).any { it.contains("maximum is 10") })

        val at200 = ChannelEditorRules.analyze(
            form = form.copy(locationText = "200"),
            configuration = rtConfig,
            originalLocation = null,
            locale = Locale.US,
        )
        assertTrue(at200.isValid)
        assertEquals("200", at200.positionDisplay)
        val at0 = ChannelEditorRules.analyze(
            form = form.copy(locationText = "0"),
            configuration = rtConfig,
            originalLocation = null,
            locale = Locale.US,
        )
        assertFalse(at0.isValid)
        assertTrue(at0.issuesFor(ChannelEditorField.POSITION).any { it.contains("between 1 and 200") })
        val uvConfig = configuration(uv5r, emptyList())
        val uvForm = ChannelEditorForm.fromChannel(
            RadioChannel(location = 0, name = "EDGE007", rxFrequencyHz = 146_520_000L),
            uv5r,
            Locale.US,
        )
        assertFalse(ChannelEditorRules.analyze(uvForm.copy(locationText = "128"), uvConfig, null, Locale.US).isValid)
        assertTrue(ChannelEditorRules.analyze(uvForm.copy(locationText = "127"), uvConfig, null, Locale.US).isValid)
    }

    @Test
    fun `draft journal preserves moved and duplicated channel edits with exact frequencies`() {
        val dir = java.nio.file.Files.createTempDirectory("channel-draft").toFile()
        try {
            val config = configuration()
            val moved = (ChannelListRules.saveChannel(
                config,
                originalLocation = 0,
                channel = config.channelByLocation.getValue(0).copy(location = 2),
            ) as ChannelSaveOutcome.Saved).configuration
            val duplicated = (ChannelListRules.duplicateChannel(
                moved,
                moved.channelByLocation.getValue(1),
            ) as ChannelSaveOutcome.Saved).configuration
            val source = DraftSource(
                model = RadioModel.BAOFENG_UV5R,
                firmwareLabel = "HN5RV011",
                baseType = "N5RV",
                size = 6472,
                sha256 = "source-sha",
                imageFileName = "uv5r-source.img",
                metadataFileName = "uv5r-source.txt",
                directoryPath = "/backups",
            )
            val store = DraftJournalStore(dir)
            store.save(DraftSnapshot(source, duplicated))
            val restored = store.load()
            assertEquals(duplicated.channels, restored.configuration.channels)
            assertEquals("CALL146", restored.configuration.channelByLocation.getValue(2).name)
            assertEquals(
                duplicated.channelByLocation.getValue(1).copy(location = 0),
                restored.configuration.channelByLocation[0],
            )
            assertNull(restored.configuration.channelByLocation[3])
            assertEquals(446_000_000L, restored.configuration.channelByLocation.getValue(4).rxFrequencyHz)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `location input preserves raw value and rejects invalid pasted negative decimal and overflow`() {
        assertEquals(12, ChannelEditorRules.parseMemoryPosition("12"))
        assertEquals(12, ChannelEditorRules.parseMemoryPosition("0012"))
        assertEquals(-1, ChannelEditorRules.parseMemoryPosition("-1"))
        assertNull(ChannelEditorRules.parseMemoryPosition("1.2"))
        assertNull(ChannelEditorRules.parseMemoryPosition("-1.2"))
        assertNull(ChannelEditorRules.parseMemoryPosition("12abc"))
        assertNull(ChannelEditorRules.parseMemoryPosition("+12"))
        assertNull(ChannelEditorRules.parseMemoryPosition(""))
        assertNull(ChannelEditorRules.parseMemoryPosition("999999999999999999999"))

        val config = configuration()
        val base = ChannelEditorForm.fromChannel(config.channelByLocation.getValue(0), uv5r, Locale.US)
        for ((raw, expectNull) in listOf(
            "-1" to false,
            "1.2" to true,
            "-1.2" to true,
            "12abc" to true,
            "999999999999999999999" to true,
        )) {
            val analyzed = ChannelEditorRules.analyze(
                form = base.copy(locationText = raw),
                configuration = config,
                originalLocation = 0,
                locale = Locale.US,
            )
            assertFalse("Expected invalid location for '$raw'", analyzed.isValid)
            assertTrue(analyzed.issuesFor(ChannelEditorField.POSITION).isNotEmpty())
            assertEquals(base.copy(locationText = raw).locationText, raw)
            if (expectNull) assertNull(analyzed.candidate)
        }
        val negative = ChannelEditorRules.analyze(
            form = base.copy(locationText = "-1"),
            configuration = config,
            originalLocation = 0,
            locale = Locale.US,
        )
        assertTrue(negative.issuesFor(ChannelEditorField.POSITION).any { it.contains("between 0 and 127") })
        assertEquals("-1", negative.positionDisplay)
    }

    @Test
    fun `frequency input rejects overflow and invalid signs while keeping 10 Hz precision`() {
        val config = configuration()
        val base = ChannelEditorForm.fromChannel(config.channelByLocation.getValue(0), uv5r, Locale.US)
        for (bad in listOf(
            "18446744073856.071616",
            "18446744073856,071616",
            "-146.520",
            "+146.520",
            "146.-5",
        )) {
            val analyzed = ChannelEditorRules.analyze(
                form = base.copy(rxFrequencyText = bad),
                configuration = config,
                originalLocation = 0,
                locale = Locale.forLanguageTag("pt-BR"),
            )
            assertFalse("Expected invalid frequency for '$bad'", analyzed.isValid)
            assertTrue(analyzed.issuesFor(ChannelEditorField.RX_FREQUENCY).isNotEmpty())
            assertNull(analyzed.candidate)
        }
        val valid = ChannelEditorRules.analyze(
            form = base.copy(rxFrequencyText = "146,52001"),
            configuration = config,
            originalLocation = 0,
            locale = Locale.forLanguageTag("pt-BR"),
        )
        assertTrue(valid.isValid)
        assertEquals(146_520_010L, valid.candidate?.rxFrequencyHz)
        assertEquals("146,52001", valid.computedRxText)
    }

    @Test
    fun `occupied position feedback uses raw location and padded display independently`() {
        val config = configuration()
        assertTrue(ChannelListRules.isPositionOccupied(config, 4))
        assertFalse(ChannelListRules.isPositionOccupied(config, 4, excludingLocation = 4))
        val form = ChannelEditorForm.fromChannel(config.channelByLocation.getValue(0), uv5r, Locale.US)
        val occupied = ChannelEditorRules.analyze(
            form = form.copy(locationText = "4"),
            configuration = config,
            originalLocation = 0,
            locale = Locale.US,
        )
        assertEquals(4, occupied.candidate?.location)
        assertEquals("004", occupied.positionDisplay)
        assertNotNull(occupied.issuesFor(ChannelEditorField.POSITION).firstOrNull())
    }
}
