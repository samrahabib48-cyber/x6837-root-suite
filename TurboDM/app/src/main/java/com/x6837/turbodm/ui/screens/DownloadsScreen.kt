package com.x6837.turbodm.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.x6837.turbodm.core.PublicExporter
import com.x6837.turbodm.data.*
import com.x6837.turbodm.service.DownloadManagerHub
import com.x6837.turbodm.ui.theme.*

@Composable
fun DownloadsScreen(
    tasks: List<DownloadTask>,
    settings: DmSettings,
    clipboardUrl: String?,
    onDismissClipboard: () -> Unit,
    onAddUrlClick: (String) -> Unit,
    onCopy: (String) -> Unit
) {
    val ctx = LocalContext.current
    var filter by remember { mutableIntStateOf(0) } // 0=all, 1=active, 2=paused/failed, 3=done
    var deleteTarget by remember { mutableStateOf<DownloadTask?>(null) }

    val totalSpeed = tasks.filter { it.status == DownloadStatus.DOWNLOADING }.sumOf { it.speedBytesPerSec }
    val activeCount = tasks.count { it.status in setOf(DownloadStatus.DOWNLOADING, DownloadStatus.PROBING, DownloadStatus.MERGING, DownloadStatus.QUEUED) }
    val doneCount = tasks.count { it.status == DownloadStatus.COMPLETED }

    val filtered = remember(tasks, filter) {
        when (filter) {
            1 -> tasks.filter { it.status in setOf(DownloadStatus.DOWNLOADING, DownloadStatus.PROBING, DownloadStatus.MERGING, DownloadStatus.QUEUED) }
            2 -> tasks.filter { it.status in setOf(DownloadStatus.PAUSED, DownloadStatus.FAILED) }
            3 -> tasks.filter { it.status == DownloadStatus.COMPLETED }
            else -> tasks
        }
    }

    deleteTarget?.let { t ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = BgSurface,
            title = { Text("حذف التحميل", style = MaterialTheme.typography.titleMedium) },
            text = { Text("هل تريد إزالة \"${t.fileName}\" من القائمة فقط أم حذف الملف أيضاً؟", style = MaterialTheme.typography.bodySmall) },
            confirmButton = {
                Button(
                    onClick = { DownloadManagerHub.remove(t.id, true); deleteTarget = null },
                    colors = ButtonDefaults.buttonColors(containerColor = RedDanger, contentColor = Color.White)
                ) { Text("حذف مع الملف") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { DownloadManagerHub.remove(t.id, false); deleteTarget = null }) {
                        Text("من القائمة فقط", color = TurboAmber)
                    }
                    TextButton(onClick = { deleteTarget = null }) {
                        Text("إلغاء", color = TextSecondary)
                    }
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp)
    ) {
        // Speed summary hero
        Surface(
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, TurboOrange.copy(alpha = 0.35f)),
            color = Color.Transparent,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
        ) {
            Box(
                modifier = Modifier
                    .background(Brush.linearGradient(listOf(Color(0xFF28160A), Color(0xFF0E181D))))
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("السرعة الكلية الآن", fontSize = 11.5.sp, color = TextSecondary)
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(
                                FormatUtils.formatSpeed(totalSpeed),
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                color = TurboAmber,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        Text("نشط: $activeCount  •  مكتمل: $doneCount  •  مسارات افتراضية: ${settings.defaultThreads}", fontSize = 11.sp, color = TextSecondary)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(onClick = { DownloadManagerHub.resumeAll() }) {
                            Icon(Icons.Rounded.PlayArrow, "استئناف الكل", tint = EmeraldBright)
                        }
                        IconButton(onClick = { DownloadManagerHub.pauseAll() }) {
                            Icon(Icons.Rounded.Pause, "إيقاف الكل", tint = TurboAmber)
                        }
                    }
                }
            }
        }

        // Clipboard banner
        if (!clipboardUrl.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Surface(
                color = EmeraldSoft,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, EmeraldAccent.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.ContentPaste, null, tint = EmeraldBright, modifier = Modifier.size(18.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("تم اكتشاف رابط في الحافظة", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = EmeraldBright)
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(clipboardUrl, fontSize = 10.5.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    TextButton(onClick = {
                        val u = clipboardUrl
                        onDismissClipboard()
                        onAddUrlClick(u)
                    }) {
                        Text("تحميل", color = EmeraldBright, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    IconButton(onClick = onDismissClipboard, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Rounded.Close, null, tint = TextMuted, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChipDm("الكل (${tasks.size})", filter == 0) { filter = 0 }
            FilterChipDm("نشط ($activeCount)", filter == 1) { filter = 1 }
            FilterChipDm("متوقف / فشل", filter == 2) { filter = 2 }
            FilterChipDm("مكتمل ($doneCount)", filter == 3) { filter = 3 }
        }
        Spacer(Modifier.height(8.dp))

        if (filtered.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.DownloadForOffline, null, tint = TextMuted, modifier = Modifier.size(56.dp))
                    Text("لا توجد تحميلات هنا", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = TextSecondary)
                    Text("اضغط زر + لإضافة رابط أو استخدم تبويب المتصفح لالتقاط الفيديوهات والملفات تلقائياً.", fontSize = 12.sp, color = TextMuted)
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 86.dp)
            ) {
                items(filtered, key = { it.id }) { task ->
                    DownloadTaskCard(
                        task = task,
                        onPause = { DownloadManagerHub.pause(task.id) },
                        onResume = { DownloadManagerHub.resume(task.id) },
                        onOpen = {
                            if (!PublicExporter.openFile(ctx, task)) DownloadManagerHub.postToast("لا يوجد تطبيق لفتح هذا النوع.")
                        },
                        onShare = { PublicExporter.shareFile(ctx, task) },
                        onHash = { DownloadManagerHub.computeSha256(task.id) },
                        onCopyUrl = { onCopy(task.url) },
                        onDelete = { deleteTarget = task }
                    )
                }
            }
        }
    }
}

@Composable
private fun DownloadTaskCard(
    task: DownloadTask,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onHash: () -> Unit,
    onCopyUrl: () -> Unit,
    onDelete: () -> Unit
) {
    var showMore by remember { mutableStateOf(false) }

    val statusColor = when (task.status) {
        DownloadStatus.COMPLETED -> EmeraldBright
        DownloadStatus.DOWNLOADING, DownloadStatus.MERGING, DownloadStatus.PROBING -> TurboOrange
        DownloadStatus.FAILED -> RedDanger
        DownloadStatus.PAUSED -> TurboAmber
        DownloadStatus.QUEUED -> CyanAccent
    }
    val icon = when (task.category) {
        DownloadCategory.VIDEO -> Icons.Rounded.Movie
        DownloadCategory.AUDIO -> Icons.Rounded.AudioFile
        DownloadCategory.ARCHIVE -> Icons.Rounded.FolderZip
        DownloadCategory.APPS -> Icons.Rounded.Android
        DownloadCategory.DOCS -> Icons.Rounded.Description
        DownloadCategory.OTHER -> Icons.Rounded.InsertDriveFile
    }

    Surface(
        color = BgSurface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, if (task.status == DownloadStatus.DOWNLOADING) TurboOrange.copy(alpha = 0.45f) else BorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { if (task.status == DownloadStatus.COMPLETED) onOpen() else showMore = !showMore }
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(statusColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, null, tint = statusColor, modifier = Modifier.size(22.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(
                            task.fileName,
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(task.status.labelAr, fontSize = 11.sp, color = statusColor, fontWeight = FontWeight.SemiBold)
                        if (task.isHls && task.hlsTotalSegments > 0) {
                            Text("${task.hlsDoneSegments}/${task.hlsTotalSegments} مقطع", fontSize = 11.sp, color = CyanAccent)
                        } else if (task.supportsRange && task.segments.isNotEmpty()) {
                            Text("${task.segments.size} مسارات", fontSize = 11.sp, color = TextMuted)
                        }
                    }
                }
                when (task.status) {
                    DownloadStatus.DOWNLOADING, DownloadStatus.PROBING, DownloadStatus.QUEUED, DownloadStatus.MERGING -> {
                        IconButton(onClick = onPause) {
                            Icon(Icons.Rounded.PauseCircle, "إيقاف", tint = TurboAmber, modifier = Modifier.size(28.dp))
                        }
                    }
                    DownloadStatus.PAUSED, DownloadStatus.FAILED -> {
                        IconButton(onClick = onResume) {
                            Icon(Icons.Rounded.PlayCircle, "استئناف", tint = EmeraldBright, modifier = Modifier.size(28.dp))
                        }
                    }
                    DownloadStatus.COMPLETED -> {
                        IconButton(onClick = onOpen) {
                            Icon(Icons.Rounded.OpenInNew, "فتح", tint = EmeraldBright, modifier = Modifier.size(22.dp))
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            // Visual multi-segment bar when downloading/paused with segments
            if (task.segments.size > 1 && task.status != DownloadStatus.COMPLETED) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    task.segments.forEach { seg ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(3.dp))
                                .background(BgElevated)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(seg.progress)
                                    .fillMaxHeight()
                                    .background(if (seg.isComplete) EmeraldBright else TurboOrange)
                            )
                        }
                    }
                }
            } else {
                LinearProgressIndicator(
                    progress = { task.progress },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)),
                    color = statusColor,
                    trackColor = BgElevated
                )
            }

            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    val sizeText = if (task.totalBytes > 0) "${FormatUtils.formatBytes(task.downloadedBytes)} / ${FormatUtils.formatBytes(task.totalBytes)}"
                    else FormatUtils.formatBytes(task.downloadedBytes)
                    Text(sizeText, fontSize = 11.sp, color = TextSecondary, fontFamily = FontFamily.Monospace)
                }
                if (task.status == DownloadStatus.DOWNLOADING) {
                    Text(
                        "${FormatUtils.formatSpeed(task.speedBytesPerSec)} • ${FormatUtils.formatEta(task.etaSeconds)}",
                        fontSize = 11.sp,
                        color = TurboAmber,
                        fontWeight = FontWeight.SemiBold
                    )
                } else {
                    Text("${(task.progress * 100).toInt()}%", fontSize = 11.sp, color = statusColor, fontWeight = FontWeight.SemiBold)
                }
            }

            if (task.errorMessage.isNotBlank() && task.status == DownloadStatus.FAILED) {
                Spacer(Modifier.height(4.dp))
                Text(task.errorMessage, fontSize = 11.sp, color = RedDanger)
            }

            if (showMore || task.status == DownloadStatus.COMPLETED) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (task.status == DownloadStatus.COMPLETED) {
                        SmallChip("مشاركة", Icons.Rounded.Share, CyanAccent, onShare)
                        SmallChip("SHA-256", Icons.Rounded.Verified, EmeraldBright, onHash)
                    }
                    SmallChip("نسخ الرابط", Icons.Rounded.Link, TextSecondary, onCopyUrl)
                    SmallChip("حذف", Icons.Rounded.DeleteOutline, RedDanger, onDelete)
                }
                if (task.sha256.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text("SHA256: ${task.sha256}", fontSize = 9.5.sp, color = EmeraldBright, fontFamily = FontFamily.Monospace, maxLines = 2)
                    }
                }
            }
        }
    }
}

