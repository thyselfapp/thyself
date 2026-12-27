package io.github.thyselfapp.settings

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SettingsTest {
    @Test
    fun aNewInstallIsHiddenAndNotLocked() {
        assertEquals(Settings(lock = false, hide = true), Settings())
        assertTrue(Settings().hidden)
    }

    @Test
    fun hiddenWithEitherSettingOn() {
        assertTrue(Settings(lock = false, hide = true).hidden)
        assertTrue(Settings(lock = true, hide = false).hidden)
        assertTrue(Settings(lock = true, hide = true).hidden)
        assertFalse(Settings(lock = false, hide = false).hidden)
    }
}
