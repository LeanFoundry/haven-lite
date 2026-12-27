package sh.haven.app.desktop

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import sh.haven.app.MainActivity
import sh.haven.app.R
import sh.haven.core.data.agent.AgentPresentationManager
import sh.haven.core.data.agent.PresentedMedia
import sh.haven.core.local.DesktopManager
import sh.haven.feature.vnc.VncSessionContent
import javax.inject.Inject

/**
 * Thin Hilt + Compose wrapper around the app-scoped
 * [AgentPresentationManager].
 */
@HiltViewModel
internal class PresentationHostViewModel @Inject constructor(
    private val manager: AgentPresentationManager,
    private val desktopManager: DesktopManager,
    private val connectionStore: AppWindowConnectionStore,
    private val pipController: PipController,
    private val preferencesRepository: sh.haven.core.data.preferences.UserPreferencesRepository,
) : ViewModel() {
    val pending: StateFlow<List<PresentedMedia>> = manager.pending
    val minimizedIds: StateFlow<Set<Long>> = manager.minimizedIds
    val mouseGestures: StateFlow<sh.haven.core.ui.DesktopMouseGestureConfig> = combine(
        preferencesRepository.desktopLongPressAction,
        preferencesRepository.desktopTwoFingerTapAction,
        preferencesRepository.desktopThreeFingerTapAction,
        preferencesRepository.desktopScrollSpeed,
        preferencesRepository.desktopScrollInertia,
    ) { lp, two, three, speed, inertia ->
        sh.haven.core.ui.DesktopMouseGestureConfig(
            longPressAction = sh.haven.core.ui.DesktopGestureAction.fromStorage(
                lp,
                sh.haven.core.ui.DesktopGestureAction.RIGHT_CLICK,
            ),
            twoFingerTapAction = sh.haven.core.ui.DesktopGestureAction.fromStorage(
                two,
                sh.haven.core.ui.DesktopGestureAction.MIDDLE_CLICK,
            ),
            threeFingerTapAction = sh.haven.core.ui.DesktopGestureAction.fromStorage(
                three,
                sh.haven.core.ui.DesktopGestureAction.NONE,
            ),
            scroll = sh.haven.core.ui.RemoteScrollConfig(speed = speed, inertia = inertia),
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        sh.haven.core.ui.DesktopMouseGestureConfig.DEFAULT,
    )

    init {
        viewModelScope.launch {
            desktopManager.appWindowExits.collect { exitedSid ->
                manager.pending.value
                    .filter { it.sessionId == exitedSid }
                    .forEach { dismiss(it) }
            }
        }
    }

    /** Background an app window to an edge icon (keeps the cage + VNC alive). */
    fun minimize(id: Long) = manager.minimize(id)

    /**
     * Live-adjust a running app window's cage output scale (the 3-finger pinch),
     * and persist it to the saved app (matched by command, preserving its other
     * fields) so the scale sticks for next launch.
     */
    fun changeAppWindowScale(sessionId: String, scale: Float) {
        viewModelScope.launch(Dispatchers.IO) {
            desktopManager.setAppWindowScale(sessionId, scale)
            desktopManager.appWindows.value[sessionId]?.command?.let { cmd ->
                runCatching {
                    val existing = preferencesRepository.appWindowDefs.first()
                        .items.firstOrNull { it.command == cmd }
                    preferencesRepository.upsertAppWindowDef(
                        label = "",
                        command = cmd,
                        createdBy = sh.haven.core.data.preferences.AppWindowOrigin.USER,
                        fullscreen = existing?.fullscreen ?: true,
                        resolution = null,
                        scale = scale,
                    )
                }
            }
        }
    }

    /**
     * Re-mode a running app window's cage to [w]x[h] so it refits the current
     * screen (fullscreen-enter / rotation). Transient — the saved def stays
     * "auto" and recomputes the fit each time.
     */
    fun changeAppWindowResolution(sessionId: String, w: Int, h: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            desktopManager.setAppWindowResolution(sessionId, w, h)
        }
    }

    /** Restore a backgrounded app window to the full overlay. */
    fun restore(id: Long) = manager.restore(id)

    /**
     * The live VNC controller for an app window, owned by the store (so it
     * survives the overlay→PiP→overlay transition). Null if the media lacks
     * connection details.
     */
    fun controllerFor(media: PresentedMedia): AppWindowVncController? {
        val host = media.host ?: return null
        val port = media.port ?: return null
        val sid = media.sessionId ?: return null
        return connectionStore.controllerFor(sid, host, port)
    }

    /** Tell the PiP layer which presented item (if any) is currently on screen. */
    fun setActivePipMedia(media: PresentedMedia?) = pipController.setActivePipMedia(media)

    /**
     * Dismiss a window. Removes it from the queue immediately (UI stays
     * responsive), clears the PiP active window, releases the VNC connection
     * from the store, and stops the backing cage-kiosk session off-thread.
     * core:data's manager can't do the last two — it doesn't depend on
     * core:local / core:vnc — so the teardown lives here.
     */
    fun dismiss(media: PresentedMedia) {
        manager.dismiss(media.id)
        pipController.setActivePipMedia(null)
        media.sessionId?.let { sid ->
            connectionStore.release(sid)
            viewModelScope.launch(Dispatchers.IO) { desktopManager.stopAppWindow(sid) }
        }
    }
}

