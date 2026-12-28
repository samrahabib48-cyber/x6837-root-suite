package com.x6837.aiagent.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.x6837.aiagent.MainViewModel
import com.x6837.aiagent.agent.AuditEntry
import com.x6837.aiagent.agent.ChatSession
import com.x6837.aiagent.agent.MemoryEntry
import com.x6837.aiagent.agent.FileBackupEntry
import com.x6837.aiagent.core.RiskLevel
import com.x6837.aiagent.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class SessionsSubTab(val labelAr: String) {
    CHATS("المحادثات"),
    MEMORY("الذاكرة"),
    BACKUPS("النسخ"),
    AUDIT("التدقيق")
}

@Composable
fun SessionsScreen(
    sessions: List<ChatSession>,
    activeSessionId: String,
    memories: List<MemoryEntry>,
    backups: List<FileBackupEntry>,
    auditLogs: List<AuditEntry>,
    vm: MainViewModel,
    onOpenChat: () -> Unit
) {
    var subTab by remember { mutableStateOf(SessionsSubTab.CHATS) }
    var search by remember { mutableStateOf("") }
    var showAddMem by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ChatSession?>(null) }
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) }

    if (showAddMem) {
        var k by remember { mutableStateOf("") }
        var v by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddMem = false },
            containerColor = BgSurface,
            title = { Text("إضافة معلومة لذاكرة الوكيل", style = MaterialTheme.typography.titleMedium) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = k, onValueChange = { k = it }, label = { Text("المفتاح") }, singleLine = true)
                    OutlinedTextField(value = v, onValueChange = { v = it }, label = { Text("المعلومة") }, maxLines = 3)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (k.isNotBlank() && v.isNotBlank()) {
                            vm.addOrUpdateMemory(k.trim(), v.trim())
                            showAddMem = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldAccent, contentColor = BgObsidian)
                ) { Text("حفظ", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showAddMem = false }) { Text("إلغاء", color = TextSecondary) } }
        )
    }

    renameTarget?.let { target ->
        var title by remember(target.id) { mutableStateOf(target.title) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = BgSurface,
            title = { Text("إعادة تسمية المحادثة", style = MaterialTheme.typography.titleMedium) },
            text = { OutlinedTextField(value = title, onValueChange = { title = it }, singleLine = true) },
            confirmButton = {
                Button(
                    onClick = {
                        vm.renameSession(target.id, title)
                        renameTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary, contentColor = BgObsidian)
                ) { Text("حفظ", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("إلغاء", color = TextSecondary) } }
        )
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            SessionsSubTab.entries.forEach { tab ->
                val selected = subTab == tab
                val count = when (tab) {
                    SessionsSubTab.CHATS -> sessions.size
                    SessionsSubTab.MEMORY -> memories.size
                    SessionsSubTab.BACKUPS -> backups.size
                    SessionsSubTab.AUDIT -> auditLogs.size
                }
                Surface(
                    color = if (selected) CyanSoft else BgSurface,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, if (selected) CyanPrimary else BorderSubtle),
                    modifier = Modifier.clickable { subTab = tab }
                ) {
                    Text(
                        "${tab.labelAr} ($count)",
                        fontSize = 11.5.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = if (selected) CyanPrimary else TextSecondary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))

        when (subTab) {
            SessionsSubTab.CHATS -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        placeholder = { Text("ابحث في المحادثات...", fontSize = 12.sp, color = TextMuted) },
                        leadingIcon = { Icon(Icons.Rounded.Search, null, tint = TextMuted, modifier = Modifier.size(18.dp)) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    FilledIconButton(
                        onClick = { vm.newSession(); onOpenChat() },
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = CyanPrimary, contentColor = BgObsidian),
                        modifier = Modifier.size(46.dp)
                    ) {
                        Icon(Icons.Rounded.Add, "جديدة")
                    }
                }
                Spacer(Modifier.height(8.dp))
                val filtered = remember(sessions, search) {
                    if (search.isBlank()) sessions
                    else sessions.filter { it.title.contains(search, true) }
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                    items(filtered, key = { it.id }) { s ->
                        val selected = s.id == activeSessionId
                        Surface(
                            color = if (selected) CyanSoft else BgSurface,
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, if (selected) CyanPrimary else BorderSubtle),
                            modifier = Modifier.fillMaxWidth().clickable {
                                vm.selectSession(s.id)
                                onOpenChat()
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        if (s.pinned) Icon(Icons.Rounded.PushPin, null, tint = AmberWarn, modifier = Modifier.size(13.dp))
                                        Text(s.title, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text(
                                        "${s.messages.size} رسالة • ${s.totalUsage.totalTokens} tok • ${fmt.format(Date(s.updatedAt))}",
                                        fontSize = 10.5.sp,
                                        color = TextMuted
                                    )
                                }
                                IconButton(onClick = { vm.togglePinSession(s.id) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Rounded.PushPin, "تثبيت", tint = if (s.pinned) AmberWarn else TextMuted, modifier = Modifier.size(16.dp))
                                }
                                IconButton(onClick = { renameTarget = s }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Rounded.Edit, "إعادة تسمية", tint = TextSecondary, modifier = Modifier.size(16.dp))
                                }
                                IconButton(onClick = { vm.shareSessionMarkdown(s) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Rounded.IosShare, "تصدير Markdown", tint = CyanBright, modifier = Modifier.size(16.dp))
                                }
                                IconButton(onClick = { vm.deleteSession(s.id) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Rounded.DeleteOutline, "حذف", tint = RedDanger, modifier = Modifier.size(17.dp))
                                }
                            }
                        }
                    }
                }
            }

            SessionsSubTab.MEMORY -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("الذاكرة الدائمة للوكيل", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = { showAddMem = true }) {
                        Icon(Icons.Rounded.Add, null, tint = EmeraldBright, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("إضافة", color = EmeraldBright, fontSize = 12.sp)
                    }
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                    if (memories.isEmpty()) {
                        item {
                            InfoBox("لا توجد ملاحظات محفوظة بعد. تُحقن هذه الذاكرة تلقائياً في كل محادثة ليتذكر الوكيل جهازك وتفضيلاتك.")
                        }
                    }
                    items(memories, key = { it.key }) { m ->
                        Surface(
                            color = BgSurface,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, EmeraldAccent.copy(alpha = 0.3f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(m.key, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = EmeraldBright)
                                    Text(m.value, fontSize = 12.sp, color = TextPrimary)
                                }
                                IconButton(onClick = { vm.deleteMemory(m.key) }) {
                                    Icon(Icons.Rounded.Close, null, tint = TextMuted, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }

            SessionsSubTab.BACKUPS -> {
                Text("النسخ الاحتياطية التلقائية للملفات", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                    if (backups.isEmpty()) {
                        item {
                            InfoBox("كل ملف يعدّله الوكيل عبر `edit_file` أو `write_file` أو `create_boot_script` يُحفظ هنا تلقائياً لتتمكن من استعادته بضغطة واحدة.")
                        }
                    }
                    items(backups, key = { it.id }) { bk ->
                        Surface(
                            color = BgSurface,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, AmberWarn.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                        Text(bk.originalPath, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, color = CyanBright, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text("${bk.sizeBytes}B • ${fmt.format(Date(bk.timestamp))}", fontSize = 10.5.sp, color = TextMuted)
                                }
                                OutlinedButton(
                                    onClick = { vm.restoreBackup(bk.id) },
                                    border = BorderStroke(1.dp, AmberWarn),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Rounded.Restore, null, tint = AmberWarn, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("استعادة", color = AmberWarn, fontSize = 11.5.sp)
                                }
                            }
                        }
                    }
                }
            }

            SessionsSubTab.AUDIT -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("سجل التدقيق الكامل", style = MaterialTheme.typography.titleMedium)
                    if (auditLogs.isNotEmpty()) {
                        TextButton(onClick = { vm.clearAuditLogs() }) {
                            Icon(Icons.Rounded.DeleteOutline, null, tint = RedDanger, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("مسح", color = RedDanger, fontSize = 12.sp)
                        }
                    }
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                    if (auditLogs.isEmpty()) {
                        item { InfoBox("كل أمر أو أداة ينفّذها أو يرفضها الوكيل تُسجَّل هنا تلقائياً مع زمن التنفيذ والمخرجات.") }
                    }
                    items(auditLogs, key = { it.id }) { entry ->
                        var expanded by remember { mutableStateOf(false) }
                        val riskColor = when (entry.riskLevel) {
                            RiskLevel.SAFE_READ -> CyanPrimary
                            RiskLevel.MODIFY -> AmberWarn
                            RiskLevel.CRITICAL -> RedDanger
                        }
                        Surface(
                            color = BgSurface,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, BorderSubtle),
                            modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }
                        ) {
                            Column(modifier = Modifier.padding(11.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(entry.toolName, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = riskColor)
                                    Text(
                                        "${entry.status} • ${entry.durationMs}ms",
                                        fontSize = 10.sp,
                                        color = if (entry.status == "ناجح") EmeraldBright else TextMuted
                                    )
                                }
                                Spacer(Modifier.height(3.dp))
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Text(
                                        entry.summary,
                                        fontSize = 11.sp,
                                        color = TextPrimary,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = if (expanded) 12 else 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (expanded && entry.outputPreview.isNotBlank()) {
                                    Spacer(Modifier.height(5.dp))
                                    Surface(color = BgCodeBlock, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                            Text(
                                                entry.outputPreview,
                                                fontSize = 10.sp,
                                                color = EmeraldBright,
                                                fontFamily = FontFamily.Monospace,
                                                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(7.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoBox(text: String) {
    Surface(
        color = BgSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(14.dp))
    }
}
