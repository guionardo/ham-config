package org.hamconfig.operator

import java.io.File
import java.time.LocalDate
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class OperatorProfileTest {
    @get:Rule val folder = TemporaryFolder()
    private val dispatcher = UnconfinedTestDispatcher()
    private val date = LocalDate.of(2026, 12, 31)
    private val draft = OperatorDraft(
        "  test /i ", Territory.BR, Coer.B, Standing.CURRENT,
        Territory.BR, Presence.DOMESTIC, Standing.NOT_CURRENT,
    )
    private val profile = draft.confirm(null, date) { UUID(0, 1) }
    private val store get() = FileOperatorStore(folder.root)
    private val file get() = File(folder.root, "operator.bin")
    private fun editor() = OperatorViewModel(store, dispatcher) { date }.apply { open() }

    @Before fun setMain() = Dispatchers.setMain(dispatcher)
    @After fun resetMain() = Dispatchers.resetMain()

    @Test
    fun comparisonIsNeutralAndDoesNotInferOrOverwrite() {
        val old = Locale.getDefault()
        try {
            for (tag in listOf("tr", "pt-BR", "en")) {
                Locale.setDefault(Locale.forLanguageTag(tag))
                assertEquals("TEST /I", draft.comparisonCall)
                assertEquals("  test /i ", draft.callsign)
                assertNull(draft.copy(callsign = "   ").comparisonCall)
                for (text in listOf("PP5", "PU5", "PV2", "PR2", "X /P", "Ø")) {
                    assertNull(OperatorDraft(callsign = text).coer)
                    assertEquals(Coer.B, draft.copy(callsign = text).coer)
                }
            }
        } finally {
            Locale.setDefault(old)
        }
        assertFalse(profile.toString().contains("test"))
        assertTrue(runCatching { draft.copy(callsign = "a".repeat(65)) }.isFailure)
    }

    @Test
    fun changesInvalidateOnlyDependentDeclarations() {
        val abroad = draft.changeOperation(Territory.OTHER)
        assertEquals(Coer.B, abroad.coer)
        assertEquals(Standing.CURRENT, abroad.credential)
        assertEquals(Standing.UNKNOWN, abroad.station)
        assertEquals(Presence.UNKNOWN, abroad.presence)
        val visitor = draft.changeIssuer(Territory.OTHER).copy(presence = Presence.VISITOR)
        assertEquals(Territory.BR, visitor.operation)
        assertNull(visitor.coer)
        assertNull(visitor.changeIssuer(Territory.BR).coer)
        assertTrue(visitor.confirm(null, date).snapshot().qualifications.isEmpty())
        assertTrue(runCatching { visitor.copy(coer = Coer.B) }.isFailure)
        assertTrue(runCatching { visitor.copy(presence = Presence.DOMESTIC) }.isFailure)
        assertEquals(Standing.UNKNOWN, draft.changeClass(Coer.C).credential)
    }

    @Test
    fun snapshotsExcludeIdentityAndSeparateCredentialFromStation() {
        val snapshot = profile.snapshot()
        val qualification = snapshot.qualifications.single()
        assertEquals(Qualification("BR", "COER.B", Evidence.DECLARED, Standing.CURRENT,
            Validity.Indeterminate, date), qualification)
        assertNotEquals(qualification, qualification.copy(issuer = "OTHER"))
        assertEquals(Standing.NOT_CURRENT, snapshot.stationAuthorization)
        assertFalse(snapshot.toString().contains("test"))
        val edited = draft.copy(callsign = "").confirm(profile, date) { UUID(0, 2) }
        assertEquals(profile.id, edited.id)
        assertNotEquals(snapshot.contextRevision, edited.snapshot().contextRevision)
    }

    @Test
    fun firstRunCancelRestartAndConfirmedRemoval() {
        val model = editor()
        assertEquals(OperatorForm(), model.form)
        model.edit(draft)
        model.cancel()
        assertNull(store.load().getOrThrow())
        model.open()
        model.edit(draft)
        model.submit()
        assertNull(model.form)
        val reopened = editor()
        assertEquals(draft, reopened.form!!.draft)
        reopened.edit(OperatorDraft())
        reopened.requestClear()
        reopened.cancel()
        assertEquals(OperatorDraft(), reopened.form!!.draft)
        reopened.cancel()
        assertEquals(draft, editor().form!!.draft)
        reopened.open()
        reopened.requestClear()
        reopened.submit()
        assertNull(reopened.form)
        assertNull(editor().form!!.saved)
    }

    @Test
    fun interruptedWriteNeverRestoredAndSaveFailureCanRetry() {
        store.save(profile).getOrThrow()
        val pending = File(folder.root, "operator.tmp")
        pending.writeText("partial")
        val model = editor()
        assertFalse(pending.exists())
        val edited = draft.changeClass(Coer.A)
        model.edit(edited)
        val blocker = File(pending.apply { mkdir() }, "block")
        blocker.createNewFile()
        val before = file.readBytes()
        model.submit()
        assertTrue(model.form!!.failed)
        assertEquals(edited, model.form!!.draft)
        assertTrue(before.contentEquals(file.readBytes()))
        blocker.delete()
        model.submit()
        val saved = store.load().getOrThrow()!!
        assertEquals(edited, saved.declaration)
        assertEquals(profile.id, saved.id)
        assertNotEquals(profile.revision, saved.revision)
    }

    @Test
    fun futureTruncatedAndCorruptFilesRequireExplicitRecovery() {
        store.save(profile).getOrThrow()
        val good = file.readBytes()
        for (bad in listOf(good.copyOf(7), good.clone().apply { this[3] = 2 },
            good.clone().apply { this[lastIndex] = (last() + 1).toByte() }, good + 0.toByte())) {
            file.writeBytes(bad)
            val model = editor()
            assertTrue(model.form!!.unreadable)
            model.submit()
            assertTrue(store.save(profile).isFailure)
            assertTrue(bad.contentEquals(file.readBytes()))
            model.requestClear()
            model.submit()
            assertFalse(file.exists())
        }
    }

    @Test
    fun failedRemovalDoesNotReportSuccess() {
        file.mkdir()
        File(file, "block").createNewFile()
        val model = editor()
        model.requestClear()
        model.submit()
        assertTrue(model.form!!.failed)
        assertTrue(file.exists())
    }


    @Test
    fun callsignComparisonChangesReconfirmStationWithoutTouchingOtherFacts() {
        val original = OperatorDraft(
            callsign = "  test /i ", issuer = Territory.BR, coer = Coer.B,
            credential = Standing.CURRENT, operation = Territory.BR,
            presence = Presence.DOMESTIC, station = Standing.NOT_CURRENT,
        )
        val caseAndSpace = original.changeCallsign(" TEST /I ")
        assertEquals(" TEST /I ", caseAndSpace.callsign)
        assertEquals(Standing.NOT_CURRENT, caseAndSpace.station)
        assertEquals(Coer.B, caseAndSpace.coer)
        assertEquals(Territory.BR, caseAndSpace.issuer)
        assertEquals(Territory.BR, caseAndSpace.operation)
        assertEquals(Presence.DOMESTIC, caseAndSpace.presence)
        assertEquals(Standing.CURRENT, caseAndSpace.credential)

        val changed = original.changeCallsign("  SYNTH /X ")
        assertEquals("  SYNTH /X ", changed.callsign)
        assertEquals(Standing.UNKNOWN, changed.station)
        assertEquals(Coer.B, changed.coer)
        assertEquals(Territory.BR, changed.issuer)
        assertEquals(Territory.BR, changed.operation)
        assertEquals(Presence.DOMESTIC, changed.presence)
        assertEquals(Standing.CURRENT, changed.credential)

        val removed = original.changeCallsign("   ")
        assertEquals("   ", removed.callsign)
        assertEquals(Standing.UNKNOWN, removed.station)
        assertEquals(Coer.B, removed.coer)

        val added = OperatorDraft(
            callsign = "", issuer = Territory.BR, coer = Coer.C,
            credential = Standing.NOT_CURRENT, operation = Territory.BR,
            presence = Presence.DOMESTIC, station = Standing.CURRENT,
        ).changeCallsign("SYNTH1")
        assertEquals(Standing.UNKNOWN, added.station)
        assertEquals(Coer.C, added.coer)
        assertEquals(Territory.BR, added.issuer)
        assertEquals(Standing.NOT_CURRENT, added.credential)

        assertTrue(runCatching { original.changeCallsign("a".repeat(65)) }.isFailure)
        assertTrue(runCatching { original.changeCallsign("SYN\nTH") }.isFailure)
    }

    @Test
    fun firstRunCallsignEntryDoesNotWarnUntilAStationStatusWasDeclared() {
        val model = editor()
        model.edit(model.form!!.draft.changeCallsign("t"))
        model.edit(model.form!!.draft.changeCallsign("test1"))
        assertFalse(model.form!!.stationReconfirmation)
        assertEquals(Standing.UNKNOWN, model.form!!.draft.station)

        model.edit(model.form!!.draft.copy(station = Standing.CURRENT))
        model.edit(model.form!!.draft.changeCallsign("test2"))
        assertEquals(Standing.UNKNOWN, model.form!!.draft.station)
        assertTrue(model.form!!.stationReconfirmation)
    }

    @Test
    fun reconfirmationAllowsSavingUnspecifiedStationStatus() {
        store.save(profile).getOrThrow()
        val model = editor()
        model.edit(model.form!!.draft.changeCallsign("SYNTH /X"))
        assertEquals(Standing.UNKNOWN, model.form!!.draft.station)
        assertTrue(model.form!!.stationReconfirmation)
        model.submit()
        assertNull(model.form)
        val saved = store.load().getOrThrow()!!
        assertEquals("SYNTH /X", saved.declaration.callsign)
        assertEquals(Standing.UNKNOWN, saved.declaration.station)
        assertEquals(Coer.B, saved.declaration.coer)
        assertEquals(Standing.CURRENT, saved.declaration.credential)
    }

    @Test
    fun editorCancelAndSaveKeepReconfirmedStationStateAcrossReopen() {
        store.save(profile).getOrThrow()
        val model = editor()
        assertEquals(profile.declaration, model.form!!.draft)
        assertFalse(model.form!!.stationReconfirmation)

        model.edit(model.form!!.draft.changeCallsign("  TEST /I "))
        assertEquals(Standing.NOT_CURRENT, model.form!!.draft.station)
        assertFalse(model.form!!.stationReconfirmation)

        model.edit(model.form!!.draft.changeCallsign("SYNTH /X"))
        assertEquals(Standing.UNKNOWN, model.form!!.draft.station)
        assertTrue(model.form!!.stationReconfirmation)
        assertEquals(Coer.B, model.form!!.draft.coer)
        assertEquals(Territory.BR, model.form!!.draft.issuer)
        assertEquals(Territory.BR, model.form!!.draft.operation)

        model.cancel()
        val afterCancel = editor()
        assertEquals(profile.declaration, afterCancel.form!!.draft)

        afterCancel.edit(afterCancel.form!!.draft.changeCallsign("SYNTH /X"))
        afterCancel.edit(afterCancel.form!!.draft.copy(station = Standing.CURRENT))
        assertFalse(afterCancel.form!!.stationReconfirmation)
        afterCancel.submit()
        assertNull(afterCancel.form)

        val reopened = editor()
        val saved = reopened.form!!.saved!!
        assertEquals("SYNTH /X", saved.declaration.callsign)
        assertEquals(Standing.CURRENT, saved.declaration.station)
        assertEquals(Coer.B, saved.declaration.coer)
        assertEquals(Territory.BR, saved.declaration.issuer)
        assertEquals(profile.id, saved.id)
        assertNotEquals(profile.revision, saved.revision)

        // A direct draft edit that carries a stale station value still forces reconfirmation.
        reopened.edit(saved.declaration.copy(callsign = "SYNTH /Y", station = Standing.CURRENT))
        assertEquals(Standing.UNKNOWN, reopened.form!!.draft.station)
        assertTrue(reopened.form!!.stationReconfirmation)
    }

    @Test
    fun schemaUpgradeWithoutLegacyFileAndIncompatibleFormatStayExplicit() {
        // Upgrading an installation with no schema-1 file does not invent identity data.
        assertNull(store.load().getOrThrow())
        assertFalse(File(folder.root, "operator.tmp").exists())

        store.save(profile).getOrThrow()
        val validV1 = file.readBytes()
        assertEquals(profile, store.load().getOrThrow())

        // Legacy/foreign content is never imported and never silently replaced.
        for (legacy in listOf(
            "callsign=SYNTH\n".toByteArray(),
            byteArrayOf(0, 0, 0, 0),
            byteArrayOf(0, 0, 0, 99),
        )) {
            file.writeBytes(legacy)
            val model = editor()
            assertTrue(model.form!!.unreadable)
            model.edit(draft)
            assertTrue(store.save(draft.confirm(null, date)).isFailure)
            assertTrue(legacy.contentEquals(file.readBytes()))
            model.requestClear()
            model.submit()
            assertFalse(file.exists())
        }

        // A known schema-1 record with an edited date remains readable after round trips.
        file.writeBytes(validV1)
        assertEquals(profile, store.load().getOrThrow())
        val edited = draft.copy(station = Standing.CURRENT).confirm(profile, date.plusDays(1)) {
            UUID(0, 9)
        }
        store.save(edited).getOrThrow()
        val loaded = store.load().getOrThrow()
        assertNotNull(loaded)
        assertEquals(date.plusDays(1), loaded!!.confirmedOn)
        assertEquals(Standing.CURRENT, loaded.declaration.station)
        assertEquals(profile.id, loaded.id)
        assertNotEquals(profile.revision, loaded.revision)
    }
}
