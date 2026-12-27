package sh.haven.core.tunnel

import android.util.Log
import sh.haven.core.redact.LogRedact
import sh.haven.core.data.db.entities.ConnectionProfile
import sh.haven.core.ssh.HavenProxy
import sh.haven.core.ssh.ProxyResolver
import java.net.InetSocketAddress
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.SocketFactory

/**
 * Single dispatch point for "how does this connection profile reach the
 * network?". Replaces ad-hoc `if (profile.tunnelConfigId != null) ...`
 * checks scattered across per-transport viewmodels.
 *
 * Three surfaces, each picked by the consumer based on what its transport
 * library can accept:
 *
 *  - [dial] — direct in-process [TunneledConnection]. Simplest path; for
 *    transports that own their socket creation in Kotlin (VNC, Reticulum).
 *  - [socketFactory] — javax.net.SocketFactory wrapping the same tunnel.
 *    For transports that take a factory (smbj's SmbConfig).
 *  - [socksEndpoint] — localhost SOCKS5 listener address. For transports
 *    behind FFI (rclone gomobile, IronRDP Rust) that can talk SOCKS5 but
 *    can't have their socket creation intercepted from Kotlin. Currently
 *    returns null; wired up when [Tunnel.socksAddress] (and the matching
 *    Go / tsnet listener) lands.
 *
 * All three return null when the profile has no tunnel selected — the
 * caller falls through to dialling a real Socket directly.
 *
 * A fourth surface, [havenProxy], is for SSH consumers. It wraps the
 * tunnel as an opaque [HavenProxy] (over JSch's `Proxy` for now) and
 * *also* honours the legacy `proxyType`/`proxyHost`/`proxyPort` columns
 * on [ConnectionProfile] (SOCKS5 / SOCKS4 / HTTP). [dial] and
 * [socketFactory] don't yet honour
 * the SOCKS columns; that will land alongside non-SSH transport adoption
 * (step 7 of #149).
 */
