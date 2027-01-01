package org.hamconfig.diagnostics

import org.hamconfig.radio.BackupOrigin
import org.hamconfig.radio.RadioIdentity
import org.hamconfig.radio.RadioModel
import org.hamconfig.radio.StoredBackup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BackupManagementRulesTest {
    private fun backup(
        name: String,
        protected: Boolean = false,
        origin: BackupOrigin = BackupOrigin.RADIO_READ,
        model: RadioModel = RadioModel.BAOFENG_UV5R,
    ) = StoredBackup(
        imageFile = File("/backups/$name.img"),
        metadataFile = File("/backups/$name.txt"),
        model = model,
        identity = RadioIdentity(
            model = model,
            identHex = "AA 42 46 42 32 39 31 DD",
            firmwareLabel = "Ver  BFB291",
            firmwareHex = "20 20 56 65 72 20 20 42 46 42 32 39 31 20",
            baseType = "BFB",
            isOriginalFirmware = false,
        ),
        sha256 = "abc",
        size = 0x1948,
        name = name,
        protected = protected,
        origin = origin,
    )

    @Test
    fun `protected active recovery and unresolved journal backups cannot be deleted`() {
        val protectedBackup = backup("protected", protected = true)
        val active = backup("active")
        val recovery = backup("recovery")
        val ordinary = backup("ordinary")
        assertFalse(BackupManagementRules.canDelete(protectedBackup, "active.img", false, false, null))
        assertFalse(BackupManagementRules.canDelete(active, "active.img", false, false, null))
        assertFalse(BackupManagementRules.canDelete(active, "active.img", true, true, "recovery.img"))
        assertFalse(BackupManagementRules.canDelete(recovery, "active.img", false, true, "recovery.img"))
        assertFalse(BackupManagementRules.canDelete(ordinary, "active.img", false, false, null, unresolvedDraftJournal = true))
        assertTrue(BackupManagementRules.canDelete(ordinary, "active.img", false, false, null))
        assertTrue(BackupManagementRules.canDelete(ordinary, "active.img", true, true, "recovery.img"))
    }

    @Test
    fun `selection mode allows only eligible backups and warns for original provenance`() {
        val backups = listOf(
            backup("a", protected = true),
            backup("b", protected = false),
            backup("c", protected = false, origin = BackupOrigin.CONFIGURATION_EDIT),
            backup("d", protected = false),
        )
        val selectable = BackupManagementRules.selectableForDeletion(
            backups = backups,
            activeSourceFileName = "d.img",
            hasDraft = false,
            recoveryRequired = false,
            recoverySourceFileName = null,
        )
        assertEquals(listOf("b", "c"), selectable.map { it.name })
        assertTrue(BackupManagementRules.unprotectRequiresConfirmation(backups.first()))
        assertFalse(BackupManagementRules.unprotectRequiresConfirmation(backups[1]))
        assertTrue(BackupManagementRules.requiresOriginalWarning(selectable))
        assertFalse(BackupManagementRules.requiresOriginalWarning(listOf(backups[2])))
        assertTrue(BackupManagementRules.isActive(backups[3], "d.img"))
    }

    @Test
    fun `backup history grouping is by model with deterministic order`() {
        val backups = listOf(
            backup("uv1", model = RadioModel.BAOFENG_UV5R),
            backup("rt1", model = RadioModel.RETE_VIS_RT85),
            backup("uv2", model = RadioModel.BAOFENG_UV5R),
        )
        val grouped = BackupManagementRules.groupByModel(backups)
        assertEquals(
            listOf(RadioModel.BAOFENG_UV5R, RadioModel.RETE_VIS_RT85),
            grouped.map { it.first },
        )
        assertEquals(listOf("uv1", "uv2"), grouped.first().second.map { it.name })
        assertEquals(listOf("rt1"), grouped.last().second.map { it.name })
    }
}
