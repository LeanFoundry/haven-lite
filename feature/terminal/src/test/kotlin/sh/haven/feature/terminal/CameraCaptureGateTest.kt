package sh.haven.feature.terminal

import android.content.ActivityNotFoundException
import android.net.Uri
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class CameraCaptureGateTest {

    @Test
    fun `take photo launches TakePicture and hands back the output URI once`() {
        val gate = CameraCaptureGate()
        val outputUri = mockk<Uri>()
        var launchedUri: Uri? = null
        var unavailableCalled = false

        gate.requestCapture(
            createOutputUri = { outputUri },
            launchTakePicture = { launchedUri = it },
            onCameraUnavailable = { unavailableCalled = true },
        )

        assertSame(outputUri, launchedUri)
        assertFalse(unavailableCalled)
        assertSame(outputUri, gate.consumeCaptureResult())
        assertNull(gate.consumeCaptureResult())
    }

    @Test
    fun `SecurityException and ActivityNotFoundException from TakePicture clear state and notify unavailable`() {
        val gate = CameraCaptureGate()
        val outputUri = mockk<Uri>()
        var unavailableCount = 0

        gate.requestCapture(
            createOutputUri = { outputUri },
            launchTakePicture = { throw SecurityException("camera app refused the launch") },
            onCameraUnavailable = { unavailableCount++ },
        )

        assertEquals(1, unavailableCount)
        assertNull(gate.cameraOutputUri)

        gate.requestCapture(
            createOutputUri = { outputUri },
            launchTakePicture = { throw ActivityNotFoundException("No camera app") },
            onCameraUnavailable = { unavailableCount++ },
        )

        assertEquals(2, unavailableCount)
        assertNull(gate.cameraOutputUri)
    }
}