@Singleton
class TunnelResolver @Inject constructor(
    private val tunnelManager: TunnelManager,
) {

    private companion object {
        const val TAG = "TunnelResolver"
    }

    /** Observe saved standalone tunnels so per-distro PRoot routing can pick one (#835). */
    fun observeStandaloneConfigs(): kotlinx.coroutines.flow.Flow<List<sh.haven.core.data.db.entities.TunnelConfig>> =
        tunnelManager.observeStandaloneConfigs()

    suspend fun dial(
        profile: ConnectionProfile,
        host: String,
        port: Int,
        timeoutMs: Int,
    ): TunneledConnection? {
        val cleanHost = host.trim().removeSurrounding("[", "]")
        tunnelFor(profile)?.let { return it.dial(cleanHost, port, timeoutMs) }
        if (profile.tunnelConfigId != null) {
            Log.i(TAG, "tunnel ${profile.tunnelConfigId} unavailable — dialling ${LogRedact.host(host, port)} directly (rides any system VPN routing)")
            // Expected case: the tunnel bring-up was refused because the
            // config's address is held by an active system VPN (same config
            // in a VPN app). Direct dial is then the RIGHT path: the system
            // VPN routes the destination. Other dial failures surface as
            // their own errors without this extra attempt.
        }
        // Fall through to legacy SOCKS / HTTP proxy if configured.
        return ProxyResolver.dial(profile, host, port, timeoutMs)?.let(::SocketTunneledConnection)
    }

    suspend fun socketFactory(profile: ConnectionProfile): SocketFactory? {
        tunnelFor(profile)?.let { return TunnelSocketFactory(it) }
        return ProxyResolver.socketFactory(profile)
    }

    /**
     * Resolve a UDP transport for [profile]. Returns a
     * [TunneledDatagramSocket] when the profile selects a tunnel that
     * can carry UDP (WireGuard, Tailscale); returns null when no tunnel
     * is selected or the selected backend can't carry UDP (Cloudflare
     * Access, legacy SOCKS/HTTP proxies — UDP ASSOCIATE is not
     * supported here). Callers fall through to a plain
     * [java.net.DatagramSocket] on null.
     *
     * Acquires the tunnel via [tunnelManager]; pair with [release] on
     * the [ConnectionProfile.id] when the UDP socket is closed, same
     * lifecycle contract as [dial].
     *
     * One-shot use. For callers that need to mint a fresh tunneled
     * socket on every Mosh roaming-rebind, see [udpSocketSupplier].
     */
    suspend fun dialUdp(profile: ConnectionProfile): TunneledDatagramSocket? {
        val tunnel = tunnelFor(profile) ?: return null
        return tunnel.listenUdp()
    }

    /**
     * Pre-acquire the tunnel and return a non-suspend factory that
     * mints a fresh [TunneledDatagramSocket] each call. Mirrors
     * [socketDialer] for UDP. Mosh's rebind path calls the factory
     * each time the upstream socket goes stale; the underlying tunnel
     * handle is reused across rebinds.
     *
     * Returns null when the profile has no tunnel or the tunnel can't
     * carry UDP — caller falls through to a raw
     * [java.net.DatagramSocket] (same behaviour as today's Mosh).
     *
     * The factory throws [java.io.IOException] if the tunnel was torn
     * down between acquisition and a rebind attempt (e.g. user toggled
     * the tunnel off mid-session). [MoshConnection.rebindSocket] swallows
     * that failure and keeps the current socket, so the send loop survives
     * and the next stall cycle retries once the tunnel is back (#421).
     */
    suspend fun udpSocketSupplier(
        profile: ConnectionProfile,
    ): (() -> TunneledDatagramSocket)? {
        val tunnel = tunnelFor(profile) ?: return null
        return {
            tunnel.listenUdp() ?: throw java.io.IOException(
                "Tunnel ${profile.tunnelConfigId} does not support UDP",
            )
        }
    }

    suspend fun socksEndpoint(profile: ConnectionProfile): InetSocketAddress? {
        val tunnel = tunnelFor(profile) ?: return null
        return tunnel.socksAddress()
    }

    /**
     * Resolve the NetBird SSH JWT for a profile opted into NetBird SSH JWT
     * auth (#875). Acquires the NetBird tunnel, reuses a still-valid cached
     * JWT, else runs the OIDC device flow: [launchBrowser] opens the
     * verification URI and this blocks until the user completes sign-in.
     * Returns the JWT to use as the SSH password, or null when the profile
     * has no NetBird tunnel. The tunnel lease is refcounted and released by
     * the normal disconnect path.
     */
    suspend fun resolveNetbirdSshJwt(
        profile: ConnectionProfile,
        launchBrowser: (String) -> Unit,
    ): String? {
        val tunnel = tunnelFor(profile) as? NetbirdTunnel ?: return null
        tunnel.cachedSshJwt().takeIf { it.isNotBlank() }?.let { return it }
        val info = tunnel.startSshAuth()
        launchBrowser(info.verificationUriComplete)
        return tunnel.waitSshAuth(info.deviceCode)
    }

    /**
     * Proxy / tunnel chain for a profile, as an opaque [HavenProxy] that
     * `SshClient` consumes. WireGuard / Tailscale tunnel takes precedence
     * over the legacy `proxyType` columns; both are mutually exclusive at
     * the UI level. Returns null for direct dialling.
     *
     * Does **not** handle SSH jump-host — that needs a live SSH session,
     * so callers resolve it before delegating here.
     */
    suspend fun havenProxy(profile: ConnectionProfile): HavenProxy? =
        jschProxy(profile)?.let(::HavenProxy) ?: ProxyResolver.havenProxy(profile)

    /**
     * The tunnel's JSch `Proxy`, or null when the profile has no tunnel.
     * Production code uses [havenProxy] instead.
     */
    internal suspend fun jschProxy(profile: ConnectionProfile): com.jcraft.jsch.Proxy? =
        tunnelFor(profile)?.let { TunnelProxy(it) }

    /**
     * Release the tunnel acquired for [profileId]. Pair with any prior
     * call that returned a non-null result from [dial], [socketFactory],
     * [socketDialer], or [havenProxy]. Idempotent — safe to call on
     * disconnect even if the profile never acquired anything.
     */
    suspend fun release(profileId: String) {
        tunnelManager.release(profileId)
    }

    /**
     * Returns a non-suspend dialer closure that the caller invokes once
     * per TCP connection — useful for libraries that own their socket
     * lifecycle and dial outside a coroutine context (reticulum-kt's
     * `TCPClientInterface`, for example). The tunnel is acquired
     * up-front; subsequent dials reuse the same handle.
     *
     * Returns null when the profile has neither a tunnel nor a proxy
     * configured — caller falls through to its default `Socket()` dial.
     */
    suspend fun socketDialer(
        profile: ConnectionProfile,
    ): ((String, Int, Int) -> java.net.Socket)? {
        tunnelFor(profile)?.let { tunnel ->
            return { host, port, timeoutMs ->
                val cleanHost = host.trim().removeSurrounding("[", "]")
                val conn = tunnel.dial(cleanHost, port, timeoutMs)
                TunneledSocket(conn, cleanHost, port)
            }
        }
        return ProxyResolver.socketDialer(profile)
    }

    private suspend fun tunnelFor(profile: ConnectionProfile): Tunnel? {
        val tunnelId = profile.tunnelConfigId ?: return null
        return try {
            tunnelManager.acquire(tunnelId, profile.id)
        } catch (e: WireGuardSystemVpnConflict) {
            Log.i(
                TAG,
                "WG tunnel $tunnelId refused: ${e.message} — falling back to direct dial",
            )
            null
        }
    }
}

/**
 * Adapts a [Socket] (typically returned by [ProxyResolver.dial]) to the
 * [TunneledConnection] interface so callers of [TunnelResolver.dial]
 * see a uniform shape regardless of whether the routing layer is a
 * userspace tunnel or a JDK-style proxy.
 */
private class SocketTunneledConnection(
    private val socket: java.net.Socket,
) : TunneledConnection {
    override val inputStream: java.io.InputStream = socket.getInputStream()
    override val outputStream: java.io.OutputStream = socket.getOutputStream()
    override fun close() {
        try { socket.close() } catch (_: Throwable) { /* best-effort */ }
    }
}
