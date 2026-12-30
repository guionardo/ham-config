package org.hamconfig.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HamConfigNavigationTest {
    @Test
    fun primaryAndSecondaryDestinationsAreDistinctAndComplete() {
        assertEquals(listOf(AppTab.RADIO, AppTab.EDITOR, AppTab.SETTINGS, AppTab.BACKUPS), primaryTabs)
        assertEquals(listOf(AppTab.DIAGNOSTICS, AppTab.ABOUT), secondaryTabs)
        assertEquals(AppTab.entries.toSet(), (primaryTabs + secondaryTabs).toSet())
    }

    @Test
    fun wideNavigationStartsAt840Dp() {
        assertFalse(useNavigationRail(360f))
        assertFalse(useNavigationRail(839f))
        assertTrue(useNavigationRail(840f))
        assertTrue(useNavigationRail(1000f))
    }
}
