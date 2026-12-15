package sh.haven.core.ui

import android.view.KeyEvent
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
