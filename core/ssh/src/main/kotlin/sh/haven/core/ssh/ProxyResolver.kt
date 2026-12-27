package sh.haven.core.ssh

import com.jcraft.jsch.Proxy
import com.jcraft.jsch.ProxySOCKS4
import sh.haven.core.data.db.entities.ConnectionProfile
import java.net.Socket
import javax.net.SocketFactory

/**
 * Turns the proxy settings of a [ConnectionProfile] (SOCKS5 / SOCKS4 / HTTP)
 * into the shape each transport accepts. Every function returns null when the
 * profile has no proxy, and the caller then dials directly.
 *
 * SSH jump hosts are not handled here: they need a live SSH session, so callers
 * resolve them first.
 */
object ProxyResolver {

    /** For SSH consumers. */
    fun havenProxy(profile: ConnectionProfile): HavenProxy? =
        jschProxy(profile)?.let(::HavenProxy)

    /** For transports that take a factory (SMB, SPICE, mail). */
    fun socketFactory(profile: ConnectionProfile): SocketFactory? = proxySocketFactoryFor(profile)

    /** For transports that dial from their own threads, once per connection. */
    fun socketDialer(profile: ConnectionProfile): ((String, Int, Int) -> Socket)? {
        val factory = proxySocketFactoryFor(profile) ?: return null
        return { host, port, _ ->
            factory.createSocket(host.trim().removeSurrounding("[", "]"), port)
        }
    }

    /** One connected socket through the proxy. */
    fun dial(profile: ConnectionProfile, host: String, port: Int, timeoutMs: Int): Socket? =
        proxySocketFactoryFor(profile, timeoutMs)?.createSocket(host, port)

    internal fun jschProxy(profile: ConnectionProfile): Proxy? {
        val (proxyHost, proxyPort) = normalizeProxyEndpoint(
            rawHost = profile.proxyHost,
            rawPort = profile.proxyPort,
            proxyType = profile.proxyType,
        ) ?: return null
        // #227: when the proxy requires authentication, JSch throws
        // JSchProxyException("…username/password authentication requested by
        // server with no username/password configured") unless we call
        // setUserPasswd before the proxy handshake runs. SOCKS4 only carries
        // a userid (password ignored); SOCKS5 uses RFC 1929 user/pass; HTTP
        // uses Proxy-Authorization: Basic.
        val user = profile.proxyUser?.takeIf { it.isNotEmpty() }
        val pass = profile.proxyPassword ?: ""
        return when (profile.proxyType) {
            // #227, #777: all SOCKS5 proxies (authenticated and unauthenticated)
            // route through ProxySocketFactory via AuthenticatedProxy rather than
            // JSch's ProxySOCKS5, which uses char length instead of UTF-8 byte
            // length for RFC 1929 credentials (#227) and sends ATYP 0x03
            // (DOMAINNAME) even for IPv4/IPv6 literals (#777).
            "SOCKS5" ->
                AuthenticatedProxy(
                    ProxySocketFactory(
                        proxyType = "SOCKS5",
                        proxyHost = proxyHost,
                        proxyPort = proxyPort,
                        proxyUser = user,
                        proxyPassword = if (user != null) pass else null,
                    ),
                )
            // SOCKS4 sends a NUL-terminated userid (no length octet → no
            // char/byte mismatch) and HTTP Basic base64s the raw UTF-8 bytes;
            // both are byte-correct in JSch, so they stay on JSch's proxies.
            "SOCKS4" -> ProxySOCKS4(proxyHost, proxyPort).apply {
                if (user != null) setUserPasswd(user, pass)
            }
            "HTTP" ->
                HttpConnectProxy(
                    ProxySocketFactory(
                        proxyType = "HTTP",
                        proxyHost = proxyHost,
                        proxyPort = proxyPort,
                        proxyUser = user,
                        proxyPassword = if (user != null) pass else null,
                    ),
                )
            else -> null
        }
    }

    private fun proxySocketFactoryFor(
        profile: ConnectionProfile,
        timeoutMs: Int = 30_000,
    ): ProxySocketFactory? {
        val type = profile.proxyType ?: return null
        val (host, port) = normalizeProxyEndpoint(
            rawHost = profile.proxyHost,
            rawPort = profile.proxyPort,
            proxyType = type,
        ) ?: return null
        return ProxySocketFactory(
            proxyType = type,
            proxyHost = host,
            proxyPort = port,
            connectTimeoutMs = timeoutMs,
            proxyUser = profile.proxyUser?.takeIf { it.isNotEmpty() },
            proxyPassword = profile.proxyPassword,
        )
    }

    /**
     * Normalize [rawHost] / [rawPort] for a configured proxy (#777):
     *  - Trims whitespace and returns null if blank or [proxyType] is null.
     *  - Strips common proxy URL schemes (`socks5://`, `socks5h://`, `socks4://`,
     *    `socks4a://`, `socks://`, `http://`, `https://`) and any trailing path.
     *  - Splits inline `host:port` (or `[ipv6]:port`) so JSch's 2-argument
     *    `ProxySOCKS5(host, port)` / `ProxyHTTP(host, port)` receives a clean
     *    hostname and port instead of treating `host:port` as a hostname.
     */
    private fun normalizeProxyEndpoint(
        rawHost: String?,
        rawPort: Int,
        proxyType: String?,
    ): Pair<String, Int>? {
        if (proxyType.isNullOrBlank()) return null
        var host = rawHost?.trim().orEmpty()
        if (host.isEmpty()) return null
        val schemeIdx = host.indexOf("://")
        if (schemeIdx >= 0) {
            host = host.substring(schemeIdx + 3)
        }
        host = host.substringBefore('/').trim()
        if (host.isEmpty()) return null

        var port = rawPort
        if (host.startsWith("[")) {
            val closeBracket = host.indexOf(']')
            if (closeBracket > 0) {
                val remainder = host.substring(closeBracket + 1)
                host = host.substring(1, closeBracket)
                if (remainder.startsWith(":")) {
                    remainder.substring(1).toIntOrNull()?.takeIf { it in 1..65535 }?.let { port = it }
                }
            }
        } else if (host.count { it == ':' } == 1) {
            val h = host.substringBefore(':').trim()
            val p = host.substringAfter(':').trim().toIntOrNull()
            if (h.isNotEmpty() && p != null && p in 1..65535) {
                host = h
                port = p
            }
        }
        if (host.isEmpty()) return null
        if (port !in 1..65535) {
            port = if (proxyType.equals("HTTP", ignoreCase = true)) 8080 else 1080
        }
        return host to port
    }
}
