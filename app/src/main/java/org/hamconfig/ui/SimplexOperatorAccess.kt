package org.hamconfig.ui

import org.hamconfig.simplex.OperatorContextSnapshot

/**
 * UI-safe view of the local operator declaration for the simplex assistant.
 *
 * Only the opaque [OperatorContextSnapshot] crosses from the local profile
 * store. No callsign, profile id, file path or storage action is exposed to the
 * assistant UI.
 */
internal class SimplexOperatorAccess(
    val context: OperatorContextSnapshot?,
    val loaded: Boolean,
    val setupOpen: Boolean,
    val setupEnabled: Boolean,
    val fixedTestContext: Boolean,
    val openSetup: () -> Unit,
)
