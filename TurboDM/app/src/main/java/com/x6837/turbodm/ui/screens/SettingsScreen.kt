package com.x6837.turbodm.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.x6837.turbodm.data.DEFAULT_UA
import com.x6837.turbodm.data.DmSettings
import com.x6837.turbodm.service.DownloadManagerHub
import com.x6837.turbodm.ui.theme.*
import java.io.File

@Composable
fun SettingsScreen(
    settings: DmSettings,
    onCopy: (String) -> Unit
) {
    var threads by remember(settings) { mutableFloatStateOf(settings.defaultThreads.toFloat()) }
    var concurrent by remember(settings) { mutableFloatStateOf(settings.maxConcurrent.toFloat()) }
    var wifiOnly by remember(settings) { mutableStateOf(settings.wifiOnly) }
    var autoClip by remember(settings) { mutableStateOf(settings.autoDetectClipboard) }
    var exportPublic by remember(settings) { mutableStateOf(settings.autoExportPublicDownloads) }
    var ua by remember(settings) { mutableStateOf(settings.userAgent) }

    val hasTermuxYtdlp = remember {
        File("/data/data/com.termux/files/usr/bin/yt-dlp").exists()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            DmCard("السرعة والمسارات المتوازية", Icons.Rounded.Speed) {
                Text("عدد المسارات الافتراضي لكل ملف: ${threads.toInt()}", fontSize = 13.sp, color = TurboAmber, fontWeight = FontWeight.SemiBold)
                Slider(
                    value = threads,
                    onValueChange = { threads = it },
                    valueRange = 1f..16f,
                    steps = 14,
                    colors = SliderDefaults.colors(thumbColor = TurboOrange, activeTrackColor = TurboOrange)
                )
                Spacer(Modifier.height(6.dp))
                Text("التحميلات المتزامنة معاً: ${concurrent.toInt()}", fontSize = 13.sp, color = CyanAccent, fontWeight = FontWeight.SemiBold)
                Slider(
                    value = concurrent,
                    onValueChange = { concurrent = it },
                    valueRange = 1f..6f,
                    steps = 4,
                    colors = SliderDefaults.colors(thumbColor = CyanAccent, activeTrackColor = CyanAccent)
                )
                Spacer(Modifier.height(8.dp))
                SwitchRow("التحميل عبر Wi-Fi فقط", "يوقف قائمة الانتظار عند استخدام بيانات الهاتف", wifiOnly) { wifiOnly = it }
                SwitchRow("اكتشاف الروابط من الحافظة", "يعرض شريط تحميل سريع عند نسخ أي رابط", autoClip) { autoClip = it }
                SwitchRow("حفظ تلقائي في Downloads/TurboDM", "لتظهر الملفات مباشرةً في المعرض ومدير الملفات", exportPublic) { exportPublic = it }
            }
        }

        item {
            DmCard("ترويسة المتصفح (User-Agent)", Icons.Rounded.Language) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        value = ua,
                        onValueChange = { ua = it },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { ua = DEFAULT_UA }) {
                        Text("Android Chrome", color = CyanAccent, fontSize = 12.sp)
                    }
                    TextButton(onClick = {
                        ua = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
                    }) {
                        Text("Desktop Chrome", color = TurboAmber, fontSize = 12.sp)
                    }
                }
                Button(
                    onClick = {
                        DownloadManagerHub.updateSettings(
                            DmSettings(
                                defaultThreads = threads.toInt(),
                                maxConcurrent = concurrent.toInt(),
                                wifiOnly = wifiOnly,
                                autoDetectClipboard = autoClip,
                                userAgent = ua.ifBlank { DEFAULT_UA },
                                autoExportPublicDownloads = exportPublic
                            )
                        )
                        DownloadManagerHub.postToast("تم حفظ الإعدادات.")
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TurboOrange, contentColor = BgObsidian),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Save, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("حفظ جميع الإعدادات", fontWeight = FontWeight.Bold)
                }
            }
        }

        item {
            DmCard("دعم مواقع الفيديو المعقّدة (yt-dlp)", Icons.Rounded.VideoLibrary) {
                Text(
                    if (hasTermuxYtdlp)
                        "تم اكتشاف yt-dlp داخل Termux على جهازك."
                    else
                        "بالنسبة للروابط المباشرة وبث HLS (m3u8) وملفات الأرشيف والصوتيات، يدعمها تربو داونلود مباشرةً مع كاشف الوسائط في المتصفح المدمج. أما منصات الفيديو الديناميكية المعقدة فيمكنك تنزيلها عبر yt-dlp في Termux.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { onCopy("pkg update && pkg install -y python ffmpeg && pip install -U yt-dlp") },
                    border = BorderStroke(1.dp, EmeraldAccent),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Rounded.ContentCopy, null, tint = EmeraldBright, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("نسخ أمر تثبيت yt-dlp في Termux", color = EmeraldBright, fontSize = 12.sp)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "ملاحظة: لا يدعم أي مدير تحميل تجاوز تشفير DRM (مثل Netflix/Spotify) أو أنظمة التحقق من البوتات.",
                    fontSize = 11.sp,
                    color = TextMuted
                )
            }
        }
    }
}

@Composable
private fun DmCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        color = BgSurface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(icon, null, tint = TurboOrange, modifier = Modifier.size(20.dp))
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, color = TextPrimary)
            Text(subtitle, fontSize = 11.sp, color = TextSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = TurboOrange)
        )
    }
}
