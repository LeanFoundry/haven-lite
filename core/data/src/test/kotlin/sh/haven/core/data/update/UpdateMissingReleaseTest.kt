package sh.haven.core.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL

class UpdateMissingReleaseTest {

    private fun reply(code: Int) = object : HttpURLConnection(URL(LATEST_RELEASE_API)) {
        override fun getResponseCode() = code
        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy() = false
    }

    @Test
    fun `the update check asks this repository`() {
        assertEquals(
            "https://api.github.com/repos/LeanFoundry/haven-lite/releases/latest",
            LATEST_RELEASE_API,
        )
    }

    @Test
    fun `HTTP 404 reads as no update`() {
        val body = UpdateChecker.readReply(reply(404))
        assertNull(body)
        assertEquals(
            UpdateChecker.Result.UpToDate("6.0.41"),
            UpdateChecker.releaseResult(body, "6.0.41"),
        )
    }

    @Test
    fun `other HTTP failures still throw`() {
        assertThrows(IllegalStateException::class.java) { UpdateChecker.readReply(reply(500)) }
    }
}
