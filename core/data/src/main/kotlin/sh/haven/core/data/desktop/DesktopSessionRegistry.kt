package sh.haven.core.data.desktop

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Live connection state of a remote-desktop (VNC/RDP) tab. DISCONNECTED means
 * the tab is still open but its session ended (server logoff, transport death)
 * — distinct from ERROR (a surfaced failure) and from absence (tab closed).
 */
enum class DesktopStatus { CONNECTING, CONNECTED, DISCONNECTED, ERROR }

/**
 * App-scoped mirror of the live state of remote-desktop tabs, keyed by the
 * connection profile id.
 *
 * Desktop tabs live in `DesktopViewModel`, but the connections list (a
 * separate ViewModel) needs to reflect whether a VNC/RDP profile's desktop is
 * connecting / connected so its row shows an accurate indicator. Rather than
 * coupling the two ViewModels, `DesktopViewModel` publishes per-profile status
 * here and `ConnectionsViewModel` observes it. This is the *real* desktop
 * status (the actual handshake), as opposed to merely "the SSH tunnel is up".
 */
@Singleton
class DesktopSessionRegistry @Inject constructor() {
    private val _statuses = MutableStateFlow<Map<String, DesktopStatus>>(emptyMap())
    val statuses: StateFlow<Map<String, DesktopStatus>> = _statuses.asStateFlow()
    private val labels = ConcurrentHashMap<String, String>()

    /** Record [status] (and optional human-readable [label]) for [profileId] (no-op when [profileId] is null). */
    fun setStatus(profileId: String?, status: DesktopStatus, label: String? = null) {
        if (profileId == null) return
        if (!label.isNullOrBlank()) labels[profileId] = label
        _statuses.update { it + (profileId to status) }
    }

    /** Human-readable label recorded for [profileId], or null. */
    fun label(profileId: String): String? = labels[profileId]

    /** Drop any status for [profileId] — the desktop tab is gone. */
    fun clear(profileId: String?) {
        if (profileId == null) return
        labels.remove(profileId)
        _statuses.update { it - profileId }
    }

    // --- Close handles (#437) ---
    //
    // Direct (non-SSH-tunnelled) desktop tabs have no tunnel lease, so a
    // disconnect from outside the tab had no way to close them — the tab
    // survived with a stale status. The tab registers a closure that closes it.

    private val closeHandles = ConcurrentHashMap<String, () -> Unit>()

    /** Register (or replace) the tab-close closure for [profileId]. */
    fun registerCloseHandle(profileId: String?, handle: () -> Unit) {
        if (profileId == null) return
        closeHandles[profileId] = handle
    }

    /** Drop the close handle for [profileId] — the desktop tab is gone. */
    fun clearCloseHandle(profileId: String?) {
        if (profileId == null) return
        closeHandles.remove(profileId)
    }

    /** The close handle for [profileId], or null if none registered. */
    fun closeHandle(profileId: String): (() -> Unit)? = closeHandles[profileId]

    /** Close the tab registered for [profileId], if any. */
    fun close(profileId: String) {
        closeHandles[profileId]?.invoke()
    }

    /** Close all registered desktop tabs (e.g. ForegroundService "Disconnect All"). */
    fun closeAll() {
        closeHandles.values.toList().forEach { runCatching { it.invoke() } }
    }
}
