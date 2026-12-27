package sh.haven.core.ssh

import kotlinx.coroutines.runBlocking
import org.apache.sshd.server.SshServer
import org.apache.sshd.server.auth.keyboard.InteractiveChallenge
import org.apache.sshd.server.auth.keyboard.KeyboardInteractiveAuthenticator
import org.apache.sshd.server.auth.keyboard.UserAuthKeyboardInteractiveFactory
import org.apache.sshd.server.keyprovider.SimpleGeneratorHostKeyProvider
import org.apache.sshd.server.session.ServerSession
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.file.Files

/**
 * End-to-end (in-process) verification of one-time-code logins: a real Apache
 * MINA sshd issues a keyboard-interactive "Verification code:" challenge, it
 * must reach the [KeyboardInteractivePrompter], and the typed answer must go to
 * the server — alone, after a password, after a key and on reconnect.
 *
 * MINA sshd runs on the host JVM only — same constraint as
 * [SshClientTofuTest] — so this lives in `src/test`.
 */
class SshClientTotpAuthTest {

    private lateinit var server: SshServer
    private var serverPort: Int = 0
    private val expectedCode = "424242"

    @Before
    fun startServer() {
        server = buildServer()
        server.start()
        serverPort = server.port
    }

    @After
    fun stopServer() {
        if (::server.isInitialized) server.stop(true)
    }

    @Test
    fun codeAlone_reachesPrompterAndTypedCodeIsSent() {
        val seenPrompts = mutableListOf<String>()
        connectOnce(serverPort, ConnectionConfig.AuthMethod.Password(""), seenPrompts)
        assertEquals(listOf("Verification code: "), seenPrompts)
    }

    @Test
    fun reconnect_asksForTheCodeAgain() {
        val seenPrompts = mutableListOf<String>()
        val client = SshClient()
        connectOnce(serverPort, ConnectionConfig.AuthMethod.Password(""), seenPrompts, client)
        connectOnce(serverPort, ConnectionConfig.AuthMethod.Password(""), seenPrompts, client)
        assertEquals(listOf("Verification code: ", "Verification code: "), seenPrompts)
    }

    @Test
    fun passwordThenCode_savedPasswordIsNotSentToTheCodePrompt() = withChainServer("password,keyboard-interactive") { port ->
        val seenPrompts = mutableListOf<String>()
        connectOnce(port, ConnectionConfig.AuthMethod.Password("s3cr3t!"), seenPrompts)
        assertEquals(listOf("One-time password: "), seenPrompts)
    }

    @Test
    fun keyThenCode_asksForTheCode() = withChainServer("publickey,keyboard-interactive") { port ->
        val seenPrompts = mutableListOf<String>()
        connectOnce(port, testEd25519AuthMethod(), seenPrompts)
        assertEquals(listOf("One-time password: "), seenPrompts)
    }

    @Test
    fun keyCodeAndBlankPassword_promptsForBoth() = withChainServer("publickey,keyboard-interactive,password") { port ->
        val seenPrompts = mutableListOf<String>()
        connectOnce(
            port,
            ConnectionConfig.AuthMethod.Multi(
                listOf(testEd25519AuthMethod(), ConnectionConfig.AuthMethod.Password("")),
            ),
            seenPrompts,
        )
        assertEquals(listOf("One-time password: ", "Password: "), seenPrompts)
    }

    @Test
    fun keyCodeAndSavedPassword_promptsForTheCodeOnly() = withChainServer("publickey,keyboard-interactive,password") { port ->
        val seenPrompts = mutableListOf<String>()
        connectOnce(
            port,
            ConnectionConfig.AuthMethod.Multi(
                listOf(testEd25519AuthMethod(), ConnectionConfig.AuthMethod.Password("s3cr3t!")),
            ),
            seenPrompts,
        )
        assertEquals(listOf("One-time password: "), seenPrompts)
    }

    /** Connects, typing the code or password the prompt asks for, then disconnects. */
    private fun connectOnce(
        port: Int,
        authMethod: ConnectionConfig.AuthMethod,
        seenPrompts: MutableList<String>,
        client: SshClient = SshClient(),
    ) {
        try {
            val hostKey = runBlocking {
                client.connect(
                    config = ConnectionConfig(
                        host = "127.0.0.1",
                        port = port,
                        username = "alice",
                        authMethod = authMethod,
                    ),
                    connectTimeoutMs = 15_000,
                    keyboardInteractivePrompter = { challenge ->
                        seenPrompts += challenge.prompts.map { it.text }
                        challenge.prompts.map { if (it.text == "Password: ") "s3cr3t!" else expectedCode }
                    },
                )
            }
            assertNotNull(hostKey)
            assertTrue("the typed answer must authenticate the session", client.isConnected)
        } finally {
            client.disconnect()
        }
    }

