package com.x6837.aiagent.core

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.x6837.aiagent.agent.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object SecureStore {
    private const val PREFS_NAME = "x6837_ai_agent_store"
    private const val KEY_ALIAS = "x6837_ai_agent_aes_key"
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"

    private const val K_CONFIG = "agent_config_v2"
    private const val K_CONFIG_V1 = "agent_config"
    private const val K_API_KEY_ENC = "api_key_enc"
    private const val K_PROVIDER_KEYS_ENC = "provider_keys_enc"
    private const val K_SEARCH_KEY_ENC = "search_key_enc"
    private const val K_SESSIONS_V1 = "chat_sessions"
    private const val K_AUDIT = "audit_logs"
    private const val K_MEMORIES = "agent_memories"
    private const val K_SKILLS = "custom_skills"
    private const val K_BACKUPS = "file_backups"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private fun dataDir(ctx: Context): File = File(ctx.filesDir, "agent_data").apply { mkdirs() }
    private fun backupDir(ctx: Context): File = File(ctx.filesDir, "agent_backups").apply { mkdirs() }
    private fun sessionsFile(ctx: Context): File = File(dataDir(ctx), "sessions_v2.json")

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        gen.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    private fun encrypt(plain: String): String {
        if (plain.isEmpty()) return ""
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val enc = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(1 + iv.size + enc.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(enc, 0, combined, 1 + iv.size, enc.size)
            Base64.encodeToString(combined, Base64.NO_WRAP)
        } catch (_: Exception) {
            "PLAIN:" + Base64.encodeToString(plain.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        }
    }

    private fun decrypt(stored: String): String {
        if (stored.isEmpty()) return ""
        return try {
            if (stored.startsWith("PLAIN:")) {
                return String(Base64.decode(stored.removePrefix("PLAIN:"), Base64.NO_WRAP), Charsets.UTF_8)
            }
            val combined = Base64.decode(stored, Base64.NO_WRAP)
            val ivLen = combined[0].toInt()
            val iv = combined.copyOfRange(1, 1 + ivLen)
            val enc = combined.copyOfRange(1 + ivLen, combined.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(enc), Charsets.UTF_8)
        } catch (_: Exception) {
            ""
        }
    }

    fun loadConfig(ctx: Context): AgentConfig {
        val p = prefs(ctx)
        val raw = p.getString(K_CONFIG, null) ?: p.getString(K_CONFIG_V1, null)
        val legacyKey = decrypt(p.getString(K_API_KEY_ENC, "").orEmpty())
        val searchKey = decrypt(p.getString(K_SEARCH_KEY_ENC, "").orEmpty())
        val providerKeys = mutableMapOf<String, String>()
        val pkRaw = decrypt(p.getString(K_PROVIDER_KEYS_ENC, "").orEmpty())
        if (pkRaw.isNotBlank()) {
            try {
                val obj = JSONObject(pkRaw)
                val it = obj.keys()
                while (it.hasNext()) {
                    val k = it.next()
                    providerKeys[k] = obj.optString(k)
                }
            } catch (_: Exception) {
            }
        }
        if (raw.isNullOrBlank()) {
            return AgentConfig(apiKey = legacyKey, providerKeys = providerKeys, searchApiKey = searchKey)
        }
        return try {
            val o = JSONObject(raw)
            val presetId = o.optString("presetId", "openrouter")
            val activeKey = providerKeys[presetId]?.takeIf { it.isNotBlank() } ?: legacyKey
            val savedModel = o.optString("model", "google/gemini-3.8-flash")
            val migratedModel = when (savedModel) {
                "gemini-2.5-pro", "gemini-2.5-flash", "gemini-2.0-flash" -> "gemini-3.8-flash"
                "gemini-2.5-flash-lite" -> "gemini-3.5-flash-lite"
                "google/gemini-2.5-pro", "google/gemini-2.5-flash" -> "google/gemini-3.8-flash"
                else -> savedModel
            }
            AgentConfig(
                providerType = ProviderType.entries.firstOrNull { it.name == o.optString("providerType") }
                    ?: ProviderType.OPENAI_COMPAT,
                presetId = presetId,
                baseUrl = o.optString("baseUrl", "https://openrouter.ai/api/v1"),
                model = migratedModel,
                apiKey = activeKey,
                providerKeys = providerKeys,
                approvalMode = ApprovalMode.entries.firstOrNull { it.name == o.optString("approvalMode") }
                    ?: ApprovalMode.SAFE,
                maxSteps = o.optInt("maxSteps", 18).coerceIn(3, 35),
                temperature = o.optDouble("temperature", 0.25).toFloat().coerceIn(0f, 1.5f),
                maxTokens = o.optInt("maxTokens", 8192).coerceIn(512, 32768),
                streamingEnabled = o.optBoolean("streamingEnabled", true),
                reasoningEffort = ReasoningEffort.entries.firstOrNull { it.name == o.optString("reasoningEffort") }
                    ?: ReasoningEffort.MEDIUM,
                searchProvider = SearchProvider.entries.firstOrNull { it.name == o.optString("searchProvider") }
                    ?: SearchProvider.AUTO,
                searchApiKey = searchKey,
                autoVerifyScripts = o.optBoolean("autoVerifyScripts", true),
                keepAwakeInBackground = o.optBoolean("keepAwakeInBackground", true),
                systemPrompt = o.optString("systemPrompt", DEFAULT_SYSTEM_PROMPT).ifBlank { DEFAULT_SYSTEM_PROMPT }
            )
        } catch (_: Exception) {
            AgentConfig(apiKey = legacyKey, providerKeys = providerKeys, searchApiKey = searchKey)
        }
    }

    fun saveConfig(ctx: Context, cfg: AgentConfig) {
        val updatedKeys = cfg.providerKeys.toMutableMap()
        if (cfg.apiKey.isNotBlank()) {
            updatedKeys[cfg.presetId] = cfg.apiKey
        }
        val pkJson = JSONObject().apply {
            updatedKeys.forEach { (k, v) -> put(k, v) }
        }
        val o = JSONObject().apply {
            put("providerType", cfg.providerType.name)
            put("presetId", cfg.presetId)
            put("baseUrl", cfg.baseUrl)
            put("model", cfg.model)
            put("approvalMode", cfg.approvalMode.name)
            put("maxSteps", cfg.maxSteps)
            put("temperature", cfg.temperature.toDouble())
            put("maxTokens", cfg.maxTokens)
            put("streamingEnabled", cfg.streamingEnabled)
            put("reasoningEffort", cfg.reasoningEffort.name)
            put("searchProvider", cfg.searchProvider.name)
            put("autoVerifyScripts", cfg.autoVerifyScripts)
            put("keepAwakeInBackground", cfg.keepAwakeInBackground)
            put("systemPrompt", cfg.systemPrompt)
        }
        prefs(ctx).edit()
            .putString(K_CONFIG, o.toString())
            .putString(K_API_KEY_ENC, encrypt(cfg.apiKey))
            .putString(K_PROVIDER_KEYS_ENC, encrypt(pkJson.toString()))
            .putString(K_SEARCH_KEY_ENC, encrypt(cfg.searchApiKey))
            .apply()
    }

    fun loadMemories(ctx: Context): List<MemoryEntry> {
        val raw = prefs(ctx).getString(K_MEMORIES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                MemoryEntry(o.optString("key"), o.optString("value"), o.optLong("ts"))
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveMemories(ctx: Context, list: List<MemoryEntry>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().apply {
                put("key", it.key)
                put("value", it.value)
                put("ts", it.timestamp)
            })
        }
        prefs(ctx).edit().putString(K_MEMORIES, arr.toString()).apply()
    }

    fun loadCustomSkills(ctx: Context): List<AgentSkill> {
        val raw = prefs(ctx).getString(K_SKILLS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                AgentSkill(
                    id = o.optString("id"),
                    title = o.optString("title"),
                    description = o.optString("desc"),
                    prompt = o.optString("prompt"),
                    category = o.optString("cat", "مخصص"),
                    iconKey = o.optString("icon", "bolt"),
                    isBuiltIn = false
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveCustomSkills(ctx: Context, list: List<AgentSkill>) {
        val arr = JSONArray()
        list.filter { !it.isBuiltIn }.forEach {
            arr.put(JSONObject().apply {
                put("id", it.id)
                put("title", it.title)
                put("desc", it.description)
                put("prompt", it.prompt)
                put("cat", it.category)
                put("icon", it.iconKey)
            })
        }
        prefs(ctx).edit().putString(K_SKILLS, arr.toString()).apply()
    }

    fun loadBackups(ctx: Context): List<FileBackupEntry> {
        val raw = prefs(ctx).getString(K_BACKUPS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                FileBackupEntry(
                    id = o.optString("id"),
                    originalPath = o.optString("originalPath"),
                    backupPath = o.optString("backupPath"),
                    sizeBytes = o.optLong("size"),
                    timestamp = o.optLong("ts"),
                    reason = o.optString("reason")
                )
            }.filter { File(it.backupPath).exists() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveBackups(ctx: Context, list: List<FileBackupEntry>) {
        val arr = JSONArray()
        list.take(60).forEach {
            arr.put(JSONObject().apply {
                put("id", it.id)
                put("originalPath", it.originalPath)
                put("backupPath", it.backupPath)
                put("size", it.sizeBytes)
                put("ts", it.timestamp)
                put("reason", it.reason)
            })
        }
        prefs(ctx).edit().putString(K_BACKUPS, arr.toString()).apply()
    }

    fun createBackupSnapshot(ctx: Context, originalPath: String, content: String, reason: String): FileBackupEntry {
        val id = "bk_${System.currentTimeMillis()}_${(100..999).random()}"
        val dest = File(backupDir(ctx), "$id.bak")
        dest.writeText(content, Charsets.UTF_8)
        val entry = FileBackupEntry(
            id = id,
            originalPath = originalPath,
            backupPath = dest.absolutePath,
            sizeBytes = dest.length(),
            timestamp = System.currentTimeMillis(),
            reason = reason
        )
        val updated = (listOf(entry) + loadBackups(ctx)).take(60)
        // Prune orphan files beyond 60
        val keep = updated.map { it.backupPath }.toSet()
        backupDir(ctx).listFiles()?.forEach { if (it.absolutePath !in keep) it.delete() }
        saveBackups(ctx, updated)
        return entry
    }

    fun loadAudit(ctx: Context): List<AuditEntry> {
        val raw = prefs(ctx).getString(K_AUDIT, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                AuditEntry(
                    id = o.optString("id"),
                    timestamp = o.optLong("ts"),
                    toolName = o.optString("tool"),
                    summary = o.optString("summary"),
                    riskLevel = RiskLevel.entries.firstOrNull { it.name == o.optString("risk") } ?: RiskLevel.MODIFY,
                    status = o.optString("status"),
                    durationMs = o.optLong("dur", 0L),
                    outputPreview = o.optString("out")
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveAudit(ctx: Context, list: List<AuditEntry>) {
        val arr = JSONArray()
        list.take(300).forEach {
            arr.put(JSONObject().apply {
                put("id", it.id)
                put("ts", it.timestamp)
                put("tool", it.toolName)
                put("summary", it.summary)
                put("risk", it.riskLevel.name)
                put("status", it.status)
                put("dur", it.durationMs)
                put("out", it.outputPreview.take(2000))
            })
        }
        prefs(ctx).edit().putString(K_AUDIT, arr.toString()).apply()
    }

    fun loadSessions(ctx: Context): List<ChatSession> {
        val file = sessionsFile(ctx)
        val raw = when {
            file.exists() -> try { file.readText(Charsets.UTF_8) } catch (_: Exception) { null }
            else -> prefs(ctx).getString(K_SESSIONS_V1, null)
        } ?: return emptyList()

        return try {
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                val msgsArr = o.optJSONArray("messages") ?: JSONArray()
                val msgs = List(msgsArr.length()) { j ->
                    val m = msgsArr.getJSONObject(j)
                    ChatMessage(
                        id = m.optString("id"),
                        role = m.optString("role"),
                        text = m.optString("text"),
                        reasoning = m.optString("reasoning"),
                        timestamp = m.optLong("ts"),
                        tokensUsed = m.optInt("tokens", 0),
                        toolCard = m.optJSONObject("toolCard")?.let { tc ->
                            ToolCardData(
                                callId = tc.optString("callId"),
                                toolName = tc.optString("toolName"),
                                titleAr = tc.optString("titleAr"),
                                argsPreview = tc.optString("argsPreview"),
                                reasonAr = tc.optString("reasonAr"),
                                riskLevel = RiskLevel.entries.firstOrNull { it.name == tc.optString("risk") } ?: RiskLevel.SAFE_READ,
                                status = ToolStatus.entries.firstOrNull { it.name == tc.optString("status") } ?: ToolStatus.DONE,
                                output = tc.optString("output"),
                                diffPreview = tc.optString("diffPreview"),
                                backupId = tc.optString("backupId").takeIf { it.isNotBlank() },
                                durationMs = tc.optLong("durationMs", 0L),
                                exitCode = if (tc.has("exitCode")) tc.optInt("exitCode") else null,
                                filePath = tc.optString("filePath").takeIf { it.isNotBlank() }
                            )
                        },
                        askUser = m.optJSONObject("askUser")?.let { au ->
                            val optsArr = au.optJSONArray("options") ?: JSONArray()
                            AskUserData(
                                callId = au.optString("callId"),
                                question = au.optString("question"),
                                options = List(optsArr.length()) { k -> optsArr.optString(k) },
                                answered = au.optString("answered").takeIf { it.isNotBlank() }
                            )
                        }
                    )
                }

                val planArr = o.optJSONArray("plan") ?: JSONArray()
                val plan = List(planArr.length()) { k ->
                    val po = planArr.getJSONObject(k)
                    PlanStep(
                        title = po.optString("title"),
                        status = PlanStepStatus.entries.firstOrNull { it.name == po.optString("status") } ?: PlanStepStatus.PENDING
                    )
                }

                val wireArr = o.optJSONArray("wire") ?: JSONArray()
                val wire = List(wireArr.length()) { k ->
                    val wo = wireArr.getJSONObject(k)
                    val tcsArr = wo.optJSONArray("toolCalls") ?: JSONArray()
                    val tcs = List(tcsArr.length()) { t ->
                        val tco = tcsArr.getJSONObject(t)
                        val argsObj = try { JSONObject(tco.optString("args", "{}")) } catch (_: Exception) { JSONObject() }
                        WireToolCall(
                            id = tco.optString("id"),
                            name = tco.optString("name"),
                            args = argsObj,
                            thoughtSignature = tco.optString("sig").takeIf { it.isNotBlank() }
                        )
                    }
                    WireMessage(
                        role = wo.optString("role"),
                        text = wo.optString("text"),
                        reasoning = wo.optString("reasoning"),
                        toolCalls = tcs,
                        toolCallId = wo.optString("toolCallId").takeIf { it.isNotBlank() },
                        toolName = wo.optString("toolName").takeIf { it.isNotBlank() },
                        toolResult = wo.optString("toolResult").takeIf { it.isNotBlank() }
                    )
                }

                ChatSession(
                    id = o.optString("id"),
                    title = o.optString("title", "محادثة جديدة"),
                    updatedAt = o.optLong("updatedAt"),
                    pinned = o.optBoolean("pinned", false),
                    totalUsage = TokenUsage(
                        promptTokens = o.optInt("promptTokens", 0),
                        completionTokens = o.optInt("completionTokens", 0)
                    ),
                    plan = plan,
                    messages = msgs,
                    wireHistory = wire
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveSessions(ctx: Context, sessions: List<ChatSession>) {
        try {
            val arr = JSONArray()
            sessions.take(80).forEach { s ->
                val msgsArr = JSONArray()
                s.messages.takeLast(150).forEach { m ->
                    val mo = JSONObject().apply {
                        put("id", m.id)
                        put("role", m.role)
                        put("text", m.text)
                        if (m.reasoning.isNotBlank()) put("reasoning", m.reasoning.take(6000))
                        put("ts", m.timestamp)
                        if (m.tokensUsed > 0) put("tokens", m.tokensUsed)
                        m.toolCard?.let { tc ->
                            put("toolCard", JSONObject().apply {
                                put("callId", tc.callId)
                                put("toolName", tc.toolName)
                                put("titleAr", tc.titleAr)
                                put("argsPreview", tc.argsPreview.take(2000))
                                put("reasonAr", tc.reasonAr)
                                put("risk", tc.riskLevel.name)
                                put("status", tc.status.name)
                                put("output", tc.output.take(8000))
                                if (tc.diffPreview.isNotBlank()) put("diffPreview", tc.diffPreview.take(6000))
                                tc.backupId?.let { put("backupId", it) }
                                put("durationMs", tc.durationMs)
                                tc.exitCode?.let { put("exitCode", it) }
                                tc.filePath?.let { put("filePath", it) }
                            })
                        }
                        m.askUser?.let { au ->
                            put("askUser", JSONObject().apply {
                                put("callId", au.callId)
                                put("question", au.question)
                                put("options", JSONArray().apply { au.options.forEach { put(it) } })
                                au.answered?.let { put("answered", it) }
                            })
                        }
                    }
                    msgsArr.put(mo)
                }

                val planArr = JSONArray()
                s.plan.forEach { ps ->
                    planArr.put(JSONObject().apply {
                        put("title", ps.title)
                        put("status", ps.status.name)
                    })
                }

                val wireArr = JSONArray()
                s.wireHistory.takeLast(60).forEach { w ->
                    val wo = JSONObject().apply {
                        put("role", w.role)
                        if (w.text.isNotBlank()) put("text", w.text.take(6000))
                        if (w.reasoning.isNotBlank()) put("reasoning", w.reasoning.take(1500))
                        if (w.toolCalls.isNotEmpty()) {
                            put("toolCalls", JSONArray().apply {
                                w.toolCalls.forEach { tc ->
                                    put(JSONObject().apply {
                                        put("id", tc.id)
                                        put("name", tc.name)
                                        put("args", tc.args.toString())
                                        tc.thoughtSignature?.let { put("sig", it) }
                                    })
                                }
                            })
                        }
                        w.toolCallId?.let { put("toolCallId", it) }
                        w.toolName?.let { put("toolName", it) }
                        w.toolResult?.let { put("toolResult", it.take(4500)) }
                    }
                    wireArr.put(wo)
                }

                arr.put(JSONObject().apply {
                    put("id", s.id)
                    put("title", s.title)
                    put("updatedAt", s.updatedAt)
                    put("pinned", s.pinned)
                    put("promptTokens", s.totalUsage.promptTokens)
                    put("completionTokens", s.totalUsage.completionTokens)
                    put("plan", planArr)
                    put("messages", msgsArr)
                    put("wire", wireArr)
                })
            }
            val file = sessionsFile(ctx)
            val tmp = File(file.parentFile, "sessions_v2.json.tmp")
            tmp.writeText(arr.toString(), Charsets.UTF_8)
            tmp.renameTo(file)
        } catch (_: Exception) {
        }
    }

    fun exportSessionMarkdown(session: ChatSession): String = buildString {
        appendLine("# ${session.title}")
        appendLine()
        appendLine("> استُخرجت من X6837 AI Agent Pro — ${session.messages.size} رسالة • ${session.totalUsage.totalTokens} توكن")
        appendLine()
        if (session.plan.isNotEmpty()) {
            appendLine("## خطة العمل")
            session.plan.forEach {
                val mark = when (it.status) {
                    PlanStepStatus.DONE -> "[x]"
                    PlanStepStatus.IN_PROGRESS -> "[~]"
                    PlanStepStatus.FAILED -> "[!]"
                    else -> "[ ]"
                }
                appendLine("- $mark ${it.title}")
            }
            appendLine()
        }
        session.messages.forEach { m ->
            when (m.role) {
                "user" -> {
                    appendLine("## المستخدم")
                    appendLine(m.text)
                    appendLine()
                }
                "assistant" -> {
                    appendLine("## الوكيل")
                    if (m.reasoning.isNotBlank()) {
                        appendLine("<details><summary>تفكير الوكيل</summary>\n\n${m.reasoning}\n</details>")
                        appendLine()
                    }
                    appendLine(m.text)
                    appendLine()
                }
                "tool_card" -> m.toolCard?.let { tc ->
                    appendLine("### أداة: ${tc.titleAr} (`${tc.toolName}`) — ${tc.status.labelAr}")
                    appendLine("```")
                    appendLine(tc.argsPreview)
                    appendLine("```")
                    if (tc.output.isNotBlank()) {
                        appendLine("```text")
                        appendLine(tc.output)
                        appendLine("```")
                    }
                    appendLine()
                }
                "error" -> {
                    appendLine("> **خطأ:** ${m.text}")
                    appendLine()
                }
            }
        }
    }
}
