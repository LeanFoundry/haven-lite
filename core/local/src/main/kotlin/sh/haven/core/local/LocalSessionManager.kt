package sh.haven.core.local

import android.content.Context
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import sh.haven.core.data.db.entities.ConnectionLog
import sh.haven.core.data.db.entities.ConnectionProfile
import sh.haven.core.data.preferences.UserPreferencesRepository
import sh.haven.core.data.repository.ConnectionLogRepository
import java.util.UUID
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "LocalSessionManager"

private val ANDROID_SHELL_FALLBACK_DIRS = listOf(
    "/system/bin",
    "/system/xbin",
    "/sbin",
    "/su/bin",
    "/debug_ramdisk",
    "/vendor/bin",
)

private fun shSingleQuote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

/**
 * Startup script sourced via `ENV` by interactive Android `mksh` (`/system/bin/sh`)
 * sessions (#896, #897).
 *
 * Written in portable POSIX syntax so `sh -n` and non-`mksh` `/bin/sh` shells
 * parse it cleanly:
 * 1. Sources `/system/etc/mkshrc` first (if readable) to preserve Android's
 *    `HOSTNAME`, `USER`, `PS1`, `precmd`, and convenience aliases.
 * 2. Under `mksh` (`KSH_VERSION` non-empty), binds `^L` (`Ctrl+L`, `0x0C`) to
 *    `clear-screen` (`mksh` defaults `^L` to `redraw` and `^[L` to `clear-screen`).
 * 3. Applies [customPs1] (when non-blank) or an ANSI-colored prompt wrapped in
 *    `mksh`'s `\001\r` non-printing escape delimiters (when [colorPrompt] is true)
 *    so line wrapping never miscounts ANSI colour bytes.
 * 4. Sources `$HOME/.mkshrc` last (if readable) so user dotfiles can override.
 */
internal fun buildAndroidMkshrcContent(
    colorPrompt: Boolean = false,
    customPs1: String? = null,
): String = buildString {
    appendLine("[ -r /system/etc/mkshrc ] && . /system/etc/mkshrc")
    appendLine("if [ -n \"\${KSH_VERSION:-}\" ]; then")
    appendLine("  bind '^L=clear-screen' 2>/dev/null || true")
    appendLine("fi")
    val effectiveCustomPs1 = customPs1?.takeIf { it.isNotEmpty() }
    if (effectiveCustomPs1 != null) {
        appendLine("PS1=${shSingleQuote(effectiveCustomPs1)}")
        appendLine("export PS1")
    } else if (colorPrompt) {
        appendLine("if [ -n \"\${KSH_VERSION:-}\" ]; then")
        appendLine("  : \"\${HOSTNAME:=\$(getprop ro.product.device 2>/dev/null)}\"")
        appendLine("  : \"\${HOSTNAME:=android}\"")
        appendLine("  : \"\${USER:=\$(id -un 2>/dev/null || echo shell)}\"")
        appendLine("  _hc_soh=\$(printf '\\001')")
        appendLine("  _hc_cr=\$(printf '\\r')")
        appendLine("  _hc_esc=\$(printf '\\033')")
        appendLine("  _haven_precmd() {")
        appendLine("    _he=\$?")
        appendLine("    _hc_cols=\${COLUMNS:-80}")
        appendLine("    if [ \"\$_hc_cols\" -ge 1 ] && [ \"\$_hc_cols\" -le 500 ] 2>/dev/null; then")
        appendLine("      printf '%s%*s%s' \"\${_hc_soh}\" \"\$_hc_cols\" \"\" \"\${_hc_cr}\${_hc_esc}[K\${_hc_soh}\"")
        appendLine("    fi")
        appendLine("    if [ \"\$_he\" -ne 0 ]; then")
        appendLine("      printf '%s' \"\${_hc_soh}\${_hc_esc}[1;33m\${_hc_soh}[\${_he}] \${_hc_soh}\${_hc_esc}[0m\${_hc_soh}\"")
        appendLine("    fi")
        appendLine("  }")
        appendLine("  _hc_uid=\"\${USER_ID:-\$(id -u 2>/dev/null || echo 1)}\"")
        appendLine("  if [ \"\$_hc_uid\" -eq 0 ] 2>/dev/null; then")
        appendLine("    PS1=\"\${_hc_soh}\${_hc_cr}\\\$(_haven_precmd)\${_hc_soh}\${_hc_esc}[1;31m\${_hc_soh}\\\$USER@\\\$HOSTNAME\${_hc_soh}\${_hc_esc}[0m\${_hc_soh}:\${_hc_soh}\${_hc_esc}[1;34m\${_hc_soh}\\\${PWD:-?}\${_hc_soh}\${_hc_esc}[0m\${_hc_soh} # \"")
        appendLine("  else")
        appendLine("    PS1=\"\${_hc_soh}\${_hc_cr}\\\$(_haven_precmd)\${_hc_soh}\${_hc_esc}[1;32m\${_hc_soh}\\\$USER@\\\$HOSTNAME\${_hc_soh}\${_hc_esc}[0m\${_hc_soh}:\${_hc_soh}\${_hc_esc}[1;34m\${_hc_soh}\\\${PWD:-?}\${_hc_soh}\${_hc_esc}[0m\${_hc_soh} \\\$ \"")
        appendLine("  fi")
        appendLine("  unset _hc_uid")
        appendLine("  export HOSTNAME USER PS1")
        appendLine("fi")
    }
    appendLine("[ -n \"\${HOME:-}\" ] && [ -r \"\$HOME/.mkshrc\" ] && . \"\$HOME/.mkshrc\"")
}

