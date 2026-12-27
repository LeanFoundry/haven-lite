package sh.haven.core.tunnel

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import sh.haven.core.data.db.entities.ConnectionProfile
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream

class TunnelResolverTest {

    @Test
    fun dialReturnsNullWhenProfileHasNoTunnelConfigId() = runTest {
        val resolver = TunnelResolver(mockk(relaxed = true))
        assertNull(resolver.dial(profile(tunnelConfigId = null), "h", 80, 30_000))
    }

    @Test
    fun dialReturnsNullWhenTunnelConfigDeleted() = runTest {
        val mgr = mockk<TunnelManager> {
            coEvery { acquire("missing", any()) } returns null
        }
        val resolver = TunnelResolver(mgr)
        assertNull(resolver.dial(profile(tunnelConfigId = "missing"), "h", 80, 30_000))
    }

    @Test
    fun dialDelegatesToTunnelWhenConfigPresent() = runTest {
        val conn = stubConn()
        val tunnel = mockk<Tunnel> {
            every { dial("example.com", 443, 5_000) } returns conn
        }
        val mgr = mockk<TunnelManager> {
            coEvery { acquire("tid", any()) } returns tunnel
        }
        val resolver = TunnelResolver(mgr)

        val result = resolver.dial(profile(tunnelConfigId = "tid"), "example.com", 443, 5_000)

        assertSame(conn, result)
    }

    @Test
    fun socketFactoryReturnsNullWhenNoTunnel() = runTest {
        val resolver = TunnelResolver(mockk(relaxed = true))
        assertNull(resolver.socketFactory(profile(tunnelConfigId = null)))
    }

    @Test
    fun socketFactoryReturnsTunnelSocketFactoryWhenConfigPresent() = runTest {
        val tunnel = mockk<Tunnel>(relaxed = true)
        val mgr = mockk<TunnelManager> {
            coEvery { acquire("tid", any()) } returns tunnel
        }
        val resolver = TunnelResolver(mgr)

        val factory = resolver.socketFactory(profile(tunnelConfigId = "tid"))

        assertNotNull(factory)
        assertTrue(factory is TunnelSocketFactory)
    }

    @Test
    fun socksEndpointReturnsNullWhenProfileHasNoTunnel() = runTest {
        val resolver = TunnelResolver(mockk(relaxed = true))
        assertNull(resolver.socksEndpoint(profile(tunnelConfigId = null)))
    }

    @Test
    fun socksEndpointForwardsToTunnelSocksAddress() = runTest {
        val expected = java.net.InetSocketAddress("127.0.0.1", 41234)
        val tunnel = mockk<Tunnel> {
            every { socksAddress() } returns expected
        }
        val mgr = mockk<TunnelManager> {
            coEvery { acquire("tid", any()) } returns tunnel
        }
        val resolver = TunnelResolver(mgr)

        val addr = resolver.socksEndpoint(profile(tunnelConfigId = "tid"))

        assertSame(expected, addr)
    }

    @Test
    fun socksEndpointReturnsNullWhenTunnelOptsOut() = runTest {
        val tunnel = mockk<Tunnel> {
            every { socksAddress() } returns null
        }
        val mgr = mockk<TunnelManager> {
            coEvery { acquire("tid", any()) } returns tunnel
        }
        val resolver = TunnelResolver(mgr)
        assertNull(resolver.socksEndpoint(profile(tunnelConfigId = "tid")))
    }

    @Test
    fun jschProxyReturnsTunnelProxyWhenConfigPresent() = runTest {
        val tunnel = mockk<Tunnel>(relaxed = true)
        val mgr = mockk<TunnelManager> {
            coEvery { acquire("tid", any()) } returns tunnel
        }
        val resolver = TunnelResolver(mgr)

        val proxy = resolver.jschProxy(profile(tunnelConfigId = "tid"))

        assertNotNull(proxy)
        assertTrue(proxy is TunnelProxy)
    }

    @Test
    fun jschProxyTunnelTakesPrecedenceOverSocks() = runTest {
        val tunnel = mockk<Tunnel>(relaxed = true)
        val mgr = mockk<TunnelManager> {
            coEvery { acquire("tid", any()) } returns tunnel
        }
        val resolver = TunnelResolver(mgr)
        val p = profile(tunnelConfigId = "tid", proxyType = "SOCKS5", proxyHost = "127.0.0.1", proxyPort = 1080)

        val proxy = resolver.jschProxy(p)

        assertTrue("tunnel must take precedence over legacy SOCKS proxy", proxy is TunnelProxy)
    }

    @Test
    fun socketFactoryPrefersTunnelOverProxy() = runTest {
        val tunnel = mockk<Tunnel>(relaxed = true)
        val mgr = mockk<TunnelManager> {
            coEvery { acquire("tid", any()) } returns tunnel
        }
        val resolver = TunnelResolver(mgr)
        val p = profile(tunnelConfigId = "tid", proxyType = "SOCKS5", proxyHost = "127.0.0.1", proxyPort = 1080)

        val factory = resolver.socketFactory(p)

        assertTrue("tunnel must take precedence", factory is TunnelSocketFactory)
    }

    @Test
    fun releaseForwardsToManager() = runTest {
        val mgr = mockk<TunnelManager>(relaxed = true)
        val resolver = TunnelResolver(mgr)

        resolver.release("profile-A")

        coVerify { mgr.release("profile-A") }
    }

    @Test
    fun socketDialerRoutesThroughTunnelAndStripsIpv6Brackets() = runTest {
        val conn = mockk<TunneledConnection>(relaxed = true)
        val tunnel = mockk<Tunnel> {
            io.mockk.every { dial("200:dab9::1", 2022, 10_000) } returns conn
        }
        val mgr = mockk<TunnelManager> {
            io.mockk.coEvery { acquire("ygg-1", any()) } returns tunnel
        }
        val resolver = TunnelResolver(mgr)

        val dialer = resolver.socketDialer(profile(tunnelConfigId = "ygg-1"))
        org.junit.Assert.assertNotNull(dialer)
        val sock = dialer!!.invoke("[200:dab9::1]", 2022, 10_000)

        assertTrue(sock is TunneledSocket)
        assertEquals(2022, sock.port)
        io.mockk.verify(exactly = 1) { tunnel.dial("200:dab9::1", 2022, 10_000) }
    }

    private fun profile(
        tunnelConfigId: String? = null,
        proxyType: String? = null,
        proxyHost: String? = null,
        proxyPort: Int = 0,
        proxyUser: String? = null,
        proxyPassword: String? = null,
    ): ConnectionProfile = ConnectionProfile(
        label = "test",
        host = "example.com",
        username = "user",
        tunnelConfigId = tunnelConfigId,
        proxyType = proxyType,
        proxyHost = proxyHost,
        proxyPort = proxyPort,
        proxyUser = proxyUser,
        proxyPassword = proxyPassword,
    )

    private fun stubConn(): TunneledConnection = object : TunneledConnection {
        override val inputStream: InputStream = ByteArrayInputStream(ByteArray(0))
        override val outputStream: OutputStream = ByteArrayOutputStream()
        override fun close() {}
    }
}
