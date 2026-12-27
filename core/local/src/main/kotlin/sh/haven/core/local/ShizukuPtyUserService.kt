package sh.haven.core.local

import android.content.Context
import android.os.ParcelFileDescriptor
import android.os.Process
import androidx.annotation.Keep
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * Privileged Shizuku UserService (#837) running in Shizuku's UID (typically
 * `shell`, uid 2000, or `root`, uid 0).
 *
 * Allocates `/dev/pts` pseudoterminals inside the `shell` SELinux domain via
 * [PtyBridge.nativeForkPty] and relays bytes over an `AF_UNIX` socketpair
 * [ParcelFileDescriptor] so Haven's untrusted-app process never touches
 * `shell_devpts` directly under strict SELinux policies.
 */
@Keep
class ShizukuPtyUserService : IShizukuPtyService.Stub {

    @Volatile
    private var nativeLibraryDir: String? = null

    @Keep
    constructor() : super()

    @Keep
    constructor(context: Context) : super() {
        nativeLibraryDir = context.applicationInfo?.nativeLibraryDir
    }

    private sealed class ManagedSession {
        abstract val exitFuture: CompletableFuture<Int>
        abstract fun close()

        class Pty(
            val childPid: Int,
            val masterFd: Int,
            val masterPfd: ParcelFileDescriptor,
            val serviceSocket: ParcelFileDescriptor,
            override val exitFuture: CompletableFuture<Int> = CompletableFuture(),
        ) : ManagedSession() {
            @Volatile
            var closed: Boolean = false

            override fun close() {
                if (closed) return
                closed = true
                runCatching { serviceSocket.close() }
                runCatching { masterPfd.close() }
                if (!exitFuture.isDone && childPid > 0) {
                    runCatching { Process.killProcess(childPid) }
                }
            }
        }
    }

    private val sessions = ConcurrentHashMap<String, ManagedSession>()

    override fun destroy() {
        val snapshot = sessions.values.toList()
        sessions.clear()
        snapshot.forEach { runCatching { it.close() } }
        exitProcess(0)
    }

    override fun openPtySession(
        sessionId: String,
        cmd: String,
        args: Array<String>,
        env: Array<String>,
        rows: Int,
        cols: Int,
    ): ParcelFileDescriptor {
        try {
            PtyBridge.ensureLoaded(nativeLibraryDir)
        } catch (t: Throwable) {
            throw IllegalStateException("Failed to load libpty_bridge.so in Shizuku service: ${t.message}")
        }

        val safeRows = rows.coerceIn(1, 500)
        val safeCols = cols.coerceIn(1, 500)
        val result = PtyBridge.nativeForkPty(cmd, args, env, safeRows, safeCols, false)
        val fd = result[0]
        if (fd < 0) {
            throw IllegalStateException("Shizuku forkpty failed (errno=${result[1]})")
        }
        val pid = result[1]
        val masterPfd = ParcelFileDescriptor.adoptFd(fd)
        val pair = try {
            ParcelFileDescriptor.createSocketPair()
        } catch (t: Throwable) {
            runCatching { masterPfd.close() }
            runCatching { Process.killProcess(pid) }
            throw IllegalStateException("Shizuku socketpair failed: ${t.message}")
        }

        val serviceEnd = pair[0]
        val clientEnd = pair[1]
        val entry = ManagedSession.Pty(
            childPid = pid,
            masterFd = fd,
            masterPfd = masterPfd,
            serviceSocket = serviceEnd,
        )
        sessions[sessionId]?.close()
        sessions[sessionId] = entry

        // Pump PTY master -> client socket; reap exit status on PTY EOF.
        Thread({
            val buf = ByteArray(8192)
            val ptyIn = FileInputStream(masterPfd.fileDescriptor)
            val sockOut = FileOutputStream(serviceEnd.fileDescriptor)
            try {
                while (!entry.closed) {
                    val n = ptyIn.read(buf)
                    if (n <= 0) break
                    sockOut.write(buf, 0, n)
                    sockOut.flush()
                }
            } catch (_: Throwable) {
            } finally {
                val code = try {
                    PtyBridge.nativeWaitPid(pid)
                } catch (_: Throwable) {
                    -1
                }
                entry.exitFuture.complete(code)
                runCatching { serviceEnd.close() }
                runCatching { masterPfd.close() }
            }
        }, "shizuku-pty-out-$sessionId").apply {
            isDaemon = true
            start()
        }

        // Pump client socket -> PTY master; kill child if client disconnects early.
        Thread({
            val buf = ByteArray(8192)
            val sockIn = FileInputStream(serviceEnd.fileDescriptor)
            val ptyOut = FileOutputStream(masterPfd.fileDescriptor)
            try {
                while (!entry.closed) {
                    val n = sockIn.read(buf)
                    if (n <= 0) break
                    ptyOut.write(buf, 0, n)
                    ptyOut.flush()
                }
            } catch (_: Throwable) {
            } finally {
                if (!entry.exitFuture.isDone) {
                    runCatching { Process.killProcess(pid) }
                }
                runCatching { masterPfd.close() }
            }
        }, "shizuku-pty-in-$sessionId").apply {
            isDaemon = true
            start()
        }

        return clientEnd
    }

    override fun resizeSession(sessionId: String, rows: Int, cols: Int): Int {
        val entry = sessions[sessionId] as? ManagedSession.Pty ?: return -1
        if (entry.closed || entry.masterFd < 0) return -1
        return try {
            PtyBridge.nativeSetSize(entry.masterFd, rows.coerceIn(1, 500), cols.coerceIn(1, 500))
        } catch (_: Throwable) {
            -1
        }
    }

    override fun waitExit(sessionId: String): Int {
        val entry = sessions[sessionId] ?: return -1
        return try {
            entry.exitFuture.get(10, TimeUnit.SECONDS)
        } catch (_: Throwable) {
            -1
        } finally {
            sessions.remove(sessionId, entry)
            entry.close()
        }
    }

    override fun closeSession(sessionId: String) {
        sessions.remove(sessionId)?.close()
    }
}
