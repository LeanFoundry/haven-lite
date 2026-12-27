package sh.haven.core.ui

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import android.view.ViewTreeObserver
import android.view.Window
import android.view.accessibility.AccessibilityEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Keyboard grab for releases without the window capture API (below Android
 * 16 QPR2, see [KeyboardCapture]), and alongside it on ROMs that act on
 * shortcuts past native capture (HyperOS 4 opens recents on Alt+Tab).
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
        KeyboardGrabLog.log(this, "service connected")
        instance = this
        KeyboardGrabFallback.serviceRunning = true
        applyFiltering()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        KeyboardGrabLog.log(this, "service unbound")
        disconnect()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        KeyboardGrabLog.log(this, "service destroyed")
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
            val on = wanted and AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS != 0
            KeyboardGrabLog.log(this, "key filtering ${if (on) "on" else "off"}")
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

    override fun onInterrupt() {
        KeyboardGrabLog.log(this, "service interrupted")
    }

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

    /** Whether the user has the service on in Accessibility settings, running or not. */
    fun isEnabledInSettings(context: Context): Boolean = enabledServicesContain(
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES),
        context.packageName,
        KeyboardGrabService::class.java.name,
    )

    private var recovering = false
    private var grantHintLogged = false

    /**
     * Rebinds the service when Settings has it enabled but Android isn't
     * running it. When Haven's process dies (a crash, or a ROM cleaner such
     * as MIUI's OneKeyClean) Android marks the service crashed and doesn't
     * bind it again, even after Haven restarts. Taking the service out of
     * the enabled list and putting it back clears that mark, as the user's
     * off/on toggle does. Writing the list needs WRITE_SECURE_SETTINGS,
     * which only adb can grant; without it the log says how. (Disabling and
     * re-enabling the component instead drops the service from the enabled
     * list and leaves it marked crashed.) Call on the main thread when
     * Haven comes to the foreground.
     */
    fun recoverIfStopped(context: Context) {
        if (recovering) return
        recovering = true
        val app = context.applicationContext
        val main = Handler(Looper.getMainLooper())
        val component = ComponentName(app, KeyboardGrabService::class.java)
        val resolver = app.contentResolver
        val key = Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        // Grace period: after a cold start Android may still be binding the service.
        main.postDelayed({
            val setting = Settings.Secure.getString(resolver, key)
            if (KeyboardGrabService.instance != null ||
                !enabledServicesContain(setting, component.packageName, component.className)
            ) {
                recovering = false
                return@postDelayed
            }
            if (app.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                if (!grantHintLogged) {
                    grantHintLogged = true
                    KeyboardGrabLog.log(
                        app,
                        "enabled in Settings but not running; toggle it off and on in " +
                            "Settings > Accessibility, or let haven-lite do it: adb shell pm grant " +
                            "${app.packageName} ${Manifest.permission.WRITE_SECURE_SETTINGS}",
                    )
                }
                recovering = false
                return@postDelayed
            }
            KeyboardGrabLog.log(app, "enabled in Settings but not running; re-enabling it")
            try {
                Settings.Secure.putString(
                    resolver, key, enabledServicesWithout(setting, component.packageName, component.className),
                )
            } catch (e: Exception) {
                KeyboardGrabLog.log(app, "recovery failed: cannot write $key: $e")
                recovering = false
                return@postDelayed
            }
            // Separate steps, so Android sees the service leave the list and return.
            main.postDelayed({
                try {
                    Settings.Secure.putString(resolver, key, setting)
                } catch (e: Exception) {
                    KeyboardGrabLog.log(app, "recovery failed: cannot restore $key: $e")
                    recovering = false
                    return@postDelayed
                }
                main.postDelayed({
                    KeyboardGrabLog.log(
                        app,
                        if (KeyboardGrabService.instance != null) "recovery succeeded"
                        else "recovery failed: service still not running",
                    )
                    recovering = false
                }, RECOVERY_STEP_MS)
            }, RECOVERY_STEP_MS)
        }, RECOVERY_STEP_MS)
    }

    private const val RECOVERY_STEP_MS = 2_000L
}

/**
 * Whether the colon-separated `ENABLED_ACCESSIBILITY_SERVICES` [setting]
 * lists [pkg]/[cls], in full or `pkg/.Suffix` form.
 */
internal fun enabledServicesContain(setting: String?, pkg: String, cls: String): Boolean =
    setting.orEmpty().split(':').any { isService(it, pkg, cls) }

/** [setting] with every [pkg]/[cls] entry removed. */
internal fun enabledServicesWithout(setting: String?, pkg: String, cls: String): String =
    setting.orEmpty().split(':').filterNot { it.isEmpty() || isService(it, pkg, cls) }.joinToString(":")

private fun isService(entry: String, pkg: String, cls: String): Boolean {
    val slash = entry.indexOf('/')
    if (slash < 0 || entry.substring(0, slash) != pkg) return false
    val name = entry.substring(slash + 1)
    return (if (name.startsWith(".")) pkg + name else name) == cls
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
