package com.x6837.aiagent.core

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.x6837.aiagent.agent.*
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object SecureStore {
    private const val PREFS_NAME = "x6837_ai_agent_store"
    private const val KEY_ALIAS = "x6837_ai_agent_aes_key"
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"

    private const val K_CONFIG = "agent_config"
    private const val K_API_KEY_ENC = "api_key_enc"
    private const val K_SESSIONS = "chat_sessions"
    private const val K_AUDIT = "audit_logs"
    private const val K_MEMORIES = "agent_memories"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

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
        val raw = prefs(ctx).getString(K_CONFIG, null)
        val apiKey = decrypt(prefs(ctx).getString(K_API_KEY_ENC, "").orEmpty())
        if (raw.isNullOrBlank()) return AgentConfig(apiKey = apiKey)
        return try {
            val o = JSONObject(raw)
            AgentConfig(
                providerType = ProviderType.entries.firstOrNull { it.name == o.optString("providerType") }
                    ?: ProviderType.OPENAI_COMPAT,
                presetId = o.optString("presetId", "openrouter"),
                baseUrl = o.optString("baseUrl", "https://openrouter.ai/api/v1"),
                model = o.optString("model", "google/gemini-2.5-flash"),
                apiKey = apiKey,
                approvalMode = ApprovalMode.entries.firstOrNull { it.name == o.optString("approvalMode") }
                    ?: ApprovalMode.SAFE,
                maxSteps = o.optInt("maxSteps", 10).coerceIn(2, 20),
                systemPrompt = o.optString("systemPrompt", DEFAULT_SYSTEM_PROMPT)
            )
        } catch (_: Exception) {
            AgentConfig(apiKey = apiKey)
        }
    }

    fun saveConfig(ctx: Context, cfg: AgentConfig) {
        val o = JSONObject().apply {
            put("providerType", cfg.providerType.name)
            put("presetId", cfg.presetId)
            put("baseUrl", cfg.baseUrl)
            put("model", cfg.model)
            put("approvalMode", cfg.approvalMode.name)
            put("maxSteps", cfg.maxSteps)
            put("systemPrompt", cfg.systemPrompt)
        }
        prefs(ctx).edit()
            .putString(K_CONFIG, o.toString())
            .putString(K_API_KEY_ENC, encrypt(cfg.apiKey))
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
                    outputPreview = o.optString("out")
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveAudit(ctx: Context, list: List<AuditEntry>) {
        val arr = JSONArray()
        list.take(200).forEach {
            arr.put(JSONObject().apply {
                put("id", it.id)
                put("ts", it.timestamp)
                put("tool", it.toolName)
                put("summary", it.summary)
                put("risk", it.riskLevel.name)
                put("status", it.status)
                put("out", it.outputPreview.take(1500))
            })
        }
        prefs(ctx).edit().putString(K_AUDIT, arr.toString()).apply()
    }

    fun loadSessions(ctx: Context): List<ChatSession> {
        val raw = prefs(ctx).getString(K_SESSIONS, null) ?: return emptyList()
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
                        timestamp = m.optLong("ts"),
                        toolCard = m.optJSONObject("toolCard")?.let { tc ->
                            ToolCardData(
                                callId = tc.optString("callId"),
                                toolName = tc.optString("toolName"),
                                titleAr = tc.optString("titleAr"),
                                argsPreview = tc.optString("argsPreview"),
                                reasonAr = tc.optString("reasonAr"),
                                riskLevel = RiskLevel.entries.firstOrNull { it.name == tc.optString("risk") } ?: RiskLevel.SAFE_READ,
                                status = ToolStatus.entries.firstOrNull { it.name == tc.optString("status") } ?: ToolStatus.DONE,
                                output = tc.optString("output")
                            )
                        }
                    )
                }
                ChatSession(
                    id = o.optString("id"),
                    title = o.optString("title", "محادثة جديدة"),
                    updatedAt = o.optLong("updatedAt"),
                    messages = msgs
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveSessions(ctx: Context, sessions: List<ChatSession>) {
        val arr = JSONArray()
        sessions.take(30).forEach { s ->
            val msgsArr = JSONArray()
            s.messages.takeLast(80).forEach { m ->
                val mo = JSONObject().apply {
                    put("id", m.id)
                    put("role", m.role)
                    put("text", m.text)
                    put("ts", m.timestamp)
                    m.toolCard?.let { tc ->
                        put("toolCard", JSONObject().apply {
                            put("callId", tc.callId)
                            put("toolName", tc.toolName)
                            put("titleAr", tc.titleAr)
                            put("argsPreview", tc.argsPreview.take(1000))
                            put("reasonAr", tc.reasonAr)
                            put("risk", tc.riskLevel.name)
                            put("status", tc.status.name)
                            put("output", tc.output.take(2500))
                        })
                    }
                }
                msgsArr.put(mo)
            }
            arr.put(JSONObject().apply {
                put("id", s.id)
                put("title", s.title)
                put("updatedAt", s.updatedAt)
                put("messages", msgsArr)
            })
        }
        prefs(ctx).edit().putString(K_SESSIONS, arr.toString()).apply()
    }
}
