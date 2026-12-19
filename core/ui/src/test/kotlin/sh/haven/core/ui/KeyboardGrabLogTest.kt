package sh.haven.core.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardGrabLogTest {
    @Test
    fun formatsOneLinePerEvent() {
        assertEquals(
            "2026-12-19 09:20:37.518 pid=7878 service connected\n",
            formatLine("2026-12-19 09:20:37.518", 7878, "service connected"),
        )
    }

    @Test
    fun keepsShortLogsWhole() {
        assertEquals("a\nb\n", trimLog("a\nb\n", 10))
    }

    @Test
    fun trimsToTheTailFromALineBoundary() {
        assertEquals("line3\n", trimLog("line1\nline2\nline3\n", 8))
    }
}
