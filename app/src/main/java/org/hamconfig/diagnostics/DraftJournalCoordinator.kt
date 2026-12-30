package org.hamconfig.diagnostics

import org.hamconfig.radio.RadioBackupStore
import org.hamconfig.radio.RadioException
import org.hamconfig.radio.RadioImage
import org.hamconfig.radio.StoredBackup
import java.io.IOException

sealed interface DraftEditOutcome {
    data object Persisted : DraftEditOutcome

    /** The durable pending barrier failed; [applyInMemory] was not invoked. */
    data class Rejected(val error: Throwable) : DraftEditOutcome

    /** The edit was applied in memory, but writing the journal failed. The pending marker remains. */
    data class Unsaved(val error: Throwable) : DraftEditOutcome
}

sealed interface DraftRestoreOutcome {
    data object Empty : DraftRestoreOutcome

    data class Restored(
        val snapshot: DraftSnapshot,
        val entry: StoredBackup,
        val image: RadioImage,
    ) : DraftRestoreOutcome

    data class Unrecoverable(
        val kind: DraftJournalIssueKind,
        val reason: String,
    ) : DraftRestoreOutcome
}

/**
 * Production draft-journal orchestration. Journal replacement is deliberate:
 * an unresolved startup issue blocks persistence and replacement until the
 * caller explicitly discards the unrecoverable journal. A failed save preserves
 * the prior journal and leaves a durable pending marker so restart fails closed
 * instead of silently restoring stale draft contents.
 */
class DraftJournalCoordinator(
    private val journalStore: DraftJournalStore,
    private val backupStore: RadioBackupStore,
) {
    private var unresolvedIssue: DraftJournalIssueKind? = null

    fun hasUnresolvedIssue(): Boolean = unresolvedIssue != null

    fun restore(): DraftRestoreOutcome {
        if (journalStore.hasPending()) {
            unresolvedIssue = DraftJournalIssueKind.PENDING_STALE
            return DraftRestoreOutcome.Unrecoverable(
                DraftJournalIssueKind.PENDING_STALE,
                "Draft persistence did not complete before the app stopped.",
            )
        }
        if (!journalStore.exists()) {
            unresolvedIssue = null
            return DraftRestoreOutcome.Empty
        }
        val snapshot = try {
            journalStore.load()
        } catch (error: Exception) {
            unresolvedIssue = DraftJournalIssueKind.CORRUPT
            return DraftRestoreOutcome.Unrecoverable(
                DraftJournalIssueKind.CORRUPT,
                error.message ?: error.javaClass.simpleName,
            )
        }
        val binding = snapshot.source.toSourceBinding()
        val entry = backupStore.verifySavedBackup(binding)
        val image = entry?.let { verified ->
            runCatching { backupStore.loadSavedBackup(verified) }.getOrNull()
        }
        if (entry == null || image == null) {
            unresolvedIssue = DraftJournalIssueKind.SOURCE_INVALID
            return DraftRestoreOutcome.Unrecoverable(
                DraftJournalIssueKind.SOURCE_INVALID,
                "The draft source backup is missing or failed verification.",
            )
        }
        unresolvedIssue = null
        return DraftRestoreOutcome.Restored(snapshot, entry, image)
    }

    fun persist(snapshot: DraftSnapshot): Result<Unit> {
        if (unresolvedIssue != null) {
            return Result.failure(
                IOException(
                    "An unresolved draft journal must be explicitly discarded before saving a new draft.",
                ),
            )
        }
        return runCatching {
            if (!journalStore.hasPending()) journalStore.markPending()
            journalStore.writeSnapshot(snapshot)
        }
    }

    /**
     * Production edit path: establish the durable pending barrier first, then
     * publish the in-memory edit, then persist the snapshot. If the barrier
     * cannot be created, the edit is rejected and [applyInMemory] is not called.
     */
    fun updateDraft(
        snapshot: DraftSnapshot,
        applyInMemory: () -> Unit,
    ): DraftEditOutcome {
        if (unresolvedIssue != null) {
            return DraftEditOutcome.Rejected(
                IOException(
                    "An unresolved draft journal must be explicitly discarded before saving a new draft.",
                ),
            )
        }
        val barrier = runCatching { journalStore.markPending() }
        barrier.exceptionOrNull()?.let { return DraftEditOutcome.Rejected(it) }
        applyInMemory()
        val save = runCatching { journalStore.writeSnapshot(snapshot) }
        return save.fold(
            onSuccess = { DraftEditOutcome.Persisted },
            onFailure = { DraftEditOutcome.Unsaved(it) },
        )
    }

    fun clearForReplacement(): Result<Unit> {
        if (unresolvedIssue != null) {
            return Result.failure(
                IOException(
                    "An unresolved draft journal must be explicitly discarded before replacing the current draft.",
                ),
            )
        }
        return runCatching { journalStore.clear() }
    }

    fun discardUnresolvedJournal(): Result<Unit> =
        runCatching { journalStore.clear() }.onSuccess { unresolvedIssue = null }
}