    private fun withChainServer(authMethods: String, block: (Int) -> Unit) {
        val chain = buildChainServer(authMethods, expectedOtp = expectedCode, expectedPassword = "s3cr3t!")
        chain.start()
        try {
            block(chain.port)
        } finally {
            chain.stop(true)
        }
    }

    private fun testEd25519AuthMethod(): ConnectionConfig.AuthMethod.PrivateKey {
        val jsch = com.jcraft.jsch.JSch()
        val kp = com.jcraft.jsch.KeyPair.genKeyPair(jsch, com.jcraft.jsch.KeyPair.RSA, 2048)
        val out = java.io.ByteArrayOutputStream()
        kp.writePrivateKey(out)
        kp.dispose()
        return ConnectionConfig.AuthMethod.PrivateKey(keyBytes = out.toByteArray())
    }

    private fun buildChainServer(
        authMethods: String,
        expectedOtp: String,
        expectedPassword: String,
    ): SshServer {
        val keyFile = Files.createTempFile("haven-3fa-hostkey-", ".ser").also {
            Files.deleteIfExists(it)
            it.toFile().deleteOnExit()
        }
        return SshServer.setUpDefaultServer().apply {
            host = "127.0.0.1"
            port = 0
            keyPairProvider = SimpleGeneratorHostKeyProvider(keyFile).apply {
                algorithm = "RSA"
                keySize = 2048
            }
            // Require the listed SSH factors in sequence; the keyboard-interactive
            // one asks "One-time password: ".
            properties["auth-methods"] = authMethods
            publickeyAuthenticator = org.apache.sshd.server.auth.pubkey.PublickeyAuthenticator { _, _, _ -> true }
            passwordAuthenticator = org.apache.sshd.server.auth.password.PasswordAuthenticator { _, password, _ ->
                password == expectedPassword
            }
            userAuthFactories = listOf(
                org.apache.sshd.server.auth.pubkey.UserAuthPublicKeyFactory.INSTANCE,
                UserAuthKeyboardInteractiveFactory.INSTANCE,
                org.apache.sshd.server.auth.password.UserAuthPasswordFactory.INSTANCE,
            )
            keyboardInteractiveAuthenticator = object : KeyboardInteractiveAuthenticator {
                override fun generateChallenge(
                    session: ServerSession,
                    username: String,
                    lang: String,
                    subMethods: String,
                ): InteractiveChallenge {
                    return InteractiveChallenge().apply {
                        interactionName = "PAM OATH"
                        interactionInstruction = ""
                        languageTag = ""
                        addPrompt("One-time password: ", false)
                    }
                }

                override fun authenticate(
                    session: ServerSession,
                    username: String,
                    responses: List<String>,
                ): Boolean = responses.size == 1 && responses[0] == expectedOtp
            }
        }
    }

    private fun buildServer(): SshServer {
        val keyFile = Files.createTempFile("haven-totp-hostkey-", ".ser").also {
            Files.deleteIfExists(it)
            it.toFile().deleteOnExit()
        }
        return SshServer.setUpDefaultServer().apply {
            host = "127.0.0.1"
            port = 0
            keyPairProvider = SimpleGeneratorHostKeyProvider(keyFile).apply {
                algorithm = "RSA"
                keySize = 2048
            }
            // Offer ONLY keyboard-interactive so JSch uses it unambiguously.
            userAuthFactories = listOf(UserAuthKeyboardInteractiveFactory.INSTANCE)
            keyboardInteractiveAuthenticator = object : KeyboardInteractiveAuthenticator {
                override fun generateChallenge(
                    session: ServerSession,
                    username: String,
                    lang: String,
                    subMethods: String,
                ): InteractiveChallenge {
                    val challenge = InteractiveChallenge()
                    challenge.interactionName = "TOTP"
                    challenge.interactionInstruction = ""
                    challenge.languageTag = ""
                    challenge.addPrompt("Verification code: ", false)
                    return challenge
                }

                override fun authenticate(
                    session: ServerSession,
                    username: String,
                    responses: List<String>,
                ): Boolean = responses.size == 1 && responses[0] == expectedCode
            }
        }
    }
}
