package org.hamconfig.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupLocalizationTest {
    private fun resourceRoot(): File = listOf(
        File("src/main/res"),
        File("app/src/main/res"),
    ).firstOrNull { it.isDirectory } ?: error("Could not locate resources")

    private fun parse(path: String): Map<String, String> {
        val text = File(resourceRoot(), path).readText()
        return Regex("""<string name="([^"]+)">(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(text)
            .associate { match -> match.groupValues[1] to match.groupValues[2] }
    }

    @Test
    fun `new backup management strings exist in english and pt-BR with equivalent placeholders`() {
        val en = parse("values/strings.xml")
        val pt = parse("values-pt-rBR/strings.xml")
        val keys = listOf(
            "action_refresh",
            "section_saved_backups",
            "saved_backups_hint",
            "backups_empty",
            "saved_backup_summary",
            "backup_default_name",
            "backup_group_title",
            "backup_saved_at",
            "backup_last_read",
            "marker_active",
            "marker_original",
            "marker_protected",
            "marker_unprotected",
            "marker_local_edit",
            "marker_legacy",
            "action_backups_select",
            "action_backups_cancel_selection",
            "action_backups_select_all",
            "action_backups_clear_selection",
            "action_backups_delete_selected",
            "action_close_active_image",
            "action_open_backup",
            "action_rename_backup",
            "action_export_backup",
            "action_protect_backup",
            "action_unprotect_backup",
            "action_delete_backup",
            "backup_select_ineligible_protected",
            "backup_select_ineligible_active",
            "backup_select_ineligible_safety",
            "dialog_rename_backup_title",
            "dialog_rename_backup_hint",
            "field_backup_name",
            "action_save_backup_name",
            "msg_backup_name_invalid",
            "dialog_unprotect_title",
            "dialog_unprotect_message",
            "action_confirm_unprotect",
            "dialog_delete_backups_title",
            "dialog_delete_backups_message",
            "dialog_delete_backups_original_warning",
            "action_confirm_delete_backups",
            "draft_prompt_close_image",
            "msg_active_image_closed",
            "msg_backup_updating",
            "msg_backup_renamed",
            "msg_backup_rename_failed",
            "msg_backup_protected",
            "msg_backup_protected_set",
            "msg_backup_unprotected_set",
            "msg_backup_protection_failed",
            "msg_backup_exporting",
            "msg_backup_exported",
            "msg_backup_export_failed",
            "msg_backup_missing_recheck",
            "msg_backups_remove_partial",
        )
        val placeholder = Regex("""%(?:\d+\$)?[sd]""")
        for (key in keys) {
            assertTrue("missing en $key", en.containsKey(key))
            assertTrue("missing pt-BR $key", pt.containsKey(key))
            val enPlaceholders = placeholder.findAll(en.getValue(key)).map { it.value }.sorted().toList()
            val ptPlaceholders = placeholder.findAll(pt.getValue(key)).map { it.value }.sorted().toList()
            assertEquals("placeholder mismatch for $key", enPlaceholders, ptPlaceholders)
        }
    }
}
