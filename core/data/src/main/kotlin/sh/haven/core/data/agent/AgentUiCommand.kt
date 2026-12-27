package sh.haven.core.data.agent

/**
 * UI-level commands posted to drive the user's existing surfaces from
 * outside them (share intake, deep links, workspaces, notifications).
 * These are tap-equivalent navigation / state-promotion actions. The UI
 * layer collects them (`HavenNavHost`, [sh.haven.feature.sftp.SftpViewModel]).
 *
 * Sealed so the collector exhaustively handles every variant. Adding a
 * new verb is intentionally a multi-site change: a new variant here and a
 * collector branch in whichever screen owns the surface.
 */
sealed class AgentUiCommand {
    /**
     * Open the SFTP file browser for [profileId] at [path]. The
     * collector switches the pager to the SFTP page; the
     * [sh.haven.feature.sftp.SftpViewModel] reacts in parallel by
     * selecting the profile (if not already active) and calling
     * `navigateTo(path)`.
     *
     * Tap-equivalent: same effect as the user tapping the SFTP tab and
     * entering the path manually. [path] is interpreted by whichever
     * backend the profile resolves to — POSIX absolute for SSH and
     * Local, share-relative for SMB, remote-relative for rclone.
     */
    data class NavigateToSftpPath(
        val profileId: String,
        val path: String,
    ) : AgentUiCommand()

    /**
     * Bring the terminal tab for [sessionId] to the front. The
     * collector switches the pager to the Terminal page; the
     * [sh.haven.feature.terminal.TerminalViewModel] finds the matching
     * tab by sessionId and calls `selectTab(index)`.
     *
     * Tap-equivalent: same effect as the user tapping the Terminal tab
     * and tapping the right session header. No effect when no tab
     * matches, so a stale ID drops silently.
     */
    data class FocusTerminalSession(
        val sessionId: String,
    ) : AgentUiCommand()

    /**
     * Open a new terminal tab for [profileId]. The transport (SSH /
     * Mosh / ET / Reticulum / Local) derives from the profile's
     * `connectionType` and flags — this verb is profile-shaped, not
     * transport-shaped, mirroring how the user opens a terminal by
     * tapping the profile row.
     *
     * Used by the workspace launcher to materialise terminal items.
     * Same constraint as [NavigateToSftpPath]: collector must be a live
     * `TerminalViewModel`. Drops silently otherwise.
     */
    data class OpenTerminalSession(
        val profileId: String,
        /**
         * When non-null, the tab attaches directly to this session-manager
         * (tmux/zellij/screen) session and skips the interactive picker — used
         * by the workspace launcher to restore each tab to its saved session.
         */
        val sessionName: String? = null,
    ) : AgentUiCommand()

    /**
     * Open a new remote-desktop tab for [profileId]. The kind (VNC /
     * RDP) derives from the profile's `connectionType`. Wayland tabs go
     * through [OpenWaylandDesktop] instead since they have no profile.
     *
     * Collector is `DesktopViewModel`, which is nav-scoped, so emissions
     * always land regardless of which tab the user is currently viewing.
     */
    data class OpenRemoteDesktop(
        val profileId: String,
    ) : AgentUiCommand()

    /**
     * Add a Wayland desktop tab. The compositor lifecycle stays lazy —
     * the tab is added but the compositor only starts on user
     * interaction, matching how `addWaylandTab` works for direct user
     * taps.
     */
    data object OpenWaylandDesktop : AgentUiCommand()

    /**
     * Open a phone-attached USB drive in an on-device VM and surface its files
     * (#287). Posted by `MainActivity` when the user taps the "USB drive
     * detected" notification ([HavenApp] raises it on a mass-storage attach).
     * HavenNavHost switches to the Desktop tab; `DesktopViewModel` collects the
     * same bus and calls `openUsbDrive(deviceName)` — the same flow as the
     * Desktop → Manage menu and the Files-tab entry. [deviceName] null = the
     * sole attached drive.
     *
     * Tap-equivalent: same effect as tapping "Open USB drive…" in the UI.
     */
    data class OpenUsbDrive(
        val deviceName: String? = null,
    ) : AgentUiCommand()

