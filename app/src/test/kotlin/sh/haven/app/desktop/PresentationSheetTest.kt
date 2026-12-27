package sh.haven.app.desktop

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PresentationSheetTest {

    @Test
    fun `modal sheet shows whenever displayed snapshot matches active upstream`() {
        // First mount and back-to-back windows after a cancelled mid-hide both
        // need an unconditional `sheetState.show()`, even when Material 3 still
        // reports `isVisible == true` mid-hide.
        assertTrue(shouldShowModalSheet(displayedId = 7L, upstreamId = 7L))
        assertTrue(shouldShowModalSheet(displayedId = 8L, upstreamId = 8L))
        assertTrue(shouldShowModalSheet(displayedId = "media-1", upstreamId = "media-1"))
    }

    @Test
    fun `modal sheet does not show before composition or while hiding`() {
        // Before `displayed` is populated, ModalBottomSheet is not yet mounted.
        assertFalse(shouldShowModalSheet(displayedId = null, upstreamId = 7L))
        assertFalse(shouldShowModalSheet(displayedId = null, upstreamId = null))
        // When `upstream` cleared to null, `hide()` is animating out — do not fight it.
        assertFalse(shouldShowModalSheet(displayedId = 7L, upstreamId = null))
        // While `displayed` is still catching up to a newly arrived upstream id.
        assertFalse(shouldShowModalSheet(displayedId = 7L, upstreamId = 8L))
    }
}
