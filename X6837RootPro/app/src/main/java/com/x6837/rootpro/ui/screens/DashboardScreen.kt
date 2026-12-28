package com.x6837.rootpro.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.x6837.rootpro.MainViewModel
import com.x6837.rootpro.core.RootInfo
import com.x6837.rootpro.data.SystemSnapshot
import com.x6837.rootpro.ui.components.*
import com.x6837.rootpro.ui.theme.*
import java.util.Locale

@Composable
fun DashboardScreen(
    rootInfo: RootInfo,
    snap: SystemSnapshot,
    moduleCount: Int,
    vm: MainViewModel
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Hero Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(
                    1.dp,
                    if (rootInfo.hasRoot) EmeraldPrimary.copy(alpha = 0.4f) else RedDanger.copy(alpha = 0.4f)
                ),
                color = Color.Transparent
            ) {
                Box(
                    modifier = Modifier
                        .background(
                            Brush.linearGradient(
                                if (rootInfo.hasRoot) listOf(Color(0xFF0E2C24), Color(0xFF0E1D29))
                                else listOf(Color(0xFF2B1316), Color(0xFF151920))
                            )
                        )
                        .padding(16.dp)
                ) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (rootInfo.hasRoot) EmeraldPrimary.copy(alpha = 0.18f)
                                            else RedDanger.copy(alpha = 0.18f)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (rootInfo.hasRoot) Icons.Rounded.VerifiedUser else Icons.Rounded.GppBad,
                                        contentDescription = null,
                                        tint = if (rootInfo.hasRoot) EmeraldBright else RedDanger,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = if (rootInfo.hasRoot) "صلاحية الروت مفعّلة" else "الروت غير متوفر",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontSize = 16.sp,
                                        color = TextPrimary
                                    )
                                    LtrText(
                                        text = if (rootInfo.hasRoot) "${rootInfo.manager} • ${rootInfo.version}" else "اضغط لإعادة الفحص",
                                        color = if (rootInfo.hasRoot) EmeraldBright else RedDanger,
                                        fontSize = 12
                                    )
                                }
                            }
                            StatusPill(
                                label = rootInfo.selinux,
                                color = if (rootInfo.selinux.equals("Enforcing", true)) CyanAccent else AmberWarn,
                                ltr = true
                            )
                        }

                        if (!rootInfo.hasRoot) {
                            Spacer(Modifier.height(12.dp))
                            Button(
                                onClick = { vm.initialize() },
                                colors = ButtonDefaults.buttonColors(containerColor = RedDanger, contentColor = Color.White),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("إعادة طلب صلاحية الروت")
                            }
                        } else {
                            Spacer(Modifier.height(14.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                HeroChip("${snap.bootProps.productModel}", "الطراز", Modifier.weight(1f))
                                HeroChip("Android ${snap.androidVersion}", "النظام", Modifier.weight(1f))
                                HeroChip("$moduleCount وحدة", "Magisk", Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // Live Metric Grid
        item {
            val ramUsedMb = (snap.vm.ramTotalMb - snap.vm.ramAvailableMb).coerceAtLeast(0L)
            val ramRatio = if (snap.vm.ramTotalMb > 0) ramUsedMb.toFloat() / snap.vm.ramTotalMb.toFloat() else 0f
            val bigCluster = snap.cpuClusters.lastOrNull()
            val cpuFreqMhz = (bigCluster?.currentFreqKhz ?: 0L) / 1000L
            val cpuMaxMhz = (bigCluster?.hwMaxFreqKhz ?: 0L) / 1000L
            val cpuRatio = if (cpuMaxMhz > 0) cpuFreqMhz.toFloat() / cpuMaxMhz.toFloat() else 0f

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricTile(
                        title = "المعالج",
                        value = if (cpuFreqMhz > 0) "$cpuFreqMhz MHz" else "-",
                        subtitle = "الحرارة: ${if (snap.cpuTempC > 0) String.format(Locale.US, "%.1f°C", snap.cpuTempC) else "-"}",
                        icon = Icons.Rounded.Memory,
                        accent = CyanAccent,
                        progress = cpuRatio,
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        title = "البطارية",
                        value = "${snap.battery.level}%",
                        subtitle = "${String.format(Locale.US, "%.1f°C", snap.battery.tempC)} • ${snap.battery.currentMa} mA",
                        icon = Icons.Rounded.BatteryChargingFull,
                        accent = if (snap.battery.tempC >= 41f) RedDanger else EmeraldPrimary,
                        progress = snap.battery.level / 100f,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricTile(
                        title = "الذاكرة RAM",
                        value = String.format(Locale.US, "%.1f GB", ramUsedMb / 1024f),
                        subtitle = "من ${String.format(Locale.US, "%.1f", snap.vm.ramTotalMb / 1024f)} GB • ZRAM ${snap.vm.zramUsedMb}MB",
                        icon = Icons.Rounded.Speed,
                        accent = AmberWarn,
                        progress = ramRatio,
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        title = "التخزين",
                        value = "${String.format(Locale.US, "%.1f", snap.storage.freeGb)} GB",
                        subtitle = "متاح من ${String.format(Locale.US, "%.0f", snap.storage.totalGb)} GB",
                        icon = Icons.Rounded.Storage,
                        accent = EmeraldBright,
                        progress = snap.storage.usedPercent / 100f,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Quick Power Profiles
        item {
            SectionCard(
                title = "أوضاع الأداء السريعة",
                icon = Icons.Rounded.Tune,
                iconTint = EmeraldPrimary
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ProfileCardButton(
                        title = "توفير",
                        icon = Icons.Rounded.Eco,
                        accent = EmeraldBright,
                        modifier = Modifier.weight(1f)
                    ) { vm.applyProfile("battery", "توفير الطاقة") }

                    ProfileCardButton(
                        title = "متوازن",
                        icon = Icons.Rounded.Balance,
                        accent = CyanAccent,
                        modifier = Modifier.weight(1f)
                    ) { vm.applyProfile("balanced", "متوازن") }

                    ProfileCardButton(
                        title = "ألعاب",
                        icon = Icons.Rounded.SportsEsports,
                        accent = AmberWarn,
                        modifier = Modifier.weight(1f)
                    ) { vm.applyProfile("gaming", "ألعاب") }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickActionChip("تنظيف الكاش", Icons.Rounded.CleaningServices, accent = CyanAccent) {
                        vm.runCleanup()
                    }
                    QuickActionChip("كتم سجلات MTK", Icons.Rounded.NotificationsOff, accent = EmeraldPrimary) {
                        vm.silenceMtkLogs("8M")
                    }
                    if (snap.backupExists) {
                        QuickActionChip("استعادة", Icons.Rounded.Restore, accent = AmberWarn) {
                            vm.applyProfile("restore", "استعادة الافتراضي")
                        }
                    }
                }
            }
        }

        // Boot & Attestation Props Card
        item {
            SectionCard(
                title = "حالة خصائص الإقلاع والحماية",
                icon = Icons.Rounded.Shield,
                iconTint = CyanAccent,
                trailing = {
                    if (snap.toolboxExists) {
                        StatusPill("x6837_toolbox", EmeraldPrimary, ltr = true)
                    }
                }
            ) {
                KeyValueRow(
                    "ro.boot.verifiedbootstate",
                    snap.bootProps.verifiedBootState,
                    valueColor = if (snap.bootProps.verifiedBootState == "green") EmeraldBright else AmberWarn
                )
                KeyValueRow(
                    "ro.boot.vbmeta.device_state",
                    snap.bootProps.vbmetaDeviceState,
                    valueColor = if (snap.bootProps.vbmetaDeviceState == "locked") EmeraldBright else AmberWarn
                )
                KeyValueRow(
                    "ro.boot.flash.locked",
                    snap.bootProps.flashLocked,
                    valueColor = if (snap.bootProps.flashLocked == "1") EmeraldBright else AmberWarn
                )
                KeyValueRow("ro.warranty_bit", snap.bootProps.warrantyBit)
                KeyValueRow("الطراز النشط (model)", snap.bootProps.productModel)
                if (snap.bootProps.originalModelHint.isNotBlank()) {
                    KeyValueRow("الطراز الأصلي (من السجل)", snap.bootProps.originalModelHint, valueColor = TextSecondary)
                }
                KeyValueRow("عداد الإقلاع (boot_count)", snap.bootCount)
            }
        }

        // Device Specs Summary
        item {
            SectionCard(
                title = "معلومات الجهاز والنواة",
                icon = Icons.Rounded.PhoneAndroid,
                iconTint = AmberWarn,
                trailing = {
                    TextButton(
                        onClick = { vm.exportDiagnosticReport() },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Icon(Icons.Rounded.Share, null, modifier = Modifier.size(16.dp), tint = CyanAccent)
                        Spacer(Modifier.width(4.dp))
                        Text("تقرير", color = CyanAccent, fontSize = 12.sp)
                    }
                }
            ) {
                KeyValueRow("الشركة", snap.manufacturer)
                KeyValueRow("إصدار أندرويد", "${snap.androidVersion} (SDK ${snap.sdkInt})")
                KeyValueRow("إصدار النواة", snap.kernelVersion)
                KeyValueRow("المعالج / المنصة", snap.soc)
                KeyValueRow("مدة التشغيل", snap.uptime, ltrValue = false)
                KeyValueRow("أداة resetprop", rootInfo.resetpropPath ?: "غير موجود", valueColor = if (rootInfo.resetpropPath != null) EmeraldBright else AmberWarn)
                KeyValueRow(
                    "سكربت الإقلاع المحمي",
                    when {
                        snap.bootScriptDisabled -> "موقوف تلقائياً (حماية Bootloop)"
                        snap.bootScriptInstalled -> "مثبّت ونشط"
                        else -> "غير مفعّل"
                    },
                    ltrValue = false,
                    valueColor = when {
                        snap.bootScriptDisabled -> RedDanger
                        snap.bootScriptInstalled -> EmeraldBright
                        else -> TextSecondary
                    }
                )
            }
        }
    }
}

@Composable
private fun HeroChip(value: String, label: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = Color(0x660A0E12),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, Color(0x33FFFFFF))
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)) {
            Text(label, fontSize = 10.sp, color = TextSecondary, maxLines = 1)
            LtrText(value, fontSize = 11, color = TextPrimary, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ProfileCardButton(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        color = accent.copy(alpha = 0.12f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(icon, null, tint = accent, modifier = Modifier.size(22.dp))
            Text(title, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
        }
    }
}
