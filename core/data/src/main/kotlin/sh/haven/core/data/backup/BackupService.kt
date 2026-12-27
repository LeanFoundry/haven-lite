package sh.haven.core.data.backup

import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import sh.haven.core.data.db.ConnectionDao
import sh.haven.core.data.db.ConnectionGroupDao
import sh.haven.core.data.db.KnownHostDao
import sh.haven.core.data.db.KnownTlsCertDao
import sh.haven.core.data.db.PortForwardRuleDao
import sh.haven.core.data.db.SshKeyDao
import sh.haven.core.data.db.entities.AgeIdentityEntity
import sh.haven.core.data.db.entities.ConnectionGroup
import sh.haven.core.data.db.entities.ConnectionLog
import sh.haven.core.data.db.entities.ConnectionProfile
import sh.haven.core.data.db.entities.KnownHost
import sh.haven.core.data.db.entities.KnownTlsCert
import sh.haven.core.data.db.entities.PasteQueueEntry
import sh.haven.core.data.db.entities.PortForwardRule
import sh.haven.core.data.db.entities.SshIdentity
import sh.haven.core.data.db.entities.SshKey
import sh.haven.core.data.db.entities.StepCaConfig
import sh.haven.core.data.db.entities.SyncProfile
import sh.haven.core.data.db.entities.WorkspaceItem
import sh.haven.core.data.db.entities.WorkspaceProfile
import sh.haven.core.data.repository.AgeIdentityRepository
import sh.haven.core.data.repository.ConnectionRepository
import sh.haven.core.data.repository.SshIdentityRepository
import sh.haven.core.data.repository.SshKeyRepository
import sh.haven.core.data.repository.StepCaConfigRepository
import sh.haven.core.data.repository.SyncProfileRepository
import sh.haven.core.data.repository.WorkspaceRepository
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Encrypted backup / restore for connection profiles, keys, known hosts,
 * port-forwards, and a small block of settings.
 *
 * The wire format and a manual-decrypt Python recipe live in
 * `docs/backup-format.md`. Touch that file when changing [encrypt],
 * [decrypt], [BACKUP_VERSION] or any of the envelope constants below.
 */
