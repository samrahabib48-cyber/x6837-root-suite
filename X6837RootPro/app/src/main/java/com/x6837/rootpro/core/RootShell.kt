package com.x6837.rootpro.core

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
    val combinedOutput: String
        get() = buildString {
            if (stdout.isNotBlank()) append(stdout.trimEnd())
            if (stderr.isNotBlank()) {
                if (isNotEmpty()) append('\n')
                append(stderr.trimEnd())
            }
        }
}

data class RootInfo(
    val hasRoot: Boolean,
    val manager: String,
    val version: String,
    val uid: String,
    val selinux: String,
    val resetpropPath: String?
)

object RootShell {
    const val SAFE_PATH =
        "/debug_ramdisk:/sbin:/sbin/su:/su/bin:/su/xbin:/system/bin:/system/xbin:/vendor/bin:/product/bin:/system_ext/bin:/data/adb/magisk:/data/adb/ksu/bin:/data/adb/ap/bin"

    private const val ENV_PREFIX =
        "unset LD_PRELOAD LD_LIBRARY_PATH; export PATH=$SAFE_PATH;"

    @Volatile
    var cachedResetprop: String? = null
        private set

    fun shQuote(value: String): String {
        return "'" + value.replace("'", "'\\''") + "'"
    }

    suspend fun exec(
        command: String,
        timeoutMs: Long = 12_000L
    ): ShellResult = withContext(Dispatchers.IO) {
        val fullCmd = "$ENV_PREFIX $command"
        var process: Process? = null
        try {
            val builder = ProcessBuilder("su", "-c", fullCmd)
            process = builder.start()
            val p = process

            val result = withTimeoutOrNull(timeoutMs) {
                coroutineScope {
                    val outDeferred = async(Dispatchers.IO) {
                        BufferedReader(InputStreamReader(p.inputStream)).use { it.readText() }
                    }
                    val errDeferred = async(Dispatchers.IO) {
                        BufferedReader(InputStreamReader(p.errorStream)).use { it.readText() }
                    }
                    val code = p.waitFor()
                    ShellResult(code, outDeferred.await(), errDeferred.await())
                }
            }

            if (result == null) {
                p.destroyForcibly()
                ShellResult(-1, "", "انتهت مهلة تنفيذ الأمر (${timeoutMs / 1000} ث)", timedOut = true)
            } else {
                result
            }
        } catch (e: Exception) {
            process?.destroyForcibly()
            ShellResult(-1, "", e.message ?: "تعذّر تشغيل su")
        }
    }

    suspend fun detectRoot(): RootInfo = withContext(Dispatchers.IO) {
        val check = exec(
            """
            id -u
            getenforce 2>/dev/null || echo Unknown
            su -v 2>/dev/null || echo ''
            command -v resetprop 2>/dev/null || ls /data/adb/magisk/resetprop /sbin/resetprop /system/bin/resetprop 2>/dev/null | head -n 1
            if command -v magisk >/dev/null 2>&1; then
                echo "MGR:Magisk|$(magisk -v 2>/dev/null)"
            elif [ -d /data/adb/ksu ]; then
                echo "MGR:KernelSU|$(ksud -V 2>/dev/null || echo 'مثبّت')"
            elif [ -d /data/adb/ap ]; then
                echo "MGR:APatch|$(apd -V 2>/dev/null || echo 'مثبّت')"
            elif [ -x /system/xbin/su ]; then
                echo "MGR:SuperSU|-"
            else
                echo "MGR:Root|-"
            fi
            """.trimIndent(),
            timeoutMs = 8_000L
        )

        if (!check.isSuccess) {
            return@withContext RootInfo(
                hasRoot = false,
                manager = "غير متوفر",
                version = "-",
                uid = "-",
                selinux = "غير معروف",
                resetpropPath = null
            )
        }

        val lines = check.stdout.lines().map { it.trim() }
        val uid = lines.firstOrNull().orEmpty()
        val hasRoot = uid == "0"
        val selinux = lines.getOrNull(1).orEmpty().ifBlank { "غير معروف" }
        val suVer = lines.getOrNull(2).orEmpty()
        val rpLine = lines.firstOrNull { it.contains("resetprop") }
        val rpPath = rpLine?.takeIf { it.isNotBlank() && it.startsWith("/") }
        cachedResetprop = rpPath

        val mgrRaw = lines.firstOrNull { it.startsWith("MGR:") }?.removePrefix("MGR:") ?: "Root|-"
        val mgrParts = mgrRaw.split("|", limit = 2)
        val manager = mgrParts.getOrNull(0).orEmpty().ifBlank { "Root" }
        val version = mgrParts.getOrNull(1).orEmpty().ifBlank { suVer.ifBlank { "متاح" } }

        RootInfo(
            hasRoot = hasRoot,
            manager = if (hasRoot) manager else "مرفوض",
            version = version,
            uid = uid.ifBlank { "-" },
            selinux = selinux,
            resetpropPath = rpPath
        )
    }

    suspend fun readFile(path: String): String? {
        val r = exec("cat ${shQuote(path)} 2>/dev/null", timeoutMs = 4_000L)
        return if (r.isSuccess) r.stdout.trim() else null
    }

    suspend fun writeFile(path: String, value: String, restoreWritable: Boolean = true): ShellResult {
        val qPath = shQuote(path)
        val qVal = shQuote(value)
        val cmd = if (restoreWritable) {
            """
            if [ ! -e $qPath ]; then
                echo "المسار غير موجود: $path" >&2
                exit 2
            fi
            [ -w $qPath ] || chmod 644 $qPath 2>/dev/null
            printf '%s\n' $qVal > $qPath
            """.trimIndent()
        } else {
            """
            [ -e $qPath ] || { echo "المسار غير موجود: $path" >&2; exit 2; }
            printf '%s\n' $qVal > $qPath
            """.trimIndent()
        }
        return exec(cmd, timeoutMs = 5_000L)
    }

    suspend fun getProp(name: String): String {
        val r = exec("getprop ${shQuote(name)}", timeoutMs = 3_000L)
        return if (r.isSuccess) r.stdout.trim() else ""
    }

    suspend fun setProp(name: String, value: String, useResetprop: Boolean = true): ShellResult {
        val rp = cachedResetprop
        val qName = shQuote(name)
        val qVal = shQuote(value)
        return if (useResetprop && !rp.isNullOrBlank()) {
            exec("${shQuote(rp)} -n $qName $qVal", timeoutMs = 5_000L)
        } else if (useResetprop) {
            exec(
                """
                if command -v resetprop >/dev/null 2>&1; then
                    resetprop -n $qName $qVal
                else
                    setprop $qName $qVal
                fi
                """.trimIndent(),
                timeoutMs = 5_000L
            )
        } else {
            exec("setprop $qName $qVal", timeoutMs = 5_000L)
        }
    }

    suspend fun deleteProp(name: String): ShellResult {
        val rp = cachedResetprop ?: "resetprop"
        return exec("${shQuote(rp)} --delete ${shQuote(name)}", timeoutMs = 5_000L)
    }
}
