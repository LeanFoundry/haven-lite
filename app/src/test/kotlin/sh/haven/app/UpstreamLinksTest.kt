package sh.haven.app

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * Links the app opens or queries belong to this repository, not to upstream.
 * Comments may still cite upstream issues, so only string literals are matched.
 */
class UpstreamLinksTest {

    private val upstreamLiteral =
        Regex(""""https://(github\.com/(GlassHaven|GlassOnTin)/|glass(haven|ontin)\.github\.io)""")

    @Test
    fun `no main source holds a string literal pointing at the upstream project`() {
        var root = File(System.getProperty("user.dir") ?: ".").canonicalFile
        while (!File(root, "settings.gradle.kts").isFile) {
            root = root.parentFile ?: error("Could not locate repo root")
        }
        val modules = listOf(File(root, "app")) +
            listOf("core", "feature").flatMap { File(root, it).listFiles()?.toList().orEmpty() }
        val offenders = modules
            .flatMap { File(it, "src/main").walk().filter { f -> f.extension == "kt" }.toList() }
            .filter { upstreamLiteral.containsMatchIn(it.readText()) }
            .map { it.relativeTo(root).invariantSeparatorsPath }
        assertEquals(emptyList<String>(), offenders.sorted())
    }
}
