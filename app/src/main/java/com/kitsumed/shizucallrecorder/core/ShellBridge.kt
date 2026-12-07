package com.kitsumed.shizucallrecorder.core

import android.content.Context
import android.util.Log
import com.kitsumed.shizucallrecorder.shell.ShellRecorder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Client for the privileged recorder that runs as ADB shell (uid 2000).
 * Each command opens a short-lived localhost socket; the shell process keeps
 * the capture alive between commands. All socket I/O runs on a background
 * thread - Android forbids network access on the main thread.
 */
object ShellBridge {

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected

    private val _lastError = MutableStateFlow("")
    val lastError: StateFlow<String> = _lastError

    /**
     * Per-install secret. The app writes it to its external files dir; the ADB
     * launcher reads it and passes it to the shell recorder, so the localhost
     * command server cannot be driven by an unrelated app.
     */
    @Volatile
    private var authToken: String? = null

    fun configure(context: Context) {
        authToken = runCatching {
            val dir = context.getExternalFilesDir(null) ?: return@runCatching null
            val file = File(dir, TOKEN_FILE)
            val existing = if (file.exists()) file.readText().trim() else ""
            if (existing.isNotEmpty()) {
                existing
            } else {
                val bytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
                val generated = bytes.joinToString("") { "%02x".format(it) }
                file.writeText(generated)
                generated
            }
        }.getOrNull()?.takeIf { it.isNotEmpty() }
    }

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "shell-bridge-client").apply { isDaemon = true }
    }

    /** Single attempt for the periodic watcher - avoids log spam. */
    fun pingOnce(): Boolean = call {
        val ok = raw("PING") == "OK"
        _connected.value = ok
        if (ok) _lastError.value = ""
        ok
    } ?: false

    /** Short transient failures around call setup are normal - retry. */
    fun ping(): Boolean = call {
        for (attempt in 0 until 3) {
            if (raw("PING") == "OK") {
                _connected.value = true
                _lastError.value = ""
                return@call true
            }
        }
        _connected.value = false
        false
    } ?: false

    fun start(path: String): Boolean = call {
        val ok = raw("START $path") == "OK"
        _connected.value = ok || pingOnThisThread()
        ok
    } ?: false

    fun stop() {
        call { raw("STOP") }
    }

    fun exit() {
        call { raw("EXIT") }
    }

    private fun pingOnThisThread(): Boolean {
        for (attempt in 0 until 3) {
            if (raw("PING") == "OK") {
                _connected.value = true
                return true
            }
        }
        return false
    }

    private fun <T> call(task: () -> T): T? = try {
        executor.submit(Callable(task)).get(8, TimeUnit.SECONDS)
    } catch (t: Throwable) {
        Log.d(TAG, "bridge call failed: ${t.message}")
        _connected.value = false
        null
    }

    private fun raw(command: String): String? = try {
        Socket().use { socket ->
            socket.connect(
                InetSocketAddress(InetAddress.getByName("127.0.0.1"), ShellRecorder.DEFAULT_PORT),
                1_500
            )
            socket.soTimeout = 5_000
            val writer = PrintWriter(socket.getOutputStream(), true)
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            val token = authToken
            if (!token.isNullOrEmpty()) {
                writer.println("AUTH $token")
                if (reader.readLine() != "OK") {
                    throw IllegalStateException("bridge rejected auth token")
                }
            }
            writer.println(command)
            reader.readLine()
        }
    } catch (t: Throwable) {
        _lastError.value = t.message ?: t::class.java.simpleName
        Log.d(TAG, "bridge command '$command' failed: ${t.javaClass.simpleName}: ${t.message}")
        null
    }

    private const val TOKEN_FILE = "bridge.token"
    private const val TAG = "ShizuRecorder.Bridge"
}