/**
 * Top-of-tree host for app windows. Mounted from
 * `MainActivity.setContent { ... }` so it floats above whatever screen is
 * active.
 *
 * Renders the **oldest** pending [PresentedMedia]; when the user dismisses
 * it the next (if any) slides in. A tap-outside or swipe backgrounds it.
 *
 * The displayed-snapshot indirection is a defence:
 * tearing a ModalBottomSheet out of composition the instant the manager
 * clears the item leaves a stuck full-screen scrim. We instead animate the
 * sheet out via `sheetState.hide()` and drop the snapshot only once it's
 * gone.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PresentationHost(viewModel: PresentationHostViewModel = hiltViewModel()) {
    val pending by viewModel.pending.collectAsStateWithLifecycle()
    val minimized by viewModel.minimizedIds.collectAsStateWithLifecycle()
    val mouseGestures by viewModel.mouseGestures.collectAsStateWithLifecycle()
    val externalDisplayController = sh.haven.core.ui.LocalExternalDisplayProjectionController.current
    if (externalDisplayController != null) {
        AppWindowExternalDisplaySync(
            pending = pending,
            viewModel = viewModel,
            controller = externalDisplayController,
        )
    }
    // Render the focused item: the oldest pending one that isn't backgrounded.
    // Minimized app windows stay live (edge icons) but are skipped here.
    val upstream = pending.firstOrNull { it.id !in minimized }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var displayed by remember { mutableStateOf<PresentedMedia?>(null) }
    LaunchedEffect(upstream?.id) {
        val u = upstream
        if (u != null) {
            displayed = u
        } else if (displayed != null) {
            runCatching { sheetState.hide() }
            displayed = null
        }
        // Tell the PiP layer which window is on screen (for the floating view and
        // auto-enter). Cleared when nothing is shown. NOT cleared on dispose — an
        // overlay→PiP transition disposes this host but the window must stay
        // PiP-active. (#225)
        viewModel.setActivePipMedia(u)
    }
    val current = displayed ?: return

    ModalBottomSheet(
        // Tap-outside / swipe-away *backgrounds* the window (keeps the cage + VNC
        // alive, docks an edge icon) rather than tearing it down — only the
        // viewer's Close button / edge-icon ✕ kill the cage.
        onDismissRequest = { viewModel.minimize(current.id) },
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 8.dp),
        ) {
            Text(
                text = current.caption.orEmpty(),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(4.dp))

            val controller = viewModel.controllerFor(current)
            if (controller != null) {
                val context = LocalContext.current
                // Resolved at composition: compose-lint forbids
                // context.getString for resource values inside callbacks.
                val scaleSavedMessage = stringResource(R.string.app_window_scale_saved)
                // Host owns the fullscreen state for app windows so it can
                // promote the window into a full-window Dialog (the 420dp
                // sheet box can't grow). Seeds from the per-app flag; the
                // id key resets it per presented window but not when the
                // composable merely re-parents sheet↔Dialog.
                var appFullscreen by rememberSaveable(current.id) {
                    mutableStateOf(current.fullscreen)
                }
                AppWindowContent(
                    sessionKey = "app-window:${current.id}",
                    controller = controller,
                    mouseGestures = mouseGestures,
                    fullscreen = appFullscreen,
                    onFullscreenChange = { appFullscreen = it },
                    // Close (in the viewer's own toolbar) tears the cage
                    // down; minimize backgrounds it to an edge icon
                    // (keeps it alive); PiP enters system PiP. All three
                    // live in the viewer's existing control row — no
                    // second button row here.
                    onDismiss = { viewModel.dismiss(current) },
                    onMinimize = { viewModel.minimize(current.id) },
                    onPictureInPicture = {
                        viewModel.setActivePipMedia(current)
                        (context.findActivity() as? MainActivity)?.enterPipForMedia()
                    },
                    currentScale = current.scale,
                    onChangeScale = { s ->
                        current.sessionId?.let { viewModel.changeAppWindowScale(it, s) }
                    },
                    onSaveDefault = { s ->
                        current.sessionId?.let { viewModel.changeAppWindowScale(it, s) }
                        Toast.makeText(context, scaleSavedMessage, Toast.LENGTH_SHORT)
                            .show()
                    },
                    autoFit = current.resolution == "auto",
                    onFitToScreen = { w, h ->
                        current.sessionId?.let { viewModel.changeAppWindowResolution(it, w, h) }
                    },
                )
            } else {
                Text(stringResource(R.string.app_present_app_missing_details))
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    LaunchedEffect(current.id, upstream?.id) {
        if (shouldShowModalSheet(displayedId = current.id, upstreamId = upstream?.id)) {
            runCatching { sheetState.show() }
        }
    }
}

/**
 * Whether [PresentationHost] should invoke `sheetState.show()` after
 * composition for the current displayed snapshot.
 *
 * Intentionally does NOT gate on `!sheetState.isVisible`: when a back-to-back
 * window arrives while the previous sheet's `sheetState.hide()` is still
 * animating, cancelling `hide()` leaves the sheet slid down off-screen while
 * Material 3's `currentValue` is still `Expanded` (`isVisible == true`).
 * Calling `show()` unconditionally whenever [displayedId] matches the active
 * [upstreamId] animates the sheet back into view instead of leaving a blank
 * scrim until the user taps the sheet area.
 */
