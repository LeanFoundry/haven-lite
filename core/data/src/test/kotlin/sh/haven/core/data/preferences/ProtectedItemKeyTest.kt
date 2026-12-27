package sh.haven.core.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import sh.haven.core.data.keystore.BiometricGate

@RunWith(RobolectricTestRunner::class)
class ProtectedItemKeyTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun repo(): UserPreferencesRepository {
        val ds: DataStore<Preferences> = PreferenceDataStoreFactory.create {
            tempFolder.newFile("prefs_${System.nanoTime()}.preferences_pb")
        }
        return UserPreferencesRepository(RuntimeEnvironment.getApplication(), ds)
    }

    @Test
    fun `sortPinnedFirst places pinned items ahead while preserving relative order`() {
        val rows = listOf("a", "b", "c", "d", "e")
        val pinned = setOf(
            ProtectedItemKey.connection("d"),
            ProtectedItemKey.connection("b"),
        )
        val sorted = ProtectedItemKey.sortPinnedFirst(rows, pinned) {
            ProtectedItemKey.connection(it)
        }
        assertEquals(listOf("b", "d", "a", "c", "e"), sorted)
    }

    @Test
    fun `pinning and locking one connection leaves the others alone`() = runBlocking {
        val repo = repo()
        val pinned = ProtectedItemKey.connection("ubuntu")
        val locked = ProtectedItemKey.connection("debian")

        repo.toggleItemPinned(pinned)
        repo.setItemLocked(locked, true)

        assertEquals(setOf(pinned), repo.pinnedItemKeys.first())
        assertTrue(repo.isItemLocked(locked))
        assertFalse(repo.isItemLocked(pinned))

        repo.clearProtectedItem(locked)
        assertFalse(repo.isItemLocked(locked))
        assertEquals(setOf(pinned), repo.pinnedItemKeys.first())
    }

    @Test
    fun `authorizeProtectedMutation fails closed and enforces fresh auth`() = runBlocking {
        val gate = BiometricGate()

        // Unlocked item passes without foreground activity or prompt.
        assertTrue(
            ProtectedItemKey.authorizeProtectedMutation(
                currentlyLocked = false,
                biometricGate = gate,
                promptTitle = "Unlock VM",
                promptSubtitle = "Authenticate",
            ),
        )

        // Locked item fails closed when no Activity is foregrounded (UNAVAILABLE).
        assertFalse(
            ProtectedItemKey.authorizeProtectedMutation(
                currentlyLocked = true,
                biometricGate = gate,
                promptTitle = "Unlock VM",
                promptSubtitle = "Authenticate",
            ),
        )

        // Warm the 30s session cache with a non-fresh prompt first.
        gate.setForegroundActive(true)
        val warmCall = async { gate.request(label = "Unlock key") }
        while (gate.pending.value.isEmpty()) yield()
        gate.respond(gate.pending.value.single().id, BiometricGate.Decision.ALLOW)
        assertEquals(BiometricGate.Decision.ALLOW, warmCall.await())

        // Even inside the 30s cache window, unlocking/deleting a locked item MUST
        // enqueue a fresh prompt and fail closed on DENY.
        val deniedCall = async {
            ProtectedItemKey.authorizeProtectedMutation(
                currentlyLocked = true,
                biometricGate = gate,
                promptTitle = "Unlock connection",
                promptSubtitle = "prod-db",
            )
        }
        while (gate.pending.value.isEmpty()) yield()
        val req = gate.pending.value.single()
        assertEquals("Unlock connection", req.label)
        assertEquals("prod-db", req.detail)
        gate.respond(req.id, BiometricGate.Decision.DENY)
        assertFalse(deniedCall.await())

        // Explicit ALLOW succeeds.
        val allowedCall = async {
            ProtectedItemKey.authorizeProtectedMutation(
                currentlyLocked = true,
                biometricGate = gate,
                promptTitle = "Unlock connection",
                promptSubtitle = "prod-db",
            )
        }
        while (gate.pending.value.isEmpty()) yield()
        gate.respond(gate.pending.value.single().id, BiometricGate.Decision.ALLOW)
        assertTrue(allowedCall.await())
    }
}