@Composable
fun FilterChipDm(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        color = if (selected) TurboSoft else BgSurface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (selected) TurboOrange else BorderSubtle),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) TurboAmber else TextSecondary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        )
    }
}

@Composable
fun SmallChip(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, onClick: () -> Unit) {
    Surface(
        color = BgElevated,
        shape = RoundedCornerShape(9.dp),
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, null, tint = color, modifier = Modifier.size(14.dp))
            Text(label, fontSize = 11.sp, color = TextPrimary)
        }
    }
}

@Composable
fun AddDownloadDialog(
    initialUrl: String,
    defaultThreads: Int,
    onAdd: (url: String, fileName: String, threads: Int, referer: String, cookies: String) -> Unit,
    onDismiss: () -> Unit
) {
    var url by remember { mutableStateOf(initialUrl) }
    var fileName by remember { mutableStateOf("") }
    var threads by remember { mutableFloatStateOf(defaultThreads.toFloat()) }
    var showAdvanced by remember { mutableStateOf(false) }
    var referer by remember { mutableStateOf("") }
    var cookies by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = BgSurface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.AddLink, null, tint = TurboOrange)
                Text("إضافة تحميل جديد", style = MaterialTheme.typography.titleMedium)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("الرابط (مباشر أو m3u8)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = fileName,
                        onValueChange = { fileName = it },
                        label = { Text("اسم الملف (اختياري)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Text("عدد مسارات التحميل المتوازية: ${threads.toInt()}", fontSize = 12.sp, color = TurboAmber)
                Slider(
                    value = threads,
                    onValueChange = { threads = it },
                    valueRange = 1f..16f,
                    steps = 14,
                    colors = SliderDefaults.colors(thumbColor = TurboOrange, activeTrackColor = TurboOrange)
                )
                TextButton(onClick = { showAdvanced = !showAdvanced }, contentPadding = PaddingValues(0.dp)) {
                    Text(if (showAdvanced) "إخفاء الخيارات المتقدمة" else "خيارات متقدمة (Referer / Cookie)", color = CyanAccent, fontSize = 12.sp)
                }
                if (showAdvanced) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(value = referer, onValueChange = { referer = it }, label = { Text("Referer") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = cookies, onValueChange = { cookies = it }, label = { Text("Cookie") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (url.isNotBlank()) {
                        onAdd(url.trim(), fileName.trim(), threads.toInt(), referer.trim(), cookies.trim())
                        onDismiss()
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = TurboOrange, contentColor = BgObsidian)
            ) {
                Text("بدء التحميل", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء", color = TextSecondary) }
        }
    )
}
