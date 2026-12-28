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
    val timedOut: Boolean = false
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
        "unset LD_PRELOAD LD_LIBRARY_PATH; export PATH=$SAFE_PATH;"

    @Volatile
    var hasRootCached: Boolean = false
        private set

    fun shQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    suspend fun exec(command: String, timeoutMs: Long = 20_000L): ShellResult =
        withContext(Dispatchers.IO) {
            var process: Process? = null
            try {
                process = ProcessBuilder("su", "-c", "$ENV_PREFIX $command").start()
                val p = process
                val res = withTimeoutOrNull(timeoutMs) {
                    coroutineScope {
                        val out = async(Dispatchers.IO) {
                            BufferedReader(InputStreamReader(p.inputStream)).use { it.readText() }
                        }
                        val err = async(Dispatchers.IO) {
                            BufferedReader(InputStreamReader(p.errorStream)).use { it.readText() }
                        }
                        val code = p.waitFor()
                        ShellResult(code, out.await(), err.await())
                    }
                }
                if (res == null) {
                    p.destroyForcibly()
                    ShellResult(-1, "", "انتهت مهلة تنفيذ الأمر (${timeoutMs / 1000} ث)", timedOut = true)
                } else {
                    res
                }
            } catch (e: Exception) {
                process?.destroyForcibly()
                ShellResult(-1, "", e.message ?: "تعذّر تشغيل su")
            }
        }

    suspend fun execUnprivileged(command: String, timeoutMs: Long = 15_000L): ShellResult =
        withContext(Dispatchers.IO) {
            var process: Process? = null
            try {
                process = ProcessBuilder("/system/bin/sh", "-c", command).start()
                val p = process
                val res = withTimeoutOrNull(timeoutMs) {
                    coroutineScope {
                        val out = async(Dispatchers.IO) {
                            BufferedReader(InputStreamReader(p.inputStream)).use { it.readText() }
                        }
                        val err = async(Dispatchers.IO) {
                            BufferedReader(InputStreamReader(p.errorStream)).use { it.readText() }
                        }
                        ShellResult(p.waitFor(), out.await(), err.await())
                    }
                }
                res ?: run {
                    p.destroyForcibly()
                    ShellResult(-1, "", "انتهت مهلة الأمر", timedOut = true)
                }
            } catch (e: Exception) {
                process?.destroyForcibly()
                ShellResult(-1, "", e.message ?: "فشل التنفيذ")
            }
        }

    suspend fun checkRoot(): Pair<Boolean, String> {
        val r = exec("id -u; command -v magisk >/dev/null && echo Magisk || (test -d /data/adb/ksu && echo KernelSU || (test -d /data/adb/ap && echo APatch || echo Root))", 6_000L)
        val lines = r.stdout.lines().map { it.trim() }.filter { it.isNotBlank() }
        val ok = r.isSuccess && lines.firstOrNull() == "0"
        hasRootCached = ok
        return ok to (if (ok) lines.getOrNull(1) ?: "Root" else "غير متاح")
    }
}
