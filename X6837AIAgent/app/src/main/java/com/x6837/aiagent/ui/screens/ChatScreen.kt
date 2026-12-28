package com.x6837.aiagent.ui.screens

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.verticalScroll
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
import com.x6837.aiagent.ui.components.DiffBlockView
import com.x6837.aiagent.ui.components.MarkdownText
import com.x6837.aiagent.ui.theme.*

@Composable
fun ChatScreen(
    session: ChatSession,
    config: AgentConfig,
    isRunning: Boolean,
    statusText: String,
    rootStatus: Pair<Boolean, String>,
    pendingAttachments: List<ChatAttachment>,
    sharedPrompt: String?,
    vm: MainViewModel,
    onOpenSettings: () -> Unit,
    onOpenSkills: () -> Unit
) {
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(sharedPrompt) {
        if (!sharedPrompt.isNullOrBlank()) {
            input = sharedPrompt
            vm.consumeSharedPrompt()
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { vm.addAttachmentFromUri(it) }
    }

    val voiceLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                input = if (input.isBlank()) spoken else "$input $spoken"
            }
        }
    }

    LaunchedEffect(session.messages.size, session.messages.lastOrNull()?.text?.length) {
        if (session.messages.isNotEmpty()) {
            listState.scrollToItem(session.messages.lastIndex)
        }
    }

    val needsKey = config.apiKey.isBlank() &&
        config.presetId != "ollama" &&
        !config.baseUrl.contains("192.168.") &&
        !config.baseUrl.contains("127.0.0.1") &&
        !config.baseUrl.contains("localhost")

    Column(modifier = Modifier.fillMaxSize()) {
        // Missing API key warning
        if (needsKey) {
            Surface(
                color = AmberSoft,
                border = BorderStroke(1.dp, AmberWarn.copy(alpha = 0.45f)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 5.dp)
                    .clickable { onOpenSettings() }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Key, null, tint = AmberWarn, modifier = Modifier.size(18.dp))
                    Text(
                        "لم يُضبط مفتاح API بعد — اضغط هنا لإعداد Gemini أو Claude أو OpenRouter أو Ollama.",
                        fontSize = 11.5.sp,
                        color = TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(Icons.Rounded.ChevronLeft, null, tint = AmberWarn)
                }
            }
        }

        // Pinned live task plan checklist (Antigravity-style!)
        if (session.plan.isNotEmpty()) {
            PlanChecklistBanner(plan = session.plan)
        }

        if (session.messages.isEmpty()) {
            EmptyAgentWelcome(
                config = config,
                rootStatus = rootStatus,
                onPrompt = { prompt ->
                    input = ""
                    vm.sendUserMessage(prompt)
                },
                onOpenSkills = onOpenSkills,
                modifier = Modifier.weight(1f)
            )
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 11.dp),
                contentPadding = PaddingValues(top = 8.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(session.messages, key = { it.id }) { msg ->
                    when (msg.role) {
                        "user" -> UserBubble(msg)
                        "assistant" -> AssistantBubble(
                            msg = msg,
                            onCopy = { vm.copyText("رد الوكيل", msg.text) },
                            onCopyCode = { code -> vm.copyText("كود", code) }
                        )
                        "error" -> ErrorBubble(msg.text)
                        "ask_user" -> msg.askUser?.let { au ->
                            AskUserCard(au = au) { answer -> vm.answerQuestion(au.callId, answer) }
                        }
                        "tool_card" -> msg.toolCard?.let { card ->
                            ToolExecutionCard(
                                card = card,
                                onApprove = { vm.respondApproval(card.callId, true, allowSessionModify = false) },
                                onApproveSession = { vm.respondApproval(card.callId, true, allowSessionModify = true) },
                                onDeny = { vm.respondApproval(card.callId, false) },
                                onUndo = { card.backupId?.let { vm.restoreBackup(it) } },
                                onCopy = {
                                    vm.copyText(card.toolName, "${card.argsPreview}\n\n${card.diffPreview}\n\n${card.output}")
                                }
                            )
                        }
                    }
                }
            }
        }

        // Live streaming/thinking status bar
        AnimatedVisibility(visible = isRunning && statusText.isNotBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.horizontalGradient(listOf(CyanSoft, VioletSoft)))
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 2.dp, color = CyanBright)
                Text(
                    statusText,
                    fontSize = 11.5.sp,
                    color = CyanBright,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (session.totalUsage.totalTokens > 0) {
                    Text(
                        "${session.totalUsage.totalTokens} tok",
                        fontSize = 10.sp,
                        color = VioletPrimary,
                        fontFamily = FontFamily.Monospace
                    )
                }
                TextButton(
                    onClick = { vm.stopAgent() },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.height(26.dp)
                ) {
                    Text("إيقاف", color = RedDanger, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Pending attachment chips
        if (pendingAttachments.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BgNavBar)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                pendingAttachments.forEach { att ->
                    Surface(
                        color = BgElevated,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CyanPrimary.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                if (att.isImage) Icons.Rounded.Image else Icons.Rounded.InsertDriveFile,
                                null,
                                tint = CyanBright,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(att.name, fontSize = 11.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Icon(
                                Icons.Rounded.Close,
                                "إزالة",
                                tint = TextMuted,
                                modifier = Modifier
                                    .size(14.dp)
                                    .clickable { vm.removeAttachment(att.id) }
                            )
                        }
                    }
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
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = {
                        filePicker.launch(arrayOf("image/*", "text/*", "application/json", "*/*"))
                    },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(Icons.Rounded.AttachFile, "إرفاق ملف أو صورة", tint = TextSecondary, modifier = Modifier.size(20.dp))
                }
                IconButton(
                    onClick = {
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-SA")
                            putExtra(RecognizerIntent.EXTRA_PROMPT, "تحدث بمهمتك للوكيل...")
                        }
                        try {
                            voiceLauncher.launch(intent)
                        } catch (_: Exception) {
                        }
                    },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(Icons.Rounded.Mic, "إدخال صوتي", tint = TextSecondary, modifier = Modifier.size(20.dp))
                }
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = { Text("كلّف الوكيل بأي مهمة...", fontSize = 13.sp, color = TextMuted) },
                    maxLines = 5,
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
                        else if (input.isNotBlank() || pendingAttachments.isNotEmpty()) {
                            val t = input
                            input = ""
                            vm.sendUserMessage(t)
                        }
                    },
                    modifier = Modifier.size(44.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (isRunning) RedStrong else CyanPrimary,
                        contentColor = if (isRunning) Color.White else BgObsidian
                    )
                ) {
                    Icon(
                        if (isRunning) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.Send,
                        contentDescription = if (isRunning) "إيقاف" else "إرسال",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PlanChecklistBanner(plan: List<PlanStep>) {
    var expanded by remember { mutableStateOf(true) }
    val doneCount = plan.count { it.status == PlanStepStatus.DONE }
    val progress = if (plan.isEmpty()) 0f else doneCount.toFloat() / plan.size

    Surface(
        color = BgSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, CyanPrimary.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 5.dp)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Icon(Icons.Rounded.Checklist, null, tint = CyanPrimary, modifier = Modifier.size(17.dp))
                    Text("خطة العمل", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = TextPrimary)
                    MiniBadge("$doneCount / ${plan.size}", if (doneCount == plan.size) EmeraldBright else CyanPrimary)
                }
                Icon(
                    if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    null, tint = TextMuted, modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.height(5.dp))
            LinearProgressIndicator(
                progress = { progress },
                color = if (doneCount == plan.size) EmeraldBright else CyanPrimary,
                trackColor = BorderSubtle,
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50))
            )
            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(top = 7.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    plan.forEach { step ->
                        val (icon, color) = when (step.status) {
                            PlanStepStatus.DONE -> Icons.Rounded.CheckCircle to EmeraldBright
                            PlanStepStatus.IN_PROGRESS -> Icons.Rounded.Autorenew to CyanPrimary
                            PlanStepStatus.FAILED -> Icons.Rounded.Cancel to RedDanger
                            PlanStepStatus.SKIPPED -> Icons.Rounded.RemoveCircleOutline to TextMuted
                            PlanStepStatus.PENDING -> Icons.Rounded.RadioButtonUnchecked to TextMuted
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            Icon(icon, null, tint = color, modifier = Modifier.size(14.dp))
                            Text(
                                step.title,
                                fontSize = 11.5.sp,
                                color = if (step.status == PlanStepStatus.DONE) TextSecondary else TextPrimary,
                                fontWeight = if (step.status == PlanStepStatus.IN_PROGRESS) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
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
    onOpenSkills: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(68.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(CyanSoft, VioletSoft, EmeraldSoft))),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.AutoAwesome, null, tint = CyanBright, modifier = Modifier.size(36.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text("الوكيل الذكي Pro", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
        Spacer(Modifier.height(5.dp))
        Text(
            "بث حي • تفكير عميق • 18 أداة روت وبرمجة ويب • Diff ونسخ احتياطية • خطة عمل تفاعلية • وكلاء فرعيون",
            fontSize = 12.sp,
            color = TextSecondary
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MiniBadge(
                if (rootStatus.first) "روت: ${rootStatus.second}" else "روت: غير متاح",
                if (rootStatus.first) EmeraldBright else AmberWarn
            )
            MiniBadge(
                config.approvalMode.labelAr,
                when (config.approvalMode) {
                    ApprovalMode.SAFE -> CyanPrimary
                    ApprovalMode.AUTO -> AmberWarn
                    ApprovalMode.TURBO -> VioletPrimary
                }
            )
            if (config.streamingEnabled) MiniBadge("بث حي", EmeraldBright)
        }
        Spacer(Modifier.height(18.dp))

        val starters = listOf(
            Icons.Rounded.MonitorHeart to "افحص حالة الجهاز الكاملة في جدول منظم مع توصيات الأداء",
            Icons.Rounded.BugReport to "حلّل آخر أعطال logcat و dmesg وأخبرني بالسبب الجذري",
            Icons.Rounded.Extension to "دقّق وحدات Magisk وسكربتات service.d بحثاً عن أخطاء أو تعارضات",
            Icons.Rounded.TravelExplore to "ابحث في الويب عن أحدث حلول Play Integrity و Magisk 2026"
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            starters.forEach { (ic, text) ->
                Surface(
                    color = BgSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth().clickable { onPrompt(text) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(ic, null, tint = CyanPrimary, modifier = Modifier.size(18.dp))
                        Text(text, fontSize = 12.5.sp, color = TextPrimary, modifier = Modifier.weight(1f))
                    }
                }
            }
            OutlinedButton(
                onClick = onOpenSkills,
                border = BorderStroke(1.dp, VioletPrimary.copy(alpha = 0.5f)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.AutoFixHigh, null, tint = VioletPrimary, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text("تصفح مكتبة المهارات الجاهزة (8+ مهام احترافية)", color = VioletPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun MiniBadge(label: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.14f),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f))
    ) {
        Text(
            label,
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun UserBubble(msg: ChatMessage) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Surface(
            color = CyanSoft,
            shape = RoundedCornerShape(16.dp, 4.dp, 16.dp, 16.dp),
            border = BorderStroke(1.dp, CyanPrimary.copy(alpha = 0.4f)),
            modifier = Modifier.widthIn(max = 315.dp)
        ) {
            Column(modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp)) {
                if (msg.attachments.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.padding(bottom = 5.dp)) {
                        msg.attachments.forEach { att ->
                            MiniBadge(if (att.isImage) "📷 ${att.name}" else "📄 ${att.name}", CyanBright)
                        }
                    }
                }
                Text(msg.text, color = TextPrimary, fontSize = 13.5.sp, lineHeight = 20.sp)
            }
        }
    }
}

@Composable
private fun AssistantBubble(
    msg: ChatMessage,
    onCopy: () -> Unit,
    onCopyCode: (String) -> Unit
) {
    var showReasoning by remember(msg.id, msg.isStreaming) { mutableStateOf(msg.isStreaming && msg.text.isBlank()) }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
        Surface(
            color = BgSurface,
            shape = RoundedCornerShape(4.dp, 16.dp, 16.dp, 16.dp),
            border = BorderStroke(1.dp, if (msg.isStreaming) CyanPrimary.copy(alpha = 0.45f) else BorderSubtle),
            modifier = Modifier.fillMaxWidth(0.96f)
        ) {
            Column(modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp)) {
                // Collapsible thinking / reasoning block
                if (msg.reasoning.isNotBlank()) {
                    Surface(
                        color = VioletSoft.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, VioletPrimary.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable { showReasoning = !showReasoning },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    Icon(Icons.Rounded.Psychology, null, tint = VioletPrimary, modifier = Modifier.size(15.dp))
                                    Text(
                                        if (msg.isStreaming && msg.text.isBlank()) "يفكّر الوكيل بعمق..." else "تفكير الوكيل (${msg.reasoning.length} حرف)",
                                        fontSize = 11.sp,
                                        color = VioletPrimary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Icon(
                                    if (showReasoning) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    null, tint = VioletPrimary, modifier = Modifier.size(16.dp)
                                )
                            }
                            AnimatedVisibility(visible = showReasoning) {
                                Text(
                                    msg.reasoning,
                                    fontSize = 11.sp,
                                    lineHeight = 16.5.sp,
                                    color = TextSecondary,
                                    modifier = Modifier.padding(top = 6.dp)
                                )
                            }
                        }
                    }
                }

                if (msg.text.isNotBlank()) {
                    MarkdownText(
                        markdown = if (msg.isStreaming) "${msg.text} ▍" else msg.text,
                        onCopyCode = onCopyCode
                    )
                }

                if (!msg.isStreaming && msg.text.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (msg.tokensUsed > 0) {
                            Text("${msg.tokensUsed} توكن", fontSize = 10.sp, color = TextMuted, fontFamily = FontFamily.Monospace)
                        } else Spacer(Modifier.width(1.dp))
                        Row(
                            modifier = Modifier.clickable(onClick = onCopy),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, "نسخ", tint = TextMuted, modifier = Modifier.size(14.dp))
                            Text("نسخ الرد", fontSize = 10.5.sp, color = TextMuted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AskUserCard(au: AskUserData, onAnswer: (String) -> Unit) {
    var custom by remember { mutableStateOf("") }
    Surface(
        color = VioletSoft,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, VioletPrimary.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Icon(Icons.Rounded.HelpOutline, null, tint = VioletPrimary, modifier = Modifier.size(19.dp))
                Text("الوكيل يسألك للتوضيح", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = VioletPrimary)
            }
            Text(au.question, fontSize = 13.5.sp, color = TextPrimary, lineHeight = 20.sp)

            if (au.answered != null) {
                MiniBadge("إجابتك: ${au.answered}", EmeraldBright)
            } else {
                au.options.forEach { opt ->
                    Surface(
                        color = BgSurface,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, VioletPrimary.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth().clickable { onAnswer(opt) }
                    ) {
                        Text(opt, fontSize = 12.5.sp, color = TextPrimary, modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = custom,
                        onValueChange = { custom = it },
                        placeholder = { Text("أو اكتب إجابتك...", fontSize = 12.sp, color = TextMuted) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { if (custom.isNotBlank()) onAnswer(custom.trim()) },
                        colors = ButtonDefaults.buttonColors(containerColor = VioletPrimary, contentColor = BgObsidian),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("إرسال", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorBubble(text: String) {
    Surface(
        color = RedSoft,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, RedDanger.copy(alpha = 0.45f)),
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
    onApproveSession: () -> Unit,
    onDeny: () -> Unit,
    onUndo: () -> Unit,
    onCopy: () -> Unit
) {
    var expanded by remember(card.callId, card.status) {
        mutableStateOf(
            card.status == ToolStatus.PENDING_APPROVAL ||
                card.status == ToolStatus.ERROR ||
                card.diffPreview.isNotBlank() ||
                card.toolName == "run_subagent"
        )
    }

    val accent = when {
        card.status == ToolStatus.PENDING_APPROVAL && card.riskLevel == RiskLevel.CRITICAL -> RedDanger
        card.status == ToolStatus.PENDING_APPROVAL -> AmberWarn
        card.status == ToolStatus.ERROR || card.status == ToolStatus.DENIED -> RedDanger
        card.toolName == "run_subagent" -> VioletPrimary
        card.status == ToolStatus.DONE -> EmeraldBright
        else -> CyanPrimary
    }

    Surface(
        color = BgElevated,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = if (card.status == ToolStatus.PENDING_APPROVAL) 0.75f else 0.3f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(11.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = when (card.toolName) {
                            "run_shell" -> Icons.Rounded.Terminal
                            "read_file", "list_dir", "search_files" -> Icons.Rounded.FolderOpen
                            "edit_file", "write_file" -> Icons.Rounded.EditNote
                            "create_boot_script" -> Icons.Rounded.Bolt
                            "rollback_file" -> Icons.Rounded.Restore
                            "app_manager" -> Icons.Rounded.Apps
                            "logcat_analyze" -> Icons.Rounded.BugReport
                            "web_search", "fetch_webpage" -> Icons.Rounded.TravelExplore
                            "http_request" -> Icons.Rounded.Http
                            "get_device_context" -> Icons.Rounded.Memory
                            "run_subagent" -> Icons.Rounded.Hub
                            else -> Icons.Rounded.Psychology
                        },
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        card.titleAr,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (card.durationMs > 0) {
                        val secs = String.format("%.1fث", card.durationMs / 1000.0)
                        Text(secs, fontSize = 10.sp, color = TextMuted, fontFamily = FontFamily.Monospace)
                    }
                    MiniBadge(card.status.labelAr, accent)
                    Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = TextMuted, modifier = Modifier.size(17.dp))
                }
            }

            if (card.reasonAr.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(card.reasonAr, fontSize = 11.sp, color = if (card.riskLevel == RiskLevel.CRITICAL) RedDanger else TextSecondary)
            }

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(top = 7.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Surface(
                        color = BgCodeBlock,
                        shape = RoundedCornerShape(9.dp),
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(
                                text = card.argsPreview,
                                color = CyanBright,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(8.dp)
                            )
                        }
                    }

                    if (card.diffPreview.isNotBlank()) {
                        DiffBlockView(card.diffPreview)
                    }

                    if (card.output.isNotBlank()) {
                        Surface(
                            color = BgCodeBlock,
                            shape = RoundedCornerShape(9.dp),
                            border = BorderStroke(1.dp, BorderSubtle),
                            modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp)
                        ) {
                            if (card.toolName == "run_subagent") {
                                Box(modifier = Modifier.verticalScroll(rememberScrollState()).padding(9.dp)) {
                                    MarkdownText(card.output)
                                }
                            } else {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Box(
                                        modifier = Modifier
                                            .verticalScroll(rememberScrollState())
                                            .horizontalScroll(rememberScrollState())
                                            .padding(8.dp)
                                    ) {
                                        Text(
                                            text = card.output.take(6000),
                                            color = if (card.status == ToolStatus.ERROR) RedDanger else EmeraldBright,
                                            fontSize = 10.5.sp,
                                            lineHeight = 15.sp,
                                            fontFamily = FontFamily.Monospace
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (card.status != ToolStatus.PENDING_APPROVAL) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (card.backupId != null && card.status == ToolStatus.DONE) {
                                TextButton(onClick = onUndo, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                                    Icon(Icons.Rounded.Restore, null, tint = AmberWarn, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(3.dp))
                                    Text("تراجع (Undo)", fontSize = 11.sp, color = AmberWarn)
                                }
                            }
                            TextButton(onClick = onCopy, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                                Text("نسخ التفاصيل", fontSize = 11.sp, color = TextSecondary)
                            }
                        }
                    }
                }
            }

            if (card.status == ToolStatus.PENDING_APPROVAL) {
                Spacer(Modifier.height(9.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = onApprove,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (card.riskLevel == RiskLevel.CRITICAL) RedStrong else EmeraldAccent,
                            contentColor = if (card.riskLevel == RiskLevel.CRITICAL) Color.White else BgObsidian
                        ),
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(vertical = 8.dp)
                    ) {
                        Icon(Icons.Rounded.Check, null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            if (card.riskLevel == RiskLevel.CRITICAL) "أوافق (خطر)" else "تنفيذ",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    OutlinedButton(
                        onClick = onDeny,
                        border = BorderStroke(1.dp, RedDanger.copy(alpha = 0.6f)),
                        modifier = Modifier.weight(0.75f),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(vertical = 8.dp)
                    ) {
                        Icon(Icons.Rounded.Close, null, tint = RedDanger, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(3.dp))
                        Text("رفض", color = RedDanger, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (card.riskLevel == RiskLevel.MODIFY) {
                    TextButton(
                        onClick = onApproveSession,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text("الموافقة على التعديلات العادية طوال هذه الجلسة", fontSize = 10.5.sp, color = CyanBright)
                    }
                }
            }
        }
    }
}
