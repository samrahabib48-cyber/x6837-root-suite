package com.x6837.aiagent.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.x6837.aiagent.MainViewModel
import com.x6837.aiagent.agent.ChatSession
import com.x6837.aiagent.agent.MemoryEntry
import com.x6837.aiagent.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SessionsScreen(
    sessions: List<ChatSession>,
    activeSessionId: String,
    memories: List<MemoryEntry>,
    vm: MainViewModel,
    onOpenChat: () -> Unit
) {
    var showAddMem by remember { mutableStateOf(false) }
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
                    OutlinedTextField(value = k, onValueChange = { k = it }, label = { Text("المفتاح (مثال: device_note)") }, singleLine = true)
                    OutlinedTextField(value = v, onValueChange = { v = it }, label = { Text("القيمة / المعلومة") }, maxLines = 3)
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

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("المحادثات المحفوظة", style = MaterialTheme.typography.titleMedium)
                Button(
                    onClick = {
                        vm.newSession()
                        onOpenChat()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary, contentColor = BgObsidian),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("جديدة", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
        }

        items(sessions, key = { it.id }) { s ->
            val selected = s.id == activeSessionId
            Surface(
                color = if (selected) CyanSoft else BgSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, if (selected) CyanPrimary else BorderSubtle),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        vm.selectSession(s.id)
                        onOpenChat()
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(s.title, fontWeight = FontWeight.SemiBold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(2.dp))
                        Text("${s.messages.size} رسالة • ${fmt.format(Date(s.updatedAt))}", fontSize = 11.sp, color = TextMuted)
                    }
                    IconButton(onClick = { vm.deleteSession(s.id) }) {
                        Icon(Icons.Rounded.DeleteOutline, null, tint = RedDanger, modifier = Modifier.size(19.dp))
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("الذاكرة الدائمة للوكيل (${memories.size})", style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { showAddMem = true }) {
                    Icon(Icons.Rounded.Add, null, tint = EmeraldBright, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("إضافة", color = EmeraldBright, fontSize = 12.sp)
                }
            }
            Text(
                "المعلومات المحفوظة هنا تُرسل تلقائياً للوكيل في كل محادثة حتى يتذكر جهازك وتفضيلاتك.",
                style = MaterialTheme.typography.bodySmall
            )
        }

        if (memories.isEmpty()) {
            item {
                Surface(
                    color = BgSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "لا توجد ملاحظات محفوظة بعد. يمكنك إضافتها يدوياً أو الطلب من الوكيل حفظها لك.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(memories, key = { it.key }) { m ->
                Surface(
                    color = BgSurface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, EmeraldAccent.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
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
}