/**
 * Build `(command, args)` for `LocalShellMode.ANDROID_SHELL` (#270, #894, #896, #897).
 *
 * - Default (`startAsRoot = false`, `workingDir = null`, `mkshrcPath = null`,
 *   `customShell = null`): changes into [defaultHomeDir] and `exec`s an interactive
 *   login shell (`-l`).
 * - [mkshrcPath]: exports `ENV` pointing at Haven's generated `mkshrc` wrapper
 *   (including inside `su -c`, falling back to `/data/local/tmp/.haven-mkshrc` if
 *   SELinux restricts `su` from reading the app cache dir).
 * - [customShell]: resolves the requested shell executable (`command -v` + `-x`,
 *   evaluated inside `su -c` when [startAsRoot] is true), updates `SHELL`, unsets
 *   the `mksh`-specific `ENV` file for non-`sh`/`mksh` shells (such as `zsh` or
 *   `bash`) so their own startup files/history/completions run natively, and falls
 *   back to [shellBinary] with a stderr notice if the binary is unavailable.
 */
/**
 * Wrap a root shell launch script so it enters Android init (PID 1)'s mount
 * namespace via `nsenter -t 1 -m --` when available and permitted (#909).
 * Probes with a no-op shell before `exec` so missing `nsenter` or SELinux
 * denial prints a notice and continues cleanly in the current mount namespace.
 */
private fun wrapRootLaunchInInitMountNamespace(
    launchStep: String,
    shellBinary: String,
): String {
    val escapedShell = shellBinary.replace("'", "'\\''")
    val nsPayload = shSingleQuote(launchStep)
    val nsNotice = shSingleQuote(
        "[haven] nsenter -t 1 -m unavailable or denied; continuing in current mount namespace"
    )
    return "if command -v nsenter >/dev/null 2>&1 && nsenter -t 1 -m -- '$escapedShell' -c : 2>/dev/null; then " +
        "exec nsenter -t 1 -m -- '$escapedShell' -c $nsPayload; " +
        "else echo $nsNotice >&2; $launchStep; fi"
}

