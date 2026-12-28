package com.x6837.aiagent.agent

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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

    data class StreamCallbacks(
        val onTextDelta: (String) -> Unit = {},
        val onReasoningDelta: (String) -> Unit = {}
    )

    suspend fun sendTurn(
        config: AgentConfig,
        systemPrompt: String,
        history: List<WireMessage>,
        toolsEnabled: Boolean = true,
        toolOverrideOpenAi: JSONArray? = null,
        toolOverrideGemini: JSONArray? = null,
        toolOverrideAnthropic: JSONArray? = null,
        callbacks: StreamCallbacks = StreamCallbacks()
    ): LlmResponse = withContext(Dispatchers.IO) {
        if (config.model.isBlank()) {
            return@withContext LlmResponse("", toolCalls = emptyList(), error = "يرجى تحديد اسم النموذج في الإعدادات.")
        }
        val isLocal = config.baseUrl.contains("127.0.0.1") || config.baseUrl.contains("localhost") ||
            config.baseUrl.contains("192.168.") || config.baseUrl.contains("10.")
        if (config.apiKey.isBlank() && !isLocal && config.presetId != "ollama") {
            return@withContext LlmResponse("", toolCalls = emptyList(), error = "يرجى إدخال مفتاح API في الإعدادات أولاً.")
        }

        val cleanedHistory = sanitizeWireHistory(history)
        var lastError: LlmResponse? = null

        for (attempt in 0..2) {
            val resp = when (config.providerType) {
                ProviderType.GEMINI -> sendGemini(
                    config, systemPrompt, cleanedHistory, toolsEnabled,
                    toolOverrideGemini ?: AgentTools.toGeminiToolsJson(), callbacks
                )
                ProviderType.ANTHROPIC -> sendAnthropic(
                    config, systemPrompt, cleanedHistory, toolsEnabled,
                    toolOverrideAnthropic ?: AgentTools.toAnthropicToolsJson(), callbacks
                )
                ProviderType.OPENAI_COMPAT -> sendOpenAiCompat(
                    config, systemPrompt, cleanedHistory, toolsEnabled,
                    toolOverrideOpenAi ?: AgentTools.toOpenAiToolsJson(), callbacks
                )
            }
            if (resp.error == null) return@withContext resp
            val isTransient = resp.error.contains("HTTP 429") ||
                resp.error.contains("HTTP 502") ||
                resp.error.contains("HTTP 503") ||
                resp.error.contains("HTTP 504") ||
                resp.error.contains("overloaded", true)
            lastError = resp
            if (!isTransient || attempt == 2) break
            delay(1000L * (attempt + 1))
        }
        lastError ?: LlmResponse("", toolCalls = emptyList(), error = "فشل الاتصال بالخادم.")
    }

    suspend fun testConnection(config: AgentConfig): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val resp = sendTurn(
            config = config.copy(streamingEnabled = false, maxTokens = 64),
            systemPrompt = "أجب بكلمة واحدة فقط: جاهز",
            history = listOf(WireMessage(role = "user", text = "اختبار اتصال")),
            toolsEnabled = false
        )
        val ms = System.currentTimeMillis() - start
        if (resp.error != null) false to resp.error
        else true to "الاتصال ناجح! (${ms}ms • ${resp.usage.totalTokens} توكن)\nالرد: ${resp.text.ifBlank { "(تم الاستلام)" }}"
    }

    suspend fun fetchModels(config: AgentConfig): Pair<Boolean, List<String>> = withContext(Dispatchers.IO) {
        val base = config.baseUrl.trimEnd('/')
        if (base.isBlank()) return@withContext false to emptyList()
        val key = config.apiKey.trim()
        try {
            val models = mutableListOf<String>()
            when (config.providerType) {
                ProviderType.GEMINI -> {
                    val url = "$base/v1beta/models?key=$key"
                    val (ok, _, raw) = getJson(url, emptyMap())
                    if (!ok) return@withContext false to listOf(extractError(raw))
                    val arr = JSONObject(raw).optJSONArray("models") ?: JSONArray()
                    for (i in 0 until arr.length()) {
                        val m = arr.getJSONObject(i)
                        val methods = m.optJSONArray("supportedGenerationMethods")?.toString().orEmpty()
                        if (methods.contains("generateContent")) {
                            val name = m.optString("name").removePrefix("models/")
                            if (name.isNotBlank()) models += name
                        }
                    }
                }
                ProviderType.ANTHROPIC -> {
                    val url = "$base/v1/models"
                    val headers = mapOf(
                        "x-api-key" to key,
                        "anthropic-version" to "2023-06-01"
                    )
                    val (ok, _, raw) = getJson(url, headers)
                    if (!ok) return@withContext false to listOf(extractError(raw))
                    val arr = JSONObject(raw).optJSONArray("data") ?: JSONArray()
                    for (i in 0 until arr.length()) {
                        val id = arr.getJSONObject(i).optString("id")
                        if (id.isNotBlank()) models += id
                    }
                }
                ProviderType.OPENAI_COMPAT -> {
                    val modelsUrl = if (base.endsWith("/chat/completions")) {
                        base.removeSuffix("/chat/completions") + "/models"
                    } else "$base/models"
                    val headers = buildMap {
                        if (key.isNotBlank()) put("Authorization", "Bearer $key")
                    }
                    val (ok, _, raw) = getJson(modelsUrl, headers)
                    if (!ok) return@withContext false to listOf(extractError(raw))
                    val arr = JSONObject(raw).optJSONArray("data") ?: JSONArray()
                    for (i in 0 until arr.length()) {
                        val id = arr.getJSONObject(i).optString("id")
                        if (id.isNotBlank()) models += id
                    }
                }
            }
            val unique = models.distinct().sorted().take(120)
            (unique.isNotEmpty()) to unique
        } catch (e: Exception) {
            false to listOf(e.message ?: "تعذّر جلب النماذج")
        }
    }

    // Ensure tool_call / tool_result messages are cleanly paired so providers never reject history
    private fun sanitizeWireHistory(raw: List<WireMessage>): List<WireMessage> {
        val result = mutableListOf<WireMessage>()
        val validToolCallIds = mutableSetOf<String>()
        for (m in raw) {
            when (m.role) {
                "user" -> result += m
                "assistant" -> {
                    m.toolCalls.forEach { validToolCallIds += it.id }
                    result += m
                }
                "tool" -> {
                    val id = m.toolCallId
                    if (id == null || id in validToolCallIds) {
                        result += m
                    }
                }
            }
        }
        // Drop leading orphan tool messages
        while (result.isNotEmpty() && result.first().role == "tool") {
            result.removeAt(0)
        }
        // Ensure assistant message with tool_calls at the very end without tool results doesn't break next user turn
        return result
    }

    // ======================= OPENAI COMPAT =======================
    private fun sendOpenAiCompat(
        config: AgentConfig,
        systemPrompt: String,
        history: List<WireMessage>,
        toolsEnabled: Boolean,
        toolsJson: JSONArray,
        callbacks: StreamCallbacks
    ): LlmResponse {
        val base = config.baseUrl.trimEnd('/')
        if (base.isBlank()) return LlmResponse("", toolCalls = emptyList(), error = "رابط Base URL فارغ.")
        val endpoint = if (base.endsWith("/chat/completions")) base else "$base/chat/completions"

        val messages = JSONArray()
        messages.put(JSONObject().put("role", "system").put("content", systemPrompt))

        for (m in history) {
            when (m.role) {
                "user" -> {
                    val imgs = m.attachments.filter { it.isImage && it.base64Data.isNotBlank() }
                    if (imgs.isEmpty()) {
                        messages.put(JSONObject().put("role", "user").put("content", m.text))
                    } else {
                        val content = JSONArray()
                        if (m.text.isNotBlank()) {
                            content.put(JSONObject().put("type", "text").put("text", m.text))
                        }
                        imgs.forEach { img ->
                            content.put(
                                JSONObject()
                                    .put("type", "image_url")
                                    .put(
                                        "image_url",
                                        JSONObject().put("url", "data:${img.mimeType};base64,${img.base64Data}")
                                    )
                            )
                        }
                        messages.put(JSONObject().put("role", "user").put("content", content))
                    }
                }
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

        val isReasoningModel = config.model.contains("o1", true) ||
            config.model.contains("o3", true) ||
            config.model.contains("o4", true) ||
            config.model.contains("r1", true) ||
            config.model.contains("reasoner", true)

        val payload = JSONObject()
            .put("model", config.model.trim())
            .put("messages", messages)

        if (!isReasoningModel) {
            payload.put("temperature", config.temperature.toDouble())
        }
        payload.put("max_tokens", config.maxTokens)

        if (toolsEnabled && toolsJson.length() > 0) {
            payload.put("tools", toolsJson)
            payload.put("tool_choice", "auto")
        }

        if (config.baseUrl.contains("openrouter.ai") && config.reasoningEffort != ReasoningEffort.OFF) {
            payload.put("reasoning", JSONObject().put("effort", config.reasoningEffort.id))
        } else if (isReasoningModel && config.reasoningEffort != ReasoningEffort.OFF && config.baseUrl.contains("openai.com")) {
            payload.put("reasoning_effort", config.reasoningEffort.id)
        }

        val useStream = config.streamingEnabled
        if (useStream) {
            payload.put("stream", true)
            if (config.baseUrl.contains("openai.com") || config.baseUrl.contains("openrouter.ai")) {
                payload.put("stream_options", JSONObject().put("include_usage", true))
            }
        }

        val headers = buildMap {
            if (config.apiKey.isNotBlank()) put("Authorization", "Bearer ${config.apiKey.trim()}")
            if (config.baseUrl.contains("openrouter.ai")) {
                put("HTTP-Referer", "https://x6837-agent.local")
                put("X-Title", "X6837 AI Agent Pro")
            }
        }

        if (useStream) {
            val streamResp = streamOpenAi(endpoint, payload.toString(), headers, callbacks)
            if (streamResp != null) return streamResp
            // Fallback to non-streaming if stream returned unsupported non-SSE response
            payload.put("stream", false)
            payload.remove("stream_options")
        }

        val (ok, code, raw) = postJson(endpoint, payload.toString(), headers)
        if (!ok) {
            return LlmResponse("", toolCalls = emptyList(), error = "خطأ API (HTTP $code): ${extractError(raw)}")
        }
        return parseOpenAiNonStream(raw)
    }

    private fun streamOpenAi(
        endpoint: String,
        body: String,
        headers: Map<String, String>,
        callbacks: StreamCallbacks
    ): LlmResponse? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = 120_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "text/event-stream")
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
                OutputStreamWriter(outputStream, Charsets.UTF_8).use { it.write(body) }
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                val errRaw = (conn.errorStream ?: conn.inputStream)?.let {
                    BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
                }.orEmpty()
                return LlmResponse("", toolCalls = emptyList(), error = "خطأ API (HTTP $code): ${extractError(errRaw)}")
            }
            val ct = conn.contentType.orEmpty().lowercase()
            if (ct.contains("application/json")) {
                val raw = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
                return parseOpenAiNonStream(raw)
            }

            val textBuf = StringBuilder()
            val reasonBuf = StringBuilder()
            // index -> (id, name, argsStringBuilder)
            val toolAcc = sortedMapOf<Int, Triple<StringBuilder, StringBuilder, StringBuilder>>()
            var usage = TokenUsage()

            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val l = line?.trim() ?: continue
                    if (!l.startsWith("data:")) continue
                    val data = l.removePrefix("data:").trim()
                    if (data.isEmpty() || data == "[DONE]") continue
                    val chunk = try { JSONObject(data) } catch (_: Exception) { continue }
                    chunk.optJSONObject("error")?.let { err ->
                        val msg = err.optString("message").ifBlank { err.toString() }
                        return LlmResponse(textBuf.toString(), reasonBuf.toString(), emptyList(), usage, "خطأ API: $msg")
                    }
                    chunk.optJSONObject("usage")?.let { u ->
                        usage = TokenUsage(
                            promptTokens = u.optInt("prompt_tokens", usage.promptTokens),
                            completionTokens = u.optInt("completion_tokens", usage.completionTokens)
                        )
                    }
                    val choices = chunk.optJSONArray("choices") ?: continue
                    if (choices.length() == 0) continue
                    val delta = choices.getJSONObject(0).optJSONObject("delta") ?: continue

                    val rChunk = delta.optString("reasoning_content").ifBlank {
                        delta.optString("reasoning")
                    }.takeIf { it != "null" && it.isNotEmpty() }
                    if (rChunk != null) {
                        reasonBuf.append(rChunk)
                        callbacks.onReasoningDelta(rChunk)
                    }

                    val tChunk = delta.optString("content").takeIf { it != "null" && it.isNotEmpty() }
                    if (tChunk != null) {
                        textBuf.append(tChunk)
                        callbacks.onTextDelta(tChunk)
                    }

                    val tcArr = delta.optJSONArray("tool_calls")
                    if (tcArr != null) {
                        for (i in 0 until tcArr.length()) {
                            val tc = tcArr.getJSONObject(i)
                            val idx = tc.optInt("index", i)
                            val entry = toolAcc.getOrPut(idx) {
                                Triple(StringBuilder(), StringBuilder(), StringBuilder())
                            }
                            tc.optString("id").takeIf { it.isNotBlank() && it != "null" }?.let {
                                entry.first.clear(); entry.first.append(it)
                            }
                            tc.optJSONObject("function")?.let { fn ->
                                fn.optString("name").takeIf { it.isNotBlank() && it != "null" }?.let {
                                    entry.second.append(it)
                                }
                                fn.optString("arguments").takeIf { it.isNotEmpty() && it != "null" }?.let {
                                    entry.third.append(it)
                                }
                            }
                        }
                    }
                }
            }

            val calls = toolAcc.values.mapNotNull { (idB, nameB, argsB) ->
                val name = nameB.toString().trim()
                if (name.isBlank()) return@mapNotNull null
                val argsStr = argsB.toString().trim().ifBlank { "{}" }
                val argsObj = try { JSONObject(argsStr) } catch (_: Exception) { JSONObject() }
                WireToolCall(
                    id = idB.toString().ifBlank { "call_${UUID.randomUUID()}" },
                    name = name,
                    args = argsObj
                )
            }
            LlmResponse(textBuf.toString(), reasonBuf.toString(), calls, usage)
        } catch (e: Exception) {
            LlmResponse("", toolCalls = emptyList(), error = "انقطع البث: ${e.message}")
        } finally {
            conn?.disconnect()
        }
    }

    private fun parseOpenAiNonStream(raw: String): LlmResponse {
        return try {
            val json = JSONObject(raw)
            val choice = json.getJSONArray("choices").getJSONObject(0)
            val msg = choice.getJSONObject("message")
            val text = msg.optString("content").let { if (it == "null") "" else it }
            val reasoning = msg.optString("reasoning_content")
                .ifBlank { msg.optString("reasoning") }
                .let { if (it == "null") "" else it }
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
            val u = json.optJSONObject("usage")
            val usage = if (u != null) TokenUsage(u.optInt("prompt_tokens"), u.optInt("completion_tokens")) else TokenUsage()
            LlmResponse(text, reasoning, calls, usage)
        } catch (e: Exception) {
            LlmResponse("", toolCalls = emptyList(), error = "تعذّر قراءة رد الخادم: ${e.message}\n${raw.take(400)}")
        }
    }

    // ======================= GOOGLE GEMINI =======================
    private fun sendGemini(
        config: AgentConfig,
        systemPrompt: String,
        history: List<WireMessage>,
        toolsEnabled: Boolean,
        toolsJson: JSONArray,
        callbacks: StreamCallbacks
    ): LlmResponse {
        val base = config.baseUrl.trimEnd('/').ifBlank { "https://generativelanguage.googleapis.com" }
        val model = config.model.trim().removePrefix("models/")
        val contents = JSONArray()

        for (m in history) {
            when (m.role) {
                "user" -> {
                    val parts = JSONArray()
                    if (m.text.isNotBlank()) parts.put(JSONObject().put("text", m.text))
                    m.attachments.filter { it.isImage && it.base64Data.isNotBlank() }.forEach { img ->
                        parts.put(
                            JSONObject().put(
                                "inlineData",
                                JSONObject().put("mimeType", img.mimeType).put("data", img.base64Data)
                            )
                        )
                    }
                    if (parts.length() == 0) parts.put(JSONObject().put("text", " "))
                    contents.put(JSONObject().put("role", "user").put("parts", parts))
                }
                "assistant" -> {
                    val parts = JSONArray()
                    if (m.text.isNotBlank()) parts.put(JSONObject().put("text", m.text))
                    m.toolCalls.forEach { tc ->
                        val fcObj = JSONObject().put("name", tc.name).put("args", tc.args)
                        if (tc.id.isNotBlank() && !tc.id.startsWith("gem_")) {
                            fcObj.put("id", tc.id)
                        }
                        val fcPart = JSONObject().put("functionCall", fcObj)
                        if (!tc.thoughtSignature.isNullOrBlank()) {
                            fcPart.put("thoughtSignature", tc.thoughtSignature)
                        }
                        parts.put(fcPart)
                    }
                    if (parts.length() > 0) {
                        contents.put(JSONObject().put("role", "model").put("parts", parts))
                    }
                }
                "tool" -> {
                    val frObj = JSONObject()
                        .put("name", m.toolName ?: "")
                        .put("response", JSONObject().put("result", m.toolResult ?: ""))
                    if (!m.toolCallId.isNullOrBlank() && !m.toolCallId.startsWith("gem_")) {
                        frObj.put("id", m.toolCallId)
                    }
                    val frPart = JSONObject().put("functionResponse", frObj)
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

        val isGemini3OrNewer = model.contains("gemini-3") ||
            model.contains("gemini-4") ||
            model.contains("hydrogen") ||
            model.contains("helium") ||
            model.contains("neon") ||
            model.contains("carbon") ||
            model.contains("argon")

        val genCfg = JSONObject()
            .put("maxOutputTokens", config.maxTokens)

        if (isGemini3OrNewer) {
            // Gemini 3+/4+ deprecates temperature and uses thinkingLevel (LOW / MEDIUM / HIGH; never MINIMAL on 3.8 Flash)
            val level = when (config.reasoningEffort) {
                ReasoningEffort.OFF -> "LOW"
                ReasoningEffort.LOW -> "LOW"
                ReasoningEffort.MEDIUM -> "MEDIUM"
                ReasoningEffort.HIGH -> "HIGH"
            }
            val tc = JSONObject().put("thinkingLevel", level)
            if (config.reasoningEffort != ReasoningEffort.OFF) {
                tc.put("includeThoughts", true)
            }
            genCfg.put("thinkingConfig", tc)
        } else {
            genCfg.put("temperature", config.temperature.toDouble())
            if (model.contains("2.5") && config.reasoningEffort != ReasoningEffort.OFF) {
                val budget = when (config.reasoningEffort) {
                    ReasoningEffort.LOW -> 1024
                    ReasoningEffort.MEDIUM -> 4096
                    ReasoningEffort.HIGH -> 10240
                    ReasoningEffort.OFF -> 0
                }
                genCfg.put("thinkingConfig", JSONObject().put("includeThoughts", true).put("thinkingBudget", budget))
            } else if (model.contains("2.5-flash") && config.reasoningEffort == ReasoningEffort.OFF) {
                genCfg.put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
            }
        }

        val payload = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
            .put("contents", contents)
            .put("generationConfig", genCfg)

        if (toolsEnabled && toolsJson.length() > 0) {
            payload.put("tools", toolsJson)
        }

        if (config.streamingEnabled) {
            val streamEndpoint = "$base/v1beta/models/$model:streamGenerateContent?alt=sse&key=${config.apiKey.trim()}"
            return streamGemini(streamEndpoint, payload.toString(), callbacks)
        }

        val endpoint = "$base/v1beta/models/$model:generateContent?key=${config.apiKey.trim()}"
        val (ok, code, raw) = postJson(endpoint, payload.toString(), emptyMap())
        if (!ok) {
            return LlmResponse("", toolCalls = emptyList(), error = "خطأ Gemini API (HTTP $code): ${extractError(raw)}")
        }
        return parseGeminiJson(raw)
    }

    private fun streamGemini(endpoint: String, body: String, callbacks: StreamCallbacks): LlmResponse {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = 120_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "text/event-stream")
                OutputStreamWriter(outputStream, Charsets.UTF_8).use { it.write(body) }
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                val errRaw = (conn.errorStream ?: conn.inputStream)?.let {
                    BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
                }.orEmpty()
                return LlmResponse("", toolCalls = emptyList(), error = "خطأ Gemini API (HTTP $code): ${extractError(errRaw)}")
            }

            val textBuf = StringBuilder()
            val reasonBuf = StringBuilder()
            val calls = mutableListOf<WireToolCall>()
            var usage = TokenUsage()

            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val l = line?.trim() ?: continue
                    if (!l.startsWith("data:")) continue
                    val data = l.removePrefix("data:").trim()
                    if (data.isEmpty()) continue
                    val json = try { JSONObject(data) } catch (_: Exception) { continue }
                    json.optJSONObject("usageMetadata")?.let { u ->
                        usage = TokenUsage(
                            promptTokens = u.optInt("promptTokenCount", usage.promptTokens),
                            completionTokens = u.optInt("candidatesTokenCount", usage.completionTokens) + u.optInt("thoughtsTokenCount", 0)
                        )
                    }
                    val parts = json.optJSONArray("candidates")
                        ?.optJSONObject(0)
                        ?.optJSONObject("content")
                        ?.optJSONArray("parts") ?: continue

                    for (i in 0 until parts.length()) {
                        val p = parts.getJSONObject(i)
                        val isThought = p.optBoolean("thought", false)
                        if (p.has("text")) {
                            val t = p.optString("text")
                            if (isThought) {
                                reasonBuf.append(t)
                                callbacks.onReasoningDelta(t)
                            } else {
                                textBuf.append(t)
                                callbacks.onTextDelta(t)
                            }
                        }
                        if (p.has("functionCall")) {
                            val fc = p.getJSONObject("functionCall")
                            calls += WireToolCall(
                                id = fc.optString("id").ifBlank { "gem_${UUID.randomUUID()}" },
                                name = fc.getString("name"),
                                args = fc.optJSONObject("args") ?: JSONObject(),
                                thoughtSignature = p.optString("thoughtSignature").takeIf { it.isNotBlank() }
                            )
                        }
                    }
                }
            }
            LlmResponse(textBuf.toString().trim(), reasonBuf.toString().trim(), calls, usage)
        } catch (e: Exception) {
            LlmResponse("", toolCalls = emptyList(), error = "انقطع بث Gemini: ${e.message}")
        } finally {
            conn?.disconnect()
        }
    }

    private fun parseGeminiJson(raw: String): LlmResponse {
        return try {
            val json = JSONObject(raw)
            val candidates = json.optJSONArray("candidates")
            if (candidates == null || candidates.length() == 0) {
                return LlmResponse("", toolCalls = emptyList(), error = "لم يرجع Gemini أي إجابة: ${raw.take(400)}")
            }
            val parts = candidates.getJSONObject(0).optJSONObject("content")?.optJSONArray("parts") ?: JSONArray()
            val textBuf = StringBuilder()
            val reasonBuf = StringBuilder()
            val calls = mutableListOf<WireToolCall>()
            for (i in 0 until parts.length()) {
                val p = parts.getJSONObject(i)
                val isThought = p.optBoolean("thought", false)
                if (p.has("text")) {
                    val target = if (isThought) reasonBuf else textBuf
                    if (target.isNotEmpty()) target.append('\n')
                    target.append(p.optString("text"))
                }
                if (p.has("functionCall")) {
                    val fc = p.getJSONObject("functionCall")
                    calls += WireToolCall(
                        id = fc.optString("id").ifBlank { "gem_${UUID.randomUUID()}" },
                        name = fc.getString("name"),
                        args = fc.optJSONObject("args") ?: JSONObject(),
                        thoughtSignature = p.optString("thoughtSignature").takeIf { it.isNotBlank() }
                    )
                }
            }
            val u = json.optJSONObject("usageMetadata")
            val usage = if (u != null) TokenUsage(
                promptTokens = u.optInt("promptTokenCount"),
                completionTokens = u.optInt("candidatesTokenCount") + u.optInt("thoughtsTokenCount")
            ) else TokenUsage()
            LlmResponse(textBuf.toString().trim(), reasonBuf.toString().trim(), calls, usage)
        } catch (e: Exception) {
            LlmResponse("", toolCalls = emptyList(), error = "تعذّر تحليل رد Gemini: ${e.message}")
        }
    }

    // ======================= ANTHROPIC CLAUDE =======================
    private fun sendAnthropic(
        config: AgentConfig,
        systemPrompt: String,
        history: List<WireMessage>,
        toolsEnabled: Boolean,
        toolsJson: JSONArray,
        callbacks: StreamCallbacks
    ): LlmResponse {
        val base = config.baseUrl.trimEnd('/').ifBlank { "https://api.anthropic.com" }
        val endpoint = if (base.endsWith("/messages")) base else "$base/v1/messages"

        val messages = JSONArray()
        for (m in history) {
            when (m.role) {
                "user" -> {
                    val blocks = JSONArray()
                    m.attachments.filter { it.isImage && it.base64Data.isNotBlank() }.forEach { img ->
                        blocks.put(
                            JSONObject()
                                .put("type", "image")
                                .put(
                                    "source",
                                    JSONObject()
                                        .put("type", "base64")
                                        .put("media_type", img.mimeType)
                                        .put("data", img.base64Data)
                                )
                        )
                    }
                    if (m.text.isNotBlank()) blocks.put(JSONObject().put("type", "text").put("text", m.text))
                    if (blocks.length() == 0) blocks.put(JSONObject().put("type", "text").put("text", " "))
                    messages.put(JSONObject().put("role", "user").put("content", blocks))
                }
                "assistant" -> {
                    val blocks = JSONArray()
                    if (m.text.isNotBlank()) blocks.put(JSONObject().put("type", "text").put("text", m.text))
                    m.toolCalls.forEach { tc ->
                        blocks.put(
                            JSONObject()
                                .put("type", "tool_use")
                                .put("id", tc.id)
                                .put("name", tc.name)
                                .put("input", tc.args)
                        )
                    }
                    if (blocks.length() > 0) {
                        messages.put(JSONObject().put("role", "assistant").put("content", blocks))
                    }
                }
                "tool" -> {
                    val trBlock = JSONObject()
                        .put("type", "tool_result")
                        .put("tool_use_id", m.toolCallId ?: "")
                        .put("content", m.toolResult ?: "")
                    val prev = if (messages.length() > 0) messages.getJSONObject(messages.length() - 1) else null
                    val prevIsTr = prev?.optString("role") == "user" &&
                        prev.optJSONArray("content")?.optJSONObject(0)?.optString("type") == "tool_result"
                    if (prevIsTr && prev != null) {
                        prev.getJSONArray("content").put(trBlock)
                    } else {
                        messages.put(JSONObject().put("role", "user").put("content", JSONArray().put(trBlock)))
                    }
                }
            }
        }

        val maxTok = config.maxTokens.coerceAtLeast(1024)
        val payload = JSONObject()
            .put("model", config.model.trim())
            .put("system", systemPrompt)
            .put("max_tokens", maxTok)
            .put("messages", messages)

        if (toolsEnabled && toolsJson.length() > 0) {
            payload.put("tools", toolsJson)
        }

        val supportsThinking = config.model.contains("sonnet-4") || config.model.contains("3-7") || config.model.contains("opus-4")
        if (supportsThinking && config.reasoningEffort != ReasoningEffort.OFF && maxTok > 2048) {
            val budget = when (config.reasoningEffort) {
                ReasoningEffort.LOW -> 1024
                ReasoningEffort.MEDIUM -> 2048
                ReasoningEffort.HIGH -> minOf(6000, maxTok - 1024)
                ReasoningEffort.OFF -> 0
            }
            if (budget >= 1024) {
                payload.put("thinking", JSONObject().put("type", "enabled").put("budget_tokens", budget))
            }
        } else {
            payload.put("temperature", config.temperature.toDouble().coerceIn(0.0, 1.0))
        }

        val headers = mapOf(
            "x-api-key" to config.apiKey.trim(),
            "anthropic-version" to "2023-06-01"
        )

        if (config.streamingEnabled) {
            payload.put("stream", true)
            return streamAnthropic(endpoint, payload.toString(), headers, callbacks)
        }

        val (ok, code, raw) = postJson(endpoint, payload.toString(), headers)
        if (!ok) {
            return LlmResponse("", toolCalls = emptyList(), error = "خطأ Anthropic API (HTTP $code): ${extractError(raw)}")
        }
        return parseAnthropicJson(raw)
    }

    private fun streamAnthropic(
        endpoint: String,
        body: String,
        headers: Map<String, String>,
        callbacks: StreamCallbacks
    ): LlmResponse {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = 120_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "text/event-stream")
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
                OutputStreamWriter(outputStream, Charsets.UTF_8).use { it.write(body) }
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                val errRaw = (conn.errorStream ?: conn.inputStream)?.let {
                    BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
                }.orEmpty()
                return LlmResponse("", toolCalls = emptyList(), error = "خطأ Anthropic API (HTTP $code): ${extractError(errRaw)}")
            }

            val textBuf = StringBuilder()
            val reasonBuf = StringBuilder()
            val toolBlocks = mutableMapOf<Int, Triple<String, String, StringBuilder>>()
            var usage = TokenUsage()

            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val l = line?.trim() ?: continue
                    if (!l.startsWith("data:")) continue
                    val data = l.removePrefix("data:").trim()
                    if (data.isEmpty()) continue
                    val json = try { JSONObject(data) } catch (_: Exception) { continue }
                    when (json.optString("type")) {
                        "message_start" -> {
                            json.optJSONObject("message")?.optJSONObject("usage")?.let { u ->
                                usage = usage.copy(promptTokens = u.optInt("input_tokens"))
                            }
                        }
                        "content_block_start" -> {
                            val idx = json.optInt("index")
                            val cb = json.optJSONObject("content_block")
                            if (cb?.optString("type") == "tool_use") {
                                toolBlocks[idx] = Triple(
                                    cb.optString("id").ifBlank { "tool_${UUID.randomUUID()}" },
                                    cb.optString("name"),
                                    StringBuilder()
                                )
                            }
                        }
                        "content_block_delta" -> {
                            val idx = json.optInt("index")
                            val delta = json.optJSONObject("delta") ?: continue
                            when (delta.optString("type")) {
                                "text_delta" -> {
                                    val t = delta.optString("text")
                                    textBuf.append(t)
                                    callbacks.onTextDelta(t)
                                }
                                "thinking_delta" -> {
                                    val t = delta.optString("thinking")
                                    reasonBuf.append(t)
                                    callbacks.onReasoningDelta(t)
                                }
                                "input_json_delta" -> {
                                    toolBlocks[idx]?.third?.append(delta.optString("partial_json"))
                                }
                            }
                        }
                        "message_delta" -> {
                            json.optJSONObject("usage")?.let { u ->
                                usage = usage.copy(completionTokens = u.optInt("output_tokens", usage.completionTokens))
                            }
                        }
                        "error" -> {
                            val msg = json.optJSONObject("error")?.optString("message") ?: data
                            return LlmResponse(textBuf.toString(), reasonBuf.toString(), emptyList(), usage, "خطأ Anthropic: $msg")
                        }
                    }
                }
            }
            val calls = toolBlocks.values.map { (id, name, argsB) ->
                val argsObj = try { JSONObject(argsB.toString().ifBlank { "{}" }) } catch (_: Exception) { JSONObject() }
                WireToolCall(id = id, name = name, args = argsObj)
            }
            LlmResponse(textBuf.toString(), reasonBuf.toString(), calls, usage)
        } catch (e: Exception) {
            LlmResponse("", toolCalls = emptyList(), error = "انقطع بث Anthropic: ${e.message}")
        } finally {
            conn?.disconnect()
        }
    }

    private fun parseAnthropicJson(raw: String): LlmResponse {
        return try {
            val json = JSONObject(raw)
            val content = json.optJSONArray("content") ?: JSONArray()
            val textBuf = StringBuilder()
            val reasonBuf = StringBuilder()
            val calls = mutableListOf<WireToolCall>()
            for (i in 0 until content.length()) {
                val b = content.getJSONObject(i)
                when (b.optString("type")) {
                    "text" -> textBuf.append(b.optString("text"))
                    "thinking" -> reasonBuf.append(b.optString("thinking"))
                    "tool_use" -> calls += WireToolCall(
                        id = b.optString("id").ifBlank { "tool_${UUID.randomUUID()}" },
                        name = b.getString("name"),
                        args = b.optJSONObject("input") ?: JSONObject()
                    )
                }
            }
            val u = json.optJSONObject("usage")
            val usage = if (u != null) TokenUsage(u.optInt("input_tokens"), u.optInt("output_tokens")) else TokenUsage()
            LlmResponse(textBuf.toString().trim(), reasonBuf.toString().trim(), calls, usage)
        } catch (e: Exception) {
            LlmResponse("", toolCalls = emptyList(), error = "تعذّر تحليل رد Anthropic: ${e.message}")
        }
    }

    // ======================= HTTP HELPERS =======================
    private fun postJson(urlStr: String, body: String, headers: Map<String, String>): Triple<Boolean, Int, String> {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = 90_000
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

    private fun getJson(urlStr: String, headers: Map<String, String>): Triple<Boolean, Int, String> {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("Accept", "application/json")
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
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
                ?: raw.take(350)
        } catch (_: Exception) {
            raw.take(350)
        }
    }
}
