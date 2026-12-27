package sh.haven.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import sh.haven.core.data.NativeCrashLog
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import sh.haven.core.data.preferences.UserPreferencesRepository
import sh.haven.core.stepca.CertRenewalWorker
import javax.inject.Inject

@HiltAndroidApp
class HavenApp : Application(), Configuration.Provider {

    @Inject lateinit var preferencesRepository: UserPreferencesRepository
    @Inject lateinit var agentSignApprover: dagger.Lazy<sh.haven.app.agentsign.AgentSignApprover>
    @Inject lateinit var launcherShortcutManager: sh.haven.app.launcher.LauncherShortcutManager
    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var prootManager: dagger.Lazy<sh.haven.core.local.ProotManager>
    @Inject lateinit var desktopManager: dagger.Lazy<sh.haven.core.local.DesktopManager>
    @Inject lateinit var systemVmManager: dagger.Lazy<sh.haven.core.local.SystemVmManager>
    @Inject lateinit var sessionManagerRegistry: dagger.Lazy<sh.haven.core.session.SessionManagerRegistry>
    @Inject lateinit var backupAutoSyncScheduler: dagger.Lazy<sh.haven.app.backup.BackupAutoSyncScheduler>
    @Inject lateinit var backupAutoPullScheduler: dagger.Lazy<sh.haven.app.backup.BackupAutoPullScheduler>
    @Inject lateinit var sshTerminalEmulatorOwner: sh.haven.feature.terminal.SshTerminalEmulatorOwner
    @Inject lateinit var updateNotifier: dagger.Lazy<sh.haven.app.update.UpdateNotifier>
    @Inject lateinit var usbMountCorrelator: dagger.Lazy<sh.haven.app.usb.UsbMountCorrelator>
    @Inject lateinit var tunnelPortForwardManager: dagger.Lazy<sh.haven.core.tunnel.TunnelPortForwardManager>

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Required by [Configuration.Provider] so the Hilt-aware worker
     * factory is wired before any [androidx.work.WorkManager] lookup.
     * [CertRenewalWorker] (#133 phase 2b) needs `@AssistedInject` deps,
     * which require this. Other workers (e.g. ReticulumWorker) keep
     * working unchanged — plain-constructor workers don't go through
     * the factory.
     */
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()

        // Before any SSH session exists: every forwarded-agent signature asks
        // this approver first (Settings > Security: ask before key use).
        // Lazy: nothing is built until a forwarded signature actually arrives.
        sh.haven.core.ssh.AgentSignConfirmation.confirmer =
            sh.haven.core.ssh.AgentSignConfirmer { agentSignApprover.get().confirm(it) }

        // Before any SSH session exists: on some devices AndroidKeyStore wins an
        // unpinned raw-key JCE lookup, which breaks every curve25519 key exchange
        // on the sshlib engine. No-op on devices with a sane provider order (#451).
        sh.haven.core.ssh.RawKeyProviderOrder.apply()

        // sshlib only offers the hybrid post-quantum key types when the platform
        // JCA can perform the composite ML-DSA signature; most Android builds
        // cannot, so the key imports but auth falls back to password. Register
        // the bundled BouncyCastle when the service is missing (#859). No-op on
        // devices whose platform already provides it.
        sh.haven.core.ssh.MldsaProviderAvailability.apply()

        // Register the connect-time SSH emulator provider before any SSH session
        // can be created, so tmux's attach-time probes are answered live (#290 #2).
        sshTerminalEmulatorOwner.start()

        // Apply the saved theme override to AppCompatDelegate before any
        // activity is created, so the cold-launch splash window uses the
        // user's chosen mode rather than only the system uiMode (#153).
        // Synchronous DataStore read is intentional here — must happen
        // before the first activity, and the cost is bounded.
        val savedMode = try {
            runBlocking { preferencesRepository.theme.first() }
        } catch (_: Exception) {
            UserPreferencesRepository.ThemeMode.SYSTEM
        }
        AppCompatDelegate.setDefaultNightMode(savedMode.toNightMode())

        // Register Shizuku binder listeners early so the async callback
        // has time to fire before any UI checks isShizukuAvailable().
        sh.haven.core.local.ShizukuHelper.initShizukuListeners()

        // Recover the tombstone from any previous native crash (#509, #517).
        // Haven records its logcat from inside its own process, so a native
        // signal kills the recorder along with everything else and the backtrace
        // is written after Haven is already gone — the one log that identifies a
        // native crash was the one Haven structurally could not capture. This is
        // the next launch asking the system what happened to the last one.
        //
        // Off the main thread: it reads a file and a system service, and nothing
        // about startup should wait on diagnostics.
        appScope.launch {
            try {
                NativeCrashLog(this@HavenApp).refresh()
            } catch (e: Exception) {
                android.util.Log.w("HavenApp", "native crash sweep failed: ${e.message}")
            }
            // Same next-launch pattern for non-crash deaths (#494): fold the
            // system's kill records (force-stop, freezer, low memory, ANR)
            // into the process-exit log, so the Connections screen can say who
            // killed the last process instead of a reporter needing adb.
            try {
                sh.haven.core.data.ProcessExitLog(this@HavenApp).refresh()
            } catch (e: Exception) {
                android.util.Log.w("HavenApp", "process exit sweep failed: ${e.message}")
            }
        }

        // Mirror saved connections (#699) and workspaces into Android
        // launcher long-press shortcuts — "Connect <profile>" and
        // "Open <workspace>" entries from the home screen. Self-observing —
        // recomputes on every repo change.
        launcherShortcutManager.start()

        // Schedule the daily step-ca cert-renewal check (#133 phase 2b).
        // Idempotent (KEEP policy); cheap when the user has no CAs
        // configured — the worker enumerates SshKeys and exits early.
        CertRenewalWorker.schedule(this)

        // Start opt-in background watches off the main thread so their
        // @Singleton graphs do not instantiate during super.onCreate().
        // UpdateNotifier registers a ProcessLifecycleOwner observer, which
        // requires the main thread (#830).
        appScope.launch {
            backupAutoSyncScheduler.get().start(appScope)
            backupAutoPullScheduler.get().start(appScope)
            withContext(Dispatchers.Main.immediate) {
                updateNotifier.get().start(appScope)
            }
        }

        // Hold SshConnectionService (silent IMPORTANCE_LOW ongoing notification)
        // while first-time PRoot distro/desktop package setup, a local PRoot
        // desktop, or a System VM is running (#832), even when the user never
        // opened ConnectionsViewModel or has zero SSH tabs open.
        appScope.launch {
            val proot = prootManager.get()
            proot.tunnelSocksStarter = starter@{ configId ->
                if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
                    appScope.launch { tunnelPortForwardManager.get().connectStandalone(configId) }
                    return@starter tunnelPortForwardManager.get().socksPorts.value[configId]
                }
                runCatching {
                    runBlocking {
                        kotlinx.coroutines.withTimeoutOrNull(12_000L) {
                            tunnelPortForwardManager.get().connectStandalone(configId)?.socksAddress()?.port
                        }
                    }
                }.getOrNull()
            }
            val desktops = desktopManager.get()
            val vms = systemVmManager.get()
            var localWorkWasActive = false
            kotlinx.coroutines.flow.combine(
                proot.state,
                proot.desktopState,
                desktops.desktops,
                vms.state,
            ) { rootfs, deSetup, deMap, vm ->
                sh.haven.app.transport.isLocalWorkForegroundActive(rootfs, deSetup, deMap, vm)
            }
                .distinctUntilChanged()
                .collect { active ->
                    if (active) {
                        localWorkWasActive = true
                        startSessionServiceIfPossible()
                    } else if (localWorkWasActive) {
                        localWorkWasActive = false
                        if (!sessionManagerRegistry.get().hasActiveSessions()) {
                            stopService(Intent(this@HavenApp, sh.haven.core.ssh.SshConnectionService::class.java))
                        }
                    }
                }
        }

