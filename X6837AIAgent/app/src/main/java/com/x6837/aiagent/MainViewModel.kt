package com.x6837.aiagent

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.x6837.aiagent.agent.*
import com.x6837.aiagent.core.RiskLevel
import com.x6837.aiagent.core.RootShell
import com.x6837.aiagent.core.SecureStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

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

    private var agentJob: Job? = null
    private val pendingApprovals = mutableMapOf<String, CompletableDeferred<Boolean>>()

    init {
        val loadedSessions = SecureStore.loadSessions(ctx)
        if (loadedSessions.isEmpty()) {
            val first = ChatSession()
            _sessions.value = listOf(first)
            _activeSessionId.value = first.id
        } else {
            _sessions.value = loadedSessions
            _activeSessionId.value = loadedSessions.first().id
        }
        _auditLogs.value = SecureStore.loadAudit(ctx)
        _memories.value = SecureStore.loadMemories(ctx)
        refreshRoot()
    }

    fun refreshRoot() {
        viewModelScope.launch {
            _rootStatus.value = RootShell.checkRoot()
        }
    }

    fun clearToast() { _toast.value = null }
    fun clearTestResult() { _testResult.value = null }

    fun activeSession(): ChatSession {
        return _sessions.value.firstOrNull { it.id == _activeSessionId.value }
            ?: _sessions.value.firstOrNull()
            ?: ChatSession().also {
                _sessions.value = listOf(it)
                _activeSessionId.value = it.id
            }
    }

    fun saveConfig(newConfig: AgentConfig) {
        _config.value = newConfig
        SecureStore.saveConfig(ctx, newConfig)
        _toast.value = "تم حفظ الإعدادات بشكل مشفّر."
    }

    fun testApiConnection(candidate: AgentConfig) {
        viewModelScope.launch {
            _testing.value = true
            _testResult.value = null
            _testResult.value = LlmClient.testConnection(candidate)
            _testing.value = false
        }
    }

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

    fun deleteSession(id: String) {
        if (_activeSessionId.value == id) stopAgent()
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

    fun respondApproval(callId: String, approved: Boolean) {
        pendingApprovals.remove(callId)?.complete(approved)
    }

    fun stopAgent() {
        pendingApprovals.values.forEach { it.complete(false) }
        pendingApprovals.clear()
        agentJob?.cancel()
        agentJob = null
        _isRunning.value = false
        _statusText.value = ""
    }

    fun sendUserMessage(rawText: String) {
        val text = rawText.trim()
        if (text.isBlank() || _isRunning.value) return

        val sessionId = activeSession().id
        val userMsg = ChatMessage(role = "user", text = text)
        appendMessage(sessionId, userMsg, newTitleIfEmpty = text.take(36))

        agentJob = viewModelScope.launch {
            _isRunning.value = true
            try {
                runAgentLoop(sessionId)
            } finally {
                _isRunning.value = false
                _statusText.value = ""
                SecureStore.saveSessions(ctx, _sessions.value)
            }
        }
    }

    private suspend fun runAgentLoop(sessionId: String) {
        val cfg = _config.value
        val wireHistory = buildWireHistory(sessionId).toMutableList()
        val memContext = if (_memories.value.isNotEmpty()) {
            "\n\nمعلومات محفوظة عن المستخدم وجهازه:\n" +
                _memories.value.joinToString("\n") { "- ${it.key}: ${it.value}" }
        } else ""
        val rootNote = "\n\nحالة الروت الحالية داخل التطبيق: ${if (_rootStatus.value.first) "متاح (${_rootStatus.value.second})" else "غير متاح أو مرفوض"}."
        val effectiveSystem = cfg.systemPrompt + memContext + rootNote

        for (step in 1..cfg.maxSteps) {
            _statusText.value = "يفكّر ويخطط... (خطوة $step/${cfg.maxSteps})"
            val resp = LlmClient.sendTurn(cfg, effectiveSystem, wireHistory)

            if (resp.error != null) {
                appendMessage(sessionId, ChatMessage(role = "error", text = resp.error))
                return
            }

            if (resp.toolCalls.isEmpty()) {
                val finalText = resp.text.ifBlank { "(انتهت المهمة بدون رد نصي إضافي)" }
                appendMessage(sessionId, ChatMessage(role = "assistant", text = finalText))
                return
            }

            // Record assistant message with optional thought text + tool calls
            if (resp.text.isNotBlank()) {
                appendMessage(sessionId, ChatMessage(role = "assistant", text = resp.text))
            }
            wireHistory.add(WireMessage(role = "assistant", text = resp.text, toolCalls = resp.toolCalls))

            for (tc in resp.toolCalls) {
                val (titleAr, preview, assessment) = AgentTools.describeCall(tc)
                val needsApproval = when (assessment.level) {
                    RiskLevel.CRITICAL -> true
                    RiskLevel.MODIFY -> cfg.approvalMode == ApprovalMode.SAFE
                    RiskLevel.SAFE_READ -> false
                }

                val cardMsgId = UUID.randomUUID().toString()
                val initialStatus = if (needsApproval) ToolStatus.PENDING_APPROVAL else ToolStatus.RUNNING
                val initialCard = ToolCardData(
                    callId = tc.id,
                    toolName = tc.name,
                    titleAr = titleAr,
                    argsPreview = preview,
                    reasonAr = assessment.reasonAr,
                    riskLevel = assessment.level,
                    status = initialStatus
                )
                appendMessage(sessionId, ChatMessage(id = cardMsgId, role = "tool_card", text = "", toolCard = initialCard))

                var approved = true
                if (needsApproval) {
                    _statusText.value = "بانتظار موافقتك: $titleAr"
                    val deferred = CompletableDeferred<Boolean>()
                    pendingApprovals[tc.id] = deferred
                    approved = deferred.await()
                    pendingApprovals.remove(tc.id)
                }

                if (!approved) {
                    updateToolCard(sessionId, cardMsgId) {
                        it.copy(status = ToolStatus.DENIED, output = "تم رفض التنفيذ من قِبل المستخدم.")
                    }
                    logAudit(tc.name, preview, assessment.level, "مرفوض", "تم الرفض")
                    wireHistory.add(
                        WireMessage(
                            role = "tool",
                            toolCallId = tc.id,
                            toolName = tc.name,
                            toolResult = "User DENIED execution of this action. Explain politely or propose a safer alternative."
                        )
                    )
                    continue
                }

                updateToolCard(sessionId, cardMsgId) { it.copy(status = ToolStatus.RUNNING) }
                _statusText.value = "ينفّذ: $titleAr..."

                val (ok, output) = AgentTools.execute(
                    context = ctx,
                    call = tc,
                    onSaveMemory = { k, v -> addOrUpdateMemory(k, v) },
                    onListMemories = { _memories.value }
                )

                updateToolCard(sessionId, cardMsgId) {
                    it.copy(
                        status = if (ok) ToolStatus.DONE else ToolStatus.ERROR,
                        output = output
                    )
                }
                logAudit(
                    toolName = tc.name,
                    summary = preview.take(240),
                    risk = assessment.level,
                    status = if (ok) "ناجح" else "فشل",
                    output = output.take(1200)
                )

                wireHistory.add(
                    WireMessage(
                        role = "tool",
                        toolCallId = tc.id,
                        toolName = tc.name,
                        toolResult = output
                    )
                )
            }
        }

        appendMessage(
            sessionId,
            ChatMessage(
                role = "assistant",
                text = "وصل الوكيل إلى الحد الأقصى للخطوات (${cfg.maxSteps}). يمكنك زيادة الحد من الإعدادات أو طلب الاستمرار."
            )
        )
    }

    private fun buildWireHistory(sessionId: String): List<WireMessage> {
        val msgs = _sessions.value.firstOrNull { it.id == sessionId }?.messages.orEmpty()
        // Keep recent conversational context cleanly (user/assistant text turns)
        return msgs.filter { it.role == "user" || it.role == "assistant" }
            .takeLast(24)
            .map { WireMessage(role = it.role, text = it.text) }
    }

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

    private fun logAudit(toolName: String, summary: String, risk: RiskLevel, status: String, output: String) {
        val entry = AuditEntry(
            toolName = toolName,
            summary = summary,
            riskLevel = risk,
            status = status,
            outputPreview = output
        )
        val updated = (listOf(entry) + _auditLogs.value).take(200)
        _auditLogs.value = updated
        SecureStore.saveAudit(ctx, updated)
    }
}