@Singleton
class BackupService @Inject constructor(
    private val connectionDao: ConnectionDao,
    private val connectionRepository: ConnectionRepository,
    private val connectionGroupDao: ConnectionGroupDao,
    private val sshKeyDao: SshKeyDao,
    private val sshKeyRepository: SshKeyRepository,
    private val knownHostDao: KnownHostDao,
    private val portForwardRuleDao: PortForwardRuleDao,
    private val sshIdentityRepository: SshIdentityRepository,
    private val dataStore: DataStore<Preferences>,
    private val ageIdentityRepository: AgeIdentityRepository,
    private val workspaceRepository: WorkspaceRepository,
    private val syncProfileRepository: SyncProfileRepository,
    private val stepCaConfigRepository: StepCaConfigRepository,
    private val knownTlsCertDao: KnownTlsCertDao,
) {
    data class BackupResult(
        val count: Int,
        val errors: List<String> = emptyList(),
        /** Profiles of removed features that were left out. */
        val skippedProfiles: Int = 0,
        /** Imported profiles that used a VPN tunnel and now connect directly. */
        val vpnProfiles: Int = 0,
    )

    suspend fun export(password: String): ByteArray {
        val json = JSONObject()
        json.put("version", BACKUP_VERSION)
        json.put("created", System.currentTimeMillis())

        // Connections (decrypted — backup file has its own encryption layer)
        val connections = JSONArray()
        connectionRepository.getAll().forEach { p ->
            connections.put(JSONObject().apply {
                put("id", p.id)
                put("label", p.label)
                put("host", p.host)
                put("port", p.port)
                put("username", p.username)
                put("sshPassword", p.sshPassword ?: JSONObject.NULL)
                put("authType", p.authType.name)
                put("keyId", p.keyId ?: JSONObject.NULL)
                put("colorTag", p.colorTag)
                put("lastConnected", p.lastConnected ?: JSONObject.NULL)
                put("sortOrder", p.sortOrder)
                put("connectionType", p.connectionType)
                put("destinationHash", p.destinationHash ?: JSONObject.NULL)
                put("reticulumHost", p.reticulumHost)
                put("reticulumPort", p.reticulumPort)
                put("jumpProfileId", p.jumpProfileId ?: JSONObject.NULL)
                put("sshOptions", p.sshOptions ?: JSONObject.NULL)
                put("moshServerCommand", p.moshServerCommand ?: JSONObject.NULL)
                put("vncPort", p.vncPort ?: JSONObject.NULL)
                put("vncUsername", p.vncUsername ?: JSONObject.NULL)
                put("vncPassword", p.vncPassword ?: JSONObject.NULL)
                put("vncSshForward", p.vncSshForward)
                put("vncSshProfileId", p.vncSshProfileId ?: JSONObject.NULL)
                put("vncColorDepth", p.vncColorDepth)
                put("sessionManager", p.sessionManager ?: JSONObject.NULL)
                put("useMosh", p.useMosh)
                put("useEternalTerminal", p.useEternalTerminal)
                put("etPort", p.etPort)
                put("rdpPort", p.rdpPort)
                put("rdpUsername", p.rdpUsername ?: JSONObject.NULL)
                put("rdpDomain", p.rdpDomain ?: JSONObject.NULL)
                put("rdpPassword", p.rdpPassword ?: JSONObject.NULL)
                put("rdpSshForward", p.rdpSshForward)
                put("rdpSshProfileId", p.rdpSshProfileId ?: JSONObject.NULL)
                put("rdpUseNla", p.rdpUseNla)
                put("rdpUseKerberos", p.rdpUseKerberos)
                put("rdpKdcUrl", p.rdpKdcUrl ?: JSONObject.NULL)
                put("rdpColorDepth", p.rdpColorDepth)
                put("rdpClipboard", p.rdpClipboard)
                put("rdpAudioMode", p.rdpAudioMode)
                put("rdpSharedFolderUri", p.rdpSharedFolderUri ?: JSONObject.NULL)
                put("rdpLocation", p.rdpLocation)
                put("rdpMicrophone", p.rdpMicrophone)
                put("smbPort", p.smbPort)
                put("smbShare", p.smbShare ?: JSONObject.NULL)
                put("smbDomain", p.smbDomain ?: JSONObject.NULL)
                put("smbPassword", p.smbPassword ?: JSONObject.NULL)
                put("smbSshForward", p.smbSshForward)
                put("smbSshProfileId", p.smbSshProfileId ?: JSONObject.NULL)
                put("proxyType", p.proxyType ?: JSONObject.NULL)
                put("proxyHost", p.proxyHost ?: JSONObject.NULL)
                put("proxyPort", p.proxyPort)
                put("proxyUser", p.proxyUser ?: JSONObject.NULL)
                put("proxyPassword", p.proxyPassword ?: JSONObject.NULL)
                put("groupId", p.groupId ?: JSONObject.NULL)
                // Version-2 additions — fields the v1 schema missed. Adding
                // them here unconditionally is safe because the v1 importer
                // uses opt*() helpers that fall back to the ConnectionProfile
                // default when a key is absent.
                put("lastSessionName", p.lastSessionName ?: JSONObject.NULL)
                put("disableAltScreen", p.disableAltScreen)
                put("rcloneRemoteName", p.rcloneRemoteName ?: JSONObject.NULL)
                put("rcloneProvider", p.rcloneProvider ?: JSONObject.NULL)
                put("useAndroidShell", p.useAndroidShell)
                put("localShellMode", p.localShellMode ?: JSONObject.NULL)
                put("localShellRoot", p.localShellRoot)
                put("localWorkingDir", p.localWorkingDir ?: JSONObject.NULL)
                put("localColorPrompt", p.localColorPrompt)
                put("localCustomPs1", p.localCustomPs1 ?: JSONObject.NULL)
                put("localShellCommand", p.localShellCommand ?: JSONObject.NULL)
                put("forwardAgent", p.forwardAgent)
                put("reticulumNetworkName", p.reticulumNetworkName ?: JSONObject.NULL)
                put("reticulumPassphrase", p.reticulumPassphrase ?: JSONObject.NULL)
                put("postLoginCommand", p.postLoginCommand ?: JSONObject.NULL)
                put("postLoginBeforeSessionManager", p.postLoginBeforeSessionManager)
                put("remoteCommand", p.remoteCommand ?: JSONObject.NULL)
                put("requestPty", p.requestPty)
                put("fileTransport", p.fileTransport)
                put("terminalColorScheme", p.terminalColorScheme ?: JSONObject.NULL)
                put("terminalBackgroundOpacity", p.terminalBackgroundOpacity?.toDouble() ?: JSONObject.NULL)
                put("portKnockSequence", p.portKnockSequence ?: JSONObject.NULL)
                put("portKnockDelayMs", p.portKnockDelayMs)
                put("spaKey", p.spaKey ?: JSONObject.NULL)
                put("spaKeyBase64", p.spaKeyBase64)
                put("spaHmacKey", p.spaHmacKey ?: JSONObject.NULL)
                put("spaHmacKeyBase64", p.spaHmacKeyBase64)
                put("spaAccessSpec", p.spaAccessSpec ?: JSONObject.NULL)
                put("spaAllowMode", p.spaAllowMode)
                put("spaExplicitIp", p.spaExplicitIp ?: JSONObject.NULL)
                put("spaPort", p.spaPort)
                put("identityId", p.identityId ?: JSONObject.NULL)
                put("authMethods", p.authMethods)
                put("ignoreSavedKeys", p.ignoreSavedKeys)
                put("spicePort", p.spicePort ?: JSONObject.NULL)
                put("spicePassword", p.spicePassword ?: JSONObject.NULL)
                put("spiceSshForward", p.spiceSshForward)
                put("spiceSshProfileId", p.spiceSshProfileId ?: JSONObject.NULL)
                put("spiceCompression", p.spiceCompression)
                put("keyboardLayout", p.keyboardLayout ?: JSONObject.NULL)
                put("glkvmPort", p.glkvmPort ?: JSONObject.NULL)
                put("glkvmPassword", p.glkvmPassword ?: JSONObject.NULL)
                put("glkvmTargetLayout", p.glkvmTargetLayout ?: JSONObject.NULL)
                put("glkvmSshForward", p.glkvmSshForward)
                put("glkvmSshProfileId", p.glkvmSshProfileId ?: JSONObject.NULL)
                put("sessionCommandOverride", p.sessionCommandOverride ?: JSONObject.NULL)
                put("safTreeUri", p.safTreeUri ?: JSONObject.NULL)
                put("addressFamily", p.addressFamily)
                put("bindAddress", p.bindAddress ?: JSONObject.NULL)
                put("usbForwardVidPid", p.usbForwardVidPid ?: JSONObject.NULL)
                put("autoReconnect", p.autoReconnect)
                put("reconnectMaxAttempts", p.reconnectMaxAttempts)
                put("reconnectOnNetworkChange", p.reconnectOnNetworkChange)
                put("tunnelOnly", p.tunnelOnly)
            })
        }
        json.put("connections", connections)

        // Connection groups
        val groups = JSONArray()
        connectionGroupDao.getAll().forEach { g ->
            groups.put(JSONObject().apply {
                put("id", g.id)
                put("label", g.label)
                put("colorTag", g.colorTag)
                put("sortOrder", g.sortOrder)
                put("collapsed", g.collapsed)
                put("identityId", g.identityId ?: JSONObject.NULL)
            })
        }
        json.put("groups", groups)

        // SSH identities (#360). Decrypted — the backup file has its own
        // AES-GCM layer. Absent from pre-#360 backups; the importer skips.
        val identities = JSONArray()
        sshIdentityRepository.getAllDecrypted().forEach { ident ->
            identities.put(JSONObject().apply {
                put("id", ident.id)
                put("name", ident.name)
                put("username", ident.username)
                put("password", ident.password ?: JSONObject.NULL)
                put("keyId", ident.keyId ?: JSONObject.NULL)
                put("createdAt", ident.createdAt)
            })
        }
        json.put("identities", identities)

        // step-ca certificate authority configs (#133).
        val stepCaConfigs = JSONArray()
        stepCaConfigRepository.getAll().forEach { ca ->
            stepCaConfigs.put(JSONObject().apply {
                put("id", ca.id)
                put("name", ca.name)
                put("caUrl", ca.caUrl)
                put("oidcIssuer", ca.oidcIssuer)
                put("oidcAuthUrl", ca.oidcAuthUrl)
                put("oidcTokenUrl", ca.oidcTokenUrl)
                put("oidcClientId", ca.oidcClientId)
                put("oidcClientSecret", ca.oidcClientSecret ?: JSONObject.NULL)
                put("provisioner", ca.provisioner)
                put("defaultPrincipals", ca.defaultPrincipals)
                put("rootCertPem", ca.rootCertPem)
                put("sshHostCaPublicKey", ca.sshHostCaPublicKey ?: JSONObject.NULL)
                put("createdAt", ca.createdAt)
            })
        }
        json.put("stepCaConfigs", stepCaConfigs)

        // SSH keys (software keys only — hardware Keystore keys stay bound to the secure chip)
        val keys = JSONArray()
        sshKeyRepository.getAllDecrypted().forEach { k ->
            val storedPassphrase = if (k.passphraseEncrypted != null) {
                runCatching { sshKeyRepository.getStoredPassphrase(k.id) }.getOrNull()
            } else {
                null
            }
            keys.put(JSONObject().apply {
                put("id", k.id)
                put("label", k.label)
                put("keyType", k.keyType)
                put("privateKeyBytes", Base64.encodeToString(k.privateKeyBytes, Base64.NO_WRAP))
                put("publicKeyOpenSsh", k.publicKeyOpenSsh)
                put("fingerprintSha256", k.fingerprintSha256)
                put("createdAt", k.createdAt)
                // Whether the key material itself is passphrase-protected —
                // distinct from on-disk encryption. Backups need to preserve
                // this so JSch knows to prompt for the passphrase on use.
                put("isEncrypted", k.isEncrypted)
                put("biometricProtected", k.biometricProtected)
                put(
                    "certificateBytes",
                    k.certificateBytes?.let { Base64.encodeToString(it, Base64.NO_WRAP) } ?: JSONObject.NULL,
                )
                put("caConfigId", k.caConfigId ?: JSONObject.NULL)
                put("certIssuedAt", k.certIssuedAt ?: JSONObject.NULL)
                put("enabledForAuth", k.enabledForAuth)
                put("storedPassphrase", storedPassphrase ?: JSONObject.NULL)
            })
        }
        json.put("keys", keys)

        // age X25519 file-encryption identities (decrypted secret — re-encrypted on import).
        val ageIdentities = JSONArray()
        ageIdentityRepository.getAllDecrypted().forEach { a ->
            ageIdentities.put(JSONObject().apply {
                put("id", a.id)
                put("label", a.label)
                put("recipient", a.recipient)
                put("secret", a.secret)
                put("createdAt", a.createdAt)
            })
        }
        json.put("ageIdentities", ageIdentities)

        // Known hosts
        val hosts = JSONArray()
        knownHostDao.getAll().forEach { h ->
            hosts.put(JSONObject().apply {
                put("hostname", h.hostname)
                put("port", h.port)
                put("keyType", h.keyType)
                put("publicKeyBase64", h.publicKeyBase64)
                put("fingerprint", h.fingerprint)
                put("firstSeen", h.firstSeen)
            })
        }
        json.put("knownHosts", hosts)

        // Known TLS leaf certificates (TOFU pins for VNC VeNCrypt / RDP / GLKVM)
        val knownTlsCerts = JSONArray()
        knownTlsCertDao.getAll().forEach { cert ->
            knownTlsCerts.put(JSONObject().apply {
                put("hostname", cert.hostname)
                put("port", cert.port)
                put("sha256", cert.sha256)
                put("firstSeen", cert.firstSeen)
            })
        }
        json.put("knownTlsCerts", knownTlsCerts)

        // Port forward rules
        val forwards = JSONArray()
        portForwardRuleDao.getAll().forEach { r ->
            forwards.put(JSONObject().apply {
                put("id", r.id)
                put("profileId", r.profileId)
                put("type", r.type.name)
                put("bindAddress", r.bindAddress)
                put("bindPort", r.bindPort)
                put("targetHost", r.targetHost)
                put("targetPort", r.targetPort)
                put("enabled", r.enabled)
            })
        }
        json.put("portForwards", forwards)

        // Workspaces and their ordered launch items
        val workspaces = JSONArray()
        workspaceRepository.getAllWithItems().forEach { ws ->
            val itemsJson = JSONArray()
            ws.items.forEach { item ->
                itemsJson.put(JSONObject().apply {
                    put("id", item.id)
                    put("workspaceId", item.workspaceId)
                    put("kind", item.kind.name)
                    put("connectionProfileId", item.connectionProfileId ?: JSONObject.NULL)
                    put("path", item.path ?: JSONObject.NULL)
                    put("sessionName", item.sessionName ?: JSONObject.NULL)
                    put("sortOrder", item.sortOrder)
                })
            }
            workspaces.put(JSONObject().apply {
                put("id", ws.profile.id)
                put("name", ws.profile.name)
                put("sortOrder", ws.profile.sortOrder)
                put("createdAt", ws.profile.createdAt)
                put("updatedAt", ws.profile.updatedAt)
                put("items", itemsJson)
            })
        }
        json.put("workspaces", workspaces)

        // Saved rclone folder-sync profiles (#159)
        val syncProfiles = JSONArray()
        syncProfileRepository.getAll().forEach { s ->
            syncProfiles.put(JSONObject().apply {
                put("id", s.id)
                put("name", s.name)
                put("srcFs", s.srcFs)
                put("dstFs", s.dstFs)
                put("mode", s.mode)
                put("includePatterns", s.includePatterns)
                put("excludePatterns", s.excludePatterns)
                put("minSize", s.minSize ?: JSONObject.NULL)
                put("maxSize", s.maxSize ?: JSONObject.NULL)
                put("bandwidthLimit", s.bandwidthLimit ?: JSONObject.NULL)
                put("createdAt", s.createdAt)
                put("lastRunAt", s.lastRunAt ?: JSONObject.NULL)
            })
        }
        json.put("syncProfiles", syncProfiles)

        // Settings (DataStore preferences)
        val settings = JSONObject()
        val prefs = dataStore.data.first()
        prefs.asMap().forEach { (key, value) ->
            if (key.name in DEVICE_BOUND_PREF_KEYS || key.name in REMOVED_PREF_KEYS) return@forEach
            when (value) {
                is String -> settings.put(key.name, value)
                is Int -> settings.put(key.name, value)
                is Boolean -> settings.put(key.name, value)
                is Long -> settings.put(key.name, value)
                is Float -> settings.put(key.name, value.toDouble())
                is Double -> settings.put(key.name, value)
                is Set<*> -> {
                    val arr = JSONArray()
                    value.filterIsInstance<String>().forEach { arr.put(it) }
                    settings.put(key.name, arr)
                }
            }
        }
        json.put("settings", settings)

        return encrypt(json.toString().toByteArray(Charsets.UTF_8), password)
    }

    suspend fun import(data: ByteArray, password: String): BackupResult {
        val plaintext = decrypt(data, password)
        val json = JSONObject(String(plaintext, Charsets.UTF_8))
        val version = json.optInt("version", 1)
        if (version > BACKUP_VERSION) {
            return BackupResult(0, listOf("Backup version $version is newer than supported ($BACKUP_VERSION)"))
        }

        var count = 0
        val errors = mutableListOf<String>()

        // SSH identities (#360; import before groups/connections, which
        // reference identityId). Absent from pre-#360 backups — skipped.
        val identities = json.optJSONArray("identities")
        if (identities != null) {
            for (i in 0 until identities.length()) {
                try {
                    val ident = identities.getJSONObject(i)
                    sshIdentityRepository.save(
                        SshIdentity(
                            id = ident.getString("id"),
                            name = ident.getString("name"),
                            username = ident.getString("username"),
                            password = ident.optStringOrNull("password"),
                            keyId = ident.optStringOrNull("keyId"),
                            createdAt = ident.optLong("createdAt", System.currentTimeMillis()),
                        ),
                    )
                    count++
                } catch (e: Exception) {
                    errors.add("Identity ${i}: ${e.message}")
                }
            }
        }

        // Connection groups (import before connections since connections reference groupId)
        val groups = json.optJSONArray("groups")
        if (groups != null) {
            for (i in 0 until groups.length()) {
                try {
                    val g = groups.getJSONObject(i)
                    connectionGroupDao.upsert(
                        ConnectionGroup(
                            id = g.getString("id"),
                            label = g.getString("label"),
                            colorTag = g.optInt("colorTag", 0),
                            sortOrder = g.optInt("sortOrder", 0),
                            collapsed = g.optBoolean("collapsed", false),
                            identityId = g.optStringOrNull("identityId"),
                        ),
                    )
                    count++
                } catch (e: Exception) {
                    errors.add("Group ${i}: ${e.message}")
                }
            }
        }

        // step-ca configs (import before SSH keys, which reference caConfigId)
        val stepCaConfigs = json.optJSONArray("stepCaConfigs")
        if (stepCaConfigs != null) {
            for (i in 0 until stepCaConfigs.length()) {
                try {
                    val ca = stepCaConfigs.getJSONObject(i)
                    stepCaConfigRepository.save(
                        StepCaConfig(
                            id = ca.getString("id"),
                            name = ca.getString("name"),
                            caUrl = ca.getString("caUrl"),
                            oidcIssuer = ca.getString("oidcIssuer"),
                            oidcAuthUrl = ca.getString("oidcAuthUrl"),
                            oidcTokenUrl = ca.getString("oidcTokenUrl"),
                            oidcClientId = ca.getString("oidcClientId"),
                            oidcClientSecret = ca.optStringOrNull("oidcClientSecret"),
                            provisioner = ca.getString("provisioner"),
                            defaultPrincipals = ca.optString("defaultPrincipals", ""),
                            rootCertPem = ca.getString("rootCertPem"),
                            sshHostCaPublicKey = ca.optStringOrNull("sshHostCaPublicKey"),
                            createdAt = ca.optLong("createdAt", System.currentTimeMillis()),
                        ),
                    )
                    count++
                } catch (e: Exception) {
                    errors.add("StepCaConfig ${i}: ${e.message}")
                }
            }
        }

        // SSH keys (import first since connections reference keyId)
        val keys = json.optJSONArray("keys")
        if (keys != null) {
            for (i in 0 until keys.length()) {
                try {
                    val k = keys.getJSONObject(i)
                    val keyId = k.getString("id")
                    sshKeyRepository.save(
                        SshKey(
                            id = keyId,
                            label = k.getString("label"),
                            keyType = k.getString("keyType"),
                            privateKeyBytes = Base64.decode(k.getString("privateKeyBytes"), Base64.NO_WRAP),
                            publicKeyOpenSsh = k.getString("publicKeyOpenSsh"),
                            fingerprintSha256 = k.getString("fingerprintSha256"),
                            createdAt = k.getLong("createdAt"),
                            isEncrypted = k.optBoolean("isEncrypted", false),
                            biometricProtected = k.optBoolean("biometricProtected", false),
                            certificateBytes = k.optStringOrNull("certificateBytes")
                                ?.let { Base64.decode(it, Base64.NO_WRAP) },
                            caConfigId = k.optStringOrNull("caConfigId"),
                            certIssuedAt = k.optLongOrNull("certIssuedAt"),
                            enabledForAuth = k.optBoolean("enabledForAuth", true),
                        ),
                    )
                    k.optStringOrNull("storedPassphrase")?.let { passphrase ->
                        sshKeyRepository.setStoredPassphrase(keyId, passphrase)
                    }
                    count++
                } catch (e: Exception) {
                    errors.add("Key ${i}: ${e.message}")
                }
            }
        }

        // age X25519 file-encryption identities
        val ageIdentities = json.optJSONArray("ageIdentities")
        if (ageIdentities != null) {
            for (i in 0 until ageIdentities.length()) {
                try {
                    val a = ageIdentities.getJSONObject(i)
                    ageIdentityRepository.savePlaintext(
                        AgeIdentityEntity(
                            id = a.getString("id"),
                            label = a.getString("label"),
                            recipient = a.getString("recipient"),
                            secret = a.getString("secret"),
                            createdAt = a.optLong("createdAt", System.currentTimeMillis()),
                        ),
                    )
                    count++
                } catch (e: Exception) {
                    errors.add("AgeIdentity ${i}: ${e.message}")
                }
            }
        }

        // Connections
        val connections = json.optJSONArray("connections")
        // Profiles of removed features are left out, and references to them
        // are cleared so no row points at a profile that does not exist.
        val skippedIds = buildSet {
            for (i in 0 until (connections?.length() ?: 0)) {
                val c = connections?.optJSONObject(i) ?: continue
                if (c.optString("connectionType") in REMOVED_CONNECTION_TYPES ||
                    c.optStringOrNull("usbDriveSerial") != null
                ) {
                    add(c.optString("id"))
                }
            }
        }
        var skippedProfiles = 0
        var vpnProfiles = 0
        fun JSONObject.optProfileRef(key: String) = optStringOrNull(key)?.takeUnless { it in skippedIds }
        if (connections != null) {
            for (i in 0 until connections.length()) {
                try {
                    val c = connections.getJSONObject(i)
                    if (c.optString("id") in skippedIds) {
                        skippedProfiles++
                        continue
                    }
                    connectionRepository.save(
                        ConnectionProfile(
                            id = c.getString("id"),
                            label = c.getString("label"),
                            host = c.getString("host"),
                            port = c.getInt("port"),
                            username = c.getString("username"),
                            sshPassword = c.optStringOrNull("sshPassword"),
                            authType = ConnectionProfile.AuthType.valueOf(
                                c.optString("authType", "PASSWORD"),
                            ),
                            keyId = c.optStringOrNull("keyId"),
                            colorTag = c.optInt("colorTag", 0),
                            lastConnected = c.optLongOrNull("lastConnected"),
                            sortOrder = c.optInt("sortOrder", 0),
                            connectionType = c.optString("connectionType", "SSH"),
                            safTreeUri = c.optStringOrNull("safTreeUri"),
                            destinationHash = c.optStringOrNull("destinationHash"),
                            reticulumHost = c.optString("reticulumHost", "127.0.0.1"),
                            reticulumPort = c.optInt("reticulumPort", 37428),
                            jumpProfileId = c.optProfileRef("jumpProfileId"),
                            sshOptions = c.optStringOrNull("sshOptions"),
                            moshServerCommand = c.optStringOrNull("moshServerCommand"),
                            vncPort = c.optIntOrNull("vncPort"),
                            vncUsername = c.optStringOrNull("vncUsername"),
                            vncPassword = c.optStringOrNull("vncPassword"),
                            vncSshForward = c.optBoolean("vncSshForward", true),
                            vncSshProfileId = c.optProfileRef("vncSshProfileId"),
                            vncColorDepth = c.optString("vncColorDepth", "BPP_24_TRUE"),
                            sessionManager = c.optStringOrNull("sessionManager"),
                            useMosh = c.optBoolean("useMosh", false),
                            useEternalTerminal = c.optBoolean("useEternalTerminal", false),
                            etPort = c.optInt("etPort", 2022),
                            rdpPort = c.optInt("rdpPort", 3389),
                            rdpUsername = c.optStringOrNull("rdpUsername"),
                            rdpDomain = c.optStringOrNull("rdpDomain"),
                            rdpPassword = c.optStringOrNull("rdpPassword"),
                            rdpSshForward = c.optBoolean("rdpSshForward", false),
                            rdpSshProfileId = c.optProfileRef("rdpSshProfileId"),
                            rdpUseNla = c.optBoolean("rdpUseNla", true),
                            rdpUseKerberos = c.optBoolean("rdpUseKerberos", false),
                            rdpKdcUrl = c.optStringOrNull("rdpKdcUrl"),
                            rdpColorDepth = c.optInt("rdpColorDepth", 32),
                            rdpClipboard = c.optBoolean("rdpClipboard", false),
                            rdpAudioMode = ConnectionProfile.RdpAudioMode.fromRaw(
                                c.optStringOrNull("rdpAudioMode"),
                            ).name,
                            rdpSharedFolderUri = c.optStringOrNull("rdpSharedFolderUri"),
                            rdpLocation = c.optBoolean("rdpLocation", false),
                            rdpMicrophone = c.optBoolean("rdpMicrophone", false),
                            smbPort = c.optInt("smbPort", 445),
                            smbShare = c.optStringOrNull("smbShare"),
                            smbDomain = c.optStringOrNull("smbDomain"),
                            smbPassword = c.optStringOrNull("smbPassword"),
                            smbSshForward = c.optBoolean("smbSshForward", false),
                            smbSshProfileId = c.optProfileRef("smbSshProfileId"),
                            proxyType = c.optStringOrNull("proxyType"),
                            proxyHost = c.optStringOrNull("proxyHost"),
                            proxyPort = c.optInt("proxyPort", 1080),
                            proxyUser = c.optStringOrNull("proxyUser"),
                            proxyPassword = c.optStringOrNull("proxyPassword"),
                            groupId = c.optStringOrNull("groupId"),
                            // v2 additions. v1 backups don't carry these keys,
                            // so opt* falls back to the ConnectionProfile defaults
                            // — safe because v1 was written when these fields
                            // either didn't exist or were always at default.
                            lastSessionName = c.optStringOrNull("lastSessionName"),
                            disableAltScreen = c.optBoolean("disableAltScreen", false),
                            rcloneRemoteName = c.optStringOrNull("rcloneRemoteName"),
                            rcloneProvider = c.optStringOrNull("rcloneProvider"),
                            useAndroidShell = c.optBoolean("useAndroidShell", false),
                            localShellMode = c.optStringOrNull("localShellMode")
                                ?.let { if (it == "PROOT") "ANDROID_SHELL" else it }
                                ?.takeIf { raw -> ConnectionProfile.LocalShellMode.entries.any { it.name == raw } },
                            localShellRoot = c.optBoolean("localShellRoot", false),
                            localWorkingDir = c.optStringOrNull("localWorkingDir")?.trim()?.ifEmpty { null },
                            localColorPrompt = c.optBoolean("localColorPrompt", false),
                            localCustomPs1 = c.optStringOrNull("localCustomPs1")?.ifEmpty { null },
                            localShellCommand = c.optStringOrNull("localShellCommand")?.trim()?.ifEmpty { null },
                            forwardAgent = c.optBoolean("forwardAgent", false),
                            addressFamily = c.optString("addressFamily", "AUTO"),
                            bindAddress = c.optStringOrNull("bindAddress"),
                            reticulumNetworkName = c.optStringOrNull("reticulumNetworkName"),
                            reticulumPassphrase = c.optStringOrNull("reticulumPassphrase"),
                            postLoginCommand = c.optStringOrNull("postLoginCommand"),
                            postLoginBeforeSessionManager = c.optBoolean("postLoginBeforeSessionManager", true),
                            remoteCommand = c.optStringOrNull("remoteCommand"),
                            requestPty = c.optBoolean("requestPty", true),
                            usbForwardVidPid = c.optStringOrNull("usbForwardVidPid"),
                            fileTransport = c.optString("fileTransport", "AUTO"),
                            terminalColorScheme = c.optStringOrNull("terminalColorScheme"),
                            terminalBackgroundOpacity =
                                if (c.has("terminalBackgroundOpacity") && !c.isNull("terminalBackgroundOpacity")) {
                                    c.optDouble("terminalBackgroundOpacity").toFloat()
                                } else {
                                    null
                                },
                            autoReconnect = c.optBoolean("autoReconnect", true),
                            reconnectMaxAttempts = c.optInt("reconnectMaxAttempts", 5),
                            reconnectOnNetworkChange = c.optBoolean("reconnectOnNetworkChange", true),
                            tunnelOnly = c.optBoolean("tunnelOnly", false),
                            portKnockSequence = c.optStringOrNull("portKnockSequence"),
                            portKnockDelayMs = c.optInt("portKnockDelayMs", 100),
                            spaKey = c.optStringOrNull("spaKey"),
                            spaKeyBase64 = c.optBoolean("spaKeyBase64", false),
                            spaHmacKey = c.optStringOrNull("spaHmacKey"),
                            spaHmacKeyBase64 = c.optBoolean("spaHmacKeyBase64", false),
                            spaAccessSpec = c.optStringOrNull("spaAccessSpec"),
                            spaAllowMode = c.optString("spaAllowMode", "SOURCE"),
                            spaExplicitIp = c.optStringOrNull("spaExplicitIp"),
                            spaPort = c.optInt("spaPort", 62201),
                            identityId = c.optStringOrNull("identityId"),
                            authMethods = c.optString("authMethods", ""),
                            ignoreSavedKeys = c.optBoolean("ignoreSavedKeys", false),
                            spicePort = c.optIntOrNull("spicePort"),
                            spicePassword = c.optStringOrNull("spicePassword"),
                            spiceSshForward = c.optBoolean("spiceSshForward", false),
                            spiceSshProfileId = c.optProfileRef("spiceSshProfileId"),
                            spiceCompression = c.optString("spiceCompression", "AUTO").ifBlank { "AUTO" },
                            keyboardLayout = c.optStringOrNull("keyboardLayout"),
                            glkvmPort = c.optIntOrNull("glkvmPort"),
                            glkvmPassword = c.optStringOrNull("glkvmPassword"),
                            glkvmTargetLayout = c.optStringOrNull("glkvmTargetLayout"),
                            glkvmSshForward = c.optBoolean("glkvmSshForward", false),
                            glkvmSshProfileId = c.optProfileRef("glkvmSshProfileId"),
                            sessionCommandOverride = c.optStringOrNull("sessionCommandOverride"),
                        ),
                    )
                    count++
                    if (c.optStringOrNull("tunnelConfigId") != null) vpnProfiles++
                } catch (e: Exception) {
                    errors.add("Connection ${i}: ${e.message}")
                }
            }
        }

        // Known hosts
        val hosts = json.optJSONArray("knownHosts")
        if (hosts != null) {
            for (i in 0 until hosts.length()) {
                try {
                    val h = hosts.getJSONObject(i)
                    knownHostDao.upsert(
                        KnownHost(
                            hostname = h.getString("hostname"),
                            port = h.getInt("port"),
                            keyType = h.getString("keyType"),
                            publicKeyBase64 = h.getString("publicKeyBase64"),
                            fingerprint = h.getString("fingerprint"),
                            firstSeen = h.getLong("firstSeen"),
                        ),
                    )
                    count++
                } catch (e: Exception) {
                    errors.add("KnownHost ${i}: ${e.message}")
                }
            }
        }

        // Known TLS leaf certificates
        val knownTlsCerts = json.optJSONArray("knownTlsCerts")
        if (knownTlsCerts != null) {
            for (i in 0 until knownTlsCerts.length()) {
                try {
                    val cert = knownTlsCerts.getJSONObject(i)
                    val hostname = cert.getString("hostname")
                    val port = cert.getInt("port")
                    knownTlsCertDao.deleteByHostPort(hostname, port)
                    knownTlsCertDao.upsert(
                        KnownTlsCert(
                            hostname = hostname,
                            port = port,
                            sha256 = cert.getString("sha256"),
                            firstSeen = cert.optLong("firstSeen", System.currentTimeMillis()),
                        ),
                    )
                    count++
                } catch (e: Exception) {
                    errors.add("KnownTlsCert ${i}: ${e.message}")
                }
            }
        }

        // Port forward rules (after connections because of FK to connection_profiles)
        val forwards = json.optJSONArray("portForwards")
        if (forwards != null) {
            for (i in 0 until forwards.length()) {
                try {
                    val r = forwards.getJSONObject(i)
                    if (r.optString("profileId") in skippedIds) continue
                    portForwardRuleDao.upsert(
                        PortForwardRule(
                            id = r.getString("id"),
                            profileId = r.getString("profileId"),
                            type = PortForwardRule.Type.valueOf(r.getString("type")),
                            bindAddress = r.getString("bindAddress"),
                            bindPort = r.getInt("bindPort"),
                            targetHost = r.getString("targetHost"),
                            targetPort = r.getInt("targetPort"),
                            enabled = r.getBoolean("enabled"),
                        ),
                    )
                    count++
                } catch (e: Exception) {
                    errors.add("PortForward ${i}: ${e.message}")
                }
            }
        }

        // Workspaces and items (after connections because WorkspaceItem.connectionProfileId FKs connection_profiles)
        val workspaces = json.optJSONArray("workspaces")
        if (workspaces != null) {
            for (i in 0 until workspaces.length()) {
                try {
                    val ws = workspaces.getJSONObject(i)
                    val wsId = ws.getString("id")
                    val profile = WorkspaceProfile(
                        id = wsId,
                        name = ws.getString("name"),
                        sortOrder = ws.optInt("sortOrder", 0),
                        createdAt = ws.optLong("createdAt", System.currentTimeMillis()),
                        updatedAt = ws.optLong("updatedAt", System.currentTimeMillis()),
                    )
                    val itemsJson = ws.optJSONArray("items")
                    val items = buildList {
                        if (itemsJson != null) {
                            for (j in 0 until itemsJson.length()) {
                                val item = itemsJson.getJSONObject(j)
                                // Items of the removed local Wayland desktop.
                                if (item.optString("kind") == "WAYLAND") continue
                                add(
                                    WorkspaceItem(
                                        id = item.getString("id"),
                                        workspaceId = item.optString("workspaceId", wsId),
                                        kind = WorkspaceItem.Kind.valueOf(item.getString("kind")),
                                        connectionProfileId = item.optProfileRef("connectionProfileId"),
                                        path = item.optStringOrNull("path"),
                                        sessionName = item.optStringOrNull("sessionName"),
                                        sortOrder = item.optInt("sortOrder", j),
                                    ),
                                )
                            }
                        }
                    }
                    workspaceRepository.restoreFromBackup(profile, items)
                    count++
                } catch (e: Exception) {
                    errors.add("Workspace ${i}: ${e.message}")
                }
            }
        }

        // Saved rclone sync profiles (#159)
        val syncProfiles = json.optJSONArray("syncProfiles")
        if (syncProfiles != null) {
            for (i in 0 until syncProfiles.length()) {
                try {
                    val s = syncProfiles.getJSONObject(i)
                    syncProfileRepository.save(
                        SyncProfile(
                            id = s.getString("id"),
                            name = s.getString("name"),
                            srcFs = s.getString("srcFs"),
                            dstFs = s.getString("dstFs"),
                            mode = s.getString("mode"),
                            includePatterns = s.optString("includePatterns", ""),
                            excludePatterns = s.optString("excludePatterns", ""),
                            minSize = s.optStringOrNull("minSize"),
                            maxSize = s.optStringOrNull("maxSize"),
                            bandwidthLimit = s.optStringOrNull("bandwidthLimit"),
                            createdAt = s.optLong("createdAt", System.currentTimeMillis()),
                            lastRunAt = s.optLongOrNull("lastRunAt"),
                        ),
                    )
                    count++
                } catch (e: Exception) {
                    errors.add("SyncProfile ${i}: ${e.message}")
                }
            }
        }

        // Settings
        val importedCreatedAt = json.optLong("created", 0L).takeIf { it > 0L }
        val settings = json.optJSONObject("settings")
        if (settings != null || importedCreatedAt != null) {
            dataStore.updateData { prefs ->
                val mutable = prefs.toMutablePreferences()
                if (importedCreatedAt != null) {
                    mutable[androidx.datastore.preferences.core.longPreferencesKey(
                        LAST_IMPORTED_BACKUP_CREATED_AT_KEY,
                    )] = importedCreatedAt
                }
                settings?.keys()?.forEach { key ->
                    if (key in DEVICE_BOUND_PREF_KEYS || key in REMOVED_PREF_KEYS) return@forEach
                    val value = settings.get(key)
                    when {
                        // Whole-valued floats (1.0f, 2.0f) serialize via Android's
                        // JSONObject as integer tokens (`1`, `2`) and parse back as
                        // java.lang.Integer (#323, #779). Route known float and long
                        // preference keys by name first so they are never stored as Int.
                        key in sh.haven.core.data.preferences.UserPreferencesRepository.FLOAT_PREF_KEYS &&
                            value is Number ->
                            mutable[androidx.datastore.preferences.core.floatPreferencesKey(key)] =
                                value.toFloat()
                        key in sh.haven.core.data.preferences.UserPreferencesRepository.LONG_PREF_KEYS &&
                            value is Number ->
                            mutable[androidx.datastore.preferences.core.longPreferencesKey(key)] =
                                value.toLong()
                        value is JSONArray -> {
                            val set = buildSet {
                                for (idx in 0 until value.length()) {
                                    if (!value.isNull(idx)) add(value.getString(idx))
                                }
                            }
                            mutable[androidx.datastore.preferences.core.stringSetPreferencesKey(key)] = set
                        }
                        value is String ->
                            mutable[androidx.datastore.preferences.core.stringPreferencesKey(key)] = value
                        value is Boolean ->
                            mutable[androidx.datastore.preferences.core.booleanPreferencesKey(key)] = value
                        value is Int ->
                            mutable[androidx.datastore.preferences.core.intPreferencesKey(key)] = value
                        value is Long ->
                            mutable[androidx.datastore.preferences.core.longPreferencesKey(key)] = value
                        // DataStore has no Double type: every JSON double here was
                        // exported from a Float pref (export does Float.toDouble()),
                        // so it MUST go back under a floatPreferencesKey.
                        value is Double ->
                            mutable[androidx.datastore.preferences.core.floatPreferencesKey(key)] =
                                value.toFloat()
                        value is Float ->
                            mutable[androidx.datastore.preferences.core.floatPreferencesKey(key)] = value
                    }
                    count++
                }
                mutable
            }
        }

        return BackupResult(count, errors, skippedProfiles, vpnProfiles)
    }

    /**
     * Decrypts [data] and returns its `created` epoch-millis header, or null if
     * [data] cannot be decrypted with [password] or carries no timestamp.
     */
    fun readCreatedTimestamp(data: ByteArray, password: String): Long? = runCatching {
        val plaintext = decrypt(data, password)
        val json = JSONObject(String(plaintext, Charsets.UTF_8))
        json.optLong("created", 0L).takeIf { it > 0L }
    }.getOrNull()

    /** Epoch-millis `created` timestamp of the most recently imported local backup file, if any. */
    suspend fun getLastImportedBackupCreatedAt(): Long? =
        dataStore.data.first()[androidx.datastore.preferences.core.longPreferencesKey(LAST_IMPORTED_BACKUP_CREATED_AT_KEY)]

    /** Clears the post-import auto-push clobber floor after a remote pull or confirmed push. */
    suspend fun clearLastImportedBackupCreatedAt() {
        dataStore.updateData { prefs ->
            prefs.toMutablePreferences().apply {
                remove(androidx.datastore.preferences.core.longPreferencesKey(LAST_IMPORTED_BACKUP_CREATED_AT_KEY))
            }
        }
    }

    private fun encrypt(plaintext: ByteArray, password: String): ByteArray {
        val salt = ByteArray(SALT_LENGTH).also { SecureRandom().nextBytes(it) }
        val key = deriveKey(password, salt, PBKDF2_ITERATIONS)
        val iv = ByteArray(IV_LENGTH).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_LENGTH_BITS, iv))
        val ciphertext = cipher.doFinal(plaintext)
        // Format: MAGIC + salt + iv + ciphertext. The magic doubles as the KDF
        // version: MAGIC_V2 files use 600k PBKDF2 iterations, legacy MAGIC files
        // use 100k. Both magics are the same length, so offsets are unchanged.
        return MAGIC_V2.toByteArray(Charsets.US_ASCII) + salt + iv + ciphertext
    }

    private fun decrypt(data: ByteArray, password: String): ByteArray {
        val magic = String(data, 0, MAGIC_V2.length, Charsets.US_ASCII)
        val iterations = when (magic) {
            MAGIC_V2 -> PBKDF2_ITERATIONS
            MAGIC_LEGACY -> PBKDF2_ITERATIONS_LEGACY
            else -> throw IllegalArgumentException("Not a Haven backup file")
        }
        var offset = magic.length
        val salt = data.copyOfRange(offset, offset + SALT_LENGTH)
        offset += SALT_LENGTH
        val iv = data.copyOfRange(offset, offset + IV_LENGTH)
        offset += IV_LENGTH
        val ciphertext = data.copyOfRange(offset, data.size)
        val key = deriveKey(password, salt, iterations)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_LENGTH_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    private fun deriveKey(password: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        val secret = factory.generateSecret(spec)
        return SecretKeySpec(secret.encoded, "AES")
    }

    companion object {
        // v2 (2026-04-21): added the tunnels section (since removed) and the
        // 13 ConnectionProfile fields the v1 schema silently dropped. Files
        // keep the original HAVEN_BACKUP_V1 magic header because the envelope
        // format (AES-GCM wrapper) is unchanged — the version bump only
        // affects the inner JSON payload schema. v1 files still restore
        // cleanly (the new keys default to ConnectionProfile defaults).
        private const val BACKUP_VERSION = 2
        // KDF envelope version, encoded in the magic header. MAGIC_LEGACY files
        // used 100k PBKDF2 iterations; MAGIC_V2 files use 600k (OWASP 2023) —
        // the backup holds decrypted passwords and SSH keys. Old files still
        // import (decrypt reads the magic to pick the iteration count).
        private const val MAGIC_LEGACY = "HAVEN_BACKUP_V1"
        private const val MAGIC_V2 = "HAVEN_BACKUP_V2"
        private const val SALT_LENGTH = 16
        private const val IV_LENGTH = 12
        private const val TAG_LENGTH_BITS = 128
        private const val PBKDF2_ITERATIONS = 600_000
        private const val PBKDF2_ITERATIONS_LEGACY = 100_000

        /**
         * Preferences wrapped with the local Android Keystore master key rather
         * than stored as portable values. Exporting raw `ENC:...` ciphertext
         * onto another device produces permanently unreadable preferences and
         * overwrites any working auto-sync passphrase already configured there.
         */
        internal const val LAST_IMPORTED_BACKUP_CREATED_AT_KEY = "last_imported_backup_created_at"

        internal val DEVICE_BOUND_PREF_KEYS: Set<String> = setOf(
            "backup_sync_passphrase",
            "tasker_plugin_secret",
            LAST_IMPORTED_BACKUP_CREATED_AT_KEY,
            // Left behind by the removed AI chat; still Keystore-wrapped.
            "chat_mcp_servers",
        )

        /**
         * Authoritative partition of [sh.haven.core.data.db.HavenDatabase] entities
         * backed up by [export] / [import]. Locked against `@Database(entities = ...)`
         * by `BackupServiceTest` so a newly added Room table cannot be omitted silently.
         */
        internal val BACKED_UP_ENTITIES: Set<Class<*>> = setOf(
            ConnectionProfile::class.java,
            ConnectionGroup::class.java,
            KnownHost::class.java,
            KnownTlsCert::class.java,
            SshKey::class.java,
            PortForwardRule::class.java,
            WorkspaceProfile::class.java,
            WorkspaceItem::class.java,
            StepCaConfig::class.java,
            SyncProfile::class.java,
            AgeIdentityEntity::class.java,
            SshIdentity::class.java,
        )

        /**
         * Profile types of removed features; [import] leaves such profiles out,
         * as it does USB drive VM profiles.
         */
        private val REMOVED_CONNECTION_TYPES = setOf("OPENAI", "TLS", "GUEST", "EMAIL")

        /** Settings of removed features; neither exported nor imported. */
        private val REMOVED_PREF_KEYS: Set<String> = setOf(
            "mail_font_scale", "proot_idle_timeout_minutes", "app_window_defs",
            "app_window_default_resolution", "app_window_default_scale",
            "custom_desktop_command", "primary_desktop_backend", "last_uml_kind",
            "last_proot_de", "mail_automation_enabled", "mail_delete_to_bin",
            "usb_guest_exposure_enabled", "gps_guest_exposure_enabled",
            "notify_guest_exposure_enabled", "tailscale_discovery_enabled",
            "wayland_shell_command", "show_linux_vm_card", "show_desktops_card",
            "gpu_use_venus", "audio_bridge_enabled", "mcp_agent_endpoint_enabled",
            "last_viewed_agent_audit_timestamp", "require_agent_consent_for_writes",
            "agent_allow_file_read", "agent_allow_queue_self_message", "mcp_allowed_clients",
            "mcp_client_token_hashes", "mcp_bypass_consent_clients",
            "mcp_tunnel_endpoint_profile_id", "mcp_adb_exposed_port", "mcp_wireguard_enabled",
            "mcp_lan_bind_enabled", "mcp_https_enabled", "mcp_https_cert_generation",
            "trust_loopback_mcp_clients", "mcp_wireguard_tunnel_config_id",
            "mcp_allow_new_pairings", "mcp_tunnel_allowed_peers", "mcp_tunnel_tls_mode",
        )

        /**
         * Room tables intentionally excluded from portable backups:
         * runtime logs and transfer queues ([ConnectionLog], [PasteQueueEntry]).
         */
        internal val TRANSIENT_OR_DEVICE_SCOPED_ENTITIES: Set<Class<*>> = setOf(
            ConnectionLog::class.java,
            PasteQueueEntry::class.java,
        )
    }
}

private fun JSONObject.optStringOrNull(key: String): String? {
    return if (isNull(key)) null else optString(key)
}

private fun JSONObject.optLongOrNull(key: String): Long? {
    return if (isNull(key)) null else optLong(key)
}

private fun JSONObject.optIntOrNull(key: String): Int? {
    return if (isNull(key)) null else optInt(key)
}
