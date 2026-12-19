package sh.haven.core.ui

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardGrabServiceTest {
    @Test
    fun grabsShortcutKeysWhileHavenHasFocus() {
        for (key in listOf(
            KeyEvent.KEYCODE_META_LEFT, KeyEvent.KEYCODE_META_RIGHT, KeyEvent.KEYCODE_TAB,
            KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_D,
            KeyEvent.KEYCODE_MENU,
        )) {
            assertTrue("key $key", shouldGrabKey(key, windowHasFocus = true))
        }
    }

    @Test
    fun leavesEveryKeyAloneWithoutFocus() {
        assertFalse(shouldGrabKey(KeyEvent.KEYCODE_META_LEFT, windowHasFocus = false))
        assertFalse(shouldGrabKey(KeyEvent.KEYCODE_TAB, windowHasFocus = false))
    }

    @Test
    fun findsTheServiceInTheEnabledServicesSetting() {
        val pkg = "sh.haven.app"
        val cls = "sh.haven.core.ui.KeyboardGrabService"
        assertTrue(enabledServicesContain("$pkg/$cls", pkg, cls))
        assertTrue(enabledServicesContain("com.other/.A11y:$pkg/$cls", pkg, cls))
        assertTrue(enabledServicesContain("a.b/.C", "a.b", "a.b.C"))
        assertFalse(enabledServicesContain(null, pkg, cls))
        assertFalse(enabledServicesContain("", pkg, cls))
        assertFalse(enabledServicesContain("com.other/$cls", pkg, cls))
        assertFalse(enabledServicesContain("$pkg/sh.haven.core.ui.Other", pkg, cls))
    }

    @Test
    fun removesOnlyTheServiceFromTheEnabledServicesSetting() {
        val pkg = "sh.haven.app"
        val cls = "sh.haven.core.ui.KeyboardGrabService"
        assertEquals("", enabledServicesWithout("$pkg/$cls", pkg, cls))
        assertEquals("com.a/.A:com.b/.B", enabledServicesWithout("com.a/.A:$pkg/$cls:com.b/.B", pkg, cls))
        assertEquals("", enabledServicesWithout(null, pkg, cls))
    }

    @Test
    fun leavesSystemKeysWithTheSystem() {
        for (key in listOf(
            KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_BACK,
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_BRIGHTNESS_UP,
        )) {
            assertFalse("key $key", shouldGrabKey(key, windowHasFocus = true))
        }
    }
}
