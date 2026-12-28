package com.x6837.turbodm.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
fun FilesScreen(tasks: List<DownloadTask>) {
    val ctx = LocalContext.current
    var selectedCat by remember { mutableStateOf<DownloadCategory?>(null) }

    val completed = remember(tasks, selectedCat) {
        tasks.filter {
            it.status == DownloadStatus.COMPLETED && (selectedCat == null || it.category == selectedCat)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChipDm("الكل", selectedCat == null) { selectedCat = null }
            DownloadCategory.entries.forEach { cat ->
                FilterChipDm(cat.labelAr, selectedCat == cat) { selectedCat = cat }
            }
        }
        Spacer(Modifier.height(10.dp))

        if (completed.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.FolderOpen, null, tint = TextMuted, modifier = Modifier.size(50.dp))
                    Text("لا توجد ملفات مكتملة في هذه الفئة", color = TextSecondary, fontSize = 14.sp)
                    Text("تُحفظ الملفات تلقائياً داخل Downloads/TurboDM/", color = TextMuted, fontSize = 11.5.sp)
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(completed, key = { it.id }) { task ->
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
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (!PublicExporter.openFile(ctx, task)) DownloadManagerHub.postToast("لا يوجد تطبيق مناسب لفتح الملف.")
                            }
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(EmeraldSoft),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(icon, null, tint = EmeraldBright, modifier = Modifier.size(20.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                        Text(task.fileName, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text("${task.category.labelAr} • ${FormatUtils.formatBytes(task.totalBytes)}", fontSize = 11.sp, color = TextSecondary)
                                }
                                IconButton(onClick = { PublicExporter.shareFile(ctx, task) }) {
                                    Icon(Icons.Rounded.Share, "مشاركة", tint = CyanAccent, modifier = Modifier.size(20.dp))
                                }
                                IconButton(onClick = { DownloadManagerHub.computeSha256(task.id) }) {
                                    Icon(Icons.Rounded.Verified, "SHA-256", tint = EmeraldBright, modifier = Modifier.size(20.dp))
                                }
                            }
                            if (task.sha256.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Text("SHA256: ${task.sha256}", fontSize = 9.5.sp, color = EmeraldBright, fontFamily = FontFamily.Monospace)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
