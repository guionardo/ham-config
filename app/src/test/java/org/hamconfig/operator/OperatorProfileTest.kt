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
}