internal fun shouldShowModalSheet(
    displayedId: Any?,
    upstreamId: Any?,
): Boolean = displayedId != null && displayedId == upstreamId

/** Unwrap a Compose [Context] to its hosting [Activity], or null. */
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * A live single-app window: embeds the reusable [VncSessionContent] (which
 * already does pinch-zoom / pan / drag / fullscreen) bound to a
 * store-owned [AppWindowVncController] connected to the cage-kiosk wayvnc.
 * The controller lifecycle is the PresentedMedia (via [AppWindowConnectionStore]),
 * not this composable — so it survives an overlay→PiP→overlay round-trip and the
 * sheet↔Dialog re-parent below.
 *
 * Not [fullscreen]: rendered in the fixed-height sheet box. [fullscreen]: the
 * 420dp box can't grow, so the window is promoted into a full-window [Dialog]
 * that escapes the bottom sheet (immersive, edge-to-edge). The in-viewer
 * fullscreen toggle, back-press and swipe all flip [onFullscreenChange].
 * [onDismiss] tears the window down.
 */
@Composable
private fun AppWindowExternalDisplaySync(
    pending: List<PresentedMedia>,
    viewModel: PresentationHostViewModel,
    controller: sh.haven.core.ui.ExternalDisplayProjectionController,
) {
    val activeKey = controller.activeSessionKey
    val validKeys = pending.map { "app-window:${it.id}" }.toSet()

    LaunchedEffect(activeKey, validKeys) {
        if (activeKey != null && activeKey.startsWith("app-window:") && activeKey !in validKeys) {
            controller.releaseSession(
                sessionKey = activeKey,
                fallbackSessionKey = validKeys.firstOrNull(),
            )
        }
    }

    val projectedItem = pending.find { "app-window:${it.id}" == activeKey }
    val vncController = projectedItem?.let { viewModel.controllerFor(it) }
    if (projectedItem != null && vncController != null) {
        val key = "app-window:${projectedItem.id}"
        val connected by vncController.connected.collectAsStateWithLifecycle()
        val frame by vncController.frame.collectAsStateWithLifecycle()
        if (connected && frame != null && !controller.isViewerMounted(key)) {
            androidx.compose.runtime.SideEffect {
                controller.updateSessionFrame(
                    sessionKey = key,
                    frame = frame,
                    showCursor = true,
                    coverFill = false,
                )
            }
        }
    }
}

