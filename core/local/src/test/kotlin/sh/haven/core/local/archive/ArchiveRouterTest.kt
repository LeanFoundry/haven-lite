package sh.haven.core.local.archive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * #959 — the archive routing matrix: sniffed format + listing facts decide
 * NATIVE / NONE, before anything is written.
 * Pure function, so the whole matrix is table-driven here.
 */
class ArchiveRouterTest {

    @Test
    fun `a plain zip routes native`() {
        val decision = routeArchive(ArchiveFormat.ZIP)
        assertEquals(ArchiveRoute.NATIVE, decision.route)
        assertNull(decision.blockedBy)
    }

    @Test
    fun `a zip with zipcrypto entries is refused`() {
        val decision = routeArchive(ArchiveFormat.ZIP, zipHasZipCrypto = true)
        assertEquals(ArchiveRoute.NONE, decision.route)
        assertEquals(ArchiveRouteBlock.ZIP_CRYPTO, decision.blockedBy)
    }

    @Test
    fun `a plain 7z routes native`() {
        val decision = routeArchive(ArchiveFormat.SEVEN_ZIP)
        assertEquals(ArchiveRoute.NATIVE, decision.route)
        assertNull(decision.blockedBy)
    }

    @Test
    fun `a header-encrypted 7z is refused`() {
        val decision = routeArchive(ArchiveFormat.SEVEN_ZIP, sevenZipHeaderEncrypted = true)
        assertEquals(ArchiveRoute.NONE, decision.route)
        assertEquals(ArchiveRouteBlock.SEVEN_ZIP_HEADER_ENCRYPTED, decision.blockedBy)
    }

    @Test
    fun `rar is refused`() {
        val decision = routeArchive(ArchiveFormat.RAR)
        assertEquals(ArchiveRoute.NONE, decision.route)
        assertEquals(ArchiveRouteBlock.RAR, decision.blockedBy)
    }

    @Test
    fun `flags do not leak across formats`() {
        // Impossible in practice (the flags come from the matching listing),
        // but the router must key on the format, not on stray flags.
        assertEquals(
            ArchiveRoute.NATIVE,
            routeArchive(ArchiveFormat.ZIP, sevenZipHeaderEncrypted = true).route,
        )
        assertEquals(
            ArchiveRoute.NATIVE,
            routeArchive(ArchiveFormat.SEVEN_ZIP, zipHasZipCrypto = true).route,
        )
    }
}