private fun buildBashPromptEnvSetup(
    colorPrompt: Boolean,
    customPs1: String?,
): String {
    val bashPromptCommand =
        "_he=\$?; shopt -s checkwinsize 2>/dev/null; " +
            "if [ \"\$_he\" -ne 0 ]; then _haven_ec=\"[\$_he] \"; else _haven_ec=\"\"; fi; " +
            "_hc_c=\${COLUMNS:-}; " +
            "[ -z \"\$_hc_c\" ] && _hc_c=\$(stty size 2>/dev/null | { read _ _w && printf %s \"\$_w\"; }); " +
            "[ \"\${_hc_c:-0}\" -ge 1 ] && [ \"\${_hc_c:-0}\" -le 500 ] 2>/dev/null && " +
            "printf '%*s\\r\\033[K' \"\$_hc_c\" \"\"; " +
            "(exit \$_he)"
    val effectiveCustomPs1 = customPs1?.takeIf { it.isNotEmpty() }
    val ps1Setup = when {
        effectiveCustomPs1 != null -> "export PS1=${shSingleQuote(effectiveCustomPs1)}; "
        colorPrompt -> {
            val rootPs1 = """\[\e[1;33m\]${'$'}{_haven_ec}\[\e[1;31m\]${'$'}{USER}@${'$'}{HOSTNAME}\[\e[0m\]:\[\e[1;34m\]${'$'}{PWD:-?}\[\e[0m\] # """
            val userPs1 = """\[\e[1;33m\]${'$'}{_haven_ec}\[\e[1;32m\]${'$'}{USER}@${'$'}{HOSTNAME}\[\e[0m\]:\[\e[1;34m\]${'$'}{PWD:-?}\[\e[0m\] \$ """
            ": \"\${HOSTNAME:=\$(getprop ro.product.device 2>/dev/null)}\"; " +
                ": \"\${HOSTNAME:=android}\"; " +
                ": \"\${USER:=\$(id -un 2>/dev/null || echo shell)}\"; " +
                "export HOSTNAME USER; " +
                "if [ \"\${USER_ID:-\$(id -u 2>/dev/null || echo 1)}\" -eq 0 ] 2>/dev/null; then " +
                "export PS1=${shSingleQuote(rootPs1)}; " +
                "else export PS1=${shSingleQuote(userPs1)}; fi; "
        }
        else -> ""
    }
    return "export PROMPT_COMMAND=${shSingleQuote(bashPromptCommand)}; $ps1Setup"
}

internal fun buildAndroidShellInvocation(
    defaultHomeDir: String,
    startAsRoot: Boolean = false,
    workingDir: String? = null,
    shellBinary: String = "/system/bin/sh",
    mkshrcPath: String? = null,
    customShell: String? = null,
    customPs1: String? = null,
    colorPrompt: Boolean = false,
    useInitMountNamespace: Boolean = false,
): Pair<String, Array<String>> {
    val targetDir = workingDir?.trim()?.takeIf { it.isNotEmpty() } ?: defaultHomeDir
    val escapedDir = targetDir.replace("'", "'\\''")
    val trimmedCustom = customShell?.trim()?.takeIf { it.isNotEmpty() }
    val trimmedMkshrc = mkshrcPath?.trim()?.takeIf { it.isNotEmpty() }

    if (trimmedCustom == null && trimmedMkshrc == null) {
        return if (!startAsRoot) {
            val plainCmd = "cd '$escapedDir' 2>/dev/null; exec $shellBinary -l"
            shellBinary to arrayOf(shellBinary, "-c", plainCmd)
        } else {
            val escapedShell = shellBinary.replace("'", "'\\''")
            val baseInnerCmd = "cd '$escapedDir' 2>/dev/null; exec '$escapedShell' -l"
            val innerCmd = if (useInitMountNamespace) {
                wrapRootLaunchInInitMountNamespace(baseInnerCmd, shellBinary)
            } else {
                baseInnerCmd
            }
            val suPayload = innerCmd.replace("'", "'\\''")
            val rootScript = "if command -v su >/dev/null 2>&1; then exec su -c '$suPayload'; " +
                "else echo '[haven] su not found on PATH; falling back to unprivileged shell' >&2; " +
                "cd '$escapedDir' 2>/dev/null; exec $shellBinary -l; fi"
            shellBinary to arrayOf(shellBinary, "-c", rootScript)
        }
    }

    val mkshEnvSetup = if (trimmedMkshrc != null) {
        val qPath = shSingleQuote(trimmedMkshrc)
        val fallbackContent = shSingleQuote(buildAndroidMkshrcContent(colorPrompt = colorPrompt, customPs1 = customPs1))
        "if [ -r $qPath ]; then export ENV=$qPath; " +
            "elif [ -d /data/local/tmp ]; then " +
            "printf '%s' $fallbackContent > /data/local/tmp/.haven-mkshrc 2>/dev/null && export ENV=/data/local/tmp/.haven-mkshrc; fi; "
    } else {
        ""
    }

    val escapedFallback = shellBinary.replace("'", "'\\''")
    val launchStep = if (trimmedCustom == null) {
        "${mkshEnvSetup}cd '$escapedDir' 2>/dev/null; exec '$escapedFallback' -l"
    } else {
        val qCustom = shSingleQuote(trimmedCustom)
        val customNotice = shSingleQuote("[haven] Custom shell not found: $trimmedCustom; falling back to $shellBinary")
        val nonMkshPs1 = customPs1?.takeIf { it.isNotEmpty() }
            ?.let { "export PS1=${shSingleQuote(it)}; " }
            .orEmpty()
        val bashPromptSetup = buildBashPromptEnvSetup(colorPrompt = colorPrompt, customPs1 = customPs1)
        "cd '$escapedDir' 2>/dev/null; " +
            "_haven_sh=\$(command -v $qCustom 2>/dev/null || true); " +
            "if [ -n \"\$_haven_sh\" ] && [ -x \"\$_haven_sh\" ]; then " +
            "case \"\${_haven_sh##*/}\" in sh|mksh) $mkshEnvSetup;; *bash*) unset ENV; $bashPromptSetup;; *) unset ENV; $nonMkshPs1;; esac; " +
            "export SHELL=\"\$_haven_sh\"; exec \"\$_haven_sh\" -l; " +
            "else echo $customNotice >&2; ${mkshEnvSetup}export SHELL='$escapedFallback'; exec '$escapedFallback' -l; fi"
    }

    return if (!startAsRoot) {
        shellBinary to arrayOf(shellBinary, "-c", launchStep)
    } else {
        val rootInner = if (useInitMountNamespace) {
            wrapRootLaunchInInitMountNamespace(launchStep, shellBinary)
        } else {
            launchStep
        }
        val suPayload = rootInner.replace("'", "'\\''")
        val rootScript = "if command -v su >/dev/null 2>&1; then exec su -c '$suPayload'; " +
            "else echo '[haven] su not found on PATH; falling back to unprivileged shell' >&2; " +
            "$launchStep; fi"
        shellBinary to arrayOf(shellBinary, "-c", rootScript)
    }
}

