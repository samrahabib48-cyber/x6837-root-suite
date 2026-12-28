package com.x6837.rootpro.data

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import com.x6837.rootpro.core.RootShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

object DeviceInspector {

    suspend fun collectSnapshot(context: Context): SystemSnapshot = withContext(Dispatchers.IO) {
        val battery = readBattery(context)
        val storage = readStorage()

        val raw = RootShell.exec(
            """
            echo "===INFO==="
            echo "KERNEL=$(uname -r)"
            echo "SOC=$(getprop ro.board.platform)/$(getprop ro.hardware)/$(getprop ro.soc.model)"
            echo "UPTIME=$(uptime -p 2>/dev/null || cat /proc/uptime)"
            echo "BOOT_COUNT=$(settings get global boot_count 2>/dev/null || echo 0)"
            echo "VBS=$(getprop ro.boot.verifiedbootstate)"
            echo "VBM=$(getprop ro.boot.vbmeta.device_state)"
            echo "FLK=$(getprop ro.boot.flash.locked)"
            echo "WAR=$(getprop ro.warranty_bit)"
            echo "MDL=$(getprop ro.product.model)"
            echo "DBG=$(getprop ro.debuggable)"
            echo "FPR=$(getprop ro.build.fingerprint)"
            echo "ORG_MDL=$(grep -m1 'ro.product.model (' /data/adb/x6837_toolbox/service.log 2>/dev/null | sed -n 's/.*(\([^->]*\)->.*/\1/p' | xargs)"

            echo "===TEMP==="
            for z in /sys/class/thermal/thermal_zone*; do
                [ -r "${'$'}z/temp" ] || continue
                t=$(cat "${'$'}z/type" 2>/dev/null)
                v=$(cat "${'$'}z/temp" 2>/dev/null)
                echo "${'$'}t|${'$'}v"
            done

            echo "===CPU==="
            for p in /sys/devices/system/cpu/cpufreq/policy*; do
                [ -d "${'$'}p" ] || continue
                echo "POL|${'$'}p|$(cat ${'$'}p/related_cpus 2>/dev/null)|$(cat ${'$'}p/scaling_cur_freq 2>/dev/null)|$(cat ${'$'}p/scaling_min_freq 2>/dev/null)|$(cat ${'$'}p/scaling_max_freq 2>/dev/null)|$(cat ${'$'}p/cpuinfo_min_freq 2>/dev/null)|$(cat ${'$'}p/cpuinfo_max_freq 2>/dev/null)|$(cat ${'$'}p/scaling_governor 2>/dev/null)|$(cat ${'$'}p/scaling_available_governors 2>/dev/null)|$(cat ${'$'}p/scaling_available_frequencies 2>/dev/null)"
            done

            echo "===GPU==="
            for g in /sys/class/kgsl/kgsl-3d0/devfreq /sys/class/devfreq/*mali* /sys/class/devfreq/*gpu* /sys/class/devfreq/*ged* /sys/class/devfreq/13000000.*; do
                if [ -r "${'$'}g/governor" ]; then
                    echo "GPU|${'$'}g|$(cat ${'$'}g/cur_freq 2>/dev/null)|$(cat ${'$'}g/governor 2>/dev/null)|$(cat ${'$'}g/available_governors 2>/dev/null)"
                    break
                fi
            done

            echo "===IO==="
            for b in sda mmcblk0 sdb dm-0; do
                if [ -r "/sys/block/${'$'}b/queue/scheduler" ]; then
                    echo "IO|${'$'}b|/sys/block/${'$'}b/queue/scheduler|/sys/block/${'$'}b/queue/read_ahead_kb|$(cat /sys/block/${'$'}b/queue/scheduler 2>/dev/null)|$(cat /sys/block/${'$'}b/queue/read_ahead_kb 2>/dev/null)"
                    break
                fi
            done

            echo "===VM==="
            awk '/MemTotal:|MemAvailable:|SwapTotal:|SwapFree:/{print $1$2}' /proc/meminfo
            echo "ZALG=$(cat /sys/block/zram0/comp_algorithm 2>/dev/null)"
            echo "SWAP=$(cat /proc/sys/vm/swappiness 2>/dev/null)"
            echo "VFS=$(cat /proc/sys/vm/vfs_cache_pressure 2>/dev/null)"
            echo "DIRTY=$(cat /proc/sys/vm/dirty_ratio 2>/dev/null)"
            echo "DIRTYBG=$(cat /proc/sys/vm/dirty_background_ratio 2>/dev/null)"

            echo "===NET==="
            echo "TCP=$(cat /proc/sys/net/ipv4/tcp_congestion_control 2>/dev/null)"
            echo "TCP_AVAIL=$(cat /proc/sys/net/ipv4/tcp_available_congestion_control 2>/dev/null)"
            echo "DNS_MODE=$(settings get global private_dns_mode 2>/dev/null)"
            echo "DNS_SPEC=$(settings get global private_dns_specifier 2>/dev/null)"
            echo "WSCAN=$(settings get global wifi_scan_always_enabled 2>/dev/null)"

            echo "===ANIM==="
            echo "AW=$(settings get global window_animation_scale 2>/dev/null)"
            echo "AT=$(settings get global transition_animation_scale 2>/dev/null)"
            echo "AD=$(settings get global animator_duration_scale 2>/dev/null)"

            echo "===LOGS==="
            echo "LOGBUF=$(logcat -g 2>/dev/null | head -n 1 | sed -n 's/.*size is \([^ ]*\).*/\1/p')"
            echo "LOGP=$(getprop persist.logd.logpersistd)"
            echo "TAG1=$(getprop log.tag.CamAp_TZServiceProxy)"
            echo "TAG2=$(getprop log.tag.aegean_SchedCapHIDL)"
            echo "TAG3=$(getprop log.tag.libPowerHal)"

            echo "===THERMAL==="
            for s in thermald thermal_core thermal-engine mi_thermald tran_thermal; do
                if [ "$(getprop init.svc.${'$'}s)" = "running" ] || pgrep -f "${'$'}s" >/dev/null 2>&1; then
                    echo "RUN:${'$'}s"
                elif getprop init.svc.${'$'}s | grep -qE 'stopped|running'; then
                    echo "DET:${'$'}s"
                fi
            done

            echo "===LAYA==="
            LPID=$(pgrep -f 'laya' 2>/dev/null | head -n 1)
            [ -n "${'$'}LPID" ] && echo "LPID=${'$'}LPID"
            ls -d /data/adb/modules/*laya* /data/adb/modules/*Laya* /system/bin/*laya* /vendor/bin/*laya* 2>/dev/null | head -n 1 | sed 's/^/LMOD=/'

            echo "===BYPASS==="
            for f in \
                /sys/class/power_supply/battery/input_suspend \
                /sys/class/power_supply/battery/charging_enabled \
                /sys/class/power_supply/battery/battery_charging_enabled \
                /sys/class/power_supply/battery/mmi_charging_enable \
                /sys/class/power_supply/mtk-master-charger/input_suspend \
                /sys/class/power_supply/primary_chg/input_suspend \
                /sys/class/power_supply/battery/tran_bypass \
                /sys/class/power_supply/battery/bypass_charging; do
                if [ -e "${'$'}f" ]; then
                    echo "BP|${'$'}f|$(cat ${'$'}f 2>/dev/null)"
                    break
                fi
            done

            echo "===FLAGS==="
            [ -d /data/adb/x6837_toolbox ] && echo "TB=1" || echo "TB=0"
            [ -f /data/adb/service.d/99_x6837_rootpro.sh ] && echo "BS=1" || echo "BS=0"
            [ -f /data/adb/x6837_rootpro/boot_disabled ] && echo "BSD=1" || echo "BSD=0"
            [ -f /data/adb/x6837_rootpro/backup.conf ] && echo "BK=1" || echo "BK=0"
            """.trimIndent(),
            timeoutMs = 10_000L
        )

        val sections = parseSections(raw.stdout)
        val info = parseKv(sections["INFO"].orEmpty())
        val vmKv = parseKv(sections["VM"].orEmpty())
        val netKv = parseKv(sections["NET"].orEmpty())
        val animKv = parseKv(sections["ANIM"].orEmpty())
        val logKv = parseKv(sections["LOGS"].orEmpty())
        val layaKv = parseKv(sections["LAYA"].orEmpty())
        val flagKv = parseKv(sections["FLAGS"].orEmpty())

        val cpuTemp = parseCpuTemp(sections["TEMP"].orEmpty())
        val clusters = parseCpuClusters(sections["CPU"].orEmpty())
        val gpu = parseGpu(sections["GPU"].orEmpty())
        val io = parseIo(sections["IO"].orEmpty())
        val thermal = parseThermal(sections["THERMAL"].orEmpty())
        val updatedBattery = applyBypassInfo(battery, sections["BYPASS"].orEmpty())

        val memTotalKb = vmKv["MemTotal:"]?.toLongOrNull() ?: 0L
        val memAvailKb = vmKv["MemAvailable:"]?.toLongOrNull() ?: 0L
        val swapTotalKb = vmKv["SwapTotal:"]?.toLongOrNull() ?: 0L
        val swapFreeKb = vmKv["SwapFree:"]?.toLongOrNull() ?: 0L
        val zramAlgoRaw = vmKv["ZALG"].orEmpty()
        val zramAlgo = Regex("\\[([^]]+)]").find(zramAlgoRaw)?.groupValues?.getOrNull(1)
            ?: zramAlgoRaw.ifBlank { "-" }

        val uptimeRaw = info["UPTIME"].orEmpty()
        val uptimeFormatted = formatUptime(uptimeRaw)

        val socRaw = info["SOC"].orEmpty().trim('/').replace("//", "/")

        val layaPid = layaKv["LPID"].orEmpty()
        val layaMod = layaKv["LMOD"].orEmpty()

        SystemSnapshot(
            deviceModel = Build.MODEL,
            manufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() },
            androidVersion = Build.VERSION.RELEASE ?: "-",
            sdkInt = Build.VERSION.SDK_INT,
            kernelVersion = info["KERNEL"].orEmpty().ifBlank { System.getProperty("os.version") ?: "-" },
            soc = socRaw.ifBlank { Build.HARDWARE ?: "-" },
            uptime = uptimeFormatted,
            cpuTempC = cpuTemp,
            bootCount = info["BOOT_COUNT"].orEmpty().ifBlank { "0" },
            cpuClusters = clusters,
            gpu = gpu,
            io = io,
            battery = updatedBattery,
            thermal = thermal,
            laya = LayaInfo(
                installed = layaPid.isNotBlank() || layaMod.isNotBlank(),
                running = layaPid.isNotBlank(),
                pid = layaPid,
                binaryOrModule = layaMod
            ),
            vm = VmInfo(
                ramTotalMb = memTotalKb / 1024L,
                ramAvailableMb = memAvailKb / 1024L,
                zramTotalMb = swapTotalKb / 1024L,
                zramUsedMb = ((swapTotalKb - swapFreeKb).coerceAtLeast(0L)) / 1024L,
                zramAlgo = zramAlgo,
                swappiness = vmKv["SWAP"]?.toIntOrNull() ?: 60,
                vfsCachePressure = vmKv["VFS"]?.toIntOrNull() ?: 100,
                dirtyRatio = vmKv["DIRTY"]?.toIntOrNull() ?: 20,
                dirtyBackgroundRatio = vmKv["DIRTYBG"]?.toIntOrNull() ?: 10
            ),
            network = NetworkInfo(
                currentTcp = netKv["TCP"].orEmpty().ifBlank { "cubic" },
                availableTcp = netKv["TCP_AVAIL"].orEmpty().split(" ").filter { it.isNotBlank() },
                privateDnsMode = netKv["DNS_MODE"].orEmpty().ifBlank { "opportunistic" },
                privateDnsSpecifier = netKv["DNS_SPEC"].orEmpty().let { if (it == "null") "" else it },
                wifiScanAlwaysEnabled = netKv["WSCAN"] == "1"
            ),
            storage = storage,
            bootProps = BootPropsStatus(
                verifiedBootState = info["VBS"].orEmpty().ifBlank { "-" },
                vbmetaDeviceState = info["VBM"].orEmpty().ifBlank { "-" },
                flashLocked = info["FLK"].orEmpty().ifBlank { "-" },
                warrantyBit = info["WAR"].orEmpty().ifBlank { "-" },
                productModel = info["MDL"].orEmpty().ifBlank { Build.MODEL },
                originalModelHint = info["ORG_MDL"].orEmpty(),
                debuggable = info["DBG"].orEmpty().ifBlank { "-" },
                fingerprint = info["FPR"].orEmpty().ifBlank { Build.FINGERPRINT }
            ),
            logStatus = LogStatus(
                bufferSize = logKv["LOGBUF"].orEmpty().ifBlank { "-" },
                logPersist = logKv["LOGP"].orEmpty().ifBlank { "default" },
                camApTag = logKv["TAG1"].orEmpty().ifBlank { "افتراضي" },
                aegeanTag = logKv["TAG2"].orEmpty().ifBlank { "افتراضي" },
                powerHalTag = logKv["TAG3"].orEmpty().ifBlank { "افتراضي" }
            ),
            animWindow = animKv["AW"].orEmpty().ifBlank { "1.0" }.let { if (it == "null") "1.0" else it },
            animTransition = animKv["AT"].orEmpty().ifBlank { "1.0" }.let { if (it == "null") "1.0" else it },
            animDuration = animKv["AD"].orEmpty().ifBlank { "1.0" }.let { if (it == "null") "1.0" else it },
            bootScriptInstalled = flagKv["BS"] == "1",
            bootScriptDisabled = flagKv["BSD"] == "1",
            toolboxExists = flagKv["TB"] == "1",
            backupExists = flagKv["BK"] == "1"
        )
    }

    private fun readBattery(context: Context): BatteryInfo {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: 0
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (scale > 0) (level * 100) / scale else 0
        val tempC = (intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        val voltageMv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val statusCode = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN) ?: 0
        val healthCode = intent?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN) ?: 0
        val tech = intent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY).orEmpty().ifBlank { "Li-ion" }

        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val rawCurrent = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
        val currentMa = if (abs(rawCurrent) > 10_000) rawCurrent / 1000 else rawCurrent

        val statusAr = when (statusCode) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "جاري الشحن"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "قيد التفريغ"
            BatteryManager.BATTERY_STATUS_FULL -> "ممتلئة"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "لا تشحن"
            else -> "غير معروف"
        }
        val healthAr = when (healthCode) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "ممتازة"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "حرارة مرتفعة"
            BatteryManager.BATTERY_HEALTH_DEAD -> "تالفة"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "جهد مرتفع"
            BatteryManager.BATTERY_HEALTH_COLD -> "باردة"
            else -> "غير معروفة"
        }

        return BatteryInfo(
            level = pct,
            tempC = tempC,
            voltageMv = voltageMv,
            currentMa = currentMa,
            status = statusAr,
            health = healthAr,
            technology = tech,
            isCharging = statusCode == BatteryManager.BATTERY_STATUS_CHARGING || statusCode == BatteryManager.BATTERY_STATUS_FULL,
            bypassSupported = false,
            bypassNode = null,
            bypassValueOn = "1",
            bypassValueOff = "0",
            bypassEnabled = false,
            bypassHint = "لم يُكتشف مسار شحن مباشر قياسي على هذا الجهاز."
        )
    }

    private fun applyBypassInfo(base: BatteryInfo, lines: List<String>): BatteryInfo {
        val bp = lines.firstOrNull { it.startsWith("BP|") } ?: return base
        val parts = bp.split("|")
        val path = parts.getOrNull(1) ?: return base
        val value = parts.getOrNull(2).orEmpty().trim()
        val inverted = path.contains("charging_enabled") || path.contains("charging_enable")
        val onVal = if (inverted) "0" else "1"
        val offVal = if (inverted) "1" else "0"
        val enabled = value == onVal
        return base.copy(
            bypassSupported = true,
            bypassNode = path,
            bypassValueOn = onVal,
            bypassValueOff = offVal,
            bypassEnabled = enabled,
            bypassHint = "لا تنسَ إطفاء الشحن المباشر قبل فصل كابل الشاحن."
        )
    }

    private fun readStorage(): StorageInfo {
        return try {
            val stat = StatFs(Environment.getDataDirectory().path)
            val total = stat.blockCountLong * stat.blockSizeLong
            val free = stat.availableBlocksLong * stat.blockSizeLong
            val totalGb = total / (1024f * 1024f * 1024f)
            val freeGb = free / (1024f * 1024f * 1024f)
            val usedPct = if (total > 0) (((total - free) * 100) / total).toInt() else 0
            StorageInfo(totalGb, freeGb, usedPct)
        } catch (_: Exception) {
            StorageInfo(0f, 0f, 0)
        }
    }

    private fun parseSections(output: String): Map<String, List<String>> {
        val map = mutableMapOf<String, MutableList<String>>()
        var current = ""
        for (line in output.lines()) {
            val trimmed = line.trim()
            if (trimmed.startsWith("===") && trimmed.endsWith("===")) {
                current = trimmed.removePrefix("===").removeSuffix("===")
                map.getOrPut(current) { mutableListOf() }
            } else if (current.isNotEmpty() && trimmed.isNotEmpty()) {
                map.getOrPut(current) { mutableListOf() }.add(trimmed)
            }
        }
        return map
    }

    private fun parseKv(lines: List<String>): Map<String, String> {
        val map = mutableMapOf<String, String>()
        for (line in lines) {
            val idx = line.indexOf('=')
            if (idx > 0) {
                map[line.substring(0, idx).trim()] = line.substring(idx + 1).trim()
            } else {
                val parts = line.split(Regex("\\s+"), limit = 2)
                if (parts.size == 2 && parts[0].endsWith(":")) {
                    map[parts[0]] = parts[1].trim()
                }
            }
        }
        return map
    }

    private fun parseCpuTemp(lines: List<String>): Float {
        var best = 0f
        for (line in lines) {
            val parts = line.split("|")
            val type = parts.getOrNull(0).orEmpty().lowercase()
            val rawVal = parts.getOrNull(1)?.toFloatOrNull() ?: continue
            val c = when {
                rawVal > 1000f -> rawVal / 1000f
                rawVal > 150f -> rawVal / 10f
                else -> rawVal
            }
            if (c !in 15f..115f) continue
            if (type.contains("cpu") || type.contains("soc") || type.contains("ap_") || type.contains("tsens") || type.contains("mtk")) {
                if (c > best) best = c
            } else if (best == 0f) {
                best = c
            }
        }
        return best
    }

    private fun parseCpuClusters(lines: List<String>): List<CpuCluster> {
        val rawList = lines.filter { it.startsWith("POL|") }.mapNotNull { line ->
            val p = line.split("|")
            if (p.size < 10) return@mapNotNull null
            val path = p[1]
            val id = path.substringAfterLast('/')
            CpuCluster(
                id = id,
                labelAr = "",
                policyPath = path,
                relatedCpus = p[2],
                currentFreqKhz = p[3].toLongOrNull() ?: 0L,
                minFreqKhz = p[4].toLongOrNull() ?: 0L,
                maxFreqKhz = p[5].toLongOrNull() ?: 0L,
                hwMinFreqKhz = p[6].toLongOrNull() ?: 0L,
                hwMaxFreqKhz = p[7].toLongOrNull() ?: 0L,
                currentGovernor = p[8].ifBlank { "-" },
                availableGovernors = p[9].split(" ").filter { it.isNotBlank() }.distinct(),
                availableFreqsKhz = p.getOrNull(10).orEmpty().split(" ").mapNotNull { it.toLongOrNull() }.distinct().sorted()
            )
        }.sortedBy { it.hwMaxFreqKhz }

        return rawList.mapIndexed { index, cluster ->
            val label = when {
                rawList.size == 1 -> "الأنوية"
                rawList.size == 2 && index == 0 -> "الأنوية الصغيرة (Little)"
                rawList.size == 2 && index == 1 -> "الأنوية الكبيرة (Big)"
                rawList.size >= 3 && index == 0 -> "الأنوية الصغيرة (Little)"
                rawList.size >= 3 && index == rawList.lastIndex -> "الأنوية الفائقة (Prime)"
                else -> "الأنوية المتوسطة (Big)"
            }
            cluster.copy(labelAr = label)
        }
    }

    private fun parseGpu(lines: List<String>): GpuInfo {
        val line = lines.firstOrNull { it.startsWith("GPU|") }
            ?: return GpuInfo("GPU", "", 0, "غير متوفر", emptyList(), false)
        val p = line.split("|")
        val path = p.getOrNull(1).orEmpty()
        return GpuInfo(
            name = path.substringAfterLast('/').ifBlank { "GPU" },
            nodePath = path,
            currentFreqHz = p.getOrNull(2)?.toLongOrNull() ?: 0L,
            currentGovernor = p.getOrNull(3).orEmpty().ifBlank { "-" },
            availableGovernors = p.getOrNull(4).orEmpty().split(" ").filter { it.isNotBlank() }.distinct(),
            supported = path.isNotBlank()
        )
    }

    private fun parseIo(lines: List<String>): IoInfo {
        val line = lines.firstOrNull { it.startsWith("IO|") }
            ?: return IoInfo("sda", "", "", "غير متوفر", emptyList(), 128, false)
        val p = line.split("|")
        val schedRaw = p.getOrNull(4).orEmpty()
        val current = Regex("\\[([^]]+)]").find(schedRaw)?.groupValues?.getOrNull(1) ?: "-"
        val avail = schedRaw.split(" ").map { it.trim('[', ']', ' ') }.filter { it.isNotBlank() }.distinct()
        return IoInfo(
            blockName = p.getOrNull(1).orEmpty(),
            schedulerPath = p.getOrNull(2).orEmpty(),
            readAheadPath = p.getOrNull(3).orEmpty(),
            currentScheduler = current,
            availableSchedulers = avail,
            readAheadKb = p.getOrNull(5)?.toIntOrNull() ?: 128,
            supported = avail.isNotEmpty()
        )
    }

    private fun parseThermal(lines: List<String>): ThermalInfo {
        val running = lines.filter { it.startsWith("RUN:") }.map { it.removePrefix("RUN:") }
        val detected = lines.map { it.substringAfter(':') }.distinct()
        return ThermalInfo(
            runningServices = running,
            allDetectedServices = detected,
            isThrottlingDisabled = detected.isNotEmpty() && running.isEmpty()
        )
    }

    private fun formatUptime(raw: String): String {
        if (raw.startsWith("up ")) {
            return raw.removePrefix("up ")
                .replace("days", "يوم")
                .replace("day", "يوم")
                .replace("hours", "ساعة")
                .replace("hour", "ساعة")
                .replace("minutes", "دقيقة")
                .replace("minute", "دقيقة")
                .replace(",", " و")
        }
        val secs = raw.substringBefore(' ').toDoubleOrNull()?.toLong() ?: return "-"
        val d = secs / 86400
        val h = (secs % 86400) / 3600
        val m = (secs % 3600) / 60
        return buildString {
            if (d > 0) append("$d يوم ")
            if (h > 0) append("$h س ")
            append("$m د")
        }.trim()
    }
}
