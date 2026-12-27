package sh.haven.core.ssh

import com.jcraft.jsch.ProxyHTTP
import com.jcraft.jsch.ProxySOCKS4
import com.jcraft.jsch.ProxySOCKS5
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import sh.haven.core.data.db.entities.ConnectionProfile
import java.net.ServerSocket
import java.util.Collections
import kotlin.concurrent.thread

class ProxyResolverTest {

    // #227: proxy auth — setUserPasswd must be applied before the JSch
    // handshake, else the proxy throws JSchProxyException("…username/password
    // authentication requested by server with no username/password configured").

    private fun declaredField(target: Any, name: String): java.lang.reflect.Field =
        generateSequence<Class<*>>(target.javaClass) { it.superclass }
            .mapNotNull { runCatching { it.getDeclaredField(name) }.getOrNull() }
            .first()
            .apply { isAccessible = true }

    private fun proxyField(proxy: Any, name: String): String? =
        declaredField(proxy, name).get(proxy) as String?

    @Test
    fun jschProxyReturnsSocks5WhenSet() {
        val proxy = ProxyResolver.jschProxy(profile(proxyType = "SOCKS5", proxyHost = "127.0.0.1", proxyPort = 1080))
        assertTrue(proxy is ProxySOCKS5)
    }

    @Test
    fun jschProxyReturnsSocks4WhenSet() {
        val proxy = ProxyResolver.jschProxy(profile(proxyType = "SOCKS4", proxyHost = "127.0.0.1", proxyPort = 1080))
        assertTrue(proxy is ProxySOCKS4)
    }

    @Test
    fun jschProxyReturnsHttpWhenSet() {
        val proxy = ProxyResolver.jschProxy(profile(proxyType = "HTTP", proxyHost = "127.0.0.1", proxyPort = 8080))
        assertTrue(proxy is ProxyHTTP)
    }

    @Test
    fun jschProxyReturnsNullForDirectProfile() {
        assertNull(ProxyResolver.jschProxy(profile()))
    }

    @Test
    fun jschProxyReturnsNullForUnknownProxyType() {
        assertNull(ProxyResolver.jschProxy(profile(proxyType = "WAT", proxyHost = "x", proxyPort = 1)))
    }

    @Test
    fun jschProxySocks5WithCredsUsesAuthenticatedProxy() {
        // #227: an authenticated SOCKS5 proxy must bypass JSch's ProxySOCKS5
        // (whose non-ASCII RFC 1929 auth encoding is broken) and route through
        // the byte-correct ProxySocketFactory via AuthenticatedProxy.
        val proxy = ProxyResolver.jschProxy(
            profile(proxyType = "SOCKS5", proxyHost = "127.0.0.1", proxyPort = 1080,
                proxyUser = "alice", proxyPassword = "s3cr3t"),
        )
        assertTrue("auth'd SOCKS5 must use AuthenticatedProxy", proxy is AuthenticatedProxy)
    }

    @Test
    fun jschProxySocks5LeavesUserNullWhenNoCreds() {
        val proxy = ProxyResolver.jschProxy(profile(proxyType = "SOCKS5", proxyHost = "127.0.0.1", proxyPort = 1080))
        assertTrue(proxy is ProxySOCKS5)
        assertNull(proxyField(proxy!!, "user"))
    }

    @Test
    fun jschProxyHttpAppliesUserPasswdWhenCredsPresent() {
        val proxy = ProxyResolver.jschProxy(
            profile(proxyType = "HTTP", proxyHost = "127.0.0.1", proxyPort = 8080,
                proxyUser = "bob", proxyPassword = "pw"),
        )
        assertTrue(proxy is ProxyHTTP)
        assertEquals("bob", proxyField(proxy!!, "user"))
        assertEquals("pw", proxyField(proxy, "passwd"))
    }

    @Test
    fun jschProxySocks4AppliesUserid() {
        val proxy = ProxyResolver.jschProxy(
            profile(proxyType = "SOCKS4", proxyHost = "127.0.0.1", proxyPort = 1080,
                proxyUser = "carol", proxyPassword = ""),
        )
        assertTrue(proxy is ProxySOCKS4)
        assertEquals("carol", proxyField(proxy!!, "user"))
    }