@Composable
private fun AppWindowContent(
    sessionKey: String,
    controller: AppWindowVncController,
    mouseGestures: sh.haven.core.ui.DesktopMouseGestureConfig,
    fullscreen: Boolean,
    onFullscreenChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onMinimize: () -> Unit,
    onPictureInPicture: () -> Unit,
    currentScale: Float,
    onChangeScale: (Float) -> Unit,
    /** Persist the current output scale as this app's per-app default. */
    onSaveDefault: (Float) -> Unit,
    /** App resolution is "auto" → refit the cage to the screen on enter/rotation. */
    autoFit: Boolean,
    onFitToScreen: (Int, Int) -> Unit,
) {
    if (fullscreen) {
        Dialog(
            onDismissRequest = { onFullscreenChange(false) },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
                dismissOnBackPress = true,
            ),
        ) {
            val dialogView = LocalView.current
            val density = LocalDensity.current
            val config = LocalConfiguration.current
            // Display rounded-corner radius (px); 0 on flat screens.
            var cornerPx by remember { mutableIntStateOf(0) }
            LaunchedEffect(dialogView) {
                // Hide the dialog window's system bars for a true immersive view.
                val w = (dialogView.parent as? DialogWindowProvider)?.window ?: return@LaunchedEffect
                WindowCompat.getInsetsController(w, dialogView).apply {
                    hide(WindowInsetsCompat.Type.systemBars())
                    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
                if (android.os.Build.VERSION.SDK_INT >= 31) {
                    val ins = w.decorView.rootWindowInsets
                    cornerPx = ins?.let {
                        intArrayOf(
                            android.view.RoundedCorner.POSITION_TOP_LEFT,
                            android.view.RoundedCorner.POSITION_TOP_RIGHT,
                            android.view.RoundedCorner.POSITION_BOTTOM_LEFT,
                            android.view.RoundedCorner.POSITION_BOTTOM_RIGHT,
                        ).maxOf { p -> it.getRoundedCorner(p)?.radius ?: 0 }
                    } ?: 0
                }
            }
            val portrait = config.screenHeightDp >= config.screenWidthDp
            val cornerDp = with(density) { cornerPx.toDp() }
            // Auto: re-mode the cage to fit the corner-safe area (inset on the
            // SHORT edges) on fullscreen-enter and on every rotation. The
            // framebuffer then matches the inset box aspect → exact fill, no crop.
            if (autoFit) {
                val screenWpx = Math.round(config.screenWidthDp * density.density)
                val screenHpx = Math.round(config.screenHeightDp * density.density)
                LaunchedEffect(portrait, screenWpx, screenHpx, cornerPx) {
                    val safeW = if (portrait) screenWpx else (screenWpx - 2 * cornerPx).coerceAtLeast(1)
                    val safeH = if (portrait) (screenHpx - 2 * cornerPx).coerceAtLeast(1) else screenHpx
                    onFitToScreen(safeW, safeH)
                }
            }
            // Inset the SHORT edges (auto) so the cage clears the rounded corners
            // while filling the long dimension; fixed-resolution windows get a
            // uniform inset fallback (they aren't re-moded to fit).
            val insetMod = when {
                !autoFit -> Modifier.padding(cornerDp)
                portrait -> Modifier.padding(vertical = cornerDp)
                else -> Modifier.padding(horizontal = cornerDp)
            }
            Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                Box(modifier = Modifier.fillMaxSize().then(insetMod)) {
                    AppWindowVnc(sessionKey, controller, mouseGestures, true, onFullscreenChange, onDismiss, onMinimize, onPictureInPicture, currentScale, onChangeScale, onSaveDefault)
                }
            }
        }
        // The opaque dialog covers this; a stable-height placeholder keeps the
        // sheet from animating its height while fullscreen is up.
        Box(modifier = Modifier.fillMaxWidth().height(420.dp))
    } else {
        Box(modifier = Modifier.fillMaxWidth().height(420.dp)) {
            AppWindowVnc(sessionKey, controller, mouseGestures, false, onFullscreenChange, onDismiss, onMinimize, onPictureInPicture, currentScale, onChangeScale, onSaveDefault)
        }
    }
}

