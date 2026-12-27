package sh.haven.core.data.agent

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * A live, interactive single-app window: a GUI app running under a cage kiosk
 * in the guest, reached over VNC at [host]:[port]. The overlay embeds the VNC
 * viewer.
 */
data class PresentedMedia(
    val id: Long,
    /** Optional one-line caption shown above the window. */
    val caption: String? = null,
    /** VNC endpoint + the DesktopManager session to stop on dismiss. */
    val host: String? = null,
    val port: Int? = null,
    val sessionId: String? = null,
    /** Open filling the whole screen (escaping the sheet) instead of the 420dp box. */
    val fullscreen: Boolean = false,
    /** The cage output scale this window launched at (seeds the 3-finger scale gesture). */
    val scale: Float = 1f,
    /** The resolution token ("auto" | "WxH"); "auto" lets fullscreen refit the cage to the screen. */
    val resolution: String = "auto",
    val presentedAt: Long = System.currentTimeMillis(),
)

/**
 * The app windows that are on screen or docked.
 *
 * Unlike [AgentUiCommandBus] (fire-and-forget navigation *commands* with
 * `replay = 0`), a presented window is **state**: it must stay until the user
 * dismisses it, and survive a recomposition or a brief backgrounding. So this
 * is a `@Singleton` holding a [StateFlow] queue the top-of-tree host renders.
 *
 * The queue is capped at [MAX_QUEUE]; pushing past the cap drops the oldest
 * entry.
 */
@Singleton
class AgentPresentationManager @Inject constructor() {

    private val nextId = AtomicLong(1)

    private val _pending = MutableStateFlow<List<PresentedMedia>>(emptyList())
    /** All currently-showing windows, oldest first. Drives the presentation host. */
    val pending: StateFlow<List<PresentedMedia>> = _pending.asStateFlow()

    private val _minimizedIds = MutableStateFlow<Set<Long>>(emptySet())
    /**
     * Ids of the windows the user has backgrounded to an edge icon. They stay in [pending] (the cage + VNC keep running) but
     * the host skips rendering them; the edge dock renders an icon per id.
     * Invariant: at most one app window is *non*-minimized at a time (the one
     * shown full-overlay). [presentAppWindow] and [restore] enforce it.
     */
    val minimizedIds: StateFlow<Set<Long>> = _minimizedIds.asStateFlow()

    /**
     * Enqueue a window backed by a cage-kiosk VNC session at [host]:[port].
     * [sessionId] is the DesktopManager session the UI stops when the window
     * is dismissed.
     */
    fun presentAppWindow(
        host: String,
        port: Int,
        sessionId: String,
        caption: String?,
        fullscreen: Boolean = false,
        scale: Float = 1f,
        resolution: String = "auto",
    ): Long {
        // Auto-background the currently-focused app window so the new one takes
        // the single full-overlay slot; the previous one becomes an edge icon.
        currentFocusedAppWindowId()?.let { _minimizedIds.value = _minimizedIds.value + it }
        return enqueue(
            PresentedMedia(
                id = nextId.getAndIncrement(),
                caption = caption,
                host = host,
                port = port,
                sessionId = sessionId,
                fullscreen = fullscreen,
                scale = scale,
                resolution = resolution,
            ),
        )
    }

    /** The id of the app window currently shown full-overlay, or null. */
    private fun currentFocusedAppWindowId(): Long? =
        _pending.value.firstOrNull { it.id !in _minimizedIds.value }?.id

    /** Background an app window to an edge icon (keeps the cage + VNC alive). */
    fun minimize(id: Long) {
        _minimizedIds.value = _minimizedIds.value + id
    }

    /**
     * Restore a backgrounded app window to the full overlay. Backgrounds the
     * current focused window first (single-focus invariant), then un-minimizes
     * [id] and moves it to the front of [pending] so the host renders it.
     */
    fun restore(id: Long) {
        currentFocusedAppWindowId()?.let { focused ->
            if (focused != id) _minimizedIds.value = _minimizedIds.value + focused
        }
        _minimizedIds.value = _minimizedIds.value - id
        val item = _pending.value.firstOrNull { it.id == id } ?: return
        _pending.value = listOf(item) + _pending.value.filterNot { it.id == id }
    }

    private fun enqueue(item: PresentedMedia): Long {
        _pending.value = (_pending.value + item).takeLast(MAX_QUEUE)
        return item.id
    }

    /**
     * Called by the UI when the user dismisses a window (taps Dismiss or the
     * edge icon's close). Removes it from the queue. The UI layer is
     * responsible for stopping the DesktopManager session — this manager
     * (core:data) doesn't depend on core:local.
     */
    fun dismiss(id: Long) {
        _pending.value = _pending.value.filterNot { it.id == id }
        _minimizedIds.value = _minimizedIds.value - id
    }

    private companion object {
        const val MAX_QUEUE = 8
    }
}
