package sh.haven.feature.sftp.transport

import android.content.Context
import android.os.Environment
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LocalFileBackendRootsTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Before
    fun setUp() {
        mockkStatic(Environment::class)
        every { Environment.getExternalStorageDirectory() } returns tmp.newFolder("internal")
        every { Environment.getExternalStoragePublicDirectory(any()) } returns tmp.newFolder("downloads")
    }

    @After
    fun tearDown() {
        unmockkStatic(Environment::class)
    }

    @Test
    fun `a Linux rootfs left by an older build is not offered as a root`() = runTest {
        val filesDir = tmp.newFolder("files")
        File(filesDir, "proot/rootfs/alpine-3.21/root").mkdirs()
        val context = mockk<Context>()
        every { context.filesDir } returns filesDir
        every { context.cacheDir } returns tmp.newFolder("cache")

        val names = LocalFileBackend(context).list("/").map { it.name }

        assertEquals(listOf("Internal Storage", "Downloads", "App Cache"), names)
    }
}
