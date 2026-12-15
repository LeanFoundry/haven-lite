package sh.haven.core.ui

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.provider.Settings
import android.view.KeyEvent
import android.view.ViewTreeObserver
import android.view.Window
import android.view.accessibility.AccessibilityEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Keyboard grab fallback for releases without the window capture API
 * (below Android 16 QPR2, see [KeyboardCapture]).
 *
 * An accessibility service that requests key filtering sees hardware key
 * events before the system runs its shortcut handling (Meta, Alt+Tab,
 * Meta+D). While a session holds the grab and Haven's window has focus, the
 * service consumes each key and hands it to that window's
 * `dispatchKeyEvent`, the same entry point native capture delivers to. Key
 * filtering is requested only while a grab is held and Haven's window has
 * focus, so the service never sees keys typed into other apps. Android only
 * filters keys from real input devices; `adb shell input` bypasses the
 * service, so test with a physical keyboard or `sendevent`. The user
 * enables the service once in Settings → Accessibility.
 */
class KeyboardGrabService : AccessibilityService() {

    override fun onServiceConnected() {
        instance = this
        KeyboardGrabFallback.serviceRunning = true
        applyFiltering()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        disconnect()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    private fun disconnect() {
        if (instance === this) instance = null
        KeyboardGrabFallback.serviceRunning = false
    }

    /**
     * Requests key filtering exactly while a grab target is registered and its
     * window has focus, so keys typed into other apps never reach the service.
     */
    internal fun applyFiltering() {
        val info = serviceInfo ?: return
        val wanted = if (KeyboardGrabFallback.window?.decorView?.hasWindowFocus() == true) {
            info.flags or AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        } else {
            info.flags and AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS.inv()
        }
        if (wanted != info.flags) {
            info.flags = wanted
            serviceInfo = info
        }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val window = KeyboardGrabFallback.window ?: return false
        if (!shouldGrabKey(event.keyCode, window.decorView.hasWindowFocus())) return false
        window.callback?.dispatchKeyEvent(event)
        return true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    internal companion object {
        @Volatile
        var instance: KeyboardGrabService? = null
    }
}

/** Grab target registry shared by sessions and [KeyboardGrabService]. */
object KeyboardGrabFallback {
    /** True while the user has the service enabled and Android has bound it. */
    var serviceRunning by mutableStateOf(false)
        internal set

    /** Window whose session holds the grab; read on the main thread. */
    internal var window: Window? = null
        private set

    private val focusListener = ViewTreeObserver.OnWindowFocusChangeListener {
        KeyboardGrabService.instance?.applyFiltering()
    }

    /** Routes keys to [target]. Returns false when the service isn't running. */
    fun register(target: Window): Boolean {
        val service = KeyboardGrabService.instance ?: return false
        window?.let { unregister(it) }
        window = target
        target.decorView.viewTreeObserver.addOnWindowFocusChangeListener(focusListener)
        service.applyFiltering()
        return true
    }

    fun unregister(target: Window) {
        if (window !== target) return
        target.decorView.viewTreeObserver.removeOnWindowFocusChangeListener(focusListener)
        window = null
        KeyboardGrabService.instance?.applyFiltering()
    }

    /** Opens the system list where the user enables the service. */
    fun settingsIntent(): Intent =
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

/**
 * Whether the grab takes [keyCode] away from the system. Keys the system
 * acts on before any app (power, volume, media, call, home) stay with it,
 * as they do under native capture; nothing is taken while Haven's window
 * lacks focus, so a dialog or another app gets its keys normally.
 */
internal fun shouldGrabKey(keyCode: Int, windowHasFocus: Boolean): Boolean =
    windowHasFocus && keyCode !in SYSTEM_KEYS

private val SYSTEM_KEYS = setOf(
    KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_SLEEP, KeyEvent.KEYCODE_WAKEUP,
    KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_APP_SWITCH,
    KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE,
    KeyEvent.KEYCODE_MUTE, KeyEvent.KEYCODE_CALL, KeyEvent.KEYCODE_ENDCALL,
    KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.KEYCODE_CAMERA, KeyEvent.KEYCODE_FOCUS,
    KeyEvent.KEYCODE_BRIGHTNESS_DOWN, KeyEvent.KEYCODE_BRIGHTNESS_UP,
    KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
    KeyEvent.KEYCODE_MEDIA_STOP, KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS,
    KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
    KeyEvent.KEYCODE_MEDIA_RECORD, KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK,
)
