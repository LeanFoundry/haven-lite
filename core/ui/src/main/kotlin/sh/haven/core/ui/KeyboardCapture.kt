package sh.haven.core.ui

import android.os.Build
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect

/**
 * Window-level keyboard grab for remote desktop sessions.
 *
 * Android 16 QPR2 (API 36.1) added
 * `WindowManager.LayoutParams.setKeyboardCaptureEnabled`, guarded by the
 * normal (install-time) `android.permission.CAPTURE_KEYBOARD`. While the
 * capturing window has focus, the system hands it key events before it
 * runs its own system-key and shortcut handling, so Meta, Alt+Tab, Meta+D
 * and similar chords reach the remote instead of the Android launcher.
 * Older releases fall back to [KeyboardGrabService], which the user enables
 * in the accessibility settings.
 */
object KeyboardCapture {
    /** True on releases that expose the capture API (API 36.1+). */
    val isSupported: Boolean
        get() = isKeyboardCaptureSupported(
            Build.VERSION.SDK_INT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) Build.VERSION.SDK_INT_FULL else 0,
        )

    /**
     * True when native capture alone keeps shortcuts from the system. Where
     * false, the grab needs [KeyboardGrabService] running.
     */
    val isSufficient: Boolean
        get() = isNativeCaptureSufficient(isSupported, Build.MANUFACTURER)

    /**
     * Turns capture on or off for [window]. Returns false when the release
     * lacks the API or the platform rejected the request.
     */
    // isSupported is the API 36.1 gate; the app manifest declares CAPTURE_KEYBOARD.
    @android.annotation.SuppressLint("NewApi", "MissingPermission")
    fun setEnabled(window: Window, enabled: Boolean): Boolean {
        if (!isSupported) return false
        return try {
            val attrs = window.attributes
            if (attrs.hasKeyboardCapture() == enabled) return true
            attrs.setKeyboardCaptureEnabled(enabled)
            window.attributes = attrs
            true
        } catch (e: SecurityException) {
            android.util.Log.w("KeyboardCapture", "capture rejected", e)
            false
        }
    }
}

/** Pure version gate, split out for unit tests. */
internal fun isKeyboardCaptureSupported(sdkInt: Int, sdkIntFull: Int): Boolean =
    sdkInt > Build.VERSION_CODES.BAKLAVA ||
        (sdkInt == Build.VERSION_CODES.BAKLAVA && sdkIntFull >= Build.VERSION_CODES_FULL.BAKLAVA_1)

/**
 * Pure gate behind [KeyboardCapture.isSufficient]. HyperOS (Xiaomi, Redmi,
 * POCO all report manufacturer Xiaomi) opens recents on Alt+Tab from
 * Xiaomi's keyboard even while a window holds native capture.
 */
internal fun isNativeCaptureSufficient(nativeSupported: Boolean, manufacturer: String): Boolean =
    nativeSupported && !manufacturer.equals("Xiaomi", ignoreCase = true)

/**
 * Holds the window keyboard grab while [enabled] is true and releases it when
 * [enabled] turns false or the caller leaves composition. The grab is
 * window-wide, so callers must pass false whenever their session is not the
 * visible tab. Uses native capture where [KeyboardCapture.isSupported], and
 * [KeyboardGrabFallback] whenever its service runs. [onResult] reports whether
 * the grab took hold; where native capture isn't [KeyboardCapture.isSufficient],
 * false means the accessibility service isn't enabled.
 */
@Composable
fun KeyboardCaptureEffect(
    window: Window?,
    enabled: Boolean,
    onResult: (Boolean) -> Unit = {},
) {
    DisposableEffect(window, enabled) {
        val native = KeyboardCapture.isSupported
        if (window != null && enabled) {
            // HyperOS 4 (Android 17) delivers Alt+Tab to the capturing window
            // and also hands it to its launcher's recents. The service filters
            // keys before that, so it holds the grab too whenever it runs.
            val viaService = KeyboardGrabFallback.register(window)
            val viaNative = native && KeyboardCapture.setEnabled(window, true)
            onResult(if (KeyboardCapture.isSufficient) viaNative else viaService)
        }
        onDispose {
            if (window != null && enabled) {
                if (native) KeyboardCapture.setEnabled(window, false)
                KeyboardGrabFallback.unregister(window)
            }
        }
    }
}