/** The shared [VncSessionContent] wiring for an app window, in either container. */
@Composable
private fun AppWindowVnc(
    sessionKey: String,
    controller: AppWindowVncController,
    mouseGestures: sh.haven.core.ui.DesktopMouseGestureConfig,
    fullscreenOverride: Boolean,
    onFullscreenChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onMinimize: () -> Unit,
    onPictureInPicture: () -> Unit,
    currentScale: Float,
    onChangeScale: (Float) -> Unit,
    onSaveDefault: (Float) -> Unit,
) {
    VncSessionContent(
        connected = controller.connected,
        frame = controller.frame,
        error = controller.error,
        onTap = { x, y -> controller.click(x, y, 1) },
        onMiddleClick = { x, y -> controller.click(x, y, 2) },
        onLongPress = { x, y -> controller.click(x, y, 3) },
        mouseGestures = mouseGestures,
        onDragStart = { x, y -> controller.dragStart(x, y) },
        onDrag = { x, y -> controller.drag(x, y) },
        onDragEnd = { controller.dragEnd() },
        onScrollUp = { controller.scroll(true) },
        onScrollDown = { controller.scroll(false) },
        onPressButton = { btn -> controller.pressButton(btn) },
        onReleaseButton = { btn -> controller.releaseButton(btn) },
        onTypeChar = { c -> controller.typeText(c.toString()) },
        onTypeText = { s -> controller.typeText(s) },
        onSendClipboard = { s -> controller.copyText(s) },
        onKeyDown = { sym -> controller.key(sym, true) },
        onKeyUp = { sym -> controller.key(sym, false) },
        onDisconnect = onDismiss,
        // The viewer's own toolbar gains a minimize + PiP button for app
        // windows (null for full desktops, which don't show them).
        onMinimize = onMinimize,
        onPictureInPicture = onPictureInPicture,
        // App windows: cover-fill + ordinary 2-finger pinch-zoom with a
        // 3-finger cage-output-scale gesture. The desktop viewer instead
        // exposes a viewport/scroll toggle for its 2-finger drag (#286).
        twoFingerZoom = true,
        // Host-controlled fullscreen: the toggle/exit/back routes here so the
        // host can swap the sheet box ↔ the full-window Dialog above.
        fullscreenOverride = fullscreenOverride,
        onFullscreenChanged = onFullscreenChange,
        // 3-finger fullscreen pinch → live cage output scale.
        currentScale = currentScale,
        onChangeScale = onChangeScale,
        onSaveDefault = onSaveDefault,
        sessionKey = sessionKey,
    )
}
