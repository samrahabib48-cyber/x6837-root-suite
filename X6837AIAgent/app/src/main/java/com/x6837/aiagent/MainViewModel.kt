package com.x6837.aiagent

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.x6837.aiagent.agent.*
import com.x6837.aiagent.core.AgentForegroundService
import com.x6837.aiagent.core.RiskLevel
import com.x6837.aiagent.core.RootShell
import com.x6837.aiagent.core.SecureStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

data class TerminalEntry(
    val id: String = UUID.randomUUID().toString(),
    val command: String,
    val output: String,
    val exitCode: Int? = null,
    val durationMs: Long = 0L,
    val isRunning: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val ctx: Context get() = getApplication<Application>().applicationContext

    private val _config = MutableStateFlow(SecureStore.loadConfig(ctx))
    val config: StateFlow<AgentConfig> = _config.asStateFlow()

    private val _rootStatus = MutableStateFlow(false to "جاري الفحص...")
    val rootStatus: StateFlow<Pair<Boolean, String>> = _rootStatus.asStateFlow()

    private val _sessions = MutableStateFlow<List<ChatSession>>(emptyList())
    val sessions: StateFlow<List<ChatSession>> = _sessions.asStateFlow()

    private val _activeSessionId = MutableStateFlow("")
    val activeSessionId: StateFlow<String> = _activeSessionId.asStateFlow()

    private val _auditLogs = MutableStateFlow<List<AuditEntry>>(emptyList())
    val auditLogs: StateFlow<List<AuditEntry>> = _auditLogs.asStateFlow()

    private val _memories = MutableStateFlow<List<MemoryEntry>>(emptyList())
    val memories: StateFlow<List<MemoryEntry>> = _memories.asStateFlow()

    private val _customSkills = MutableStateFlow<List<AgentSkill>>(emptyList())
    val customSkills: StateFlow<List<AgentSkill>> = _customSkills.asStateFlow()

    private val _backups = MutableStateFlow<List<FileBackupEntry>>(emptyList())
    val backups: StateFlow<List<FileBackupEntry>> = _backups.asStateFlow()

    private val _pendingAttachments = MutableStateFlow<List<ChatAttachment>>(emptyList())
    val pendingAttachments: StateFlow<List<ChatAttachment>> = _pendingAttachments.asStateFlow()

    private val _terminalHistory = MutableStateFlow<List<TerminalEntry>>(emptyList())
    val terminalHistory: StateFlow<List<TerminalEntry>> = _terminalHistory.asStateFlow()

    private val _terminalRunning = MutableStateFlow(false)
    val terminalRunning: StateFlow<Boolean> = _terminalRunning.asStateFlow()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _statusText = MutableStateFlow("")
    val statusText: StateFlow<String> = _statusText.asStateFlow()

    private val _toast = MutableStateFlow<String?>(null)
    val toast: StateFlow<String?> = _toast.asStateFlow()

    private val _testResult = MutableStateFlow<Pair<Boolean, String>?>(null)
    val testResult: StateFlow<Pair<Boolean, String>?> = _testResult.asStateFlow()

    private val _testing = MutableStateFlow(false)
    val testing: StateFlow<Boolean> = _testing.asStateFlow()

    private val _fetchedModels = MutableStateFlow<List<String>>(emptyList())
    val fetchedModels: StateFlow<List<String>> = _fetchedModels.asStateFlow()

    private val _fetchingModels = MutableStateFlow(false)
    val fetchingModels: StateFlow<Boolean> = _fetchingModels.asStateFlow()

    private val _sharedPrompt = MutableStateFlow<String?>(null)
    val sharedPrompt: StateFlow<String?> = _sharedPrompt.asStateFlow()

    private val _allowModifySessions = mutableSetOf<String>()
    private var agentJob: Job? = null
    private var terminalJob: Job? = null
    private val pendingApprovals = mutableMapOf<String, CompletableDeferred<Boolean>>()
    private val pendingQuestions = mutableMapOf<String, CompletableDeferred<String>>()

    init {
        val loaded = SecureStore.loadSessions(ctx)
        if (loaded.isEmpty()) {
            val first = ChatSession()
            _sessions.value = listOf(first)
            _activeSessionId.value = first.id
        } else {
            _sessions.value = loaded
            _activeSessionId.value = loaded.first().id
        }
        _auditLogs.value = SecureStore.loadAudit(ctx)
        _memories.value = SecureStore.loadMemories(ctx)
        _customSkills.value = SecureStore.loadCustomSkills(ctx)
        _backups.value = SecureStore.loadBackups(ctx)
        AgentForegroundService.onStopRequested = { stopAgent() }
        refreshRoot()
    }

    override fun onCleared() {
        super.onCleared()
        AgentForegroundService.onStopRequested = null
    }

    fun refreshRoot() {
        viewModelScope.launch {
            _rootStatus.value = RootShell.checkRoot()
        }
    }

    fun clearToast() { _toast.value = null }
    fun clearTestResult() { _testResult.value = null }
    fun consumeSharedPrompt() { _sharedPrompt.value = null }

    fun activeSession(): ChatSession {
        return _sessions.value.firstOrNull { it.id == _activeSessionId.value }
            ?: _sessions.value.firstOrNull()
            ?: ChatSession().also {
                _sessions.value = listOf(it)
                _activeSessionId.value = it.id
            }
    }

    fun saveConfig(newConfig: AgentConfig) {
        val updatedKeys = newConfig.providerKeys.toMutableMap()
        if (newConfig.apiKey.isNotBlank()) updatedKeys[newConfig.presetId] = newConfig.apiKey
        val finalized = newConfig.copy(providerKeys = updatedKeys)
        _config.value = finalized
        SecureStore.saveConfig(ctx, finalized)
        _toast.value = "تم حفظ الإعدادات بشكل مشفّر."
    }

    fun quickSwitchModel(model: String) {
        val updated = _config.value.copy(model = model.trim())
        _config.value = updated
        SecureStore.saveConfig(ctx, updated)
        _toast.value = "تم التبديل إلى: $model"
    }

    fun quickSwitchApproval(mode: ApprovalMode) {
        val updated = _config.value.copy(approvalMode = mode)
        _config.value = updated
        SecureStore.saveConfig(ctx, updated)
        _toast.value = "الوضع: ${mode.labelAr}"
    }

    fun testApiConnection(candidate: AgentConfig) {
        viewModelScope.launch {
            _testing.value = true
            _testResult.value = null
            _testResult.value = LlmClient.testConnection(candidate)
            _testing.value = false
        }
    }

    fun fetchAvailableModels(candidate: AgentConfig) {
        viewModelScope.launch {
            _fetchingModels.value = true
            val (ok, list) = LlmClient.fetchModels(candidate)
            _fetchingModels.value = false
            if (ok) {
                _fetchedModels.value = list
                _toast.value = "تم جلب ${list.size} نموذجاً من المزوّد."
            } else {
                _toast.value = "تعذّر جلب النماذج: ${list.firstOrNull().orEmpty()}"
            }
        }
    }

    // ============== SESSIONS ==============
    fun newSession() {
        stopAgent()
        val s = ChatSession()
        _sessions.value = listOf(s) + _sessions.value
        _activeSessionId.value = s.id
        SecureStore.saveSessions(ctx, _sessions.value)
    }

    fun selectSession(id: String) {
        stopAgent()
        _activeSessionId.value = id
    }

    fun renameSession(id: String, newTitle: String) {
        val t = newTitle.trim()
        if (t.isBlank()) return
        _sessions.value = _sessions.value.map { if (it.id == id) it.copy(title = t) else it }
        SecureStore.saveSessions(ctx, _sessions.value)
    }

    fun togglePinSession(id: String) {
        _sessions.value = _sessions.value.map { if (it.id == id) it.copy(pinned = !it.pinned) else it }
            .sortedWith(compareByDescending<ChatSession> { it.pinned }.thenByDescending { it.updatedAt })
        SecureStore.saveSessions(ctx, _sessions.value)
    }

    fun deleteSession(id: String) {
        if (_activeSessionId.value == id) stopAgent()
        _allowModifySessions.remove(id)
        val updated = _sessions.value.filterNot { it.id == id }
        if (updated.isEmpty()) {
            val fresh = ChatSession()
            _sessions.value = listOf(fresh)
            _activeSessionId.value = fresh.id
        } else {
            _sessions.value = updated
            if (_activeSessionId.value == id) _activeSessionId.value = updated.first().id
        }
        SecureStore.saveSessions(ctx, _sessions.value)
    }

    fun shareSessionMarkdown(session: ChatSession) {
        val md = SecureStore.exportSessionMarkdown(session)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, session.title)
            putExtra(Intent.EXTRA_TEXT, md)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(Intent.createChooser(send, "تصدير المحادثة (Markdown)").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    // ============== MEMORY, SKILLS & BACKUPS ==============
    fun addOrUpdateMemory(key: String, value: String) {
        val list = _memories.value.filterNot { it.key == key } + MemoryEntry(key, value)
        _memories.value = list
        SecureStore.saveMemories(ctx, list)
    }

    fun deleteMemory(key: String) {
        val list = _memories.value.filterNot { it.key == key }
        _memories.value = list
        SecureStore.saveMemories(ctx, list)
    }

    fun saveCustomSkill(skill: AgentSkill) {
        val list = _customSkills.value.filterNot { it.id == skill.id } + skill.copy(isBuiltIn = false)
        _customSkills.value = list
        SecureStore.saveCustomSkills(ctx, list)
        _toast.value = "تم حفظ المهارة."
    }

    fun deleteCustomSkill(id: String) {
        val list = _customSkills.value.filterNot { it.id == id }
        _customSkills.value = list
        SecureStore.saveCustomSkills(ctx, list)
    }

    fun restoreBackup(backupId: String) {
        viewModelScope.launch {
            val entry = _backups.value.firstOrNull { it.id == backupId }
            if (entry == null) {
                _toast.value = "النسخة الاحتياطية غير موجودة."
                return@launch
            }
            val file = File(entry.backupPath)
            if (!file.exists()) {
                _toast.value = "ملف النسخة غير موجود على القرص."
                return@launch
            }
            val content = withContext(Dispatchers.IO) { file.readText(Charsets.UTF_8) }
            val marker = "EOF_RB_${System.currentTimeMillis()}"
            val r = RootShell.exec("cat <<'$marker' > ${RootShell.shQuote(entry.originalPath)}\n$content\n$marker", 15_000L)
            _toast.value = if (r.isSuccess) "تمت استعادة ${entry.originalPath} بنجاح!" else "فشل الاسترجاع: ${r.combined.take(120)}"
        }
    }

    fun clearAuditLogs() {
        _auditLogs.value = emptyList()
        SecureStore.saveAudit(ctx, emptyList())
        _toast.value = "تم مسح سجل التدقيق."
    }

    fun copyText(label: String, text: String) {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        _toast.value = "تم النسخ إلى الحافظة."
    }

    // ============== ATTACHMENTS ==============
    fun addAttachmentFromUri(uri: Uri) {
        viewModelScope.launch {
            val att = withContext(Dispatchers.IO) { readAttachment(uri) }
            if (att != null) {
                _pendingAttachments.value = (_pendingAttachments.value + att).takeLast(4)
                _toast.value = "تم إرفاق: ${att.name}"
            } else {
                _toast.value = "تعذّر قراءة المرفق."
            }
        }
    }

    fun removeAttachment(id: String) {
        _pendingAttachments.value = _pendingAttachments.value.filterNot { it.id == id }
    }

    fun handleIncomingShareText(text: String) {
        _sharedPrompt.value = text
    }

    private fun readAttachment(uri: Uri): ChatAttachment? {
        return try {
            val cr = ctx.contentResolver
            val mime = cr.getType(uri).orEmpty().ifBlank { "application/octet-stream" }
            var name = "attachment"
            cr.query(uri, null, null, null, null)?.use { c ->
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && c.moveToFirst()) name = c.getString(idx) ?: name
            }
            val isImage = mime.startsWith("image/")
            if (isImage) {
                val rawBytes = cr.openInputStream(uri)?.use { it.readBytes() } ?: return null
                val bmp = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: return null
                val maxSide = 1280
                val scale = minOf(1f, maxSide.toFloat() / maxOf(bmp.width, bmp.height))
                val resized = if (scale < 1f) {
                    Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true)
                } else bmp
                val baos = ByteArrayOutputStream()
                resized.compress(Bitmap.CompressFormat.JPEG, 82, baos)
                val encoded = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                ChatAttachment(name = name, mimeType = "image/jpeg", isImage = true, sizeBytes = rawBytes.size.toLong(), base64Data = encoded)
            } else {
                val text = cr.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                ChatAttachment(name = name, mimeType = mime, isImage = false, sizeBytes = text.length.toLong(), textContent = text.take(18_000))
            }
        } catch (_: Exception) {
            null
        }
    }

    // ============== QUICK TERMINAL ==============
    fun runTerminalCommand(command: String) {
        val cmd = command.trim()
        if (cmd.isBlank() || _terminalRunning.value) return
        val entryId = UUID.randomUUID().toString()
        _terminalHistory.value = _terminalHistory.value + TerminalEntry(id = entryId, command = cmd, output = "", isRunning = true)
        terminalJob = viewModelScope.launch {
            _terminalRunning.value = true
            val liveBuf = StringBuilder()
            val res = RootShell.exec(cmd, timeoutMs = 45_000L) { line ->
                if (liveBuf.length < 18_000) {
                    liveBuf.append(line).append('\n')
                    val snapshot = liveBuf.toString()
                    _terminalHistory.value = _terminalHistory.value.map {
                        if (it.id == entryId) it.copy(output = snapshot) else it
                    }
                }
            }
            _terminalHistory.value = _terminalHistory.value.map {
                if (it.id == entryId) it.copy(
                    output = res.combined.ifBlank { "(لا يوجد مخرج)" },
                    exitCode = res.exitCode,
                    durationMs = res.durationMs,
                    isRunning = false
                ) else it
            }
            _terminalRunning.value = false
        }
    }

    fun stopTerminal() {
        terminalJob?.cancel()
        terminalJob = null
        _terminalRunning.value = false
    }

    fun clearTerminal() {
        _terminalHistory.value = emptyList()
    }

    // ============== APPROVALS & QUESTIONS ==============
    fun respondApproval(callId: String, approved: Boolean, allowSessionModify: Boolean = false) {
        if (approved && allowSessionModify) {
            _allowModifySessions += _activeSessionId.value
        }
        pendingApprovals.remove(callId)?.complete(approved)
    }

    fun answerQuestion(callId: String, answer: String) {
        pendingQuestions.remove(callId)?.complete(answer)
    }

    fun stopAgent() {
        pendingApprovals.values.forEach { it.complete(false) }
        pendingApprovals.clear()
        pendingQuestions.values.forEach { it.complete("(توقفت المهمة)") }
        pendingQuestions.clear()
        agentJob?.cancel()
        agentJob = null
        _isRunning.value = false
        _statusText.value = ""
        AgentForegroundService.stop(ctx)
    }

    private fun updateLiveStatus(text: String) {
        _statusText.value = text
        if (_config.value.keepAwakeInBackground && _isRunning.value) {
            AgentForegroundService.startOrUpdate(ctx, text)
        }
    }

    // ============== MAIN AGENT EXECUTION LOOP ==============
    fun sendUserMessage(rawText: String, clearPendingAttachments: Boolean = true) {
        val attachments = if (clearPendingAttachments) _pendingAttachments.value else emptyList()
        val text = rawText.trim()
        if ((text.isBlank() && attachments.isEmpty()) || _isRunning.value) return
        if (clearPendingAttachments) _pendingAttachments.value = emptyList()

        val sessionId = activeSession().id
        val userPromptForWire = buildString {
            append(text.ifBlank { "حلّل المرفقات التالية بدقة." })
            attachments.filter { !it.isImage && it.textContent.isNotBlank() }.forEach { file ->
                append("\n\n--- مرفق: ${file.name} ---\n")
                append(file.textContent.take(14_000))
            }
        }

        val userMsg = ChatMessage(role = "user", text = text.ifBlank { "تحليل مرفق" }, attachments = attachments)
        val wireUser = WireMessage(role = "user", text = userPromptForWire, attachments = attachments)
        appendMessage(sessionId, userMsg, newTitleIfEmpty = (text.ifBlank { attachments.firstOrNull()?.name ?: "محادثة" }).take(38))
        appendWire(sessionId, wireUser)

        agentJob = viewModelScope.launch {
            _isRunning.value = true
            try {
                runAgentLoop(sessionId)
            } finally {
                _isRunning.value = false
                _statusText.value = ""
                AgentForegroundService.stop(ctx)
                SecureStore.saveSessions(ctx, _sessions.value)
            }
        }
    }

    private suspend fun runAgentLoop(sessionId: String) {
        val cfg = _config.value
        val memContext = if (_memories.value.isNotEmpty()) {
            "\n\n## ذاكرة دائمة عن المستخدم وجهازه:\n" +
                _memories.value.joinToString("\n") { "- ${it.key}: ${it.value}" }
        } else ""
        val rootNote = "\n\n## حالة الروت الحالية: ${if (_rootStatus.value.first) "متاح (${_rootStatus.value.second})" else "غير متاح أو مرفوض"}."
        val effectiveSystem = cfg.systemPrompt + memContext + rootNote

        for (step in 1..cfg.maxSteps) {
            updateLiveStatus("يفكّر ويخطط... ($step/${cfg.maxSteps})")
            val currentWire = compactWireHistory(activeSessionById(sessionId)?.wireHistory.orEmpty())

            // Create live streaming placeholder bubble
            val streamMsgId = UUID.randomUUID().toString()
            var bubbleInserted = false
            val liveText = StringBuilder()
            val liveReason = StringBuilder()
            var lastUiPush = 0L

            fun pushStreamBubble(force: Boolean = false) {
                val now = System.currentTimeMillis()
                if (!force && now - lastUiPush < 45L) return
                lastUiPush = now
                if (!bubbleInserted) {
                    bubbleInserted = true
                    appendMessage(
                        sessionId,
                        ChatMessage(
                            id = streamMsgId,
                            role = "assistant",
                            text = liveText.toString(),
                            reasoning = liveReason.toString(),
                            isStreaming = true
                        )
                    )
                } else {
                    updateMessage(sessionId, streamMsgId) {
                        it.copy(text = liveText.toString(), reasoning = liveReason.toString(), isStreaming = true)
                    }
                }
            }

            val resp = LlmClient.sendTurn(
                config = cfg,
                systemPrompt = effectiveSystem,
                history = currentWire,
                callbacks = LlmClient.StreamCallbacks(
                    onTextDelta = { d ->
                        liveText.append(d)
                        pushStreamBubble()
                    },
                    onReasoningDelta = { d ->
                        liveReason.append(d)
                        updateLiveStatus("يفكّر بعمق... ($step/${cfg.maxSteps})")
                        pushStreamBubble()
                    }
                )
            )

            if (resp.usage.totalTokens > 0) {
                addSessionUsage(sessionId, resp.usage)
            }

            if (resp.error != null) {
                if (bubbleInserted) {
                    removeMessage(sessionId, streamMsgId)
                }
                appendMessage(sessionId, ChatMessage(role = "error", text = resp.error))
                return
            }

            // Finalize assistant text/reasoning bubble
            if (resp.text.isNotBlank() || resp.reasoning.isNotBlank()) {
                if (!bubbleInserted) {
                    appendMessage(
                        sessionId,
                        ChatMessage(
                            id = streamMsgId,
                            role = "assistant",
                            text = resp.text,
                            reasoning = resp.reasoning,
                            tokensUsed = resp.usage.totalTokens,
                            isStreaming = false
                        )
                    )
                } else {
                    updateMessage(sessionId, streamMsgId) {
                        it.copy(
                            text = resp.text,
                            reasoning = resp.reasoning,
                            tokensUsed = resp.usage.totalTokens,
                            isStreaming = false
                        )
                    }
                }
            } else if (bubbleInserted) {
                removeMessage(sessionId, streamMsgId)
            }

            if (resp.toolCalls.isEmpty()) {
                if (resp.text.isNotBlank()) {
                    appendWire(sessionId, WireMessage(role = "assistant", text = resp.text, reasoning = resp.reasoning))
                } else {
                    appendMessage(sessionId, ChatMessage(role = "assistant", text = "(انتهت المهمة بدون رد نصي إضافي)"))
                }
                return
            }

            appendWire(sessionId, WireMessage(role = "assistant", text = resp.text, reasoning = resp.reasoning, toolCalls = resp.toolCalls))

            for (tc in resp.toolCalls) {
                // Handle special interactive tools directly
                if (tc.name == "update_plan") {
                    val stepsArr = tc.args.optJSONArray("steps") ?: JSONArray()
                    val newPlan = List(stepsArr.length()) { i ->
                        val so = stepsArr.getJSONObject(i)
                        val st = when (so.optString("status").lowercase()) {
                            "in_progress" -> PlanStepStatus.IN_PROGRESS
                            "done" -> PlanStepStatus.DONE
                            "failed" -> PlanStepStatus.FAILED
                            "skipped" -> PlanStepStatus.SKIPPED
                            else -> PlanStepStatus.PENDING
                        }
                        PlanStep(so.optString("title"), st)
                    }
                    updateSessionPlan(sessionId, newPlan)
                    appendWire(
                        sessionId,
                        WireMessage(
                            role = "tool",
                            toolCallId = tc.id,
                            toolName = tc.name,
                            toolResult = "Plan updated (${newPlan.count { it.status == PlanStepStatus.DONE }}/${newPlan.size} done)."
                        )
                    )
                    continue
                }

                if (tc.name == "ask_user") {
                    val question = tc.args.optString("question")
                    val optsArr = tc.args.optJSONArray("options") ?: JSONArray()
                    val options = List(optsArr.length()) { idx -> optsArr.optString(idx) }.filter { it.isNotBlank() }
                    val askMsgId = UUID.randomUUID().toString()
                    appendMessage(
                        sessionId,
                        ChatMessage(
                            id = askMsgId,
                            role = "ask_user",
                            text = question,
                            askUser = AskUserData(callId = tc.id, question = question, options = options)
                        )
                    )
                    updateLiveStatus("بانتظار إجابتك...")
                    val deferred = CompletableDeferred<String>()
                    pendingQuestions[tc.id] = deferred
                    val answer = deferred.await()
                    pendingQuestions.remove(tc.id)
                    updateMessage(sessionId, askMsgId) {
                        it.copy(askUser = it.askUser?.copy(answered = answer))
                    }
                    appendWire(
                        sessionId,
                        WireMessage(role = "tool", toolCallId = tc.id, toolName = tc.name, toolResult = "User answered: $answer")
                    )
                    continue
                }

                if (tc.name == "run_subagent") {
                    val role = tc.args.optString("role", "وكيل فرعي")
                    val task = tc.args.optString("task")
                    val cardMsgId = UUID.randomUUID().toString()
                    val initCard = ToolCardData(
                        callId = tc.id,
                        toolName = "run_subagent",
                        titleAr = "وكيل فرعي: $role",
                        argsPreview = task,
                        reasonAr = "يعمل بسياق معزول وسيرجع لك ملخصاً مركزاً",
                        riskLevel = RiskLevel.SAFE_READ,
                        status = ToolStatus.RUNNING
                    )
                    appendMessage(sessionId, ChatMessage(id = cardMsgId, role = "tool_card", text = "", toolCard = initCard))
                    updateLiveStatus("وكيل فرعي يعمل: $role...")
                    val startMs = System.currentTimeMillis()
                    val subSummary = runSubagentTask(cfg, role, task) { status ->
                        updateToolCard(sessionId, cardMsgId) { it.copy(output = status) }
                    }
                    val dur = System.currentTimeMillis() - startMs
                    updateToolCard(sessionId, cardMsgId) {
                        it.copy(status = ToolStatus.DONE, output = subSummary, durationMs = dur)
                    }
                    appendWire(sessionId, WireMessage(role = "tool", toolCallId = tc.id, toolName = tc.name, toolResult = subSummary))
                    logAudit("run_subagent", "$role: ${task.take(120)}", RiskLevel.SAFE_READ, "ناجح", dur, subSummary.take(1200))
                    continue
                }

                val (titleAr, preview, assessment) = AgentTools.describeCall(tc)
                val needsApproval = when (assessment.level) {
                    RiskLevel.CRITICAL -> true
                    RiskLevel.MODIFY -> cfg.approvalMode == ApprovalMode.SAFE && sessionId !in _allowModifySessions
                    RiskLevel.SAFE_READ -> false
                }

                val cardMsgId = UUID.randomUUID().toString()
                val initialCard = ToolCardData(
                    callId = tc.id,
                    toolName = tc.name,
                    titleAr = titleAr,
                    argsPreview = preview,
                    reasonAr = assessment.reasonAr,
                    riskLevel = assessment.level,
                    status = if (needsApproval) ToolStatus.PENDING_APPROVAL else ToolStatus.RUNNING
                )
                appendMessage(sessionId, ChatMessage(id = cardMsgId, role = "tool_card", text = "", toolCard = initialCard))

                var approved = true
                if (needsApproval) {
                    updateLiveStatus("بانتظار موافقتك: $titleAr")
                    val deferred = CompletableDeferred<Boolean>()
                    pendingApprovals[tc.id] = deferred
                    approved = deferred.await()
                    pendingApprovals.remove(tc.id)
                }

                if (!approved) {
                    updateToolCard(sessionId, cardMsgId) {
                        it.copy(status = ToolStatus.DENIED, output = "تم رفض التنفيذ من قِبل المستخدم.")
                    }
                    logAudit(tc.name, preview, assessment.level, "مرفوض", 0L, "تم الرفض")
                    appendWire(
                        sessionId,
                        WireMessage(
                            role = "tool",
                            toolCallId = tc.id,
                            toolName = tc.name,
                            toolResult = "User DENIED execution of this action. Explain politely or suggest a safer alternative."
                        )
                    )
                    continue
                }

                updateToolCard(sessionId, cardMsgId) { it.copy(status = ToolStatus.RUNNING) }
                updateLiveStatus("ينفّذ: $titleAr...")

                val execRes = AgentTools.execute(
                    context = ctx,
                    config = cfg,
                    call = tc,
                    onSaveMemory = { k, v -> addOrUpdateMemory(k, v) },
                    onDeleteMemory = { k -> deleteMemory(k) },
                    onListMemories = { _memories.value },
                    onBackupCreated = { bk -> _backups.value = (listOf(bk) + _backups.value).take(60) },
                    onLiveOutput = { partial ->
                        updateToolCard(sessionId, cardMsgId) { it.copy(output = partial) }
                    }
                )

                updateToolCard(sessionId, cardMsgId) {
                    it.copy(
                        status = if (execRes.success) ToolStatus.DONE else ToolStatus.ERROR,
                        output = execRes.output,
                        diffPreview = execRes.diffPreview,
                        backupId = execRes.backupId,
                        durationMs = execRes.durationMs,
                        exitCode = execRes.exitCode,
                        filePath = execRes.filePath
                    )
                }
                logAudit(
                    toolName = tc.name,
                    summary = preview.take(240),
                    risk = assessment.level,
                    status = if (execRes.success) "ناجح" else "فشل",
                    durationMs = execRes.durationMs,
                    output = execRes.output.take(1500)
                )
                appendWire(
                    sessionId,
                    WireMessage(role = "tool", toolCallId = tc.id, toolName = tc.name, toolResult = execRes.output)
                )
            }
        }

        appendMessage(
            sessionId,
            ChatMessage(
                role = "assistant",
                text = "وصل الوكيل إلى الحد الأقصى للخطوات (${cfg.maxSteps}). يمكنك زيادة الحد من الإعدادات أو كتابة «أكمل» للمتابعة."
            )
        )
    }

    // Autonomous isolated read-only sub-agent for deep research/log analysis
    private suspend fun runSubagentTask(
        cfg: AgentConfig,
        role: String,
        task: String,
        onStatus: (String) -> Unit
    ): String {
        val subSys = "أنت وكيل فرعي متخصص (الدور: $role). أنجز المهمة بدقة عبر الأدوات ثم اكتب ملخصاً عربياً واضحاً وموثقاً للوكيل الرئيسي بدون حشو."
        val subHistory = mutableListOf(WireMessage(role = "user", text = task))
        val subOpenAi = AgentTools.toOpenAiToolsJson(includeInteractive = false)
        val subGemini = AgentTools.toGeminiToolsJson(includeInteractive = false)
        val subAnthropic = AgentTools.toAnthropicToolsJson(includeInteractive = false)
        val trace = StringBuilder()

        for (step in 1..6) {
            onStatus("الخطوة $step/6...\n$trace")
            val resp = LlmClient.sendTurn(
                config = cfg.copy(streamingEnabled = false),
                systemPrompt = subSys,
                history = subHistory,
                toolsEnabled = true,
                toolOverrideOpenAi = subOpenAi,
                toolOverrideGemini = subGemini,
                toolOverrideAnthropic = subAnthropic
            )
            if (resp.error != null) return "فشل الوكيل الفرعي: ${resp.error}"
            if (resp.toolCalls.isEmpty()) return resp.text.ifBlank { "(انتهى بدون ملخص)" }
            subHistory.add(WireMessage(role = "assistant", text = resp.text, toolCalls = resp.toolCalls))
            for (tc in resp.toolCalls) {
                val (_, preview, assess) = AgentTools.describeCall(tc)
                if (assess.level != RiskLevel.SAFE_READ) {
                    subHistory.add(
                        WireMessage(
                            role = "tool",
                            toolCallId = tc.id,
                            toolName = tc.name,
                            toolResult = "Subagent is read-only and cannot run modifying/critical actions."
                        )
                    )
                    continue
                }
                trace.appendLine("• ${tc.name}: ${preview.take(60)}")
                onStatus(trace.toString())
                val res = AgentTools.execute(
                    context = ctx,
                    config = cfg,
                    call = tc,
                    onSaveMemory = { _, _ -> },
                    onDeleteMemory = {},
                    onListMemories = { _memories.value },
                    onBackupCreated = {}
                )
                subHistory.add(WireMessage(role = "tool", toolCallId = tc.id, toolName = tc.name, toolResult = res.output.take(5000)))
            }
        }
        return "وصل الوكيل الفرعي للحد الأقصى (6 خطوات).\n$trace"
    }

    // Keep context window compact without losing recent tool outputs
    private fun compactWireHistory(raw: List<WireMessage>): List<WireMessage> {
        val recent = raw.takeLast(44)
        return recent.mapIndexed { idx, m ->
            val isOld = idx < recent.size - 16
            if (isOld && m.role == "tool" && (m.toolResult?.length ?: 0) > 700) {
                m.copy(toolResult = m.toolResult!!.take(600) + "\n...[مختصر لتوفير الذاكرة]")
            } else {
                m
            }
        }
    }

    private fun activeSessionById(id: String): ChatSession? = _sessions.value.firstOrNull { it.id == id }

    private fun appendMessage(sessionId: String, msg: ChatMessage, newTitleIfEmpty: String? = null) {
        _sessions.value = _sessions.value.map { s ->
            if (s.id != sessionId) s
            else s.copy(
                title = if (newTitleIfEmpty != null && s.messages.isEmpty()) newTitleIfEmpty else s.title,
                updatedAt = System.currentTimeMillis(),
                messages = s.messages + msg
            )
        }
    }

    private fun appendWire(sessionId: String, w: WireMessage) {
        _sessions.value = _sessions.value.map { s ->
            if (s.id != sessionId) s else s.copy(wireHistory = s.wireHistory + w)
        }
    }

    private fun updateMessage(sessionId: String, msgId: String, transform: (ChatMessage) -> ChatMessage) {
        _sessions.value = _sessions.value.map { s ->
            if (s.id != sessionId) s
            else s.copy(messages = s.messages.map { if (it.id == msgId) transform(it) else it })
        }
    }

    private fun removeMessage(sessionId: String, msgId: String) {
        _sessions.value = _sessions.value.map { s ->
            if (s.id != sessionId) s
            else s.copy(messages = s.messages.filterNot { it.id == msgId })
        }
    }

    private fun updateToolCard(sessionId: String, msgId: String, transform: (ToolCardData) -> ToolCardData) {
        _sessions.value = _sessions.value.map { s ->
            if (s.id != sessionId) s
            else s.copy(
                messages = s.messages.map { m ->
                    if (m.id == msgId && m.toolCard != null) m.copy(toolCard = transform(m.toolCard))
                    else m
                }
            )
        }
    }

    private fun updateSessionPlan(sessionId: String, plan: List<PlanStep>) {
        _sessions.value = _sessions.value.map { s ->
            if (s.id != sessionId) s else s.copy(plan = plan)
        }
    }

    private fun addSessionUsage(sessionId: String, delta: TokenUsage) {
        _sessions.value = _sessions.value.map { s ->
            if (s.id != sessionId) s else s.copy(totalUsage = s.totalUsage + delta)
        }
    }

    private fun logAudit(toolName: String, summary: String, risk: RiskLevel, status: String, durationMs: Long, output: String) {
        val entry = AuditEntry(
            toolName = toolName,
            summary = summary,
            riskLevel = risk,
            status = status,
            durationMs = durationMs,
            outputPreview = output
        )
        val updated = (listOf(entry) + _auditLogs.value).take(300)
        _auditLogs.value = updated
        SecureStore.saveAudit(ctx, updated)
    }
}
