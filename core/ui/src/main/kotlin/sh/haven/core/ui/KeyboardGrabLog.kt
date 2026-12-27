package sh.haven.core.ui

import android.content.Context
import android.os.Process
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Persistent event log for [KeyboardGrabService]: binds, unbinds, filter
 * changes and recovery attempts. Logcat rotates within hours, and the
 * service's failures (Android marking it crashed after a ROM kill) surface
 * long after the event. The file sits in the app's external files dir so a
 * release build can be read with
 * `adb pull /sdcard/Android/data/io.github.leanfoundry.havenlite/files/keyboard-grab.log`.
 */
object KeyboardGrabLog {
    private const val TAG = "KeyboardGrab"
    private const val MAX_BYTES = 64 * 1024

    @Volatile
    private var file: File? = null

    private val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

    fun log(context: Context, message: String) {
        Log.i(TAG, message)
        val target = file ?: File(context.getExternalFilesDir(null) ?: context.filesDir, "keyboard-grab.log")
            .also { file = it }
        try {
            synchronized(this) {
                target.appendText(formatLine(stamp.format(Date()), Process.myPid(), message))
                if (target.length() > MAX_BYTES) target.writeText(trimLog(target.readText(), MAX_BYTES / 2))
            }
        } catch (e: Exception) {
            Log.w(TAG, "could not write log file: ${e.message}")
        }
    }
}

internal fun formatLine(time: String, pid: Int, message: String): String = "$time pid=$pid $message\n"

/** Keeps the last [keepChars] of [text], starting at a line boundary. */
internal fun trimLog(text: String, keepChars: Int): String {
    if (text.length <= keepChars) return text
    val tail = text.substring(text.length - keepChars)
    val newline = tail.indexOf('\n')
    return if (newline < 0) tail else tail.substring(newline + 1)
}
