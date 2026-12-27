package sh.haven.app.desktop

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import sh.haven.core.data.agent.PresentedMedia
import javax.inject.Inject
import javax.inject.Singleton

/**
 * App-scoped Picture-in-Picture state, bridging [MainActivity] (which owns the
 * PiP lifecycle) and the Compose tree.
 *
 * - [activePipMedia] is the app window currently eligible for PiP — set by
 *   `PresentationHost` when a window is shown, cleared on dismiss. MainActivity
 *   uses it to keep `PictureInPictureParams` current (aspect ratio and
 *   auto-enter) and to render its live VNC frame as the full-bleed PiP view
 *   (#225).
 * - [isInPip] is pushed from `Activity.onPictureInPictureModeChanged` so the
 *   composition can swap to the minimal PiP UI (and so the biometric re-lock is
 *   suppressed while floating).
 */
@Singleton
class PipController @Inject constructor() {
    private val _isInPip = MutableStateFlow(false)
    val isInPip: StateFlow<Boolean> = _isInPip.asStateFlow()

    private val _activePipMedia = MutableStateFlow<PresentedMedia?>(null)
    val activePipMedia: StateFlow<PresentedMedia?> = _activePipMedia.asStateFlow()

    fun setInPip(value: Boolean) { _isInPip.value = value }

    fun setActivePipMedia(media: PresentedMedia?) { _activePipMedia.value = media }
}
