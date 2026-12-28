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
import com.x6837.aiagent.core.RiskLevel
import com.x6837.aiagent.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AuditScreen(
    logs: List<AuditEntry>,
    vm: MainViewModel
) {
    val fmt = remember { SimpleDateFormat("MM-dd HH:mm:ss", Locale.US) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp)
    ) {
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("سجل التدقيق (${logs.size})", style = MaterialTheme.typography.titleMedium)
            if (logs.isNotEmpty()) {
                TextButton(onClick = { vm.clearAuditLogs() }) {
                    Icon(Icons.Rounded.DeleteOutline, null, tint = RedDanger, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("مسح", color = RedDanger, fontSize = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(8.dp))

        if (logs.isEmpty()) {
            Surface(
                color = BgSurface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, BorderSubtle),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "لا توجد عمليات مسجّلة بعد. كل أمر ينفّذه أو يرفضه الوكيل يُوثّق هنا تلقائياً.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(logs, key = { it.id }) { entry ->
                    var expanded by remember { mutableStateOf(false) }
                    val riskColor = when (entry.riskLevel) {
                        RiskLevel.SAFE_READ -> CyanPrimary
                        RiskLevel.MODIFY -> AmberWarn
                        RiskLevel.CRITICAL -> RedDanger
                    }
                    Surface(
                        color = BgSurface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expanded = !expanded }
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(entry.toolName, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = riskColor)
                                Text(
                                    "${entry.status} • ${fmt.format(Date(entry.timestamp))}",
                                    fontSize = 10.5.sp,
                                    color = if (entry.status == "ناجح") EmeraldBright else TextMuted
                                )
                            }
                            Spacer(Modifier.height(4.dp))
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
                                Spacer(Modifier.height(6.dp))
                                Surface(color = BgObsidian, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                        Text(
                                            entry.outputPreview,
                                            fontSize = 10.5.sp,
                                            color = EmeraldBright,
                                            fontFamily = FontFamily.Monospace,
                                            modifier = Modifier
                                                .horizontalScroll(rememberScrollState())
                                                .padding(8.dp)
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
