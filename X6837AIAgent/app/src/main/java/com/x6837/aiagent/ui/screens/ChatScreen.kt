package com.x6837.aiagent.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.x6837.aiagent.MainViewModel
import com.x6837.aiagent.agent.*
import com.x6837.aiagent.core.RiskLevel
import com.x6837.aiagent.ui.theme.*

@Composable
fun ChatScreen(
    session: ChatSession,
    config: AgentConfig,
    isRunning: Boolean,
    statusText: String,
    rootStatus: Pair<Boolean, String>,
    vm: MainViewModel,
    onOpenSettings: () -> Unit
) {
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(session.messages.size) {
        if (session.messages.isNotEmpty()) {
            listState.animateScrollToItem(session.messages.lastIndex)
        }
    }

    val needsKey = config.apiKey.isBlank() &&
        config.presetId != "ollama" &&
        !config.baseUrl.contains("192.168.") &&
        !config.baseUrl.contains("127.0.0.1") &&
        !config.baseUrl.contains("localhost")

    Column(modifier = Modifier.fillMaxSize()) {
        // Compact warning if API key missing
        if (needsKey) {
            Surface(
                color = AmberWarn.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, AmberWarn.copy(alpha = 0.4f)),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .clickable { onOpenSettings() }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Key, null, tint = AmberWarn, modifier = Modifier.size(18.dp))
                    Text(
                        "لم يتم إعداد مفتاح API بعد — اضغط هنا لإعداد Gemini أو OpenRouter أو Ollama.",
                        fontSize = 12.sp,
                        color = TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(Icons.Rounded.ChevronLeft, null, tint = AmberWarn)
                }
            }
        }

        if (session.messages.isEmpty()) {
            EmptyAgentWelcome(
                config = config,
                rootStatus = rootStatus,
                onPrompt = { prompt ->
                    input = ""
                    vm.sendUserMessage(prompt)
                },
                modifier = Modifier.weight(1f)
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                contentPadding = PaddingValues(top = 8.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(session.messages, key = { it.id }) { msg ->
                    when (msg.role) {
                        "user" -> UserBubble(msg.text)
                        "assistant" -> AssistantBubble(msg.text) { vm.copyText("رد الوكيل", msg.text) }
                        "error" -> ErrorBubble(msg.text)
                        "tool_card" -> msg.toolCard?.let { card ->
                            ToolExecutionCard(
                                card = card,
                                onApprove = { vm.respondApproval(card.callId, true) },
                                onDeny = { vm.respondApproval(card.callId, false) },
                                onCopy = { vm.copyText(card.toolName, "${card.argsPreview}\n\n${card.output}") }
                            )
                        }
                    }
                }
            }
        }

        // Live thinking / executing banner
        if (isRunning && statusText.isNotBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CyanSoft)
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = CyanPrimary)
                Text(statusText, fontSize = 12.sp, color = CyanPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                TextButton(
                    onClick = { vm.stopAgent() },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                ) {
                    Text("إيقاف", color = RedDanger, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Composer
        Surface(
            color = BgNavBar,
            border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = { Text("اطلب أي مهمة على الجهاز أو الإنترنت...", fontSize = 13.sp, color = TextMuted) },
                    maxLines = 4,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = CyanPrimary,
                        unfocusedBorderColor = BorderSubtle,
                        focusedContainerColor = BgSurface,
                        unfocusedContainerColor = BgSurface
                    )
                )
                FilledIconButton(
                    onClick = {
                        if (isRunning) vm.stopAgent()
                        else if (input.isNotBlank()) {
                            val t = input
                            input = ""
                            vm.sendUserMessage(t)
                        }
                    },
                    modifier = Modifier.size(48.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (isRunning) RedDanger else CyanPrimary,
                        contentColor = if (isRunning) Color.White else BgObsidian
                    )
                ) {
                    Icon(
                        if (isRunning) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.Send,
                        contentDescription = if (isRunning) "إيقاف" else "إرسال"
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyAgentWelcome(
    config: AgentConfig,
    rootStatus: Pair<Boolean, String>,
    onPrompt: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(CyanSoft, EmeraldSoft))),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.AutoAwesome, null, tint = CyanPrimary, modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text("الوكيل الذكي جاهز", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
        Spacer(Modifier.height(6.dp))
        Text(
            "يدعم أوامر الروت الشاملة، إدارة الملفات، البحث على الويب، وطلبات HTTP/API بتسلسل خطوات ذكي.",
            fontSize = 13.sp,
            color = TextSecondary
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MiniBadge(
                if (rootStatus.first) "روت: ${rootStatus.second}" else "روت: غير متاح",
                if (rootStatus.first) EmeraldBright else AmberWarn
            )
            MiniBadge(
                if (config.approvalMode == ApprovalMode.SAFE) "الوضع: آمن" else "الوضع: شبه تلقائي",
                if (config.approvalMode == ApprovalMode.SAFE) CyanPrimary else AmberWarn
            )
        }
        Spacer(Modifier.height(20.dp))

        val starters = listOf(
            "افحص حالة الجهاز الكاملة ولخّص آخر أسطر service.log",
            "ابحث في الويب عن أحدث أخبار Play Integrity Fix و Magisk",
            "تحقق من أعلى العمليات استهلاكاً للمعالج والذاكرة الآن",
            "اكتب لي خطة آمنة لتحسين البطارية على جهاز Infinix MediaTek"
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            starters.forEach { text ->
                Surface(
                    color = BgSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPrompt(text) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.Bolt, null, tint = EmeraldBright, modifier = Modifier.size(18.dp))
                        Text(text, fontSize = 12.5.sp, color = TextPrimary, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniBadge(label: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f))
    ) {
        Text(
            label,
            color = color,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun UserBubble(text: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Surface(
            color = CyanSoft,
            shape = RoundedCornerShape(16.dp, 4.dp, 16.dp, 16.dp),
            border = BorderStroke(1.dp, CyanPrimary.copy(alpha = 0.35f)),
            modifier = Modifier.widthIn(max = 310.dp)
        ) {
            Text(
                text = text,
                color = TextPrimary,
                fontSize = 13.5.sp,
                lineHeight = 20.sp,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }
    }
}

@Composable
private fun AssistantBubble(text: String, onCopy: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
        Surface(
            color = BgSurface,
            shape = RoundedCornerShape(4.dp, 16.dp, 16.dp, 16.dp),
            border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier.widthIn(max = 340.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text(
                    text = text,
                    color = TextPrimary,
                    fontSize = 13.5.sp,
                    lineHeight = 21.sp
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Icon(
                        Icons.Rounded.ContentCopy,
                        contentDescription = "نسخ",
                        tint = TextMuted,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable(onClick = onCopy)
                    )
                }
            }
        }
    }
}

@Composable
private fun ErrorBubble(text: String) {
    Surface(
        color = RedDanger.copy(alpha = 0.12f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, RedDanger.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Rounded.ErrorOutline, null, tint = RedDanger, modifier = Modifier.size(18.dp))
            Text(text, color = RedDanger, fontSize = 12.5.sp, lineHeight = 18.sp)
        }
    }
}

@Composable
private fun ToolExecutionCard(
    card: ToolCardData,
    onApprove: () -> Unit,
    onDeny: () -> Unit,
    onCopy: () -> Unit
) {
    var expanded by remember(card.callId, card.status) {
        mutableStateOf(card.status == ToolStatus.PENDING_APPROVAL || card.status == ToolStatus.ERROR)
    }

    val accent = when {
        card.status == ToolStatus.PENDING_APPROVAL && card.riskLevel == RiskLevel.CRITICAL -> RedDanger
        card.status == ToolStatus.PENDING_APPROVAL -> AmberWarn
        card.status == ToolStatus.ERROR || card.status == ToolStatus.DENIED -> RedDanger
        card.status == ToolStatus.DONE -> EmeraldBright
        else -> CyanPrimary
    }

    Surface(
        color = BgElevated,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = if (card.status == ToolStatus.PENDING_APPROVAL) 0.7f else 0.3f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = when (card.toolName) {
                            "run_shell" -> Icons.Rounded.Terminal
                            "read_file", "write_file" -> Icons.Rounded.Description
                            "web_search" -> Icons.Rounded.TravelExplore
                            "http_request" -> Icons.Rounded.Http
                            "get_device_context" -> Icons.Rounded.Memory
                            else -> Icons.Rounded.Psychology
                        },
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(card.titleAr, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MiniBadge(card.status.labelAr, accent)
                    Icon(
                        if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        null,
                        tint = TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (card.reasonAr.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(card.reasonAr, fontSize = 11.5.sp, color = if (card.riskLevel == RiskLevel.CRITICAL) RedDanger else TextSecondary)
            }

            if (expanded) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    color = BgObsidian,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Text(
                            text = card.argsPreview,
                            color = CyanPrimary,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .padding(8.dp)
                        )
                    }
                }
                if (card.output.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Surface(
                        color = BgObsidian,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 200.dp)
                    ) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(
                                text = card.output.take(3500),
                                color = if (card.status == ToolStatus.ERROR) RedDanger else EmeraldBright,
                                fontSize = 10.5.sp,
                                lineHeight = 15.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier
                                    .horizontalScroll(rememberScrollState())
                                    .padding(8.dp)
                            )
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(
                            onClick = onCopy,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text("نسخ التفاصيل", fontSize = 11.sp, color = TextSecondary)
                        }
                    }
                }
            }

            if (card.status == ToolStatus.PENDING_APPROVAL) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onApprove,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (card.riskLevel == RiskLevel.CRITICAL) RedDanger else EmeraldAccent,
                            contentColor = if (card.riskLevel == RiskLevel.CRITICAL) Color.White else BgObsidian
                        ),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Rounded.Check, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            if (card.riskLevel == RiskLevel.CRITICAL) "أوافق (خطر)" else "تنفيذ",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    OutlinedButton(
                        onClick = onDeny,
                        border = BorderStroke(1.dp, RedDanger.copy(alpha = 0.6f)),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Rounded.Close, null, tint = RedDanger, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("رفض", color = RedDanger, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
