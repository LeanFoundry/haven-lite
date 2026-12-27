package sh.haven.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Test
import sh.haven.core.data.backup.BackupService.BackupResult

class RestoreMessageTest {

    @Test
    fun `a clean restore only counts the items`() {
        assertEquals("Restored 3 items", restoreMessage(BackupResult(3)))
    }

    @Test
    fun `skipped profiles and dropped VPN tunnels are reported`() {
        assertEquals(
            "Restored 3 items (1 errors). Skipped profiles of removed features: 2. " +
                "Used a VPN tunnel, now connects directly: 1",
            restoreMessage(BackupResult(3, listOf("x"), skippedProfiles = 2, vpnProfiles = 1)),
        )
    }
}
