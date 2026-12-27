package sh.haven.app

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** Android does not expand `${applicationId}` in these files, so they carry the id as a literal. */
class ApplicationIdResourcesTest {

    @Test
    fun launcherShortcutTargetsThisApp() {
        assertEquals(
            BuildConfig.APPLICATION_ID,
            attribute("src/main/res/xml/shortcuts.xml", "targetPackage"),
        )
    }

    @Test
    fun keyboardGrabServiceListensToThisApp() {
        assertEquals(
            BuildConfig.APPLICATION_ID,
            attribute("../core/ui/src/main/res/xml/keyboard_grab_service.xml", "packageNames"),
        )
    }

    private fun attribute(path: String, name: String): String? =
        Regex("""android:$name="([^"]*)"""").find(File(path).readText())?.groupValues?.get(1)
}
