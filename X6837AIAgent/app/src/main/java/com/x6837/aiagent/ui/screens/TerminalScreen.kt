package com.x6837.aiagent.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.x6837.aiagent.MainViewModel
import com.x6837.aiagent.TerminalEntry
import com.x6837.aiagent.ui.theme.*

@Composable
fun TerminalScreen(
    history: List<TerminalEntry>,
    isRunning: Boolean,
    vm: MainViewModel,
    onAskAgent: (String) -> Unit
) {
    var cmd by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(history.size) {
        if (history.isNotEmpty()) listState.animateScrollToItem(history.lastIndex)
    }

    val quickCmds = listOf(
        "id; getenforce; uname -r",
        "free -m; df -h /data",
        "dumpsys battery | head -n 15",
        "ls -la /data/adb/modules",
        "ls -la /data/adb/service.d",
        "top -b -n 1 | head -n 18",
        "logcat -b crash -d -t 40",
        "getprop ro.boot.verifiedbootstate"
    )

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.Terminal, null, tint = EmeraldBright, modifier = Modifier.size(20.dp))
                Text("طرفية الروت السريعة", style = MaterialTheme.typography.titleMedium)
            }
            if (history.isNotEmpty()) {
                TextButton(onClick = { vm.clearTerminal() }) {
                    Text("مسح", color = TextSecondary, fontSize = 12.sp)
                }
            }
        }

        // Quick snippet chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            quickCmds.forEach { snippet ->
                Surface(
                    color = BgElevated,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier.clickable {
                        cmd = snippet
                        vm.runTerminalCommand(snippet)
                    }
                ) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(
                            snippet,
                            fontSize = 10.5.sp,
                            fontFamily = FontFamily.Monospace,
                            color = CyanBright,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (history.isEmpty()) {
                item {
                    Surface(
                        color = BgSurface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "نفّذ أي أمر Shell بصلاحيات الروت مباشرةً مع بث حي للمخرجات، أو اضغط على أي أمر جاهز أعلاه.\nيمكنك إرسال مخرج أي أمر للوكيل ليحلّله أو يصلحه فوراً!",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }
            items(history, key = { it.id }) { entry ->
                Surface(
                    color = BgCodeBlock,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (entry.exitCode != null && entry.exitCode != 0) RedDanger.copy(alpha = 0.4f) else BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(
                                "# ${entry.command}",
                                color = CyanPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            )
                            Spacer(Modifier.height(5.dp))
                            Text(
                                entry.output.ifBlank { if (entry.isRunning) "..." else "(empty)" },
                                color = if (entry.exitCode != null && entry.exitCode != 0) RedDanger else EmeraldBright,
                                fontSize = 11.sp,
                                lineHeight = 15.5.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.horizontalScroll(rememberScrollState())
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                if (entry.isRunning) "جاري التنفيذ..." else "exit=${entry.exitCode ?: 0} • ${entry.durationMs}ms",
                                fontSize = 10.sp,
                                color = TextMuted
                            )
                            if (!entry.isRunning) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        "نسخ",
                                        fontSize = 11.sp,
                                        color = TextSecondary,
                                        modifier = Modifier.clickable { vm.copyText("terminal", "# ${entry.command}\n${entry.output}") }
                                    )
                                    Text(
                                        "اسأل الوكيل ✨",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = VioletPrimary,
                                        modifier = Modifier.clickable {
                                            onAskAgent("حلّل مخرج هذا الأمر من الطرفية واشرح أي مشاكل أو توصيات:\n```bash\n${entry.command}\n```\nالمخرج:\n```text\n${entry.output.take(4000)}\n```")
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Surface(color = BgNavBar, border = BorderStroke(1.dp, BorderSubtle), modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        value = cmd,
                        onValueChange = { cmd = it },
                        placeholder = { Text("su# command...", fontFamily = FontFamily.Monospace, fontSize = 12.5.sp, color = TextMuted) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 12.5.sp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = {
                            if (cmd.isNotBlank() && !isRunning) {
                                vm.runTerminalCommand(cmd)
                                cmd = ""
                            }
                        }),
                        modifier = Modifier.weight(1f),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = EmeraldBright,
                            unfocusedBorderColor = BorderSubtle,
                            focusedContainerColor = BgCodeBlock,
                            unfocusedContainerColor = BgCodeBlock
                        )
                    )
                }
                FilledIconButton(
                    onClick = {
                        if (isRunning) vm.stopTerminal()
                        else if (cmd.isNotBlank()) {
                            vm.runTerminalCommand(cmd)
                            cmd = ""
                        }
                    },
                    modifier = Modifier.size(46.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (isRunning) RedStrong else EmeraldAccent,
                        contentColor = if (isRunning) Color.White else BgObsidian
                    )
                ) {
                    Icon(if (isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, null)
                }
            }
        }
    }
}