    /**
     * Re-mint a step-ca-signed SSH cert for [keyId]. Posted by
     * `MainActivity` when the user taps the "cert expiring soon"
     * notification (#133 phase 2b). HavenNavHost switches to the Keys
     * tab; KeysViewModel collects the same bus, finds the key by id,
     * and runs the OIDC + sign flow against the same CA the original
     * cert was minted from.
     *
     * Tap-equivalent: same effect as the user opening the key row's
     * overflow menu and choosing Regenerate.
     */
    data class RegenerateStepCaCert(
        val keyId: String,
    ) : AgentUiCommand()

    /**
     * Open [path] (under [profileId]) in Haven's archive-extraction overlay
     * (#959 Part B). The collector switches the pager to the SFTP page;
     * SftpViewModel selects the profile if needed, lands on the file's parent
     * directory, then calls `openArchiveExtraction` with a synthetic entry
     * for [path]. The format is sniffed from the file header at that point —
     * the emitter does not need to know whether it is a zip, 7z, or rar.
     *
     * Tap-equivalent: same effect as the user navigating to the file's parent
     * directory and choosing "Extract…" from the file row's menu. Emitted by
     * share intake when a single shared file is an archive
     * (MainActivity.handleShareIntakeResult).
     */
    data class OpenArchiveExtraction(
        val profileId: String,
        val path: String,
    ) : AgentUiCommand()

    /**
     * Initiate a connection for a saved profile. Picked up by
     * [ConnectionsViewModel], which dispatches to the right transport
     * (SSH / Mosh / ET / VNC / RDP / SMB / rclone / Reticulum / local)
     * using the same code path a UI tap would, so route-through,
     * stored passwords, and key auth all apply identically.
     *
     * Re-uses the existing UI password-prompt fallback when neither a
     * stored password nor a key is configured.
     *
     * [sessionName], when non-null, pre-selects a session-manager
     * (tmux/zellij/screen) session by name instead of surfacing the
     * interactive session picker.
     * The name is attached if it already exists or created otherwise
     * (`new-session -A -s <name>`). Ignored for transports / profiles with
     * no session manager.
     */
    data class ConnectProfile(
        val profileId: String,
        val sessionName: String? = null,
    ) : AgentUiCommand()

    /**
     * Connect from a `haven://connect` deep link that matched exactly one
     * saved profile (#305). Unlike [ConnectProfile] (no prompt), this is routed through a confirmation step in
     * [ConnectionsViewModel] before connecting: a BROWSABLE deep link can be
     * fired by an arbitrary web page, and the confirm blocks a drive-by
     * connect that would otherwise use the profile's stored credentials. On
     * confirm it runs the same connect path as [ConnectProfile], attaching
     * [sessionName] (a tmux/zellij/screen session to create-or-attach).
     */
    data class ConnectFromDeepLink(
        val profileId: String,
        val sessionName: String? = null,
        /** Optional remote command (e.g. tmux attach) — mosh path uses mosh-server `-- COMMAND`. */
        val startupCommand: String? = null,
    ) : AgentUiCommand()

    /**
     * Open the New-Connection editor pre-filled from a `haven://connect` deep
     * link whose host matched no saved profile (#305). Deep links can't carry
     * credentials, so rather than silently create a half-configured (or
     * attacker-named) profile, the editor is surfaced seeded with these
     * fields for the user to review, add auth, and save. [transport] is one
     * of `ssh` / `mosh` / `et`.
     */
    data class PrefillNewConnection(
        val host: String,
        val username: String?,
        val port: Int?,
        val transport: String,
        val session: String?,
    ) : AgentUiCommand()

    data object OpenBackupPasswordDialog : AgentUiCommand()

}
