package sh.haven.app

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * `localeFilters` drops library translations for languages haven-lite does not
 * ship. It must list exactly the languages the modules translate, plus English
 * (the unqualified `values` folder).
 */
class LocaleFiltersTest {

    private val localeFolder = Regex("""values-([a-z]{2,3}(-r[A-Z]{2})?|b\+.+)""")

    @Test
    fun `the locale filter list equals the translated values folders`() {
        var root = File(System.getProperty("user.dir") ?: ".").canonicalFile
        while (!File(root, "settings.gradle.kts").isFile) {
            root = root.parentFile ?: error("Could not locate repo root")
        }
        val modules = listOf(File(root, "app")) +
            listOf("core", "feature").flatMap { File(root, it).listFiles()?.toList().orEmpty() }
        val translated = modules
            .flatMap { File(it, "src").listFiles()?.toList().orEmpty() }
            .flatMap { File(it, "res").listFiles()?.toList().orEmpty() }
            .mapNotNull { localeFolder.matchEntire(it.name)?.groupValues?.get(1) }

        val block = Regex("""localeFilters\s*\+=\s*listOf\(([^)]*)\)""")
            .find(File(root, "app/build.gradle.kts").readText())
        val filters = Regex(""""([^"]+)"""")
            .findAll(block?.groupValues?.get(1).orEmpty())
            .map { it.groupValues[1] }
            .toList()

        assertEquals((translated + "en").toSortedSet().toList(), filters.sorted())

        // Android's per-app language picker offers the same languages.
        val picker = Regex("""<locale android:name="([^"]+)"""")
            .findAll(File(root, "app/src/main/res/xml/locales_config.xml").readText())
            .map { it.groupValues[1] }
            .toList()
        assertEquals(filters.sorted(), picker.sorted())
    }
}
