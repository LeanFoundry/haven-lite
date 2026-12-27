package sh.haven.core.data.backup

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import sh.haven.core.data.preferences.UserPreferencesRepository
import androidx.datastore.preferences.core.stringPreferencesKey
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import sh.haven.core.data.db.ConnectionDao
import sh.haven.core.data.db.KnownHostDao
import sh.haven.core.data.db.PortForwardRuleDao
import sh.haven.core.data.db.SshKeyDao
import sh.haven.core.data.db.entities.ConnectionProfile
import sh.haven.core.data.db.entities.KnownHost
import sh.haven.core.data.db.entities.PortForwardRule
import sh.haven.core.data.db.entities.SshKey
import java.io.File
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
class BackupServiceTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var connectionDao: ConnectionDao
    private lateinit var connectionRepository: sh.haven.core.data.repository.ConnectionRepository
    private lateinit var connectionGroupDao: sh.haven.core.data.db.ConnectionGroupDao
    private lateinit var sshKeyDao: SshKeyDao
    private lateinit var sshKeyRepository: sh.haven.core.data.repository.SshKeyRepository
    private lateinit var knownHostDao: KnownHostDao
    private lateinit var portForwardRuleDao: PortForwardRuleDao
    private lateinit var sshIdentityRepository: sh.haven.core.data.repository.SshIdentityRepository
    private lateinit var ageIdentityRepository: sh.haven.core.data.repository.AgeIdentityRepository
    private lateinit var workspaceRepository: sh.haven.core.data.repository.WorkspaceRepository
    private lateinit var syncProfileRepository: sh.haven.core.data.repository.SyncProfileRepository
    private lateinit var stepCaConfigRepository: sh.haven.core.data.repository.StepCaConfigRepository
    private lateinit var knownTlsCertDao: sh.haven.core.data.db.KnownTlsCertDao
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var service: BackupService

    @Before
    fun setup() {
        connectionDao = mockk(relaxed = true)
        connectionRepository = mockk(relaxed = true)
        connectionGroupDao = mockk(relaxed = true)
        sshKeyDao = mockk(relaxed = true)
        sshKeyRepository = mockk(relaxed = true)
        knownHostDao = mockk(relaxed = true)
        portForwardRuleDao = mockk(relaxed = true)
        sshIdentityRepository = mockk(relaxed = true)
        ageIdentityRepository = mockk(relaxed = true)
        workspaceRepository = mockk(relaxed = true)
        syncProfileRepository = mockk(relaxed = true)
        stepCaConfigRepository = mockk(relaxed = true)
        knownTlsCertDao = mockk(relaxed = true)
        // Default: empty collections unless overridden by a test.
        coEvery { sshIdentityRepository.getAllDecrypted() } returns emptyList()
        coEvery { ageIdentityRepository.getAllDecrypted() } returns emptyList()
        coEvery { workspaceRepository.getAllWithItems() } returns emptyList()
        coEvery { syncProfileRepository.getAll() } returns emptyList()
        coEvery { stepCaConfigRepository.getAll() } returns emptyList()
        coEvery { knownTlsCertDao.getAll() } returns emptyList()

        val prefsFile = File(tempFolder.root, "test.preferences_pb")
        dataStore = PreferenceDataStoreFactory.create { prefsFile }

        service = BackupService(
            connectionDao,
            connectionRepository,
            connectionGroupDao,
            sshKeyDao,
            sshKeyRepository,
            knownHostDao,
            portForwardRuleDao,
            sshIdentityRepository,
            dataStore,
            ageIdentityRepository,
            workspaceRepository,
            syncProfileRepository,
            stepCaConfigRepository,
            knownTlsCertDao,
        )
    }

    // -- Encrypt/Decrypt roundtrip --

    @Test
    fun `export and import roundtrip with empty data`() = runTest {
        coEvery { connectionRepository.getAll() } returns emptyList()
        coEvery { sshKeyDao.getAll() } returns emptyList()
        coEvery { sshKeyRepository.getAllDecrypted() } returns emptyList()
        coEvery { knownHostDao.getAll() } returns emptyList()
        coEvery { portForwardRuleDao.getAll() } returns emptyList()

        val encrypted = service.export("testPassword123")
        val result = service.import(encrypted, "testPassword123")

        assertEquals(0, result.count)
        assertTrue(result.errors.isEmpty())
    }

    @Test
    fun `float preferences survive export-import as Float, not Int (#323, #779)`() = runTest {
        coEvery { connectionRepository.getAll() } returns emptyList()
        coEvery { sshKeyDao.getAll() } returns emptyList()
        coEvery { sshKeyRepository.getAllDecrypted() } returns emptyList()
        coEvery { knownHostDao.getAll() } returns emptyList()
        coEvery { portForwardRuleDao.getAll() } returns emptyList()

        // Fractional and whole-valued floats across all known FLOAT_PREF_KEYS, plus
        // a small-valued Long pref (JSON collapses 1.0 -> 1 and 0L -> 0, so import
        // sees java.lang.Integer).
        val fracKey = floatPreferencesKey("terminal_background_opacity")
        val toolbarScaleKey = floatPreferencesKey("toolbar_key_scale")
        val touchpadKey = floatPreferencesKey("desktop_touchpad_sensitivity")
        val updateRunKey = longPreferencesKey("update_check_last_run_ms")
        dataStore.edit {
            it[fracKey] = 0.85f
            it[toolbarScaleKey] = 2.0f
            it[touchpadKey] = 1.0f
            it[updateRunKey] = 0L
        }

        val encrypted = service.export("pw")
        // Wipe, then import back.
        dataStore.edit { it.clear() }
        service.import(encrypted, "pw")

        // Every Float key must read back directly as Float (no ClassCastException)
        // and every Long key must read back directly as Long.
        val prefs = dataStore.data.first()
        assertEquals(0.85f, prefs[fracKey])
        assertEquals(2.0f, prefs[toolbarScaleKey])
        assertEquals(1.0f, prefs[touchpadKey])
        assertEquals(0L, prefs[updateRunKey])
    }

    @Test
    fun `UserPreferencesRepository heals already-corrupted Int entries for Float and Long keys (#779)`() = runTest {
        // Simulate a DataStore already corrupted by a pre-#779 backup restore where
        // whole-numbered floats and small longs were written via intPreferencesKey.
        dataStore.edit {
            it[intPreferencesKey("toolbar_key_scale")] = 2
            it[intPreferencesKey("desktop_touchpad_sensitivity")] = 3
            it[intPreferencesKey("terminal_background_opacity")] = 1
            it[intPreferencesKey("update_check_last_run_ms")] = 12345
        }

        val repo = UserPreferencesRepository(mockk(relaxed = true), dataStore)
        assertEquals(2.0f, repo.toolbarKeyScale.first())
        assertEquals(3.0f, repo.desktopTouchpadSensitivity.first())
        assertEquals(1.0f, repo.terminalBackgroundOpacity.first())
        assertEquals(12345L, repo.updateCheckLastRunMs.first())
    }

    @Test
    fun `desktop mouse gesture preferences survive backup export and import (#836)`() = runTest {
        val repo = UserPreferencesRepository(mockk(relaxed = true), dataStore)
        assertEquals("RIGHT_CLICK", repo.desktopLongPressAction.first())
        assertEquals("MIDDLE_CLICK", repo.desktopTwoFingerTapAction.first())
        assertEquals("NONE", repo.desktopThreeFingerTapAction.first())

        repo.setDesktopLongPressAction("NONE")
        repo.setDesktopTwoFingerTapAction("RIGHT_CLICK")
        repo.setDesktopThreeFingerTapAction("MIDDLE_CLICK")

        val encrypted = service.export("pw")
        dataStore.edit { it.clear() }
        service.import(encrypted, "pw")

        assertEquals("NONE", repo.desktopLongPressAction.first())
        assertEquals("RIGHT_CLICK", repo.desktopTwoFingerTapAction.first())
        assertEquals("MIDDLE_CLICK", repo.desktopThreeFingerTapAction.first())
    }

    @Test(expected = Exception::class)
    fun `import with wrong password throws`() = runTest {
        coEvery { connectionRepository.getAll() } returns emptyList()
        coEvery { sshKeyDao.getAll() } returns emptyList()
        coEvery { sshKeyRepository.getAllDecrypted() } returns emptyList()
        coEvery { knownHostDao.getAll() } returns emptyList()
        coEvery { portForwardRuleDao.getAll() } returns emptyList()

        val encrypted = service.export("correctPassword")
        service.import(encrypted, "wrongPassword")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `import garbage data throws`() = runTest {
        service.import("not a backup file".toByteArray(), "password")
    }

    @Test
    fun `legacy V1 backup (100k iterations) still imports`() = runTest {
        coEvery { connectionRepository.getAll() } returns emptyList()
        coEvery { sshKeyDao.getAll() } returns emptyList()
        coEvery { sshKeyRepository.getAllDecrypted() } returns emptyList()
        coEvery { knownHostDao.getAll() } returns emptyList()
        coEvery { portForwardRuleDao.getAll() } returns emptyList()

        // Produce a current (V2/600k) backup, recover its plaintext, then
        // re-wrap it as an old V1/100k file and confirm import still reads it.
        val v2 = service.export("pw")
        val plaintext = decryptRaw(v2, "pw", "HAVEN_BACKUP_V2", 600_000)
        val legacy = encryptLegacy(plaintext, "pw")

        val result = service.import(legacy, "pw")
        assertTrue(result.errors.isEmpty())
    }

    private fun deriveKeyForTest(password: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        return SecretKeySpec(f.generateSecret(spec).encoded, "AES")
    }

    private fun decryptRaw(data: ByteArray, password: String, magic: String, iterations: Int): ByteArray {
        var off = magic.length
        val salt = data.copyOfRange(off, off + 16); off += 16
        val iv = data.copyOfRange(off, off + 12); off += 12
        val ct = data.copyOfRange(off, data.size)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, deriveKeyForTest(password, salt, iterations), GCMParameterSpec(128, iv))
        return c.doFinal(ct)
    }

    private fun encryptLegacy(plaintext: ByteArray, password: String): ByteArray {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, deriveKeyForTest(password, salt, 100_000), GCMParameterSpec(128, iv))
        val ct = c.doFinal(plaintext)
        return "HAVEN_BACKUP_V1".toByteArray(Charsets.US_ASCII) + salt + iv + ct
    }

    // -- Connection profile roundtrip --

    @Test
    fun `connection profile fields survive export-import roundtrip`() = runTest {
        val profile = ConnectionProfile(
            id = "conn-1",
            label = "My Server",
            host = "192.168.1.100",
            port = 2222,
            username = "admin",
            authType = ConnectionProfile.AuthType.KEY,
            keyId = "key-1",
            colorTag = 3,
            lastConnected = 1700000000000L,
            sortOrder = 5,
            connectionType = "SSH",
            destinationHash = "abc123",
            reticulumHost = "10.0.0.1",
            reticulumPort = 4242,
            jumpProfileId = "jump-1",
            sshOptions = "-o StrictHostKeyChecking=no",
            vncPort = 5901,
            vncPassword = "vncpass",
            vncSshForward = false,
            authMethods = "PASSWORD\nKEY:key-1",
            glkvmPort = 443,
            glkvmPassword = "glkvmpass",
            glkvmTargetLayout = "uk",
            keyboardLayout = "es-ES",
            glkvmSshForward = true,
            glkvmSshProfileId = "ssh-tunnel-1",
        )

        coEvery { connectionRepository.getAll() } returns listOf(profile)
        coEvery { sshKeyDao.getAll() } returns emptyList()
        coEvery { sshKeyRepository.getAllDecrypted() } returns emptyList()
        coEvery { knownHostDao.getAll() } returns emptyList()
        coEvery { portForwardRuleDao.getAll() } returns emptyList()

        val encrypted = service.export("pw")

        // Capture the upserted profile on import
        val captured = slot<ConnectionProfile>()
        coEvery { connectionRepository.save(capture(captured)) } returns Unit

        val result = service.import(encrypted, "pw")
        assertTrue("Import errors: ${result.errors}", result.errors.isEmpty())

        val imported = captured.captured
        assertEquals("conn-1", imported.id)
        assertEquals("My Server", imported.label)
        assertEquals("192.168.1.100", imported.host)
        assertEquals(2222, imported.port)
        assertEquals("admin", imported.username)
        assertEquals(ConnectionProfile.AuthType.KEY, imported.authType)
        assertEquals("key-1", imported.keyId)
        assertEquals(3, imported.colorTag)
        assertEquals(1700000000000L, imported.lastConnected)
        assertEquals(5, imported.sortOrder)
        assertEquals("SSH", imported.connectionType)
        assertEquals("abc123", imported.destinationHash)
        assertEquals("10.0.0.1", imported.reticulumHost)
        assertEquals(4242, imported.reticulumPort)
        assertEquals("jump-1", imported.jumpProfileId)
        assertEquals("-o StrictHostKeyChecking=no", imported.sshOptions)
        assertEquals(5901, imported.vncPort)
        assertEquals("vncpass", imported.vncPassword)
        assertEquals(false, imported.vncSshForward)
        assertEquals("PASSWORD\nKEY:key-1", imported.authMethods)
        assertEquals(443, imported.glkvmPort)
        assertEquals("glkvmpass", imported.glkvmPassword)
        assertEquals("uk", imported.glkvmTargetLayout)
        assertEquals("es-ES", imported.keyboardLayout)
        assertEquals(true, imported.glkvmSshForward)
        assertEquals("ssh-tunnel-1", imported.glkvmSshProfileId)
    }

    @Test
    fun `connection profile with null optional fields`() = runTest {
        val profile = ConnectionProfile(
            id = "conn-2",
            label = "Minimal",
            host = "example.com",
            username = "user",
        )

        coEvery { connectionRepository.getAll() } returns listOf(profile)
        coEvery { sshKeyDao.getAll() } returns emptyList()
        coEvery { sshKeyRepository.getAllDecrypted() } returns emptyList()
        coEvery { knownHostDao.getAll() } returns emptyList()
        coEvery { portForwardRuleDao.getAll() } returns emptyList()

        val encrypted = service.export("pw")

        val captured = slot<ConnectionProfile>()
        coEvery { connectionRepository.save(capture(captured)) } returns Unit

        service.import(encrypted, "pw")

        val imported = captured.captured
        assertNull(imported.keyId)
        assertNull(imported.lastConnected)
        assertNull(imported.destinationHash)
        assertNull(imported.jumpProfileId)
        assertNull(imported.sshOptions)
        assertNull(imported.vncPort)
        assertNull(imported.vncPassword)
        assertEquals(true, imported.vncSshForward) // default
    }

    // -- SSH key roundtrip --

    @Test
    fun `ssh key fields survive export-import roundtrip`() = runTest {
        val key = SshKey(
            id = "key-1",
            label = "My Key",
            keyType = "ED25519",
            privateKeyBytes = byteArrayOf(1, 2, 3, 4, 5, 0, -1, -128, 127),
            publicKeyOpenSsh = "ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAITest",
            fingerprintSha256 = "SHA256:abcdef123456",
            createdAt = 1700000000000L,
        )

        coEvery { connectionRepository.getAll() } returns emptyList()
        coEvery { sshKeyDao.getAll() } returns listOf(key)
        coEvery { sshKeyRepository.getAllDecrypted() } returns listOf(key)
        coEvery { knownHostDao.getAll() } returns emptyList()
        coEvery { portForwardRuleDao.getAll() } returns emptyList()

        val encrypted = service.export("pw")

        val captured = slot<SshKey>()
        coEvery { sshKeyRepository.save(capture(captured)) } returns Unit

        service.import(encrypted, "pw")

        val imported = captured.captured
        assertEquals("key-1", imported.id)
        assertEquals("My Key", imported.label)
        assertEquals("ED25519", imported.keyType)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 5, 0, -1, -128, 127), imported.privateKeyBytes)
        assertEquals("ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAITest", imported.publicKeyOpenSsh)
        assertEquals("SHA256:abcdef123456", imported.fingerprintSha256)
        assertEquals(1700000000000L, imported.createdAt)
    }

    // -- Known host roundtrip --

    @Test
    fun `known host fields survive export-import roundtrip`() = runTest {
        val host = KnownHost(
            id = 0, // auto-generated, not serialized
            hostname = "example.com",
            port = 22,
            keyType = "ssh-rsa",
            publicKeyBase64 = "AAAAB3NzaC1yc2EAAAADAQAB",
            fingerprint = "SHA256:xyzzy",
            firstSeen = 1700000000000L,
        )

        coEvery { connectionRepository.getAll() } returns emptyList()
        coEvery { sshKeyDao.getAll() } returns emptyList()
        coEvery { sshKeyRepository.getAllDecrypted() } returns emptyList()
        coEvery { knownHostDao.getAll() } returns listOf(host)
        coEvery { portForwardRuleDao.getAll() } returns emptyList()

        val encrypted = service.export("pw")

        val captured = slot<KnownHost>()
        coEvery { knownHostDao.upsert(capture(captured)) } returns Unit

        service.import(encrypted, "pw")

        val imported = captured.captured
        assertEquals("example.com", imported.hostname)
        assertEquals(22, imported.port)
        assertEquals("ssh-rsa", imported.keyType)
        assertEquals("AAAAB3NzaC1yc2EAAAADAQAB", imported.publicKeyBase64)
        assertEquals("SHA256:xyzzy", imported.fingerprint)
        assertEquals(1700000000000L, imported.firstSeen)
    }

    // -- Port forward rule roundtrip --

    @Test
    fun `port forward rule fields survive export-import roundtrip`() = runTest {
        val rule = PortForwardRule(
            id = "pf-1",
            profileId = "conn-1",
            type = PortForwardRule.Type.LOCAL,
            bindAddress = "127.0.0.1",
            bindPort = 8080,
            targetHost = "db.internal",
            targetPort = 3306,
            enabled = true,
        )

        coEvery { connectionRepository.getAll() } returns emptyList()
        coEvery { sshKeyDao.getAll() } returns emptyList()
        coEvery { sshKeyRepository.getAllDecrypted() } returns emptyList()
        coEvery { knownHostDao.getAll() } returns emptyList()
        coEvery { portForwardRuleDao.getAll() } returns listOf(rule)

        val encrypted = service.export("pw")

        val captured = slot<PortForwardRule>()
        coEvery { portForwardRuleDao.upsert(capture(captured)) } returns Unit

        service.import(encrypted, "pw")

        val imported = captured.captured
        assertEquals("pf-1", imported.id)
        assertEquals("conn-1", imported.profileId)
        assertEquals(PortForwardRule.Type.LOCAL, imported.type)
        assertEquals("127.0.0.1", imported.bindAddress)
        assertEquals(8080, imported.bindPort)
        assertEquals("db.internal", imported.targetHost)
        assertEquals(3306, imported.targetPort)
        assertEquals(true, imported.enabled)
    }

    @Test
    fun `remote port forward type roundtrips`() = runTest {
        val rule = PortForwardRule(
            id = "pf-2",
            profileId = "conn-1",
            type = PortForwardRule.Type.REMOTE,
            bindAddress = "0.0.0.0",
            bindPort = 2222,
            targetHost = "localhost",
            targetPort = 22,
            enabled = false,
        )

        coEvery { connectionRepository.getAll() } returns emptyList()
        coEvery { sshKeyDao.getAll() } returns emptyList()
        coEvery { sshKeyRepository.getAllDecrypted() } returns emptyList()
        coEvery { knownHostDao.getAll() } returns emptyList()
        coEvery { portForwardRuleDao.getAll() } returns listOf(rule)

        val encrypted = service.export("pw")

        val captured = slot<PortForwardRule>()
        coEvery { portForwardRuleDao.upsert(capture(captured)) } returns Unit

        service.import(encrypted, "pw")

        val imported = captured.captured
        assertEquals(PortForwardRule.Type.REMOTE, imported.type)
        assertEquals(false, imported.enabled)
    }

    // -- Settings roundtrip --

    @Test
    fun `settings survive export-import roundtrip`() = runTest {
        // Populate DataStore with test values
        dataStore.edit { prefs ->
            prefs[stringPreferencesKey("theme")] = "dark"
            prefs[intPreferencesKey("fontSize")] = 14
            prefs[booleanPreferencesKey("hapticFeedback")] = true
        }

        coEvery { connectionRepository.getAll() } returns emptyList()
        coEvery { sshKeyDao.getAll() } returns emptyList()
        coEvery { sshKeyRepository.getAllDecrypted() } returns emptyList()
        coEvery { knownHostDao.getAll() } returns emptyList()
        coEvery { portForwardRuleDao.getAll() } returns emptyList()

        val encrypted = service.export("pw")

        // Clear datastore before import
        dataStore.edit { it.clear() }

        service.import(encrypted, "pw")

        // Verify settings were restored
        val prefs = dataStore.data.first()
        assertEquals("dark", prefs[stringPreferencesKey("theme")])
        assertEquals(14, prefs[intPreferencesKey("fontSize")])
        assertEquals(true, prefs[booleanPreferencesKey("hapticFeedback")])
    }

    // -- Backward compatibility --

    @Test
    fun `import old backup without vnc fields uses defaults`() = runTest {
        // Simulate a v1 backup JSON without vncPort/vncPassword/vncSshForward
        val json = JSONObject().apply {
            put("version", 1)
            put("created", System.currentTimeMillis())
            put("connections", org.json.JSONArray().apply {
                put(JSONObject().apply {
                    put("id", "old-conn")
                    put("label", "Old Server")
                    put("host", "10.0.0.1")
                    put("port", 22)
                    put("username", "user")
                    put("authType", "PASSWORD")
                    put("keyId", JSONObject.NULL)
                    put("colorTag", 0)
                    put("lastConnected", JSONObject.NULL)
                    put("sortOrder", 0)
                    put("connectionType", "SSH")
                    put("destinationHash", JSONObject.NULL)
                    put("reticulumHost", "127.0.0.1")
                    put("reticulumPort", 37428)
                    put("jumpProfileId", JSONObject.NULL)
                    put("sshOptions", JSONObject.NULL)
                    // No vncPort, vncPassword, vncSshForward
                })
            })
            put("keys", org.json.JSONArray())
            put("knownHosts", org.json.JSONArray())
            put("portForwards", org.json.JSONArray())
            put("settings", JSONObject())
        }

        // Encrypt the JSON manually using the same format
        val plaintext = json.toString().toByteArray(Charsets.UTF_8)
        val encrypted = encryptForTest(plaintext, "pw")

        val captured = slot<ConnectionProfile>()
        coEvery { connectionRepository.save(capture(captured)) } returns Unit

        val result = service.import(encrypted, "pw")
        assertTrue("Import errors: ${result.errors}", result.errors.isEmpty())

        val imported = captured.captured
        assertEquals("old-conn", imported.id)
        assertNull(imported.vncPort)
        assertNull(imported.vncPassword)
        assertEquals(true, imported.vncSshForward) // default
    }

    @Test
    fun `import rejects future version`() = runTest {
        val json = JSONObject().apply {
            put("version", 999)
            put("created", System.currentTimeMillis())
        }
        val encrypted = encryptForTest(json.toString().toByteArray(Charsets.UTF_8), "pw")

        val result = service.import(encrypted, "pw")
        assertEquals(0, result.count)
        assertEquals(1, result.errors.size)
        assertTrue(result.errors[0].contains("newer than supported"))
    }

    // -- Multiple entities --

    @Test
    fun `full backup with all entity types counts correctly`() = runTest {
        val connections = listOf(
            ConnectionProfile(id = "c1", label = "A", host = "h", username = "u"),
            ConnectionProfile(id = "c2", label = "B", host = "h", username = "u"),
        )
        val keys = listOf(
            SshKey(id = "k1", label = "K", keyType = "ED25519",
                privateKeyBytes = byteArrayOf(1, 2, 3),
                publicKeyOpenSsh = "ssh-ed25519 AAA", fingerprintSha256 = "SHA256:x"),
        )
        val hosts = listOf(
            KnownHost(hostname = "a.com", port = 22, keyType = "ssh-rsa",
                publicKeyBase64 = "AAA", fingerprint = "SHA256:y"),
            KnownHost(hostname = "b.com", port = 22, keyType = "ssh-rsa",
                publicKeyBase64 = "BBB", fingerprint = "SHA256:z"),
            KnownHost(hostname = "c.com", port = 2222, keyType = "ssh-ed25519",
                publicKeyBase64 = "CCC", fingerprint = "SHA256:w"),
        )
        val forwards = listOf(
            PortForwardRule(id = "p1", profileId = "c1", type = PortForwardRule.Type.LOCAL,
                bindPort = 8080, targetPort = 80),
        )

        coEvery { connectionRepository.getAll() } returns connections
        coEvery { sshKeyDao.getAll() } returns keys
        coEvery { sshKeyRepository.getAllDecrypted() } returns keys
        coEvery { knownHostDao.getAll() } returns hosts
        coEvery { portForwardRuleDao.getAll() } returns forwards

        val encrypted = service.export("pw")
        val result = service.import(encrypted, "pw")

        assertTrue("Import errors: ${result.errors}", result.errors.isEmpty())
        // 1 key + 2 connections + 3 hosts + 1 forward = 7
        assertEquals(7, result.count)

        coVerify(exactly = 2) { connectionRepository.save(any()) }
        coVerify(exactly = 1) { sshKeyRepository.save(any()) }
        coVerify(exactly = 3) { knownHostDao.upsert(any()) }
        coVerify(exactly = 1) { portForwardRuleDao.upsert(any()) }
    }

    // -- v2 additions: the 13 previously-dropped connection fields --

    @Test
    fun `connection profile v2 fields survive export-import roundtrip`() = runTest {
        val profile = ConnectionProfile(
            id = "conn-v2",
            label = "Full",
            host = "h",
            username = "u",
            vncUsername = "vncuser",
            lastSessionName = "tmux-work",
            disableAltScreen = true,
            rcloneRemoteName = "drive",
            rcloneProvider = "drive",
            useAndroidShell = true,
            localShellMode = "SHIZUKU",
            forwardAgent = true,
            reticulumNetworkName = "mynet",
            reticulumPassphrase = "secret",
            postLoginCommand = "tmux attach",
            postLoginBeforeSessionManager = false,
            remoteCommand = "tmux new -A -s work",
            requestPty = false,
            fileTransport = "SFTP",
        )

        coEvery { connectionRepository.getAll() } returns listOf(profile)
        coEvery { sshKeyDao.getAll() } returns emptyList()
        coEvery { sshKeyRepository.getAllDecrypted() } returns emptyList()
        coEvery { knownHostDao.getAll() } returns emptyList()
        coEvery { portForwardRuleDao.getAll() } returns emptyList()

        val encrypted = service.export("pw")

        val captured = slot<ConnectionProfile>()
        coEvery { connectionRepository.save(capture(captured)) } returns Unit

        val result = service.import(encrypted, "pw")
        assertTrue("Import errors: ${result.errors}", result.errors.isEmpty())

        val imported = captured.captured
        assertEquals("vncuser", imported.vncUsername)
        assertEquals("tmux-work", imported.lastSessionName)
        assertEquals(true, imported.disableAltScreen)
        assertEquals("drive", imported.rcloneRemoteName)
        assertEquals("drive", imported.rcloneProvider)
        assertEquals(true, imported.useAndroidShell)
        assertEquals("SHIZUKU", imported.localShellMode)
        assertEquals(ConnectionProfile.LocalShellMode.SHIZUKU, imported.resolvedLocalShellMode)
        assertEquals(true, imported.forwardAgent)
        assertEquals("mynet", imported.reticulumNetworkName)
        assertEquals("secret", imported.reticulumPassphrase)
        assertEquals("tmux attach", imported.postLoginCommand)
        assertEquals(false, imported.postLoginBeforeSessionManager)
        assertEquals("tmux new -A -s work", imported.remoteCommand)
        assertEquals(false, imported.requestPty)
        assertEquals("SFTP", imported.fileTransport)
    }

    @Test
    fun `v1 backup imports cleanly`() = runTest {
        // Build a v1 JSON envelope, the format before v5.24.9. Import must
        // succeed without errors.
        val json = JSONObject().apply {
            put("version", 1)
            put("created", System.currentTimeMillis())
            put("connections", org.json.JSONArray())
            put("keys", org.json.JSONArray())
            put("knownHosts", org.json.JSONArray())
            put("portForwards", org.json.JSONArray())
            put("settings", JSONObject())
        }
        val encrypted = encryptForTest(json.toString().toByteArray(Charsets.UTF_8), "pw")

        val result = service.import(encrypted, "pw")
        assertTrue("Import errors: ${result.errors}", result.errors.isEmpty())
    }

    /**
     * Helper to encrypt test data using the same format as BackupService.
     * Uses reflection to access the private encrypt method.
     */
    private fun encryptForTest(plaintext: ByteArray, password: String): ByteArray {
        val method = BackupService::class.java.getDeclaredMethod(
            "encrypt", ByteArray::class.java, String::class.java,
        )
        method.isAccessible = true
        return method.invoke(service, plaintext, password) as ByteArray
    }

    // -- Cross-device round-trip (#145) --
    //
    // The exporting and importing services share nothing — fresh DAO mocks,
    // fresh DataStore — so anything device-specific in the encryption envelope
    // (e.g. accidental reliance on shared in-memory salts, KeyStore handles,
    // PRNG seeding) shows up as a decrypt failure here. The pre-existing
    // tests above all reuse the same `service` for both sides which makes
    // them blind to this class of bug.

    /**
     * Build a second BackupService backed by entirely separate mocks +
     * DataStore. Mirrors what happens when a user installs Haven on a new
     * device and imports a .enc file from their old device.
     */
    private fun newImporterService(): BackupServicePair {
        val cd = mockk<ConnectionDao>(relaxed = true)
        val cr = mockk<sh.haven.core.data.repository.ConnectionRepository>(relaxed = true)
        val cgd = mockk<sh.haven.core.data.db.ConnectionGroupDao>(relaxed = true)
        val skd = mockk<SshKeyDao>(relaxed = true)
        val skr = mockk<sh.haven.core.data.repository.SshKeyRepository>(relaxed = true)
        val khd = mockk<KnownHostDao>(relaxed = true)
        val pfd = mockk<PortForwardRuleDao>(relaxed = true)
        val sir = mockk<sh.haven.core.data.repository.SshIdentityRepository>(relaxed = true)
        coEvery { sir.getAllDecrypted() } returns emptyList()
        val air = mockk<sh.haven.core.data.repository.AgeIdentityRepository>(relaxed = true)
        val wr = mockk<sh.haven.core.data.repository.WorkspaceRepository>(relaxed = true)
        val spr = mockk<sh.haven.core.data.repository.SyncProfileRepository>(relaxed = true)
        val scar = mockk<sh.haven.core.data.repository.StepCaConfigRepository>(relaxed = true)
        val ktcd = mockk<sh.haven.core.data.db.KnownTlsCertDao>(relaxed = true)
        val ds = PreferenceDataStoreFactory.create {
            File(tempFolder.root, "importer-${System.nanoTime()}.preferences_pb")
        }
        return BackupServicePair(
            service = BackupService(
                cd, cr, cgd, skd, skr, khd, pfd, sir, ds,
                air, wr, spr, scar, ktcd,
            ),
            connectionRepository = cr,
            sshKeyRepository = skr,
            knownHostDao = khd,
            portForwardRuleDao = pfd,
            ageIdentityRepository = air,
            workspaceRepository = wr,
            syncProfileRepository = spr,
            stepCaConfigRepository = scar,
            knownTlsCertDao = ktcd,
        )
    }

    private data class BackupServicePair(
        val service: BackupService,
        val connectionRepository: sh.haven.core.data.repository.ConnectionRepository,
        val sshKeyRepository: sh.haven.core.data.repository.SshKeyRepository,
        val knownHostDao: KnownHostDao,
        val portForwardRuleDao: PortForwardRuleDao,
        val ageIdentityRepository: sh.haven.core.data.repository.AgeIdentityRepository,
        val workspaceRepository: sh.haven.core.data.repository.WorkspaceRepository,
        val syncProfileRepository: sh.haven.core.data.repository.SyncProfileRepository,
        val stepCaConfigRepository: sh.haven.core.data.repository.StepCaConfigRepository,
        val knownTlsCertDao: sh.haven.core.data.db.KnownTlsCertDao,
    )

    @Test
    fun `cross-device roundtrip preserves all entity types`() = runTest {
        val connections = listOf(
            ConnectionProfile(id = "c1", label = "A", host = "h", username = "u"),
            ConnectionProfile(id = "c2", label = "B", host = "h2", username = "u2",
                authType = ConnectionProfile.AuthType.KEY, keyId = "k1"),
        )
        val keys = listOf(
            SshKey(id = "k1", label = "K", keyType = "ED25519",
                privateKeyBytes = byteArrayOf(1, 2, 3),
                publicKeyOpenSsh = "ssh-ed25519 AAA", fingerprintSha256 = "SHA256:x"),
        )
        val hosts = listOf(
            KnownHost(hostname = "a.com", port = 22, keyType = "ssh-rsa",
                publicKeyBase64 = "AAA", fingerprint = "SHA256:y"),
        )

        // -- Device A (the exporting one): the test fixture's `service`. --
        coEvery { connectionRepository.getAll() } returns connections
        coEvery { sshKeyDao.getAll() } returns keys
        coEvery { sshKeyRepository.getAllDecrypted() } returns keys
        coEvery { knownHostDao.getAll() } returns hosts
        coEvery { portForwardRuleDao.getAll() } returns emptyList()
        val encrypted = service.export("user-password-123")

        // -- Device B (a fresh install): brand-new mocks, brand-new DataStore. --
        val b = newImporterService()
        val savedProfiles = mutableListOf<ConnectionProfile>()
        val savedKeys = mutableListOf<SshKey>()
        val savedHosts = mutableListOf<KnownHost>()
        coEvery { b.connectionRepository.save(any()) } answers {
            savedProfiles += firstArg<ConnectionProfile>()
            Unit
        }
        coEvery { b.sshKeyRepository.save(any()) } answers {
            savedKeys += firstArg<SshKey>()
            Unit
        }
        coEvery { b.knownHostDao.upsert(any()) } answers {
            savedHosts += firstArg<KnownHost>()
            Unit
        }

        val result = b.service.import(encrypted, "user-password-123")
        assertTrue("Import errors: ${result.errors}", result.errors.isEmpty())

        // 2 profiles + 1 key + 1 host = 4 (settings don't count
        // toward the total — they're a single block, not per-row).
        assertEquals(4, result.count)
        assertEquals(2, savedProfiles.size)
        assertEquals(setOf("c1", "c2"), savedProfiles.map { it.id }.toSet())
        assertEquals(1, savedKeys.size)
        assertEquals("k1", savedKeys.first().id)
        assertArrayEquals(byteArrayOf(1, 2, 3), savedKeys.first().privateKeyBytes)
        assertEquals(1, savedHosts.size)
        assertEquals("a.com", savedHosts.first().hostname)
    }

    @Test
    fun `cross-device wrong password fails with AEAD tag exception`() = runTest {
        coEvery { connectionRepository.getAll() } returns emptyList()
        coEvery { sshKeyDao.getAll() } returns emptyList()
        coEvery { sshKeyRepository.getAllDecrypted() } returns emptyList()
        coEvery { knownHostDao.getAll() } returns emptyList()
        coEvery { portForwardRuleDao.getAll() } returns emptyList()
        val encrypted = service.export("right")

        val b = newImporterService()
        val thrown = runCatching { b.service.import(encrypted, "wrong") }.exceptionOrNull()
        assertTrue(
            "Expected AEADBadTagException, got ${thrown?.javaClass}",
            thrown is javax.crypto.AEADBadTagException,
        )
    }

    // -- Error-discriminating tests (#145) --
    //
    // Every failure path must throw with a non-null, intelligible message so
    // that SettingsViewModel.importBackup surfaces something useful instead
    // of falling through to the bare "Import failed" string. Each case below
    // documents one wire-format corruption and asserts the user-facing text.

    @Test
    fun `truncated file (shorter than envelope header) reports a clear error`() = runTest {
        val tooShort = ByteArray(8) // smaller than MAGIC + salt + iv
        val thrown = runCatching { service.import(tooShort, "pw") }.exceptionOrNull()
        assertTrue(
            "Expected an exception with a non-null message, got $thrown",
            thrown != null && !thrown.message.isNullOrBlank(),
        )
    }

    @Test
    fun `bad MAGIC reports 'Not a Haven backup file'`() = runTest {
        // Pad to envelope size so we get past length checks before the
        // MAGIC compare — proves the magic-mismatch path is the one that
        // fires (not a generic IndexOutOfBounds).
        val notHaven = ("BOGUS_HEADER_____").toByteArray() + ByteArray(64)
        val thrown = runCatching { service.import(notHaven, "pw") }.exceptionOrNull()
        assertTrue(thrown is IllegalArgumentException)
        assertEquals("Not a Haven backup file", thrown!!.message)
    }

    @Test
    fun `single-byte ciphertext flip surfaces as AEAD tag exception`() = runTest {
        coEvery { connectionRepository.getAll() } returns emptyList()
        coEvery { sshKeyDao.getAll() } returns emptyList()
        coEvery { sshKeyRepository.getAllDecrypted() } returns emptyList()
        coEvery { knownHostDao.getAll() } returns emptyList()
        coEvery { portForwardRuleDao.getAll() } returns emptyList()
        val encrypted = service.export("pw").copyOf()
        // Flip a byte well inside the ciphertext (past MAGIC + salt + iv).
        encrypted[encrypted.size - 5] = (encrypted[encrypted.size - 5].toInt() xor 0xFF).toByte()

        val thrown = runCatching { service.import(encrypted, "pw") }.exceptionOrNull()
        assertTrue(
            "Expected AEADBadTagException, got ${thrown?.javaClass}",
            thrown is javax.crypto.AEADBadTagException,
        )
    }

    @Test
    fun `future schema version returns clear error rather than crashing`() = runTest {
        val json = JSONObject().apply {
            put("version", 999) // way beyond BACKUP_VERSION
            put("created", System.currentTimeMillis())
            put("connections", org.json.JSONArray())
            put("keys", org.json.JSONArray())
            put("knownHosts", org.json.JSONArray())
            put("portForwards", org.json.JSONArray())
            put("settings", JSONObject())
        }
        val encrypted = encryptForTest(json.toString().toByteArray(Charsets.UTF_8), "pw")

        val result = service.import(encrypted, "pw")
        assertEquals(0, result.count)
        assertEquals(1, result.errors.size)
        assertTrue(
            "Expected mention of newer version, got: ${result.errors.first()}",
            result.errors.first().contains("999") &&
                result.errors.first().contains("newer"),
        )
    }

    @Test
    fun `non-JSON plaintext after decrypt reports parse error`() = runTest {
        val encrypted = encryptForTest("this is not JSON".toByteArray(), "pw")
        val thrown = runCatching { service.import(encrypted, "pw") }.exceptionOrNull()
        assertTrue(
            "Expected JSONException-shaped failure with a message, got $thrown",
            thrown != null && !thrown.message.isNullOrBlank(),
        )
    }

    // -- Authenticator (TOTP) secrets (#510 migration gap) --

    @Test
    fun `the removed AI chat's server list is never carried over`() = runTest {
        coEvery { connectionRepository.getAll() } returns emptyList()
        coEvery { sshKeyDao.getAll() } returns emptyList()
        coEvery { sshKeyRepository.getAllDecrypted() } returns emptyList()
        coEvery { knownHostDao.getAll() } returns emptyList()
        coEvery { portForwardRuleDao.getAll() } returns emptyList()
        val key = androidx.datastore.preferences.core.stringPreferencesKey("chat_mcp_servers")
        dataStore.updateData { prefs ->
            prefs.toMutablePreferences().apply {
                this[key] =
                    """[{"id":"mcp-1","name":"KiCad","url":"https://kicad.lan/mcp","bearerToken":"ENC:tok-77","enabled":true}]"""
            }
        }

        val encrypted = service.export("pw123")
        dataStore.updateData { prefs -> prefs.toMutablePreferences().apply { clear() } }
        val result = service.import(encrypted, "pw123")

        assertTrue(result.errors.isEmpty())
        assertEquals(null, dataStore.data.first()[key])
    }

    @Test
    fun `every persisted ConnectionProfile field survives export-import and v1 rdpColorDepth defaults to 32`() = runTest {
        val nonDefault = ConnectionProfile(
            id = "full-114",
            label = "Every Column",
            host = "192.0.2.99",
            port = 2202,
            username = "operator",
            sshPassword = "ssh-secret",
            authType = ConnectionProfile.AuthType.KEY,
            keyId = "key-99",
            authMethods = "KEY:key-99\nPASSWORD",
            ignoreSavedKeys = true,
            colorTag = 4,
            lastConnected = 1711111111111L,
            sortOrder = 9,
            connectionType = "SAF",
            safTreeUri = "content://com.android.externalstorage.documents/tree/primary%3ADocs",
            destinationHash = "deadbeefcafebabe",
            reticulumHost = "10.9.0.1",
            reticulumPort = 49999,
            jumpProfileId = "jump-99",
            sshOptions = "-o ServerAliveInterval=15",
            vncPort = 5909,
            vncUsername = "vnc-op",
            vncPassword = "vnc-secret",
            vncSshForward = false,
            vncSshProfileId = "vnc-ssh-99",
            vncColorDepth = "BPP_16_TRUE",
            sessionManager = "tmux",
            useMosh = true,
            useEternalTerminal = true,
            etPort = 2099,
            rdpPort = 3399,
            rdpUsername = "rdp-op",
            rdpDomain = "CORP",
            rdpPassword = "rdp-secret",
            rdpSshForward = true,
            rdpSshProfileId = "rdp-ssh-99",
            rdpUseNla = false,
            rdpUseKerberos = true,
            rdpKdcUrl = "tcp://dc01.corp.example:88",
            rdpColorDepth = 24,
            rdpClipboard = true,
            rdpAudioMode = "PLAY_ON_SERVER",
            rdpSharedFolderUri = "content://com.android.externalstorage.documents/tree/primary%3AShared",
            rdpLocation = true,
            rdpMicrophone = true,
            spicePort = 5930,
            spicePassword = "spice-secret",
            spiceSshForward = true,
            spiceSshProfileId = "spice-ssh-99",
            spiceCompression = "LZ4",
            keyboardLayout = "es-ES",
            glkvmPort = 8443,
            glkvmPassword = "glkvm-secret",
            glkvmTargetLayout = "uk",
            glkvmSshForward = true,
            glkvmSshProfileId = "glkvm-ssh-99",
            smbPort = 1445,
            smbShare = "backups",
            smbDomain = "WORKGROUP",
            smbPassword = "smb-secret",
            smbSshForward = true,
            smbSshProfileId = "smb-ssh-99",
            proxyType = "SOCKS5",
            proxyHost = "127.0.0.1",
            proxyPort = 9050,
            proxyUser = "tor",
            proxyPassword = "proxy-secret",
            groupId = "grp-99",
            identityId = "ident-99",
            lastSessionName = "main|logs",
            disableAltScreen = true,
            rcloneRemoteName = "b2-crypt",
            rcloneProvider = "b2",
            useAndroidShell = true,
            localShellMode = "SHIZUKU",
            localShellRoot = true,
            localWorkingDir = "/",
            localColorPrompt = true,
            localCustomPs1 = "\\u@\\h:\\w\\$ ",
            localShellCommand = "/data/adb/ksu/bin/zsh",
            moshServerCommand = "/usr/local/bin/mosh-server new -s",
            forwardAgent = true,
            addressFamily = "IPV6_ONLY",
            bindAddress = "fd00::1",
            reticulumNetworkName = "ifac-net",
            reticulumPassphrase = "ifac-secret",
            postLoginCommand = "uptime",
            sessionCommandOverride = "tmux new -A -s {name}",
            postLoginBeforeSessionManager = false,
            remoteCommand = "/bin/zsh -l",
            requestPty = false,
            usbForwardVidPid = "1050:0407",
            fileTransport = "SCP",
            terminalColorScheme = "NORD",
            terminalBackgroundOpacity = 0.75f,
            autoReconnect = false,
            reconnectMaxAttempts = 12,
            reconnectOnNetworkChange = false,
            tunnelOnly = true,
            portKnockSequence = "7000/tcp 8000/udp",
            portKnockDelayMs = 250,
            spaKey = "spa-aes-secret",
            spaKeyBase64 = true,
            spaHmacKey = "spa-hmac-secret",
            spaHmacKeyBase64 = true,
            spaAccessSpec = "tcp/22",
            spaAllowMode = "EXPLICIT",
            spaExplicitIp = "203.0.113.10",
            spaPort = 62202,
        )

        // Guard against future columns: every persisted field on nonDefault must differ
        // from the default ConnectionProfile so an omitted export/import key cannot hide
        // behind a default value.
        val defaults = ConnectionProfile(id = "default-id", label = "Default", host = "default.host", username = "default-user")
        val persistedFields = ConnectionProfile::class.java.declaredFields
            .filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) && !it.isSynthetic && it.name != "ephemeral" }
        assertEquals(109, persistedFields.size)
        for (field in persistedFields) {
            field.isAccessible = true
            org.junit.Assert.assertNotEquals(
                "Test fixture must set a non-default value for ConnectionProfile.${field.name}",
                field.get(defaults),
                field.get(nonDefault),
            )
        }

        coEvery { connectionRepository.getAll() } returns listOf(nonDefault)
        coEvery { sshKeyDao.getAll() } returns emptyList()
        coEvery { sshKeyRepository.getAllDecrypted() } returns emptyList()
        coEvery { knownHostDao.getAll() } returns emptyList()
        coEvery { portForwardRuleDao.getAll() } returns emptyList()

        val encrypted = service.export("pw")
        val captured = slot<ConnectionProfile>()
        coEvery { connectionRepository.save(capture(captured)) } returns Unit
        val result = service.import(encrypted, "pw")
        assertTrue("Import errors: ${result.errors}", result.errors.isEmpty())
        assertEquals(nonDefault, captured.captured)

        // Legacy backup omitting rdpColorDepth must default to ConnectionProfile's 32 (not 16).
        val legacyJson = JSONObject().apply {
            put("version", 1)
            put("created", 1700000000000L)
            put("connections", org.json.JSONArray().apply {
                put(JSONObject().apply {
                    put("id", "legacy-rdp")
                    put("label", "Win11")
                    put("host", "10.0.0.9")
                    put("port", 3389)
                    put("username", "admin")
                    put("connectionType", "RDP")
                })
            })
        }
        val legacyEnc = encryptForTest(legacyJson.toString().toByteArray(Charsets.UTF_8), "pw")
        service.import(legacyEnc, "pw")
        assertEquals(32, captured.captured.rdpColorDepth)
        assertEquals(false, captured.captured.rdpUseKerberos)
        assertEquals(null, captured.captured.rdpKdcUrl)
        assertEquals(false, captured.captured.rdpClipboard)
        assertEquals("PLAY_ON_DEVICE", captured.captured.rdpAudioMode)
        assertEquals(null, captured.captured.rdpSharedFolderUri)
        assertEquals(false, captured.captured.rdpLocation)
        assertEquals(false, captured.captured.rdpMicrophone)
    }

    @Test
    fun `stringSet preferences roundtrip and device-bound backup_sync_passphrase is excluded`() = runTest {
        coEvery { connectionRepository.getAll() } returns emptyList()
        coEvery { sshKeyDao.getAll() } returns emptyList()
        coEvery { sshKeyRepository.getAllDecrypted() } returns emptyList()
        coEvery { knownHostDao.getAll() } returns emptyList()
        coEvery { portForwardRuleDao.getAll() } returns emptyList()

        val pinnedKey = androidx.datastore.preferences.core.stringSetPreferencesKey("pinned_item_keys")
        val syncPassphraseKey = stringPreferencesKey("backup_sync_passphrase")
        dataStore.edit {
            it[pinnedKey] = setOf("first", "second")
            it[syncPassphraseKey] = "ENC:device-a-keystore-ciphertext"
        }

        val encrypted = service.export("pw")

        dataStore.edit {
            it.clear()
            it[syncPassphraseKey] = "ENC:device-b-existing-ciphertext"
        }
        service.import(encrypted, "pw")

        val prefs = dataStore.data.first()
        assertEquals(setOf("first", "second"), prefs[pinnedKey])
        assertEquals("ENC:device-b-existing-ciphertext", prefs[syncPassphraseKey])
    }

    @Test
    fun `every HavenDatabase entity is partitioned between BACKED_UP_ENTITIES and TRANSIENT_OR_DEVICE_SCOPED_ENTITIES`() {
        // @androidx.room.Database has BINARY retention, so resolve the @Database(entities = [...])
        // list from HavenDatabase.kt and cross-check its cardinality against Room's KSP-exported schema JSON.
        val dbSource = sequenceOf(
            java.io.File("src/main/kotlin/sh/haven/core/data/db/HavenDatabase.kt"),
            java.io.File("core/data/src/main/kotlin/sh/haven/core/data/db/HavenDatabase.kt"),
        ).first { it.isFile }.readText()
        val entitiesBlock = Regex("""@Database\(\s*entities\s*=\s*\[(.*?)]""", RegexOption.DOT_MATCHES_ALL)
            .find(dbSource)?.groupValues?.get(1)
            ?: error("Could not locate @Database(entities = [...]) in HavenDatabase.kt")
        val declared = Regex("""([A-Za-z0-9_]+)::class""")
            .findAll(entitiesBlock)
            .map { Class.forName("sh.haven.core.data.db.entities.${it.groupValues[1]}") }
            .toSet()

        val schemaDir = sequenceOf(
            java.io.File("schemas/sh.haven.core.data.db.HavenDatabase"),
            java.io.File("core/data/schemas/sh.haven.core.data.db.HavenDatabase"),
        ).first { it.isDirectory }
        val latestSchema = schemaDir.listFiles { f -> f.extension == "json" }!!
            .maxBy { it.nameWithoutExtension.toInt() }
        val schemaEntities = JSONObject(latestSchema.readText())
            .getJSONObject("database")
            .getJSONArray("entities")
        assertEquals(
            "Parsed @Database entities must match Room KSP schema ${latestSchema.name}",
            schemaEntities.length(),
            declared.size,
        )

        val overlap = BackupService.BACKED_UP_ENTITIES intersect BackupService.TRANSIENT_OR_DEVICE_SCOPED_ENTITIES
        assertTrue("Entity sets must be disjoint, overlap=$overlap", overlap.isEmpty())
        assertEquals(
            "Every @Database entity in HavenDatabase must be backed up or explicitly classified as transient/device-scoped",
            declared,
            BackupService.BACKED_UP_ENTITIES + BackupService.TRANSIENT_OR_DEVICE_SCOPED_ENTITIES,
        )
    }

    @Test
    fun `newly covered entities and SshKey columns survive cross-device roundtrip`() = runTest {
        val age = sh.haven.core.data.db.entities.AgeIdentityEntity(
            id = "age-1",
            label = "Vault Key",
            recipient = "age1ql3z7hjy54pw3hyww5ayyfg7zqgvc7w3j2elw8zmrj2kg5sfn9aqmcac8p",
            secret = "AGE-SECRET-KEY-1GFP3Z7HJY54PW3HYWW5AYYFG7ZQGVC7W3J2ELW8ZMRJ2KG5SFN9AQ00000",
            createdAt = 1700000010000L,
        )
        val wsProfile = sh.haven.core.data.db.entities.WorkspaceProfile(
            id = "ws-1",
            name = "Morning Ops",
            sortOrder = 2,
            createdAt = 1700000020000L,
            updatedAt = 1700000030000L,
        )
        val wsItems = listOf(
            sh.haven.core.data.db.entities.WorkspaceItem(
                id = "wsi-1",
                workspaceId = "ws-1",
                kind = sh.haven.core.data.db.entities.WorkspaceItem.Kind.TERMINAL,
                connectionProfileId = "c1",
                path = null,
                sessionName = "ops",
                sortOrder = 0,
            ),
            sh.haven.core.data.db.entities.WorkspaceItem(
                id = "wsi-2",
                workspaceId = "ws-1",
                kind = sh.haven.core.data.db.entities.WorkspaceItem.Kind.DESKTOP,
                connectionProfileId = "c2",
                path = null,
                sessionName = null,
                sortOrder = 1,
            ),
        )
        val syncProfile = sh.haven.core.data.db.entities.SyncProfile(
            id = "sync-1",
            name = "Photos Backup",
            srcFs = "/storage/emulated/0/DCIM",
            dstFs = "b2:photos",
            mode = "COPY",
            includePatterns = "*.jpg\n*.png",
            excludePatterns = ".thumbnails/**",
            minSize = "10k",
            maxSize = "500M",
            bandwidthLimit = "5M",
            createdAt = 1700000040000L,
            lastRunAt = 1700000050000L,
        )
        val stepCa = sh.haven.core.data.db.entities.StepCaConfig(
            id = "ca-1",
            name = "Corp CA",
            caUrl = "https://ca.corp.internal:9000",
            oidcIssuer = "https://idp.corp.internal",
            oidcAuthUrl = "https://idp.corp.internal/authorize",
            oidcTokenUrl = "https://idp.corp.internal/token",
            oidcClientId = "step-ca",
            oidcClientSecret = "semi-public-secret",
            provisioner = "sso",
            defaultPrincipals = "ops,root",
            rootCertPem = "-----BEGIN CERTIFICATE-----\nMIIB...\n-----END CERTIFICATE-----",
            sshHostCaPublicKey = "ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIHostCa",
            createdAt = 1700000060000L,
        )
        val tlsCert = sh.haven.core.data.db.entities.KnownTlsCert(
            id = 42,
            hostname = "kvm.corp.internal",
            port = 443,
            sha256 = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
            firstSeen = 1700000070000L,
        )
        val sshKey = SshKey(
            id = "k-cert",
            label = "Signed Key",
            keyType = "ED25519",
            privateKeyBytes = byteArrayOf(9, 8, 7, 6),
            publicKeyOpenSsh = "ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAISigned",
            fingerprintSha256 = "SHA256:signed",
            createdAt = 1700000100000L,
            isEncrypted = true,
            biometricProtected = true,
            certificateBytes = "ssh-ed25519-cert-v01@openssh.com AAAA...".toByteArray(),
            caConfigId = "ca-1",
            certIssuedAt = 1700000110000L,
            enabledForAuth = false,
            passphraseEncrypted = "ENC:device-a-wrapped",
        )

        coEvery { connectionRepository.getAll() } returns emptyList()
        coEvery { sshKeyDao.getAll() } returns listOf(sshKey)
        coEvery { sshKeyRepository.getAllDecrypted() } returns listOf(sshKey)
        coEvery { sshKeyRepository.getStoredPassphrase("k-cert") } returns "key-passphrase-plain"
        coEvery { knownHostDao.getAll() } returns emptyList()
        coEvery { portForwardRuleDao.getAll() } returns emptyList()
        coEvery { ageIdentityRepository.getAllDecrypted() } returns listOf(age)
        coEvery { workspaceRepository.getAllWithItems() } returns listOf(
            sh.haven.core.data.repository.WorkspaceWithItems(wsProfile, wsItems),
        )
        coEvery { syncProfileRepository.getAll() } returns listOf(syncProfile)
        coEvery { stepCaConfigRepository.getAll() } returns listOf(stepCa)
        coEvery { knownTlsCertDao.getAll() } returns listOf(tlsCert)

        val encrypted = service.export("cross-device-pw")

        val b = newImporterService()
        val savedAge = slot<sh.haven.core.data.db.entities.AgeIdentityEntity>()
        val savedWsProfile = slot<sh.haven.core.data.db.entities.WorkspaceProfile>()
        val savedWsItems = slot<List<sh.haven.core.data.db.entities.WorkspaceItem>>()
        val savedSync = slot<sh.haven.core.data.db.entities.SyncProfile>()
        val savedCa = slot<sh.haven.core.data.db.entities.StepCaConfig>()
        val savedTls = slot<sh.haven.core.data.db.entities.KnownTlsCert>()
        val savedKey = slot<SshKey>()

        coEvery { b.ageIdentityRepository.savePlaintext(capture(savedAge)) } returns Unit
        coEvery { b.workspaceRepository.restoreFromBackup(capture(savedWsProfile), capture(savedWsItems)) } returns Unit
        coEvery { b.syncProfileRepository.save(capture(savedSync)) } returns Unit
        coEvery { b.stepCaConfigRepository.save(capture(savedCa)) } returns Unit
        coEvery { b.knownTlsCertDao.upsert(capture(savedTls)) } returns Unit
        coEvery { b.sshKeyRepository.save(capture(savedKey)) } returns Unit

        val result = b.service.import(encrypted, "cross-device-pw")
        assertTrue("Import errors: ${result.errors}", result.errors.isEmpty())

        assertEquals(age, savedAge.captured)
        assertEquals(wsProfile, savedWsProfile.captured)
        assertEquals(wsItems, savedWsItems.captured)
        assertEquals(syncProfile, savedSync.captured)
        assertEquals(stepCa.id, savedCa.captured.id)
        assertEquals(stepCa.oidcClientSecret, savedCa.captured.oidcClientSecret)
        assertEquals(stepCa.sshHostCaPublicKey, savedCa.captured.sshHostCaPublicKey)
        assertEquals(stepCa.rootCertPem, savedCa.captured.rootCertPem)
        assertEquals(tlsCert.copy(id = 0), savedTls.captured)
        assertEquals(sshKey.copy(passphraseEncrypted = null), savedKey.captured)
        coVerify(exactly = 1) { b.sshKeyRepository.setStoredPassphrase("k-cert", "key-passphrase-plain") }
    }

    // -- Backups written by upstream Haven, which still had the removed features --

    private fun upstreamBackup(body: String): ByteArray =
        encryptForTest("""{"version":2,"created":1700000000000,$body}""".toByteArray(), "upstream-pw")

    private fun upstreamProfile(id: String, type: String, extra: String = ""): String =
        """{"id":"$id","label":"$id","host":"h","port":22,"username":"u","connectionType":"$type"$extra}"""

    @Test
    fun `upstream backup with removed features imports the rest and reports the skipped profiles`() = runTest {
        val profiles = listOf(
            upstreamProfile("ssh", "SSH", ""","jumpProfileId":"tls","vncSshProfileId":"ssh" """),
            upstreamProfile("ai", "OPENAI"),
            upstreamProfile("tls", "TLS"),
            upstreamProfile("guest", "GUEST"),
            upstreamProfile("mail", "EMAIL"),
            upstreamProfile("usb", "LOCAL", ""","usbDriveSerial":"SER1" """),
            upstreamProfile("proot", "LOCAL", ""","localShellMode":"PROOT" """),
        ).joinToString(",")
        val data = upstreamBackup(
            """
            "connections":[$profiles],
            "tunnels":[{"id":"t","label":"wg","type":"WIREGUARD","configText":"eA==","createdAt":1}],
            "totp":[{"id":"o","label":"gh","secret":"JBSWY3DPEHPK3PXP"}],
            "chatConversations":[{"id":"c","profileId":"ai","title":"x","messages":[]}],
            "portForwards":[
              {"id":"f1","profileId":"ssh","type":"LOCAL","bindAddress":"127.0.0.1","bindPort":1,"targetHost":"a","targetPort":2,"enabled":true},
              {"id":"f2","profileId":"tls","type":"LOCAL","bindAddress":"127.0.0.1","bindPort":3,"targetHost":"b","targetPort":4,"enabled":true}
            ],
            "workspaces":[{"id":"w","name":"ws","items":[
              {"id":"i1","kind":"TERMINAL","connectionProfileId":"ssh"},
              {"id":"i2","kind":"WAYLAND"},
              {"id":"i3","kind":"TERMINAL","connectionProfileId":"guest"}
            ]}],
            "settings":{"mail_font_scale":1.5,"mcp_agent_endpoint_enabled":true,"last_proot_de":"xfce","terminal_font_size":14}
            """,
        )
        val profilesSaved = mutableListOf<ConnectionProfile>()
        coEvery { connectionRepository.save(capture(profilesSaved)) } returns Unit
        val forwardsSaved = mutableListOf<PortForwardRule>()
        coEvery { portForwardRuleDao.upsert(capture(forwardsSaved)) } returns Unit
        val items = slot<List<sh.haven.core.data.db.entities.WorkspaceItem>>()
        coEvery { workspaceRepository.restoreFromBackup(any(), capture(items)) } returns Unit

        val result = service.import(data, "upstream-pw")

        assertTrue("Import errors: ${result.errors}", result.errors.isEmpty())
        assertEquals(listOf("ssh", "proot"), profilesSaved.map { it.id })
        assertEquals(null, profilesSaved[0].jumpProfileId)
        assertEquals("ssh", profilesSaved[0].vncSshProfileId)
        assertEquals("ANDROID_SHELL", profilesSaved[1].localShellMode)
        assertEquals(listOf("f1"), forwardsSaved.map { it.id })
        assertEquals(listOf("i1", "i3"), items.captured.map { it.id })
        assertEquals(listOf("ssh", null), items.captured.map { it.connectionProfileId })
        assertEquals(5, result.skippedProfiles)
        assertEquals(0, result.vpnProfiles)
        val prefs = dataStore.data.first().asMap().keys.map { it.name }.toSet()
        assertEquals(setOf("terminal_font_size", "last_imported_backup_created_at"), prefs)
        // 2 profiles, 1 forward, 1 workspace, 1 setting.
        assertEquals(5, result.count)
    }

    @Test
    fun `upstream profile that used a VPN tunnel is imported and counted`() = runTest {
        val data = upstreamBackup(
            """"connections":[${upstreamProfile("vpn", "SSH", ""","tunnelConfigId":"t1" """)}]""",
        )
        val saved = slot<ConnectionProfile>()
        coEvery { connectionRepository.save(capture(saved)) } returns Unit

        val result = service.import(data, "upstream-pw")

        assertTrue("Import errors: ${result.errors}", result.errors.isEmpty())
        assertEquals("vpn", saved.captured.id)
        assertEquals(1, result.vpnProfiles)
        assertEquals(0, result.skippedProfiles)
    }

    @Test
    fun `upstream profile with TOTP auth is imported with keyboard-interactive`() = runTest {
        val data = upstreamBackup(
            """"connections":[${upstreamProfile("otp", "SSH", ""","authMethods":"KEY\nTOTP:abc","totpConfirmBeforeSend":true """)}],
               "totp":[{"id":"abc","label":"gh","secret":"JBSWY3DPEHPK3PXP"}]""",
        )
        val saved = slot<ConnectionProfile>()
        coEvery { connectionRepository.save(capture(saved)) } returns Unit

        val result = service.import(data, "upstream-pw")

        assertTrue("Import errors: ${result.errors}", result.errors.isEmpty())
        assertEquals(
            listOf(
                ConnectionProfile.AuthMethodSpec.Key(null),
                ConnectionProfile.AuthMethodSpec.KeyboardInteractive,
            ),
            saved.captured.authMethodSpecs,
        )
        assertEquals(1, result.count)
    }

    @Test
    fun `export carries no sections or profile fields of removed features`() = runTest {
        coEvery { connectionRepository.getAll() } returns listOf(
            ConnectionProfile(id = "c1", label = "A", host = "h", username = "u"),
        )

        val json = org.json.JSONObject(
            String(decryptRaw(service.export("pw"), "pw", "HAVEN_BACKUP_V2", 600_000), Charsets.UTF_8),
        )

        listOf("tunnels", "totp", "chatConversations").forEach { assertTrue(it, !json.has(it)) }
        val profile = json.getJSONArray("connections").getJSONObject(0)
        val removed = profile.keys().asSequence().filter { key ->
            key.startsWith("email") || key.startsWith("openai") || key.startsWith("ai") ||
                key in setOf(
                    "tunnelConfigId", "prootDistroId", "mcpEnabled", "usbDriveSerial",
                    "rdpCamera", "totpConfirmBeforeSend",
                )
        }.toList()
        assertEquals(emptyList<String>(), removed)
    }
}
