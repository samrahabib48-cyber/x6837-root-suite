package com.x6837.aiagent.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedReader
import java.io.InputStreamReader

data class ShellResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val timedOut: Boolean = false,
    val durationMs: Long = 0L
) {
    val isSuccess: Boolean get() = exitCode == 0 && !timedOut
    val combined: String
        get() = buildString {
            if (stdout.isNotBlank()) append(stdout.trimEnd())
            if (stderr.isNotBlank()) {
                if (isNotEmpty()) append('\n')
                append(stderr.trimEnd())
            }
        }
}

object RootShell {
    const val SAFE_PATH =
        "/debug_ramdisk:/sbin:/sbin/su:/su/bin:/su/xbin:/system/bin:/system/xbin:/vendor/bin:/product/bin:/system_ext/bin:/data/adb/magisk:/data/adb/ksu/bin:/data/adb/ap/bin:/data/data/com.termux/files/usr/bin"

    private const val ENV_PREFIX =
        "unset LD_PRELOAD LD_LIBRARY_PATH; export PATH=$SAFE_PATH; export TERM=xterm-256color;"

    @Volatile
    var hasRootCached: Boolean = false
        private set

    @Volatile
    var rootManagerName: String = "غير متاح"
        private set

    fun shQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    suspend fun exec(
        command: String,
        timeoutMs: Long = 30_000L,
        cwd: String? = null,
        onLiveLine: ((String) -> Unit)? = null
    ): ShellResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        var process: Process? = null
        val fullCmd = buildString {
            append(ENV_PREFIX)
            if (!cwd.isNullOrBlank()) {
                append(" cd ").append(shQuote(cwd)).append(" 2>/dev/null || true;")
            }
            append(' ').append(command)
        }
        try {
            process = ProcessBuilder("su", "-c", fullCmd).start()
            val p = process
            val res = withTimeoutOrNull(timeoutMs) {
                coroutineScope {
                    val outBuf = StringBuilder()
                    val errBuf = StringBuilder()
                    val outJob = async(Dispatchers.IO) {
                        BufferedReader(InputStreamReader(p.inputStream, Charsets.UTF_8)).use { reader ->
                            var line: String?
                            while (reader.readLine().also { line = it } != null) {
                                val l = line ?: continue
                                if (outBuf.length < 40_000) {
                                    outBuf.append(l).append('\n')
                                }
                                onLiveLine?.invoke(l)
                            }
                        }
                        outBuf.toString()
                    }
                    val errJob = async(Dispatchers.IO) {
                        BufferedReader(InputStreamReader(p.errorStream, Charsets.UTF_8)).use { reader ->
                            var line: String?
                            while (reader.readLine().also { line = it } != null) {
                                val l = line ?: continue
                                if (errBuf.length < 15_000) {
                                    errBuf.append(l).append('\n')
                                }
                                onLiveLine?.invoke(l)
                            }
                        }
                        errBuf.toString()
                    }
                    val code = p.waitFor()
                    ShellResult(code, outJob.await(), errJob.await(), false, System.currentTimeMillis() - start)
                }
            }
            if (res == null) {
                p.destroyForcibly()
                ShellResult(-1, "", "انتهت مهلة تنفيذ الأمر (${timeoutMs / 1000} ث)", timedOut = true, durationMs = System.currentTimeMillis() - start)
            } else {
                res
            }
        } catch (e: Exception) {
            process?.destroyForcibly()
            ShellResult(-1, "", e.message ?: "تعذّر تشغيل su", durationMs = System.currentTimeMillis() - start)
        }
    }

    suspend fun execUnprivileged(command: String, timeoutMs: Long = 15_000L): ShellResult =
        withContext(Dispatchers.IO) {
            val start = System.currentTimeMillis()
            var process: Process? = null
            try {
                process = ProcessBuilder("/system/bin/sh", "-c", command).start()
                val p = process
                val res = withTimeoutOrNull(timeoutMs) {
                    coroutineScope {
                        val out = async(Dispatchers.IO) {
                            BufferedReader(InputStreamReader(p.inputStream, Charsets.UTF_8)).use { it.readText() }
                        }
                        val err = async(Dispatchers.IO) {
                            BufferedReader(InputStreamReader(p.errorStream, Charsets.UTF_8)).use { it.readText() }
                        }
                        ShellResult(p.waitFor(), out.await(), err.await(), false, System.currentTimeMillis() - start)
                    }
                }
                res ?: run {
                    p.destroyForcibly()
                    ShellResult(-1, "", "انتهت مهلة الأمر", timedOut = true, durationMs = System.currentTimeMillis() - start)
                }
            } catch (e: Exception) {
                process?.destroyForcibly()
                ShellResult(-1, "", e.message ?: "فشل التنفيذ", durationMs = System.currentTimeMillis() - start)
            }
        }

    suspend fun checkRoot(): Pair<Boolean, String> {
        val r = exec(
            "id -u; (command -v magisk >/dev/null 2>&1 && echo Magisk) || (test -d /data/adb/ksu && echo KernelSU) || (test -d /data/adb/ap && echo APatch) || echo Root",
            6_000L
        )
        val lines = r.stdout.lines().map { it.trim() }.filter { it.isNotBlank() }
        val ok = r.isSuccess && lines.firstOrNull() == "0"
        val name = if (ok) lines.getOrNull(1) ?: "Root" else "غير متاح"
        hasRootCached = ok
        rootManagerName = name
        return ok to name
    }
}