        // Extend the shell-prompt terminator set used for command-on-attach
        // detection with the user's custom prompt characters (#280). Replays
        // the current value on subscribe, so it's armed before the first
        // session opens. TerminalSession keeps it in a process-wide field
        // (no DataStore dependency in core:ssh).
        preferencesRepository.terminalPromptChars
            .distinctUntilChanged()
            .onEach { extra ->
                sh.haven.core.ssh.TerminalSession.promptTerminators =
                    sh.haven.core.ssh.TerminalSession.DEFAULT_PROMPT_TERMINATORS +
                    extra.filterNot { it.isWhitespace() }.toSet()
            }
            .launchIn(appScope)

        // #418 debug: bridge the "RDP progressive upgrade" preference into the
        // process-global RdpDebugToggles the native decoder reads at connect.
        // Replays on subscribe (seeds at startup) and updates live when the
        // Settings → Diagnostics toggle changes. Temporary until the upgrade
        // decode is verified and enabled by default.
        preferencesRepository.rdpProgressiveUpgrade
            .distinctUntilChanged()
            .onEach { sh.haven.core.rdp.RdpDebugToggles.progressiveUpgrade = it }
            .launchIn(appScope)

        // #425: bridge the "RDP H.264/AVC420 (KRDP)" preference into the same
        // process-global toggles so the native side advertises AVC and the
        // MediaCodec decoder is registered at connect.
        preferencesRepository.rdpAvcEnabled
            .distinctUntilChanged()
            .onEach { sh.haven.core.rdp.RdpDebugToggles.avcEnabled = it }
            .launchIn(appScope)

        // Auto-detect a USB mass-storage drive on plug-in and offer (via a
        // notification) to open it in a VM (#287). Runtime receiver — fires only
        // while the app process is alive, so the notification tap always lands
        // on a live UI. The open itself is still a deliberate tap, never automatic.
        registerUsbDriveAttachReceiver()

