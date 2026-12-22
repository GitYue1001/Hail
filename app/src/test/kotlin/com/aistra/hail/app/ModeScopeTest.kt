package com.aistra.hail.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModeScopeTest {
    @Test
    fun actionOfDefaultModeIsNull() {
        assertNull(ModeScope.actionOf(HailData.MODE_DEFAULT))
    }

    @Test
    fun actionOfMapsEveryPrivilegeToItsFreezeAction() {
        assertEquals(HailData.STOP, ModeScope.actionOf(HailData.MODE_SHIZUKU_STOP))
        assertEquals(HailData.STOP, ModeScope.actionOf(HailData.MODE_SU_STOP))
        assertEquals(HailData.STOP, ModeScope.actionOf(HailData.MODE_PRIVAPP_STOP))
        assertEquals(HailData.DISABLE, ModeScope.actionOf(HailData.MODE_SHIZUKU_DISABLE))
        assertEquals(HailData.DISABLE, ModeScope.actionOf(HailData.MODE_SU_DISABLE))
        assertEquals(HailData.DISABLE, ModeScope.actionOf(HailData.MODE_JAILBREAK_DISABLE))
        assertEquals(HailData.DISABLE, ModeScope.actionOf(HailData.MODE_PRIVAPP_DISABLE))
        assertEquals(HailData.HIDE, ModeScope.actionOf(HailData.MODE_OWNER_HIDE))
        assertEquals(HailData.SUSPEND, ModeScope.actionOf(HailData.MODE_SHIZUKU_SUSPEND))
    }

    @Test
    fun unknownModeHasNoAction() {
        assertNull(ModeScope.actionOf("unknown_mode"))
    }

    @Test
    fun sameActionAcrossPrivilegesStaysVisible() {
        assertTrue(ModeScope.isVisible(HailData.DISABLE, HailData.DISABLE))
        assertTrue(ModeScope.isVisible(HailData.STOP, HailData.STOP))
    }

    @Test
    fun differentActionsAreHidden() {
        assertFalse(ModeScope.isVisible(HailData.DISABLE, HailData.STOP))
        assertFalse(ModeScope.isVisible(HailData.STOP, HailData.DISABLE))
        assertFalse(ModeScope.isVisible(HailData.HIDE, HailData.SUSPEND))
    }

    @Test
    fun legacyAndDefaultModeAppsAreAlwaysVisible() {
        assertTrue(ModeScope.isVisible(ModeScope.ALL, HailData.STOP))
        assertTrue(ModeScope.isVisible(ModeScope.ALL, HailData.DISABLE))
        assertTrue(ModeScope.isVisible(HailData.DISABLE, null))
    }
}