    @Test
    fun jschProxyIgnoresBlankProxyUser() {
        val proxy = ProxyResolver.jschProxy(
            profile(proxyType = "SOCKS5", proxyHost = "127.0.0.1", proxyPort = 1080,
                proxyUser = "", proxyPassword = "x"),
        )
        assertTrue(proxy is ProxySOCKS5)
        assertNull("blank username must not enable proxy auth", proxyField(proxy!!, "user"))
    }

    @Test
    fun socketFactoryReturnsProxyFactoryWhenOnlyProxySet() {
        val factory = ProxyResolver.socketFactory(
            profile(proxyType = "SOCKS5", proxyHost = "127.0.0.1", proxyPort = 1080),
        )
        assertNotNull(factory)
        assertTrue(factory is ProxySocketFactory)
    }

    @Test
    fun socketFactoryReturnsNullWhenNoProxy() {
        assertNull(ProxyResolver.socketFactory(profile()))
    }

    @Test
    fun jschProxyReturnsNullWhenProxyHostIsBlank() {
        assertNull(ProxyResolver.jschProxy(profile(proxyType = "SOCKS5", proxyHost = "   ", proxyPort = 1080)))
    }

    @Test
    fun jschProxyNormalizesSchemeWhitespaceAndHostPort() {
        // #777: users paste "socks5://127.0.0.1:9050" or trailing spaces into
        // Proxy Host; JSch's 2-arg ProxySOCKS5(host, port) treats the raw string
        // as a hostname instead of stripping scheme / splitting port.
        val proxy = ProxyResolver.jschProxy(
            profile(proxyType = "SOCKS5", proxyHost = "  socks5://127.0.0.1:9050 ", proxyPort = 1080),
        )
        assertTrue(proxy is ProxySOCKS5)
        assertTrue(proxy is AuthenticatedProxy)
        assertEquals("127.0.0.1", proxyField(proxy!!, "proxy_host"))
        val portField = declaredField(proxy, "proxy_port").getInt(proxy)
        assertEquals(9050, portField)
    }

    @Test
    fun directProfileDialsNothing() {
        assertNull(ProxyResolver.havenProxy(profile()))
        assertNull(ProxyResolver.socketDialer(profile()))
        assertNull(ProxyResolver.dial(profile(), "example.com", 22, 1_000))
    }

    // The VPN tunnels are gone; a saved row that still names one dials directly.
    @Test
    fun profileWithAStoredTunnelIdDialsDirectly() {
        val p = profile().copy(tunnelConfigId = "wg-1")
        assertNull(ProxyResolver.havenProxy(p))
        assertNull(ProxyResolver.socketFactory(p))
        assertNull(ProxyResolver.socketDialer(p))
        assertNull(ProxyResolver.dial(p, "example.com", 22, 1_000))
    }

    @Test
    fun dialAndSocketDialerConnectThroughTheProxy() {
        ServerSocket(0).use { proxy ->
            val requests = Collections.synchronizedList(mutableListOf<String>())
            val server = thread {
                repeat(2) {
                    proxy.accept().use { s ->
                        val reader = s.getInputStream().bufferedReader()
                        requests += reader.readLine()
                        while (reader.readLine().isNotEmpty()) Unit
                        s.getOutputStream().write("HTTP/1.1 200 OK\r\n\r\n".toByteArray())
                    }
                }
            }
            val p = profile(proxyType = "HTTP", proxyHost = "127.0.0.1", proxyPort = proxy.localPort)
            ProxyResolver.dial(p, "vnc.example", 5900, 5_000)!!.close()
            ProxyResolver.socketDialer(p)!!("rns.example", 4242, 5_000).close()
            server.join(5_000)
            assertEquals(
                listOf("CONNECT vnc.example:5900 HTTP/1.1", "CONNECT rns.example:4242 HTTP/1.1"),
                requests.toList(),
            )
        }
    }

    private fun profile(
        proxyType: String? = null,
        proxyHost: String? = null,
        proxyPort: Int = 0,
        proxyUser: String? = null,
        proxyPassword: String? = null,
    ): ConnectionProfile = ConnectionProfile(
        label = "test",
        host = "example.com",
        username = "user",
        proxyType = proxyType,
        proxyHost = proxyHost,
        proxyPort = proxyPort,
        proxyUser = proxyUser,
        proxyPassword = proxyPassword,
    )
}