        // #603: seed the USB mount correlator's "preexisting volumes" set so
        // the weak (no-attach-baseline) match can never claim a volume that
        // was already mounted before this process started (e.g. a microSD).
        appScope.launch { usbMountCorrelator.get().onAppStarted() }
    }

    private val usbDriveAttachReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            if (intent.action != android.hardware.usb.UsbManager.ACTION_USB_DEVICE_ATTACHED) return
            val device: android.hardware.usb.UsbDevice? =
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(
                        android.hardware.usb.UsbManager.EXTRA_DEVICE,
                        android.hardware.usb.UsbDevice::class.java,
                    )
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(android.hardware.usb.UsbManager.EXTRA_DEVICE)
                }
            if (device == null) return
            // Off the main thread: the interface scan + notification post touch
            // USB metadata and the NotificationManager binder, which a stalled
            // USB stack can make block — never on the broadcast thread.
            appScope.launch {
                if (isMassStorageDevice(device)) {
                    // Record the pre-mount volume set for the #603 route
                    // correlation BEFORE vold's mount can land (it follows the
                    // attach by ~0.5–2s). Must stay before the notification so
                    // a slow snapshot never runs after the mount appears.
                    usbMountCorrelator.get().onDeviceAttached(device.deviceName)
                    postUsbDriveDetectedNotification(device)
                }
            }
        }
    }

    private fun registerUsbDriveAttachReceiver() {
        val filter = android.content.IntentFilter(android.hardware.usb.UsbManager.ACTION_USB_DEVICE_ATTACHED)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(usbDriveAttachReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(usbDriveAttachReceiver, filter)
        }
    }

    private fun isMassStorageDevice(device: android.hardware.usb.UsbDevice): Boolean {
        for (i in 0 until device.interfaceCount) {
            if (device.getInterface(i).interfaceClass == USB_CLASS_MASS_STORAGE) return true
        }
        return false
    }

    /**
     * "USB drive detected — tap to open it" heads-up. The content intent carries
     * [ACTION_OPEN_USB_DRIVE] + the device name; [MainActivity] re-publishes it
     * onto the UI command bus (→ Desktop, open the drive). One stable id so
     * re-plugging coalesces rather than spamming.
     */
    private fun postUsbDriveDetectedNotification(device: android.hardware.usb.UsbDevice) {
        val mgr = NotificationManagerCompat.from(this)
        if (!mgr.areNotificationsEnabled()) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(USB_DRIVE_CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(USB_DRIVE_CHANNEL_ID, "USB drives", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Offers to open a plugged-in USB drive in a small Linux VM so its " +
                        "files are readable — even Linux-formatted (ext4/GPT) drives Android can't open."
                },
            )
        }
        val launch = Intent(this, MainActivity::class.java).apply {
            action = ACTION_OPEN_USB_DRIVE
            putExtra(EXTRA_USB_DEVICE_NAME, device.deviceName)
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP,
            )
        }
        val contentIntent = PendingIntent.getActivity(
            this, ACTION_OPEN_USB_DRIVE.hashCode(), launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val name = device.productName ?: "USB drive"
        val builder = NotificationCompat.Builder(this, USB_DRIVE_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_save)
            .setContentTitle("USB drive detected")
            .setContentText("Tap to open $name's files in Haven.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "Tap to open $name in a small on-device Linux VM and browse its files — even " +
                        "Linux-formatted (ext4/GPT) drives your phone can't read directly. Read-only.",
                ),
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
        try {
            mgr.notify(USB_DRIVE_NOTIF_ID, builder.build())
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS revoked between the check and notify; ignore.
        }
    }

    /**
     * Start [SshConnectionService] from the Application context. The
     * service's onStartCommand calls startForeground within Android's
     * 5-second budget, so this is safe from a non-Activity context
     * while the app is in the foreground. The OS may refuse a background
     * start; the catch keeps Haven alive.
     */
    private fun startSessionServiceIfPossible() {
        try {
            val intent = Intent(this, sh.haven.core.ssh.SshConnectionService::class.java)
            startForegroundService(intent)
        } catch (e: Exception) {
            android.util.Log.w("HavenApp", "startForegroundService for local work failed: ${e.message}")
        }
    }

    companion object {
        private const val USB_DRIVE_CHANNEL_ID = "haven-usb-drive-detected"
        private const val USB_DRIVE_NOTIF_ID = 287_287
        private const val USB_CLASS_MASS_STORAGE = 8

        /** Explicit-intent action on the "USB drive detected" notification tap. */
        const val ACTION_OPEN_USB_DRIVE = "sh.haven.app.action.OPEN_USB_DRIVE"
        const val EXTRA_USB_DEVICE_NAME = "sh.haven.app.extra.USB_DEVICE_NAME"
    }
}

internal fun UserPreferencesRepository.ThemeMode.toNightMode(): Int = when (this) {
    UserPreferencesRepository.ThemeMode.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
    UserPreferencesRepository.ThemeMode.DARK -> AppCompatDelegate.MODE_NIGHT_YES
    UserPreferencesRepository.ThemeMode.SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
}
