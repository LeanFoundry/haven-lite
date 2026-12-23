package sh.haven.core.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyboardCaptureTest {
    @Test
    fun `unsupported before Android 16 QPR2`() {
        assertFalse(isKeyboardCaptureSupported(sdkInt = 35, sdkIntFull = 0))
        assertFalse(isKeyboardCaptureSupported(sdkInt = 36, sdkIntFull = 3_600_000))
    }

    @Test
    fun `supported from API 36_1 and on later majors`() {
        assertTrue(isKeyboardCaptureSupported(sdkInt = 36, sdkIntFull = 3_600_001))
        assertTrue(isKeyboardCaptureSupported(sdkInt = 37, sdkIntFull = 3_700_000))
    }

    @Test
    fun `native capture alone suffices except on Xiaomi`() {
        assertTrue(isNativeCaptureSufficient(nativeSupported = true, manufacturer = "Google"))
        assertFalse(isNativeCaptureSufficient(nativeSupported = true, manufacturer = "Xiaomi"))
        assertFalse(isNativeCaptureSufficient(nativeSupported = true, manufacturer = "xiaomi"))
        assertFalse(isNativeCaptureSufficient(nativeSupported = false, manufacturer = "Google"))
    }
}
