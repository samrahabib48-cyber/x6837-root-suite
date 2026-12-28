package com.x6837.rootpro.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.x6837.rootpro.MainViewModel
import com.x6837.rootpro.data.SystemSnapshot
import com.x6837.rootpro.ui.components.*
import com.x6837.rootpro.ui.theme.*

@Composable
fun ToolsScreen(
    snap: SystemSnapshot,
    terminalOutput: String,
    vm: MainViewModel,
    onOpenPowerMenu: () -> Unit
) {
    var cmdText by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Mini Root Terminal
        item {
            SectionCard(
                title = "سطر الأوامر (Root Terminal)",
                icon = Icons.Rounded.Terminal,
                iconTint = EmeraldPrimary,
                trailing = {
                    Row {
                        IconButton(onClick = { vm.copyToClipboard("Terminal", terminalOutput) }) {
                            Icon(Icons.Rounded.ContentCopy, null, tint = CyanAccent, modifier = Modifier.size(19.dp))
                        }
                        IconButton(onClick = { vm.clearTerminal() }) {
                            Icon(Icons.Rounded.DeleteOutline, null, tint = RedDanger, modifier = Modifier.size(19.dp))
                        }
                    }
                }
            ) {
                Surface(
                    color = BgObsidian,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                ) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(
                            text = terminalOutput,
                            color = EmeraldBright,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier
                                .verticalScroll(rememberScrollState())
                                .horizontalScroll(rememberScrollState())
                                .padding(10.dp)
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = cmdText,
                            onValueChange = { cmdText = it },
                            placeholder = { Text("id; getprop ro.product.model", fontSize = 12.sp) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Button(
                        onClick = {
                            vm.runTerminalCommand(cmdText)
                            cmdText = ""
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary, contentColor = BgObsidian),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(20.dp))
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    QuickActionChip("boot props") {
                        vm.runTerminalCommand("for p in ro.boot.verifiedbootstate ro.boot.vbmeta.device_state ro.boot.flash.locked ro.product.model; do echo \"\$p = \$(getprop \$p)\"; done")
                    }
                    QuickActionChip("df -h") { vm.runTerminalCommand("df -h /data /system") }
                    QuickActionChip("uptime") { vm.runTerminalCommand("uptime") }
                    QuickActionChip("ps top") { vm.runTerminalCommand("ps -A | head -n 25") }
                    QuickActionChip("dmesg") { vm.runTerminalCommand("dmesg | tail -n 25") }
                }
            }
        }

        // Cleanup & Storage
        item {
            SectionCard(
                title = "التنظيف وتحسين الذاكرة",
                icon = Icons.Rounded.CleaningServices,
                iconTint = CyanAccent
            ) {
                Text(
                    "يزيل ملفات الأعطال القديمة (tombstones / anr / dropbox) ويفرّغ كاش RAM دون المساس ببيانات تطبيقاتك.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuickActionChip("تنظيف النظام + RAM", Icons.Rounded.CleaningServices, accent = CyanAccent) {
                        vm.runCleanup()
                    }
                    QuickActionChip("تحسين التخزين (fstrim)", Icons.Rounded.Storage, accent = EmeraldPrimary) {
                        vm.runFstrim()
                    }
                }
            }
        }

        // Logcat & MTK Log Silencing
        item {
            SectionCard(
                title = "إدارة السجلات (Logcat / MTK)",
                icon = Icons.Rounded.BugReport,
                iconTint = AmberWarn
            ) {
                KeyValueRow("حجم Logcat Buffer", snap.logStatus.bufferSize)
                KeyValueRow("persist.logd.logpersistd", snap.logStatus.logPersist)
                KeyValueRow("CamAp_TZServiceProxy", snap.logStatus.camApTag, ltrValue = false)
                KeyValueRow("aegean_SchedCapHIDL", snap.logStatus.aegeanTag, ltrValue = false)
                KeyValueRow("libPowerHal", snap.logStatus.powerHalTag, ltrValue = false)
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    QuickActionChip("كتم الكل (8M)", Icons.Rounded.VolumeOff, accent = EmeraldPrimary) {
                        vm.silenceMtkLogs("8M")
                    }
                    listOf("256K", "1M", "4M", "8M", "16M").forEach { size ->
                        QuickActionChip(size, selected = snap.logStatus.bufferSize.equals(size, true)) {
                            vm.setLogcatBuffer(size)
                        }
                    }
                }
            }
        }

        // Private DNS
        item {
            SectionCard(
                title = "DNS خاص (حماية ومنع إعلانات)",
                icon = Icons.Rounded.Dns,
                iconTint = EmeraldBright
            ) {
                KeyValueRow(
                    "الوضع الحالي",
                    when (snap.network.privateDnsMode) {
                        "off" -> "موقوف"
                        "hostname" -> snap.network.privateDnsSpecifier.ifBlank { "مخصّص" }
                        else -> "تلقائي"
                    },
                    ltrValue = snap.network.privateDnsMode == "hostname"
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    QuickActionChip("تلقائي", selected = snap.network.privateDnsMode == "opportunistic") {
                        vm.setPrivateDns("opportunistic", labelAr = "تلقائي")
                    }
                    QuickActionChip("إيقاف", selected = snap.network.privateDnsMode == "off") {
                        vm.setPrivateDns("off", labelAr = "إيقاف")
                    }
                    QuickActionChip("AdGuard", selected = snap.network.privateDnsSpecifier.contains("adguard")) {
                        vm.setPrivateDns("hostname", "dns.adguard-dns.com", "AdGuard")
                    }
                    QuickActionChip("Cloudflare", selected = snap.network.privateDnsSpecifier.contains("cloudflare")) {
                        vm.setPrivateDns("hostname", "1dot1dot1dot1.cloudflare-dns.com", "Cloudflare")
                    }
                    QuickActionChip("Quad9", selected = snap.network.privateDnsSpecifier.contains("quad9")) {
                        vm.setPrivateDns("hostname", "dns.quad9.net", "Quad9")
                    }
                }
            }
        }

        // Animation Speed
        item {
            SectionCard(
                title = "سرعة حركات الواجهة",
                icon = Icons.Rounded.Animation,
                iconTint = CyanAccent
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("0", "0.5", "1.0", "1.5").forEach { s ->
                        QuickActionChip(
                            label = if (s == "0") "بدون حركة" else "${s}x",
                            selected = snap.animWindow == s || snap.animWindow == s.removeSuffix(".0")
                        ) { vm.setAnimationScale(s) }
                    }
                }
            }
        }

        // Diagnostics & Power Menu
        item {
            SectionCard(
                title = "التشخيص وإدارة الطاقة",
                icon = Icons.Rounded.Build,
                iconTint = AmberWarn
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuickActionChip("تصدير تقرير كامل", Icons.Rounded.Share, accent = CyanAccent) {
                        vm.exportDiagnosticReport()
                    }
                    QuickActionChip("إعادة تشغيل متقدمة", Icons.Rounded.PowerSettingsNew, accent = RedDanger) {
                        onOpenPowerMenu()
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "يعمل هذا التطبيق محلياً بالكامل بدون أي اتصال بالإنترنت أو جمع بيانات.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted
                )
            }
        }
    }
}
