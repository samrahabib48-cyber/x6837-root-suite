package com.x6837.aiagent.agent

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

object LlmClient {

    suspend fun sendTurn(
        config: AgentConfig,
        systemPrompt: String,
        history: List<WireMessage>
    ): LlmResponse = withContext(Dispatchers.IO) {
        if (config.model.isBlank()) {
            return@withContext LlmResponse("", emptyList(), "يرجى تحديد اسم النموذج في الإعدادات.")
        }
        val isLocal = config.baseUrl.contains("127.0.0.1") || config.baseUrl.contains("localhost") ||
            config.baseUrl.contains("192.168.") || config.baseUrl.contains("10.")
        if (config.apiKey.isBlank() && !isLocal && config.presetId != "ollama") {
            return@withContext LlmResponse("", emptyList(), "يرجى إدخال مفتاح API في الإعدادات أولاً.")
        }
        when (config.providerType) {
            ProviderType.GEMINI -> sendGemini(config, systemPrompt, history)
            ProviderType.OPENAI_COMPAT -> sendOpenAiCompat(config, systemPrompt, history)
        }
    }

    suspend fun testConnection(config: AgentConfig): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val resp = sendTurn(
            config = config,
            systemPrompt = "أجب بكلمة واحدة فقط: جاهز",
            history = listOf(WireMessage(role = "user", text = "اختبار اتصال"))
        )
        if (resp.error != null) false to resp.error
        else true to "الاتصال ناجح!\nالرد: ${resp.text.ifBlank { "(تم استدعاء أداة)" }}"
    }

    private fun sendOpenAiCompat(
        config: AgentConfig,
        systemPrompt: String,
        history: List<WireMessage>
    ): LlmResponse {
        val base = config.baseUrl.trimEnd('/')
        if (base.isBlank()) return LlmResponse("", emptyList(), "رابط Base URL فارغ.")
        val endpoint = if (base.endsWith("/chat/completions")) base else "$base/chat/completions"

        val messages = JSONArray()
        messages.put(JSONObject().put("role", "system").put("content", systemPrompt))

        for (m in history) {
            when (m.role) {
                "user" -> messages.put(JSONObject().put("role", "user").put("content", m.text))
                "assistant" -> {
                    val obj = JSONObject().put("role", "assistant")
                    if (m.text.isNotBlank()) obj.put("content", m.text)
                    else obj.put("content", JSONObject.NULL)
                    if (m.toolCalls.isNotEmpty()) {
                        val tcs = JSONArray()
                        m.toolCalls.forEach { tc ->
                            tcs.put(
                                JSONObject()
                                    .put("id", tc.id)
                                    .put("type", "function")
                                    .put(
                                        "function",
                                        JSONObject()
                                            .put("name", tc.name)
                                            .put("arguments", tc.args.toString())
                                    )
                            )
                        }
                        obj.put("tool_calls", tcs)
                    }
                    messages.put(obj)
                }
                "tool" -> {
                    messages.put(
                        JSONObject()
                            .put("role", "tool")
                            .put("tool_call_id", m.toolCallId ?: "")
                            .put("name", m.toolName ?: "")
                            .put("content", m.toolResult ?: "")
                    )
                }
            }
        }

        val payload = JSONObject()
            .put("model", config.model.trim())
            .put("messages", messages)
            .put("tools", AgentTools.toOpenAiToolsJson())
            .put("tool_choice", "auto")
            .put("temperature", 0.35)

        val (ok, code, raw) = postJson(
            urlStr = endpoint,
            body = payload.toString(),
            headers = buildMap {
                if (config.apiKey.isNotBlank()) put("Authorization", "Bearer ${config.apiKey.trim()}")
                if (config.baseUrl.contains("openrouter.ai")) {
                    put("HTTP-Referer", "https://x6837-agent.local")
                    put("X-Title", "X6837 AI Agent")
                }
            }
        )

        if (!ok) {
            return LlmResponse("", emptyList(), "خطأ API (HTTP $code): ${extractError(raw)}")
        }

        return try {
            val json = JSONObject(raw)
            val choice = json.getJSONArray("choices").getJSONObject(0)
            val msg = choice.getJSONObject("message")
            val text = msg.optString("content").let { if (it == "null") "" else it }
            val calls = mutableListOf<WireToolCall>()
            val tcArr = msg.optJSONArray("tool_calls")
            if (tcArr != null) {
                for (i in 0 until tcArr.length()) {
                    val tc = tcArr.getJSONObject(i)
                    val fn = tc.getJSONObject("function")
                    val argsRaw = fn.optString("arguments", "{}")
                    val argsObj = try { JSONObject(argsRaw) } catch (_: Exception) { JSONObject() }
                    calls += WireToolCall(
                        id = tc.optString("id").ifBlank { "call_${UUID.randomUUID()}" },
                        name = fn.getString("name"),
                        args = argsObj
                    )
                }
            }
            LlmResponse(text, calls)
        } catch (e: Exception) {
            LlmResponse("", emptyList(), "تعذّر قراءة رد الخادم: ${e.message}\n${raw.take(400)}")
        }
    }

    private fun sendGemini(
        config: AgentConfig,
        systemPrompt: String,
        history: List<WireMessage>
    ): LlmResponse {
        val base = config.baseUrl.trimEnd('/').ifBlank { "https://generativelanguage.googleapis.com" }
        val model = config.model.trim().removePrefix("models/")
        val endpoint = "$base/v1beta/models/$model:generateContent?key=${config.apiKey.trim()}"

        val contents = JSONArray()
        for (m in history) {
            when (m.role) {
                "user" -> contents.put(
                    JSONObject()
                        .put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", m.text)))
                )
                "assistant" -> {
                    val parts = JSONArray()
                    if (m.text.isNotBlank()) parts.put(JSONObject().put("text", m.text))
                    m.toolCalls.forEach { tc ->
                        val fcPart = JSONObject().put(
                            "functionCall",
                            JSONObject().put("name", tc.name).put("args", tc.args)
                        )
                        if (!tc.thoughtSignature.isNullOrBlank()) {
                            fcPart.put("thoughtSignature", tc.thoughtSignature)
                        }
                        parts.put(fcPart)
                    }
                    contents.put(JSONObject().put("role", "model").put("parts", parts))
                }
                "tool" -> {
                    val frPart = JSONObject().put(
                        "functionResponse",
                        JSONObject()
                            .put("name", m.toolName ?: "")
                            .put("response", JSONObject().put("result", m.toolResult ?: ""))
                    )
                    // Merge consecutive tool responses into a single user turn if previous is already functionResponse
                    val prev = if (contents.length() > 0) contents.getJSONObject(contents.length() - 1) else null
                    val prevIsFr = prev?.optString("role") == "user" &&
                        prev.optJSONArray("parts")?.optJSONObject(0)?.has("functionResponse") == true
                    if (prevIsFr && prev != null) {
                        prev.getJSONArray("parts").put(frPart)
                    } else {
                        contents.put(JSONObject().put("role", "user").put("parts", JSONArray().put(frPart)))
                    }
                }
            }
        }

        val payload = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
            .put("contents", contents)
            .put("tools", AgentTools.toGeminiToolsJson())
            .put("generationConfig", JSONObject().put("temperature", 0.35))

        val (ok, code, raw) = postJson(endpoint, payload.toString(), emptyMap())
        if (!ok) {
            return LlmResponse("", emptyList(), "خطأ Gemini API (HTTP $code): ${extractError(raw)}")
        }

        return try {
            val json = JSONObject(raw)
            val candidates = json.optJSONArray("candidates")
            if (candidates == null || candidates.length() == 0) {
                return LlmResponse("", emptyList(), "لم يرجع Gemini أي إجابة: ${raw.take(400)}")
            }
            val parts = candidates.getJSONObject(0).optJSONObject("content")?.optJSONArray("parts") ?: JSONArray()
            val textBuf = StringBuilder()
            val calls = mutableListOf<WireToolCall>()
            for (i in 0 until parts.length()) {
                val p = parts.getJSONObject(i)
                if (p.has("text")) {
                    if (textBuf.isNotEmpty()) textBuf.append('\n')
                    textBuf.append(p.optString("text"))
                }
                if (p.has("functionCall")) {
                    val fc = p.getJSONObject("functionCall")
                    val args = fc.optJSONObject("args") ?: JSONObject()
                    calls += WireToolCall(
                        id = "gem_${UUID.randomUUID()}",
                        name = fc.getString("name"),
                        args = args,
                        thoughtSignature = p.optString("thoughtSignature").takeIf { it.isNotBlank() }
                    )
                }
            }
            LlmResponse(textBuf.toString().trim(), calls)
        } catch (e: Exception) {
            LlmResponse("", emptyList(), "تعذّر تحليل رد Gemini: ${e.message}")
        }
    }

    private fun postJson(
        urlStr: String,
        body: String,
        headers: Map<String, String>
    ): Triple<Boolean, Int, String> {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = 75_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
                OutputStreamWriter(outputStream, Charsets.UTF_8).use { it.write(body) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val text = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            Triple(code in 200..299, code, text)
        } catch (e: Exception) {
            Triple(false, -1, e.message ?: "تعذّر الاتصال بالخادم")
        } finally {
            conn?.disconnect()
        }
    }

    private fun extractError(raw: String): String {
        return try {
            val o = JSONObject(raw)
            val err = o.optJSONObject("error")
            err?.optString("message")?.ifBlank { null }
                ?: o.optString("message").ifBlank { null }
                ?: raw.take(300)
        } catch (_: Exception) {
            raw.take(300)
        }
    }
}
