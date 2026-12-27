package sh.haven.app

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * Links the app opens or queries belong to this repository, not to upstream.
 * Comments may still cite upstream issues, so comment lines are skipped, and
 * the RDP error hints link to the upstream issues that hold the fix steps.
 */
class UpstreamLinksTest {

    private val upstreamUrl =
        Regex("""https://(github\.com/(GlassHaven|GlassOnTin)/(?!Haven/issues/\d)|glass(haven|ontin)\.github\.io)""")

    private fun isComment(line: String) =
        line.trimStart().let { it.startsWith("//") || it.startsWith("*") || it.startsWith("/*") }

    @Test
    fun `no main source links to the upstream project outside comments`() {
        var root = File(System.getProperty("user.dir") ?: ".").canonicalFile
        while (!File(root, "settings.gradle.kts").isFile) {
            root = root.parentFile ?: error("Could not locate repo root")
        }
        val modules = listOf(File(root, "app")) +
            listOf("core", "feature").flatMap { File(root, it).listFiles()?.toList().orEmpty() }
        val offenders = modules
            .flatMap { File(it, "src/main").walk().filter { f -> f.extension == "kt" }.toList() }
            .filter { file -> file.readLines().any { !isComment(it) && upstreamUrl.containsMatchIn(it) } }
            .map { it.relativeTo(root).invariantSeparatorsPath }
        assertEquals(emptyList<String>(), offenders.sorted())
    }
}
