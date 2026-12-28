package com.x6837.rootpro.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import com.x6837.rootpro.core.RootInfo
import com.x6837.rootpro.core.RootShell
import com.x6837.rootpro.core.ShellResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object ToolboxManager {

    const val TOOLBOX_DIR = "/data/adb/x6837_toolbox"
    const val SERVICE_LOG = "$TOOLBOX_DIR/service.log"
    const val APP_DATA_DIR = "/data/adb/x6837_rootpro"
    const val BACKUP_FILE = "$APP_DATA_DIR/backup.conf"
    const val BOOT_SCRIPT = "/data/adb/service.d/99_x6837_rootpro.sh"
    const val BOOT_LOG = "$APP_DATA_DIR/boot.log"
    const val BOOT_DISABLED_FLAG = "$APP_DATA_DIR/boot_disabled"

    suspend fun ensureBackup(snapshot: SystemSnapshot): ShellResult {
        val check = RootShell.exec("[ -f '$BACKUP_FILE' ] && echo EXISTS || echo MISSING")
        if (check.stdout.contains("EXISTS")) return ShellResult(0, "موجود", "")

        val lines = buildString {
            appendLine("# X6837 Root Pro Backup")
            snapshot.cpuClusters.forEach { c ->
                appendLine("GOV|${c.policyPath}/scaling_governor|${c.currentGovernor}")
                if (c.minFreqKhz > 0) appendLine("MIN|${c.policyPath}/scaling_min_freq|${c.minFreqKhz}")
                if (c.maxFreqKhz > 0) appendLine("MAX|${c.policyPath}/scaling_max_freq|${c.maxFreqKhz}")
            }
            if (snapshot.gpu.supported && snapshot.gpu.currentGovernor != "-") {
                appendLine("GPU|${snapshot.gpu.nodePath}/governor|${snapshot.gpu.currentGovernor}")
            }
            if (snapshot.io.supported) {
                appendLine("IO|${snapshot.io.schedulerPath}|${snapshot.io.currentScheduler}")
                appendLine("RA|${snapshot.io.readAheadPath}|${snapshot.io.readAheadKb}")
            }
            appendLine("VM|/proc/sys/vm/swappiness|${snapshot.vm.swappiness}")
            appendLine("VM|/proc/sys/vm/vfs_cache_pressure|${snapshot.vm.vfsCachePressure}")
            appendLine("VM|/proc/sys/vm/dirty_ratio|${snapshot.vm.dirtyRatio}")
            appendLine("VM|/proc/sys/vm/dirty_background_ratio|${snapshot.vm.dirtyBackgroundRatio}")
            appendLine("TCP|/proc/sys/net/ipv4/tcp_congestion_control|${snapshot.network.currentTcp}")
        }
        return RootShell.exec(
            "mkdir -p '$APP_DATA_DIR' && cat <<'EOF' > '$BACKUP_FILE'\n$lines\nEOF"
        )
    }

    suspend fun restoreBackup(): ShellResult {
        val content = RootShell.readFile(BACKUP_FILE)
            ?: return ShellResult(1, "", "لا يوجد ملف نسخ احتياطي محفوظ بعد.")
        val cmds = mutableListOf<String>()
        for (line in content.lines()) {
            if (line.isBlank() || line.startsWith("#")) continue
            val parts = line.split("|")
            if (parts.size < 3) continue
            val path = parts[1]
            val value = parts[2]
            if (path.startsWith("/") && value.isNotBlank()) {
                cmds += "[ -e ${RootShell.shQuote(path)} ] && printf '%s\\n' ${RootShell.shQuote(value)} > ${RootShell.shQuote(path)}"
            }
        }
        if (cmds.isEmpty()) return ShellResult(1, "", "ملف النسخة الاحتياطية فارغ.")
        return RootShell.exec(cmds.joinToString("\n"))
    }

    suspend fun setCpuGovernor(cluster: CpuCluster, governor: String): ShellResult {
        return RootShell.writeFile("${cluster.policyPath}/scaling_governor", governor)
    }

    suspend fun setCpuMinFreq(cluster: CpuCluster, freqKhz: Long): ShellResult {
        return RootShell.writeFile("${cluster.policyPath}/scaling_min_freq", freqKhz.toString())
    }

    suspend fun setCpuMaxFreq(cluster: CpuCluster, freqKhz: Long): ShellResult {
        return RootShell.writeFile("${cluster.policyPath}/scaling_max_freq", freqKhz.toString())
    }

    suspend fun setGpuGovernor(gpu: GpuInfo, governor: String): ShellResult {
        if (!gpu.supported) return ShellResult(1, "", "مسار معالج الرسوميات غير مدعوم.")
        return RootShell.writeFile("${gpu.nodePath}/governor", governor)
    }

    suspend fun setIoScheduler(io: IoInfo, scheduler: String): ShellResult {
        if (!io.supported) return ShellResult(1, "", "مسار المُجدوِل غير مدعوم.")
        return RootShell.writeFile(io.schedulerPath, scheduler)
    }

    suspend fun setReadAhead(io: IoInfo, kb: Int): ShellResult {
        if (!io.supported) return ShellResult(1, "", "مسار الذاكرة غير مدعوم.")
        return RootShell.writeFile(io.readAheadPath, kb.toString())
    }

    suspend fun setVmParam(name: String, value: Int): ShellResult {
        return RootShell.writeFile("/proc/sys/vm/$name", value.toString())
    }

    suspend fun setTcpAlgorithm(algo: String): ShellResult {
        return RootShell.writeFile("/proc/sys/net/ipv4/tcp_congestion_control", algo)
    }

    suspend fun setBypassCharging(battery: BatteryInfo, enable: Boolean): ShellResult {
        val node = battery.bypassNode
            ?: return ShellResult(1, "", "جهازك لا يكشف مسار شحن مباشر قياسي.")
        val valToWrite = if (enable) battery.bypassValueOn else battery.bypassValueOff
        return RootShell.writeFile(node, valToWrite)
    }

    suspend fun setThermalThrottlingDisabled(thermal: ThermalInfo, disable: Boolean): ShellResult {
        if (thermal.allDetectedServices.isEmpty()) {
            return ShellResult(1, "", "لم يتم اكتشاف خدمات thermal قياسية.")
        }
        val cmd = thermal.allDetectedServices.joinToString("\n") { svc ->
            if (disable) "stop $svc 2>/dev/null; killall -STOP $svc 2>/dev/null"
            else "killall -CONT $svc 2>/dev/null; start $svc 2>/dev/null"
        }
        return RootShell.exec("$cmd; exit 0")
    }

    suspend fun controlLaya(action: String): ShellResult {
        val cmd = when (action) {
            "suspend" -> "pkill -STOP -f laya 2>/dev/null && echo 'تم إيقاف Laya مؤقتاً' || echo 'العملية غير نشطة'"
            "resume" -> "pkill -CONT -f laya 2>/dev/null && echo 'تم استئناف Laya' || echo 'العملية غير نشطة'"
            "stop" -> "pkill -TERM -f laya 2>/dev/null && echo 'تم إنهاء عملية Laya' || echo 'العملية غير نشطة'"
            "start" -> """
                BIN=$(find /data/adb/modules /system/bin /vendor/bin -maxdepth 3 -iname '*laya*' -type f -executable 2>/dev/null | head -n 1)
                if [ -n "${'$'}BIN" ]; then
                    nohup "${'$'}BIN" >/dev/null 2>&1 &
                    echo "تم تشغيل: ${'$'}BIN"
                else
                    echo "لم يُعثر على ملف تنفيذي لـ Laya" >&2
                    exit 1
                fi
            """.trimIndent()
            else -> "echo 'إجراء غير معروف'"
        }
        return RootShell.exec(cmd)
    }

    suspend fun applyProfile(profile: String, snapshot: SystemSnapshot): ShellResult {
        ensureBackup(snapshot)
        val cmds = mutableListOf<String>()

        when (profile) {
            "balanced" -> {
                snapshot.cpuClusters.forEach { c ->
                    val gov = listOf("sugov_ext", "schedutil", "interactive").firstOrNull { it in c.availableGovernors }
                    if (gov != null) cmds += "[ -w ${RootShell.shQuote("${c.policyPath}/scaling_governor")} ] && echo '$gov' > ${RootShell.shQuote("${c.policyPath}/scaling_governor")}"
                    if (c.hwMinFreqKhz > 0) cmds += "echo '${c.hwMinFreqKhz}' > ${RootShell.shQuote("${c.policyPath}/scaling_min_freq")} 2>/dev/null"
                    if (c.hwMaxFreqKhz > 0) cmds += "echo '${c.hwMaxFreqKhz}' > ${RootShell.shQuote("${c.policyPath}/scaling_max_freq")} 2>/dev/null"
                }
                if (snapshot.gpu.supported) {
                    val gGov = listOf("simple_ondemand", "msm-adreno-tz", "ondemand").firstOrNull { it in snapshot.gpu.availableGovernors }
                    if (gGov != null) cmds += "echo '$gGov' > ${RootShell.shQuote("${snapshot.gpu.nodePath}/governor")} 2>/dev/null"
                }
                if (snapshot.io.supported) {
                    val sch = listOf("mq-deadline", "bfq", "kyber", "none").firstOrNull { it in snapshot.io.availableSchedulers }
                    if (sch != null) cmds += "echo '$sch' > ${RootShell.shQuote(snapshot.io.schedulerPath)} 2>/dev/null"
                    cmds += "echo '128' > ${RootShell.shQuote(snapshot.io.readAheadPath)} 2>/dev/null"
                }
                cmds += "echo '60' > /proc/sys/vm/swappiness 2>/dev/null"
                cmds += "echo '100' > /proc/sys/vm/vfs_cache_pressure 2>/dev/null"
            }

            "gaming" -> {
                snapshot.cpuClusters.forEachIndexed { idx, c ->
                    val gov = listOf("performance", "sugov_ext", "schedutil").firstOrNull { it in c.availableGovernors }
                    if (gov != null) cmds += "echo '$gov' > ${RootShell.shQuote("${c.policyPath}/scaling_governor")} 2>/dev/null"
                    if (c.hwMaxFreqKhz > 0) cmds += "echo '${c.hwMaxFreqKhz}' > ${RootShell.shQuote("${c.policyPath}/scaling_max_freq")} 2>/dev/null"
                    if (idx > 0 && c.availableFreqsKhz.size >= 4) {
                        val floor = c.availableFreqsKhz[c.availableFreqsKhz.size / 3]
                        cmds += "echo '$floor' > ${RootShell.shQuote("${c.policyPath}/scaling_min_freq")} 2>/dev/null"
                    }
                }
                if (snapshot.gpu.supported) {
                    val gGov = listOf("performance", "simple_ondemand", "msm-adreno-tz").firstOrNull { it in snapshot.gpu.availableGovernors }
                    if (gGov != null) cmds += "echo '$gGov' > ${RootShell.shQuote("${snapshot.gpu.nodePath}/governor")} 2>/dev/null"
                }
                if (snapshot.io.supported) {
                    val sch = listOf("mq-deadline", "kyber", "none").firstOrNull { it in snapshot.io.availableSchedulers }
                    if (sch != null) cmds += "echo '$sch' > ${RootShell.shQuote(snapshot.io.schedulerPath)} 2>/dev/null"
                    cmds += "echo '512' > ${RootShell.shQuote(snapshot.io.readAheadPath)} 2>/dev/null"
                }
                cmds += "echo '20' > /proc/sys/vm/swappiness 2>/dev/null"
                cmds += "echo '50' > /proc/sys/vm/vfs_cache_pressure 2>/dev/null"
                cmds += "sync; echo 3 > /proc/sys/vm/drop_caches 2>/dev/null"
            }

            "battery" -> {
                snapshot.cpuClusters.forEachIndexed { idx, c ->
                    val gov = listOf("powersave", "conservative", "sugov_ext", "schedutil").firstOrNull { it in c.availableGovernors }
                    if (gov != null) cmds += "echo '$gov' > ${RootShell.shQuote("${c.policyPath}/scaling_governor")} 2>/dev/null"
                    if (c.hwMinFreqKhz > 0) cmds += "echo '${c.hwMinFreqKhz}' > ${RootShell.shQuote("${c.policyPath}/scaling_min_freq")} 2>/dev/null"
                    if (c.availableFreqsKhz.size >= 3) {
                        val capTarget = if (idx == 0) (c.hwMaxFreqKhz * 82) / 100 else (c.hwMaxFreqKhz * 72) / 100
                        val cap = c.availableFreqsKhz.lastOrNull { it <= capTarget } ?: c.availableFreqsKhz.first()
                        cmds += "echo '$cap' > ${RootShell.shQuote("${c.policyPath}/scaling_max_freq")} 2>/dev/null"
                    }
                }
                if (snapshot.gpu.supported) {
                    val gGov = listOf("powersave", "simple_ondemand").firstOrNull { it in snapshot.gpu.availableGovernors }
                    if (gGov != null) cmds += "echo '$gGov' > ${RootShell.shQuote("${snapshot.gpu.nodePath}/governor")} 2>/dev/null"
                }
                if (snapshot.io.supported) {
                    cmds += "echo '128' > ${RootShell.shQuote(snapshot.io.readAheadPath)} 2>/dev/null"
                }
                cmds += "echo '80' > /proc/sys/vm/swappiness 2>/dev/null"
                cmds += "echo '130' > /proc/sys/vm/vfs_cache_pressure 2>/dev/null"
                cmds += "settings put global wifi_scan_always_enabled 0 2>/dev/null"
            }

            "restore" -> return restoreBackup()
        }

        cmds += "exit 0"
        return RootShell.exec(cmds.joinToString("\n"))
    }

    suspend fun installBootScript(snapshot: SystemSnapshot): ShellResult {
        val applyLines = buildString {
            snapshot.cpuClusters.forEach { c ->
                appendLine("safe_write '${c.policyPath}/scaling_governor' '${c.currentGovernor}'")
                if (c.minFreqKhz > 0) appendLine("safe_write '${c.policyPath}/scaling_min_freq' '${c.minFreqKhz}'")
                if (c.maxFreqKhz > 0) appendLine("safe_write '${c.policyPath}/scaling_max_freq' '${c.maxFreqKhz}'")
            }
            if (snapshot.gpu.supported && snapshot.gpu.currentGovernor != "-") {
                appendLine("safe_write '${snapshot.gpu.nodePath}/governor' '${snapshot.gpu.currentGovernor}'")
            }
            if (snapshot.io.supported) {
                appendLine("safe_write '${snapshot.io.schedulerPath}' '${snapshot.io.currentScheduler}'")
                appendLine("safe_write '${snapshot.io.readAheadPath}' '${snapshot.io.readAheadKb}'")
            }
            appendLine("safe_write '/proc/sys/vm/swappiness' '${snapshot.vm.swappiness}'")
            appendLine("safe_write '/proc/sys/vm/vfs_cache_pressure' '${snapshot.vm.vfsCachePressure}'")
            appendLine("safe_write '/proc/sys/net/ipv4/tcp_congestion_control' '${snapshot.network.currentTcp}'")
        }

        val script = """
            #!/system/bin/sh
            # X6837 Root Pro - Boot Script with Anti-Bootloop Guard
            APP_DIR="$APP_DATA_DIR"
            LOG_FILE="$BOOT_LOG"
            CNT_FILE="${'$'}APP_DIR/boot_fails"
            DISABLE_FLAG="$BOOT_DISABLED_FLAG"
            mkdir -p "${'$'}APP_DIR"

            log() { echo "[$(date '+%Y-%m-%d %H:%M:%S')] $1" >> "${'$'}LOG_FILE"; }
            safe_write() {
                if [ -e "$1" ] && [ -n "$2" ]; then
                    echo "$2" > "$1" 2>/dev/null && log "set $1 = $2"
                fi
            }

            [ -f "${'$'}DISABLE_FLAG" ] && { log "skipped (disabled flag)"; exit 0; }

            # Anti-bootloop counter
            FAILS=$(cat "${'$'}CNT_FILE" 2>/dev/null || echo 0)
            FAILS=$((FAILS + 1))
            echo "${'$'}FAILS" > "${'$'}CNT_FILE"
            if [ "${'$'}FAILS" -ge 3 ]; then
                touch "${'$'}DISABLE_FLAG"
                log "anti-bootloop triggered after ${'$'}FAILS incomplete boots!"
                exit 0
            fi

            # Wait for boot completion
            for i in $(seq 1 90); do
                [ "$(getprop sys.boot_completed)" = "1" ] && break
                sleep 2
            done
            sleep 15

            $applyLines

            # Mark boot healthy
            echo "0" > "${'$'}CNT_FILE"
            log "applied successfully; boot_fails reset to 0"
            exit 0
        """.trimIndent()

        return RootShell.exec(
            """
            mkdir -p '$APP_DATA_DIR' /data/adb/service.d
            rm -f '$BOOT_DISABLED_FLAG'
            cat <<'EOF' > '$BOOT_SCRIPT'
            $script
            EOF
            chmod 755 '$BOOT_SCRIPT'
            echo 0 > '$APP_DATA_DIR/boot_fails'
            """.trimIndent()
        )
    }

    suspend fun removeBootScript(): ShellResult {
        return RootShell.exec("rm -f '$BOOT_SCRIPT' '$BOOT_DISABLED_FLAG' '$APP_DATA_DIR/boot_fails'")
    }

    suspend fun readToolboxLog(): String {
        val text = RootShell.readFile(SERVICE_LOG)
        return if (text.isNullOrBlank()) "لم يُعثر على سجل في $SERVICE_LOG أو أن الملف فارغ." else text
    }

    suspend fun clearToolboxLog(): ShellResult {
        return RootShell.exec(
            """
            if [ -f '$SERVICE_LOG' ]; then
                mkdir -p '$APP_DATA_DIR'
                cp '$SERVICE_LOG' '$APP_DATA_DIR/service.log.bak' 2>/dev/null
                : > '$SERVICE_LOG'
                echo "تم تفريغ السجل (تم حفظ نسخة احتياطية)."
            else
                echo "ملف السجل غير موجود." >&2
                exit 1
            fi
            """.trimIndent()
        )
    }

    suspend fun listToolboxFiles(): List<String> {
        val r = RootShell.exec("ls -1 '$TOOLBOX_DIR' 2>/dev/null")
        return if (r.isSuccess) r.stdout.lines().map { it.trim() }.filter { it.isNotBlank() } else emptyList()
    }

    suspend fun readAllProps(): List<PropItem> = withContext(Dispatchers.IO) {
        val r = RootShell.exec("getprop", timeoutMs = 8_000L)
        if (!r.isSuccess) return@withContext emptyList()
        val regex = Regex("^\\[([^]]+)]: \\[(.*)]$")
        r.stdout.lines().mapNotNull { line ->
            val m = regex.matchEntire(line.trim()) ?: return@mapNotNull null
            PropItem(m.groupValues[1], m.groupValues[2])
        }.sortedBy { it.key }
    }

    suspend fun silenceMtkLogs(bufferSize: String = "8M"): ShellResult {
        val cmds = listOf(
            "log.tag.CamAp_TZServiceProxy" to "S",
            "log.tag.aegean_SchedCapHIDL" to "S",
            "log.tag.libPowerHal" to "S",
            "persist.logd.logpersistd" to "off",
            "persist.traced.enable" to "0"
        )
        for ((k, v) in cmds) {
            RootShell.setProp(k, v, useResetprop = true)
        }
        return RootShell.exec("logcat -G ${RootShell.shQuote(bufferSize)} 2>&1; echo 'تم ضبط حجم السجل على $bufferSize وكتم السجلات المزعجة.'")
    }

    suspend fun setLogcatBuffer(size: String): ShellResult {
        return RootShell.exec("logcat -G ${RootShell.shQuote(size)} 2>&1 && echo 'تم ضبط logcat buffer على $size'")
    }

    suspend fun runCleanup(): ShellResult {
        return RootShell.exec(
            """
            BEFORE=$(du -sk /data/tombstones /data/anr 2>/dev/null | awk '{s+=$1} END {print s+0}')
            rm -rf /data/tombstones/* /data/anr/* /data/system/dropbox/* 2>/dev/null
            AFTER=$(du -sk /data/tombstones /data/anr 2>/dev/null | awk '{s+=$1} END {print s+0}')
            sync
            echo 3 > /proc/sys/vm/drop_caches 2>/dev/null
            echo "تم تنظيف tombstones و anr و dropbox."
            echo "المساحة المحررة من السجلات: $((BEFORE - AFTER)) KB"
            echo "تم تفريغ ذاكرة التخزين المؤقت (RAM caches)."
            """.trimIndent(),
            timeoutMs = 15_000L
        )
    }

    suspend fun runFstrim(): ShellResult {
        return RootShell.exec(
            """
            if command -v fstrim >/dev/null 2>&1; then
                fstrim -v /data 2>&1
                fstrim -v /cache 2>&1 || true
            else
                sm fstrim 2>&1 || echo "أمر fstrim غير متوفر على الجهاز."
            fi
            """.trimIndent(),
            timeoutMs = 30_000L
        )
    }

    suspend fun setPrivateDns(mode: String, host: String = ""): ShellResult {
        val cmd = if (mode == "hostname" && host.isNotBlank()) {
            "settings put global private_dns_mode hostname && settings put global private_dns_specifier ${RootShell.shQuote(host)}"
        } else {
            "settings put global private_dns_mode ${RootShell.shQuote(mode)}"
        }
        return RootShell.exec(cmd)
    }

    suspend fun setAnimationScale(scale: String): ShellResult {
        val q = RootShell.shQuote(scale)
        return RootShell.exec(
            "settings put global window_animation_scale $q && settings put global transition_animation_scale $q && settings put global animator_duration_scale $q"
        )
    }

    suspend fun listMagiskModules(): List<MagiskModule> = withContext(Dispatchers.IO) {
        val r = RootShell.exec(
            """
            for d in /data/adb/modules/*; do
                [ -d "${'$'}d" ] || continue
                id=$(basename "${'$'}d")
                [ "${'$'}id" = "lost+found" ] && continue
                echo "===MOD:${'$'}id==="
                echo "PATH=${'$'}d"
                [ -f "${'$'}d/disable" ] && echo "ENABLED=0" || echo "ENABLED=1"
                [ -f "${'$'}d/remove" ] && echo "REMOVE=1" || echo "REMOVE=0"
                [ -f "${'$'}d/action.sh" ] && echo "HAS_ACTION=1" || echo "HAS_ACTION=0"
                [ -f "${'$'}d/service.sh" ] && echo "HAS_SERVICE=1" || echo "HAS_SERVICE=0"
                [ -f "${'$'}d/post-fs-data.sh" ] && echo "HAS_PFSD=1" || echo "HAS_PFSD=0"
                [ -f "${'$'}d/module.prop" ] && cat "${'$'}d/module.prop"
            done
            """.trimIndent(),
            timeoutMs = 8_000L
        )
        if (!r.isSuccess) return@withContext emptyList()

        val result = mutableListOf<MagiskModule>()
        var currentId = ""
        val kv = mutableMapOf<String, String>()

        fun flush() {
            if (currentId.isNotBlank()) {
                result += MagiskModule(
                    id = kv["id"]?.ifBlank { currentId } ?: currentId,
                    name = kv["name"]?.ifBlank { currentId } ?: currentId,
                    version = kv["version"].orEmpty().ifBlank { "-" },
                    author = kv["author"].orEmpty().ifBlank { "غير معروف" },
                    description = kv["description"].orEmpty(),
                    path = kv["PATH"].orEmpty(),
                    enabled = kv["ENABLED"] != "0",
                    markedRemove = kv["REMOVE"] == "1",
                    hasAction = kv["HAS_ACTION"] == "1",
                    hasService = kv["HAS_SERVICE"] == "1",
                    hasPostFsData = kv["HAS_PFSD"] == "1"
                )
            }
            kv.clear()
        }

        for (line in r.stdout.lines()) {
            val t = line.trim()
            if (t.startsWith("===MOD:") && t.endsWith("===")) {
                flush()
                currentId = t.removePrefix("===MOD:").removeSuffix("===")
            } else if (t.contains("=")) {
                val i = t.indexOf('=')
                kv[t.substring(0, i).trim()] = t.substring(i + 1).trim()
            }
        }
        flush()
        result.sortedBy { it.name.lowercase() }
    }

    suspend fun toggleModuleEnabled(mod: MagiskModule): ShellResult {
        val flag = RootShell.shQuote("${mod.path}/disable")
        return if (mod.enabled) RootShell.exec("touch $flag")
        else RootShell.exec("rm -f $flag")
    }

    suspend fun toggleModuleRemove(mod: MagiskModule): ShellResult {
        val flag = RootShell.shQuote("${mod.path}/remove")
        return if (mod.markedRemove) RootShell.exec("rm -f $flag")
        else RootShell.exec("touch $flag")
    }

    suspend fun runModuleAction(mod: MagiskModule): ShellResult {
        val path = RootShell.shQuote("${mod.path}/action.sh")
        return RootShell.exec("sh $path 2>&1", timeoutMs = 25_000L)
    }

    suspend fun listInstalledApps(context: Context): List<AppEntry> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val disabledSet = RootShell.exec("pm list packages -d 2>/dev/null")
            .stdout.lines()
            .map { it.removePrefix("package:").trim() }
            .filter { it.isNotBlank() }
            .toSet()

        val sysSet = RootShell.exec("pm list packages -s 2>/dev/null")
            .stdout.lines()
            .map { it.removePrefix("package:").trim() }
            .filter { it.isNotBlank() }
            .toSet()

        val allPkgs = RootShell.exec("pm list packages 2>/dev/null")
            .stdout.lines()
            .map { it.removePrefix("package:").trim() }
            .filter { it.isNotBlank() && it != context.packageName }
            .distinct()

        allPkgs.map { pkg ->
            val label = try {
                val ai = pm.getApplicationInfo(pkg, PackageManager.MATCH_DISABLED_COMPONENTS)
                pm.getApplicationLabel(ai).toString()
            } catch (_: Exception) {
                pkg.substringAfterLast('.')
            }
            val isSys = pkg in sysSet || try {
                val ai = pm.getApplicationInfo(pkg, 0)
                (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            } catch (_: Exception) { false }
            AppEntry(
                packageName = pkg,
                label = label,
                isSystem = isSys,
                isEnabled = pkg !in disabledSet
            )
        }.sortedWith(compareBy<AppEntry> { it.isEnabled.not() }.thenBy { it.label.lowercase() })
    }

    suspend fun setAppEnabled(pkg: String, enable: Boolean): ShellResult {
        val q = RootShell.shQuote(pkg)
        return if (enable) RootShell.exec("pm enable $q 2>&1")
        else RootShell.exec("pm disable-user --user 0 $q 2>&1")
    }

    suspend fun forceStopApp(pkg: String): ShellResult {
        return RootShell.exec("am force-stop ${RootShell.shQuote(pkg)} 2>&1")
    }

    suspend fun clearAppCache(pkg: String): ShellResult {
        if (!Regex("^[a-zA-Z0-9_.]+$").matches(pkg)) {
            return ShellResult(1, "", "اسم حزمة غير صالح.")
        }
        return RootShell.exec("rm -rf /data/data/$pkg/cache/* /data/user_de/0/$pkg/cache/* /sdcard/Android/data/$pkg/cache/* 2>/dev/null; echo 'تم تنظيف كاش $pkg'")
    }

    suspend fun powerAction(mode: String): ShellResult {
        val cmd = when (mode) {
            "reboot" -> "svc power reboot || reboot"
            "soft" -> "setprop ctl.restart zygote"
            "recovery" -> "svc power reboot recovery || reboot recovery"
            "bootloader" -> "svc power reboot bootloader || reboot bootloader"
            "fastbootd" -> "svc power reboot fastboot || reboot fastboot"
            "shutdown" -> "svc power shutdown || reboot -p"
            else -> "echo 'إجراء غير معروف'"
        }
        return RootShell.exec(cmd, timeoutMs = 8_000L)
    }

    suspend fun buildDiagnosticReport(rootInfo: RootInfo, s: SystemSnapshot, modules: List<MagiskModule>): String {
        val logTail = RootShell.exec("tail -n 40 '$SERVICE_LOG' 2>/dev/null").stdout.ifBlank { "(غير متوفر)" }
        return buildString {
            appendLine("=== تقرير تشخيص مدير الروت (X6837 Root Pro) ===")
            appendLine("الجهاز: ${s.manufacturer} ${s.deviceModel}")
            appendLine("الأندرويد: ${s.androidVersion} (SDK ${s.sdkInt})")
            appendLine("النواة: ${s.kernelVersion}")
            appendLine("المعالج/المنصة: ${s.soc}")
            appendLine("مدة التشغيل: ${s.uptime}")
            appendLine("الروت: ${rootInfo.manager} (${rootInfo.version}) | UID=${rootInfo.uid} | SELinux=${rootInfo.selinux}")
            appendLine("resetprop: ${rootInfo.resetpropPath ?: "غير موجود"}")
            appendLine()
            appendLine("--- خصائص الإقلاع ---")
            appendLine("ro.boot.verifiedbootstate = ${s.bootProps.verifiedBootState}")
            appendLine("ro.boot.vbmeta.device_state = ${s.bootProps.vbmetaDeviceState}")
            appendLine("ro.boot.flash.locked = ${s.bootProps.flashLocked}")
            appendLine("ro.warranty_bit = ${s.bootProps.warrantyBit}")
            appendLine("ro.product.model = ${s.bootProps.productModel}")
            appendLine("ro.build.fingerprint = ${s.bootProps.fingerprint}")
            appendLine()
            appendLine("--- الأنوية والنواة ---")
            s.cpuClusters.forEach {
                appendLine("${it.id} (${it.labelAr}): gov=${it.currentGovernor}, cur=${it.currentFreqKhz / 1000}MHz, min=${it.minFreqKhz / 1000}MHz, max=${it.maxFreqKhz / 1000}MHz")
            }
            appendLine("GPU: ${s.gpu.name} | gov=${s.gpu.currentGovernor}")
            appendLine("I/O: ${s.io.blockName} | sched=${s.io.currentScheduler} | read_ahead=${s.io.readAheadKb}KB")
            appendLine("RAM: ${s.vm.ramTotalMb - s.vm.ramAvailableMb}/${s.vm.ramTotalMb}MB | ZRAM: ${s.vm.zramUsedMb}/${s.vm.zramTotalMb}MB (${s.vm.zramAlgo}) | swappiness=${s.vm.swappiness}")
            appendLine("TCP: ${s.network.currentTcp} | DNS=${s.network.privateDnsMode} (${s.network.privateDnsSpecifier})")
            appendLine()
            appendLine("--- البطارية والحرارة ---")
            appendLine("البطارية: ${s.battery.level}% | ${s.battery.tempC}°C | ${s.battery.voltageMv}mV | ${s.battery.currentMa}mA | ${s.battery.status}")
            appendLine("حرارة المعالج: ${s.cpuTempC}°C | Thermal Throttling Disabled: ${s.thermal.isThrottlingDisabled}")
            appendLine("Bypass Charging مدعوم: ${s.battery.bypassSupported} | نشط: ${s.battery.bypassEnabled}")
            appendLine("Laya Battery Monitor: مثبت=${s.laya.installed} | يعمل=${s.laya.running}")
            appendLine()
            appendLine("--- الوحدات (${modules.size}) ---")
            modules.forEach {
                appendLine("- ${it.name} (${it.version}) [${if (it.enabled) "مفعّلة" else "معطّلة"}]")
            }
            appendLine()
            appendLine("--- آخر 40 سطراً من service.log ---")
            appendLine(logTail)
        }
    }
}
