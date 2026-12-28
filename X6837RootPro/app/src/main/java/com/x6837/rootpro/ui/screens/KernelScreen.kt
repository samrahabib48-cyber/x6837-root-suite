package com.x6837.rootpro.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.x6837.rootpro.MainViewModel
import com.x6837.rootpro.data.SystemSnapshot
import com.x6837.rootpro.ui.components.*
import com.x6837.rootpro.ui.theme.*
import java.util.Locale

@Composable
fun KernelScreen(
    snap: SystemSnapshot,
    vm: MainViewModel
) {
    var confirmThermalDisable by remember { mutableStateOf(false) }

    if (confirmThermalDisable) {
        ConfirmActionDialog(
            title = "تحذير حرارة مرتفعة!",
            message = "إيقاف التحكم الحراري (thermald) قد يؤدي إلى سخونة عالية، استنزاف أسرع للبطارية، وإجهاد العتاد. سيُعاد التفعيل تلقائياً عند إعادة التشغيل. هل تريد المتابعة؟",
            confirmLabel = "إيقاف مؤقت",
            isDanger = true,
            onConfirm = { vm.setThermalDisabled(true) },
            onDismiss = { confirmThermalDisable = false }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Boot script protection
        item {
            SectionCard(
                title = "تطبيق الإعدادات عند الإقلاع",
                icon = Icons.Rounded.Security,
                iconTint = EmeraldPrimary,
                trailing = {
                    Switch(
                        checked = snap.bootScriptInstalled && !snap.bootScriptDisabled,
                        onCheckedChange = { vm.toggleBootScript(it) },
                        colors = SwitchDefaults.colors(checkedTrackColor = EmeraldPrimary)
                    )
                }
            ) {
                Text(
                    "يُحفظ سكربت مستقل في /data/adb/service.d/ مزوّد بعدّاد حماية ضد Bootloop (يتوقف تلقائياً بعد 3 محاولات إقلاع غير مكتملة).",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuickActionChip("عرض السكربت والسجل", Icons.Rounded.Description, accent = CyanAccent) {
                        vm.viewBootScript()
                    }
                    if (snap.backupExists) {
                        QuickActionChip("استعادة الأصل", Icons.Rounded.Restore, accent = AmberWarn) {
                            vm.applyProfile("restore", "استعادة الافتراضي")
                        }
                    }
                }
            }
        }

        // CPU Clusters
        items(snap.cpuClusters, key = { it.id }) { cluster ->
            SectionCard(
                title = cluster.labelAr,
                icon = Icons.Rounded.Memory,
                iconTint = CyanAccent,
                trailing = {
                    StatusPill("${cluster.currentFreqKhz / 1000} MHz", CyanAccent, ltr = true)
                }
            ) {
                Text(
                    "الأنوية: ${cluster.relatedCpus.ifBlank { cluster.id }}  •  المدى العتادي: ${cluster.hwMinFreqKhz / 1000}–${cluster.hwMaxFreqKhz / 1000} MHz",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                OptionPickerRow(
                    label = "حاكم المعالج (Governor)",
                    currentValue = cluster.currentGovernor,
                    options = cluster.availableGovernors,
                    onSelect = { vm.setCpuGovernor(cluster, it) }
                )
                if (cluster.availableFreqsKhz.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    val freqOpts = cluster.availableFreqsKhz.map { it.toString() }
                    OptionPickerRow(
                        label = "أقل تردد (Min Freq)",
                        currentValue = cluster.minFreqKhz.toString(),
                        options = freqOpts,
                        onSelect = { it.toLongOrNull()?.let { f -> vm.setCpuMinFreq(cluster, f) } },
                        displayFormatter = { "${(it.toLongOrNull() ?: 0L) / 1000} MHz" }
                    )
                    Spacer(Modifier.height(6.dp))
                    OptionPickerRow(
                        label = "أعلى تردد (Max Freq)",
                        currentValue = cluster.maxFreqKhz.toString(),
                        options = freqOpts,
                        onSelect = { it.toLongOrNull()?.let { f -> vm.setCpuMaxFreq(cluster, f) } },
                        displayFormatter = { "${(it.toLongOrNull() ?: 0L) / 1000} MHz" }
                    )
                }
            }
        }

        // GPU & I/O
        item {
            SectionCard(
                title = "الرسوميات (GPU) والذاكرة الداخلية (I/O)",
                icon = Icons.Rounded.GraphicEq,
                iconTint = EmeraldBright
            ) {
                if (snap.gpu.supported) {
                    OptionPickerRow(
                        label = "GPU Governor",
                        currentValue = snap.gpu.currentGovernor,
                        options = snap.gpu.availableGovernors,
                        onSelect = { vm.setGpuGovernor(it) }
                    )
                    if (snap.gpu.currentFreqHz > 0) {
                        Spacer(Modifier.height(4.dp))
                        val mhz = if (snap.gpu.currentFreqHz > 1_000_000L) snap.gpu.currentFreqHz / 1_000_000L else snap.gpu.currentFreqHz / 1000L
                        KeyValueRow("تردد GPU الحالي", "$mhz MHz", valueColor = CyanAccent)
                    }
                } else {
                    Text("لم يُكتشف مسار devfreq قياسي للرسوميات على هذا الجهاز.", style = MaterialTheme.typography.bodySmall)
                }

                Spacer(Modifier.height(10.dp))
                if (snap.io.supported) {
                    OptionPickerRow(
                        label = "I/O Scheduler (${snap.io.blockName})",
                        currentValue = snap.io.currentScheduler,
                        options = snap.io.availableSchedulers,
                        onSelect = { vm.setIoScheduler(it) }
                    )
                    Spacer(Modifier.height(6.dp))
                    OptionPickerRow(
                        label = "حجم القراءة المسبقة (read_ahead)",
                        currentValue = snap.io.readAheadKb.toString(),
                        options = listOf("128", "256", "512", "1024", "2048"),
                        onSelect = { it.toIntOrNull()?.let { kb -> vm.setReadAhead(kb) } },
                        displayFormatter = { "$it KB" }
                    )
                } else {
                    Text("مسار مُجدوِل I/O غير مدعوم.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        // Battery, Bypass Charging & Laya
        item {
            SectionCard(
                title = "البطارية والشحن المباشر",
                icon = Icons.Rounded.BatteryChargingFull,
                iconTint = EmeraldPrimary
            ) {
                KeyValueRow("الحالة", snap.battery.status, ltrValue = false, valueColor = EmeraldBright)
                KeyValueRow("الحرارة / الجهد", "${String.format(Locale.US, "%.1f°C", snap.battery.tempC)} • ${snap.battery.voltageMv} mV")
                KeyValueRow("التيار اللحظي", "${snap.battery.currentMa} mA")
                KeyValueRow("الصحة / التقنية", "${snap.battery.health} • ${snap.battery.technology}", ltrValue = false)
                Spacer(Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("الشحن المباشر (Bypass Charging)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(snap.battery.bypassHint, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(
                        checked = snap.battery.bypassEnabled,
                        enabled = snap.battery.bypassSupported,
                        onCheckedChange = { vm.setBypassCharging(it) },
                        colors = SwitchDefaults.colors(checkedTrackColor = AmberWarn)
                    )
                }

                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = BorderSubtle)
                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Laya Battery Monitor", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            when {
                                snap.laya.running -> "يعمل الآن (PID ${snap.laya.pid})"
                                snap.laya.installed -> "مثبّت لكنه متوقف حالياً"
                                else -> "غير مكتشف على الجهاز"
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    StatusPill(
                        if (snap.laya.running) "نشط" else "متوقف",
                        if (snap.laya.running) EmeraldBright else TextMuted
                    )
                }
                if (snap.laya.installed) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QuickActionChip("تشغيل", Icons.Rounded.PlayArrow, accent = EmeraldPrimary) { vm.controlLaya("start") }
                        QuickActionChip("تجميد مؤقت", Icons.Rounded.Pause, accent = AmberWarn) { vm.controlLaya("suspend") }
                        QuickActionChip("استئناف", Icons.Rounded.Replay, accent = CyanAccent) { vm.controlLaya("resume") }
                    }
                }
            }
        }

        // Thermal Throttling
        item {
            SectionCard(
                title = "التحكم الحراري (Thermal Throttling)",
                icon = Icons.Rounded.Thermostat,
                iconTint = if (snap.thermal.isThrottlingDisabled) RedDanger else AmberWarn
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("تعطيل خنق الأداء الحراري", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (snap.thermal.allDetectedServices.isEmpty())
                                "لم تُكتشف خدمات thermald قياسية."
                            else
                                "الخدمات: ${snap.thermal.allDetectedServices.joinToString(", ")}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Switch(
                        checked = snap.thermal.isThrottlingDisabled,
                        enabled = snap.thermal.allDetectedServices.isNotEmpty(),
                        onCheckedChange = { wantDisable ->
                            if (wantDisable) confirmThermalDisable = true
                            else vm.setThermalDisabled(false)
                        },
                        colors = SwitchDefaults.colors(checkedTrackColor = RedDanger)
                    )
                }
                if (snap.thermal.isThrottlingDisabled) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "تنبيه: التحكم الحراري موقوف حالياً! راقب حرارة الجهاز.",
                        fontSize = 12.sp,
                        color = RedDanger,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // VM & Network TCP
        item {
            SectionCard(
                title = "الذاكرة الافتراضية (VM) والشبكة (TCP)",
                icon = Icons.Rounded.Tune,
                iconTint = CyanAccent
            ) {
                KeyValueRow("ZRAM", "${snap.vm.zramUsedMb} / ${snap.vm.zramTotalMb} MB (${snap.vm.zramAlgo})")
                Spacer(Modifier.height(6.dp))
                OptionPickerRow(
                    label = "Swappiness",
                    currentValue = snap.vm.swappiness.toString(),
                    options = listOf("10", "20", "40", "60", "80", "100"),
                    onSelect = { it.toIntOrNull()?.let { v -> vm.setVmParam("swappiness", v, "swappiness") } }
                )
                Spacer(Modifier.height(6.dp))
                OptionPickerRow(
                    label = "vfs_cache_pressure",
                    currentValue = snap.vm.vfsCachePressure.toString(),
                    options = listOf("50", "80", "100", "130", "160"),
                    onSelect = { it.toIntOrNull()?.let { v -> vm.setVmParam("vfs_cache_pressure", v, "vfs_cache_pressure") } }
                )
                Spacer(Modifier.height(6.dp))
                OptionPickerRow(
                    label = "TCP Congestion Control",
                    currentValue = snap.network.currentTcp,
                    options = snap.network.availableTcp.ifEmpty { listOf(snap.network.currentTcp) },
                    onSelect = { vm.setTcpAlgorithm(it) }
                )
            }
        }
    }
}