/**
 * Construct `PATH` for native Android local shells (`LocalShellMode.ANDROID_SHELL`, #842).
 * Preserves Android's `init.environ.rc` directories (`System.getenv("PATH")`, e.g.
 * `/product/bin`, `/apex/.../bin`, `/system_ext/bin`) in order while ensuring standard
 * command and root-manager (`su`) paths (`/system/xbin`, `/sbin`, `/su/bin`,
 * `/debug_ramdisk`) remain reachable on custom ROMs and Magisk/KernelSU/SuperSU setups.
 */
internal fun buildAndroidShellPath(inheritedPath: String? = System.getenv("PATH")): String {
    val ordered = LinkedHashSet<String>()
    inheritedPath?.split(':')
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() }
        ?.forEach { ordered.add(it) }
    ANDROID_SHELL_FALLBACK_DIRS.forEach { ordered.add(it) }
    return ordered.joinToString(":")
}

/**
 * Manages active local terminal sessions.
 * Follows the same lifecycle pattern as MoshSessionManager.
 */
@Singleton
class LocalSessionManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferences: UserPreferencesRepository,
    private val connectionLog: ConnectionLogRepository,
    private val shizukuPtyClient: ShizukuPtyClient,
) {

    /** LANG exported into newly-opened local shells (#282). */
    @Volatile
    private var terminalLocale: String = UserPreferencesRepository.DEFAULT_TERMINAL_LOCALE

    /** Opt-in: enter PID 1's mount namespace inside rooted Android Shell sessions (#909). */
    @Volatile
    private var rootShellInitMountNamespace: Boolean = false

    private val prefScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        prefScope.launch {
            preferences.terminalLocale.collect { terminalLocale = it }
        }
        prefScope.launch {
            preferences.rootShellInitMountNamespace.collect { rootShellInitMountNamespace = it }
        }
    }

    data class SessionState(
        val sessionId: String,
        val profileId: String,
        val label: String,
        val status: Status,
        val localSession: LocalSession? = null,
        val localShellMode: ConnectionProfile.LocalShellMode =
            ConnectionProfile.LocalShellMode.ANDROID_SHELL,
        val localShellRoot: Boolean = false,
        val localWorkingDir: String? = null,
        val localColorPrompt: Boolean = false,
        val localCustomPs1: String? = null,
        val localShellCommand: String? = null,
    ) {
        enum class Status { CONNECTING, CONNECTED, DISCONNECTED, ERROR }
    }

    private val _sessions = MutableStateFlow<Map<String, SessionState>>(emptyMap())
    val sessions: StateFlow<Map<String, SessionState>> = _sessions.asStateFlow()

    private val ioExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "local-session-io").apply { isDaemon = true }
    }

    val activeSessions: List<SessionState>
        get() = _sessions.value.values.filter {
            it.status == SessionState.Status.CONNECTED ||
                it.status == SessionState.Status.CONNECTING
        }

    fun registerSession(
        profileId: String,
        label: String,
        localShellMode: ConnectionProfile.LocalShellMode =
            ConnectionProfile.LocalShellMode.ANDROID_SHELL,
        localShellRoot: Boolean = false,
        localWorkingDir: String? = null,
        localColorPrompt: Boolean = false,
        localCustomPs1: String? = null,
        localShellCommand: String? = null,
    ): String {
        // Reap any superseded dead shells for this profile before minting a
        // fresh one. A local shell never reconnects, so a DISCONNECTED entry is
        // dead forever.
        // Without this, every disconnect→reconnect (or an exit of the PTY via
        // LocalSession.onExited) leaves the old DISCONNECTED
        // session and its ring behind.
        reapDeadSessionsForProfile(profileId)
        val sessionId = UUID.randomUUID().toString()
        _sessions.update { map ->
            map + (sessionId to SessionState(
                sessionId = sessionId,
                profileId = profileId,
                label = label,
                status = SessionState.Status.CONNECTING,
                localShellMode = localShellMode,
                localShellRoot = localShellRoot,
                localWorkingDir = localWorkingDir,
                localColorPrompt = localColorPrompt,
                localCustomPs1 = localCustomPs1,
                localShellCommand = localShellCommand,
            ))
        }
        return sessionId
    }

    /**
     * Validate that Shizuku is running, authorized, and bound before opening a
     * `SHIZUKU` local terminal (#837). Throws [ShizukuUnavailableException] or
     * [ShizukuPermissionDeniedException] with a clear diagnostic message.
     */
    suspend fun ensureShizukuReady() {
        shizukuPtyClient.ensureReady()
    }

    /**
     * Remove DISCONNECTED (process-exited) local sessions for [profileId] and
     * free their scrollback rings. Live (CONNECTING / CONNECTED) sessions
     * are untouched. Called from [registerSession] so dead shells for the
     * profile being (re)opened don't accumulate in the session list.
     */
    private fun reapDeadSessionsForProfile(profileId: String) {
        val deadIds = _sessions.value.values
            .filter { it.profileId == profileId && it.status == SessionState.Status.DISCONNECTED }
            .map { it.sessionId }
        if (deadIds.isEmpty()) return
        _sessions.update { map -> map - deadIds.toSet() }
        deadIds.forEach { agentMirror.remove(it) }
    }

    /**
     * Mark a session as connected. The actual process starts when
     * [createTerminalSession] is called.
     */
    fun connectSession(sessionId: String) {
        _sessions.value[sessionId]
            ?: throw IllegalStateException("Session $sessionId not found")
        _sessions.update { map ->
            val existing = map[sessionId] ?: return@update map
            map + (sessionId to existing.copy(status = SessionState.Status.CONNECTED))
        }
    }

    /** Build the Android shell command for a local session (#270, #894, #896, #897). */
    fun buildCommand(
        startAsRoot: Boolean = false,
        workingDir: String? = null,
        colorPrompt: Boolean = false,
        customPs1: String? = null,
        customShell: String? = null,
    ): Triple<String, Array<String>, Array<String>> {
        val home = context.filesDir.absolutePath
        val mkshrcContent = buildAndroidMkshrcContent(
            colorPrompt = colorPrompt,
            customPs1 = customPs1,
        )
        val hashSuffix = Integer.toUnsignedString(mkshrcContent.hashCode(), 16)
        val mkshrcFile = java.io.File(context.cacheDir, ".haven-mkshrc-$hashSuffix.sh")
        val stagedMkshrcPath = runCatching {
            context.cacheDir.mkdirs()
            mkshrcFile.writeText(mkshrcContent)
            mkshrcFile.setReadable(true, false)
            mkshrcFile.absolutePath
        }.getOrNull()
        val (cmd, args) = buildAndroidShellInvocation(
            defaultHomeDir = home,
            startAsRoot = startAsRoot,
            workingDir = workingDir,
            mkshrcPath = stagedMkshrcPath,
            customShell = customShell,
            customPs1 = customPs1,
            colorPrompt = colorPrompt,
            useInitMountNamespace = startAsRoot && rootShellInitMountNamespace,
        )
        val env = buildList {
            add("HOME=$home")
            add("TERM=xterm-256color")
            add("LANG=$terminalLocale")
            add("LC_ALL=$terminalLocale")
            add("PATH=${buildAndroidShellPath()}")
            add("SHELL=/system/bin/sh")
            add("TMPDIR=${context.cacheDir.absolutePath}")
            if (stagedMkshrcPath != null) add("ENV=$stagedMkshrcPath")
        }.toTypedArray()
        return Triple(cmd, args, env)
    }

    /**
     * Serializes [createTerminalSession] so concurrent callers can never both
     * pass the `session.localSession != null` check and fork two PTYs for one sessionId (#555).
     */
    private val sessionAttachLock = Any()

    /**
     * Create a [LocalSession] for a connected session.
     * The PTY process starts immediately and output flows via [onDataReceived].
     */
    fun createTerminalSession(
        sessionId: String,
        onDataReceived: (ByteArray, Int, Int) -> Unit,
        rows: Int = 24,
        cols: Int = 80,
    ): LocalSession? {
        synchronized(sessionAttachLock) {
            val session = _sessions.value[sessionId] ?: return null
            if (session.status != SessionState.Status.CONNECTED) return null
            if (session.localSession != null) return null

        val isShizuku = session.localShellMode == ConnectionProfile.LocalShellMode.SHIZUKU
        val (cmd, args, env) = if (isShizuku) {
            val (shCmd, shArgs) = shizukuPtyClient.buildShellCommand()
            Triple(shCmd, shArgs, shizukuPtyClient.buildShellEnv(locale = terminalLocale))
        } else {
            buildCommand(
                startAsRoot = session.localShellRoot,
                workingDir = session.localWorkingDir,
                colorPrompt = session.localColorPrompt,
                customPs1 = session.localCustomPs1,
                customShell = session.localShellCommand,
            )
        }

        val customBackend = if (isShizuku) {
            shizukuPtyClient.createSessionBackend(locale = terminalLocale)
        } else {
            null
        }

        // Permanent mirror of PTY stdout into the scrollback ring, replayed on
        // reattach and quoted in the connection log on exit (matches
        // SshSessionManager's permanent onMirror tee).
        val localSession = LocalSession(
            sessionId = sessionId,
            profileId = session.profileId,
            label = session.label,
            command = cmd,
            args = args,
            env = env,
            onDataReceived = agentMirror.mirror(sessionId, onDataReceived),
            customBackend = customBackend,
            onExited = { exitCode ->
                Log.d(TAG, "Session $sessionId process exited: $exitCode")
                // Mark DISCONNECTED and drop the dead LocalSession in one
                // update so sendInput / getActiveSession stop routing to a
                // closed fd (which would swallow writes and report a false
                // success). The scrollback ring is left intact so the
                // final output stays readable after the process exits.
                _sessions.update { map ->
                    val existing = map[sessionId] ?: return@update map
                    existing.localSession?.close()
                    map + (sessionId to existing.copy(
                        status = SessionState.Status.DISCONNECTED,
                        localSession = null,
                    ))
                }
                // Surface the exit in the connection log so an immediately
                // exiting local shell — e.g. a session manager that won't
                // start (#294) — is diagnosable via Settings → View connection
                // log, not just a release-stripped Log.d. The scrollback tail
                // usually carries the actual reason (a tmux/zellij error, a
                // "command not found", a broken profile script).
                val tail = agentMirror.tail(sessionId)
                prefScope.launch {
                    connectionLog.logEvent(
                        profileId = session.profileId,
                        status = if (exitCode == 0) ConnectionLog.Status.DISCONNECTED
                        else ConnectionLog.Status.FAILED,
                        details = "Local shell exited (exit code $exitCode)",
                        verboseLog = tail,
                    )
                }
            },
        )

        _sessions.update { map ->
            val existing = map[sessionId] ?: return@update map
            map + (sessionId to existing.copy(localSession = localSession))
        }

        return localSession
        }
    }

    fun isReadyForTerminal(sessionId: String): Boolean {
        val session = _sessions.value[sessionId] ?: return false
        return session.status == SessionState.Status.CONNECTED &&
            session.localSession == null
    }

    /**
     * The live [LocalSession] for [sessionId], or null if none is attached.
     * Distinct from [isReadyForTerminal]: this returns the session that's
     * *already* attached, letting the UI tab adopt it instead of forking
     * a second PTY for the same session.
     */
    fun getActiveSession(sessionId: String): LocalSession? =
        _sessions.value[sessionId]?.localSession

    /**
     * Detach the terminal UI from a local session WITHOUT killing the
     * PTY. Called when the Activity (and its TerminalViewModel) is torn down
     * while the process stays alive — background under memory pressure, "Don't
     * keep activities", etc. Mirrors SSH, whose detach keeps the connection so
     * a new ViewModel can [reattachTerminalSession]; previously this closed the
     * PTY, so the shell + any running process were lost and the user came back
     * to a blank, freshly-spawned shell (#272).
     *
     * The live emulator is gone with the old ViewModel, so the output sink is
     * rewired to feed only the scrollback ring during the gap — those bytes are
     * replayed into the new emulator on reattach. localSession is kept non-null
     * (so [isReadyForTerminal] stays false and the next ViewModel reattaches
     * rather than forking a second shell).
     */
    fun detachTerminalSession(sessionId: String) {
        // No-op by design (#272): the PTY is intentionally kept running and
        // localSession kept non-null, so a new TerminalViewModel reattaches via
        // [reattachTerminalSession] instead of the shell being killed and
        // restarted blank. The old emulator's callback is left in place — it
        // harmlessly feeds the now-dead emulator (the PTY reader guards against
        // it throwing) and the persistent scrollback ring until reattach swaps
        // it.
    }

    /**
     * Rewire a detached [LocalSession] to a new emulator pipeline after the
     * Activity/ViewModel was recreated (#272). Same PTY/shell; re-establishes
     * the scrollback-ring mirror plus the new UI sink. Returns the live session,
     * or null if none is attached. Pair with [snapshotScrollback] to replay the
     * buffered output into the fresh emulator so the screen is restored.
     */
    fun reattachTerminalSession(
        sessionId: String,
        onDataReceived: (ByteArray, Int, Int) -> Unit,
    ): LocalSession? {
        val live = _sessions.value[sessionId]?.localSession ?: return null
        live.replaceDataCallback(agentMirror.mirror(sessionId, onDataReceived))
        return live
    }

    /**
     * The bytes buffered in [sessionId]'s scrollback ring (raw PTY output), or
     * null if empty — replayed into a fresh emulator on reattach (#272).
     */
    fun snapshotScrollback(sessionId: String): ByteArray? =
        agentMirror.snapshot(sessionId)

    fun updateStatus(sessionId: String, status: SessionState.Status) {
        _sessions.update { map ->
            val existing = map[sessionId] ?: return@update map
            map + (sessionId to existing.copy(status = status))
        }
    }

    fun removeSession(sessionId: String) {
        val session = _sessions.value[sessionId] ?: return
        _sessions.update { it - sessionId }
        agentMirror.remove(sessionId)
        ioExecutor.execute {
            try {
                session.localSession?.close()
            } catch (e: Exception) {
                Log.e(TAG, "tearDown failed for $sessionId", e)
            }
        }
    }

    // The ring + tee maps and their byte cap live in [AgentSessionMirror].
    private val agentMirror = AgentSessionMirror()

    fun removeAllSessionsForProfile(profileId: String) {
        val toRemove = _sessions.value.values.filter { it.profileId == profileId }
        _sessions.update { map -> map.filterValues { it.profileId != profileId } }
        ioExecutor.execute {
            toRemove.forEach { session ->
                try {
                    session.localSession?.close()
                } catch (e: Exception) {
                    Log.e(TAG, "tearDown failed for ${session.sessionId}", e)
                }
            }
        }
    }

    fun disconnectAll() {
        val snapshot = _sessions.value.values.toList()
        _sessions.update { emptyMap() }
        ioExecutor.execute {
            snapshot.forEach { session ->
                try {
                    session.localSession?.close()
                } catch (e: Exception) {
                    Log.e(TAG, "tearDown failed for ${session.sessionId}", e)
                }
            }
        }
    }

    fun getSessionsForProfile(profileId: String): List<SessionState> =
        _sessions.value.values.filter { it.profileId == profileId }
}
