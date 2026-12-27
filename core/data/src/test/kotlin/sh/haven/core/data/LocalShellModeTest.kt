package sh.haven.core.data

import org.junit.Assert.assertEquals
import org.junit.Test
import sh.haven.core.data.db.entities.ConnectionProfile.LocalShellMode

class LocalShellModeTest {

    @Test
    fun `a saved local Linux shell, an unset value and garbage open the Android shell`() {
        for (raw in listOf("PROOT", null, "", "nonsense")) {
            assertEquals("$raw", LocalShellMode.ANDROID_SHELL, LocalShellMode.fromRaw(raw))
        }
    }

    @Test
    fun `saved Android and Shizuku shells are kept`() {
        assertEquals(LocalShellMode.ANDROID_SHELL, LocalShellMode.fromRaw("ANDROID_SHELL"))
        assertEquals(LocalShellMode.SHIZUKU, LocalShellMode.fromRaw("SHIZUKU"))
    }
}
