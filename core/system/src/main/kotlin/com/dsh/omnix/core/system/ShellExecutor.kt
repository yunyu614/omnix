package com.dsh.omnix.core.system

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

data class ShellRun(
    val exitCode: Int,
    val stdout: String,
    val stderr: String = "",
    val timedOut: Boolean = false
) {
    val ok: Boolean get() = exitCode == 0 && !timedOut
    val combined: String
        get() = buildString {
            if (stdout.isNotEmpty()) append(stdout)
            if (stderr.isNotEmpty()) {
                if (isNotEmpty()) append('\n')
                append(stderr)
            }
        }

    fun has(needle: String): Boolean = combined.contains(needle)
}

/**
 * Serialized shell execution engine supporting unprivileged sh, Shizuku, and Root (su).
 * Root calls are serialized through a Mutex with brief pacing to avoid KernelSU authorization
 * storms and concurrent /data/adb read races.
 */
object ShellExecutor {

    private val suMutex = Mutex()
    private var lastSuAt = 0L

    fun quote(raw: String): String = "'${raw.replace("'", "'\"'\"'")}'"

    suspend fun sh(cmd: String, timeoutMs: Long = 15_000L): ShellRun = withContext(Dispatchers.IO) {
        execProcess(arrayOf("sh", "-c", cmd), timeoutMs)
    }

    suspend fun su(
        cmd: String,
        timeoutMs: Long = 20_000L,
        onLine: ((String) -> Unit)? = null
    ): ShellRun = withContext(Dispatchers.IO) {
        suMutex.withLock {
            val now = System.currentTimeMillis()
            val wait = 40L - (now - lastSuAt)
            if (wait > 0) delay(wait)
            val result = execProcess(arrayOf("su", "-c", cmd), timeoutMs, onLine)
            lastSuAt = System.currentTimeMillis()
            result
        }
    }

    suspend fun shizuku(
        cmd: String,
        timeoutMs: Long = 15_000L,
        onLine: ((String) -> Unit)? = null
    ): ShellRun = withContext(Dispatchers.IO) {
        try {
            if (!Shizuku.pingBinder()) {
                return@withContext ShellRun(-1, "", "Shizuku binder unavailable")
            }
            val method = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            ).apply { isAccessible = true }
            val process = method.invoke(null, arrayOf("sh", "-c", cmd), null, null) as Process
            readProcess(process, timeoutMs, onLine)
        } catch (e: Throwable) {
            ShellRun(-1, "", "Shizuku exec failed: ${e.message}")
        }
    }

    /**
     * Runs a command using the highest available privilege: Root -> Shizuku -> fail.
     */
    suspend fun privileged(
        cmd: String,
        mode: PrivilegeMode,
        timeoutMs: Long = 20_000L,
        onLine: ((String) -> Unit)? = null
    ): ShellRun = when (mode) {
        PrivilegeMode.ROOT -> su(cmd, timeoutMs, onLine)
        PrivilegeMode.SHIZUKU -> shizuku(cmd, timeoutMs, onLine)
        PrivilegeMode.NONE -> ShellRun(-1, "", "未授权 Root 或 Shizuku")
    }

    suspend fun isRootAvailable(): Boolean = su("id -u", 6_000L).stdout.trim() == "0"

    private fun execProcess(
        command: Array<String>,
        timeoutMs: Long,
        onLine: ((String) -> Unit)? = null
    ): ShellRun {
        return try {
            val process = ProcessBuilder(*command)
                .redirectErrorStream(onLine != null)
                .start()
            readProcess(process, timeoutMs, onLine)
        } catch (e: Throwable) {
            ShellRun(-1, "", e.message ?: e.javaClass.simpleName)
        }
    }

    private fun readProcess(
        process: Process,
        timeoutMs: Long,
        onLine: ((String) -> Unit)?
    ): ShellRun {
        val outBuf = StringBuilder()
        val errBuf = StringBuilder()

        val outThread = Thread {
            try {
                BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                    var line = reader.readLine()
                    while (line != null) {
                        outBuf.append(line).append('\n')
                        onLine?.invoke(line)
                        line = reader.readLine()
                    }
                }
            } catch (_: Throwable) {
            }
        }
        val errThread = if (onLine == null) {
            Thread {
                try {
                    BufferedReader(InputStreamReader(process.errorStream)).use { reader ->
                        var line = reader.readLine()
                        while (line != null) {
                            errBuf.append(line).append('\n')
                            line = reader.readLine()
                        }
                    }
                } catch (_: Throwable) {
                }
            }
        } else null

        outThread.start()
        errThread?.start()

        val finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
        if (!finished) {
            process.destroy()
            runCatching { process.destroyForcibly() }
        }
        outThread.join(1_500)
        errThread?.join(1_500)

        val exit = if (finished) process.exitValue() else -124
        return ShellRun(
            exitCode = exit,
            stdout = outBuf.toString().trimEnd('\n'),
            stderr = errBuf.toString().trimEnd('\n'),
            timedOut = !finished
        )
    }
}
