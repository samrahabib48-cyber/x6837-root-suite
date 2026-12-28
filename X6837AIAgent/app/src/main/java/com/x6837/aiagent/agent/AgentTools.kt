package com.x6837.aiagent.agent

import android.content.Context
import android.os.Build
import com.x6837.aiagent.core.CommandAssessment
import com.x6837.aiagent.core.CommandGuard
import com.x6837.aiagent.core.RiskLevel
import com.x6837.aiagent.core.RootShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder

data class ToolSpec(
    val name: String,
    val description: String,
    val properties: JSONObject,
    val required: List<String> = emptyList()
)

object AgentTools {

    fun specs(): List<ToolSpec> = listOf(
        ToolSpec(
            name = "run_shell",
            description = "Execute any Android shell command as root (su) with sanitized PATH including /system/bin, /data/adb/magisk, and Termux usr/bin when installed.",
            properties = JSONObject().apply {
                put("command", prop("string", "The exact shell command to run."))
                put("reason", prop("string", "Short Arabic explanation of why this command is needed."))
            },
            required = listOf("command")
        ),
        ToolSpec(
            name = "read_file",
            description = "Read contents of a file on the device (including root-only files like /data/adb/x6837_toolbox/service.log, /sys, /proc).",
            properties = JSONObject().apply {
                put("path", prop("string", "Absolute file path."))
                put("max_bytes", prop("integer", "Maximum characters to return (default 8000)."))
            },
            required = listOf("path")
        ),
        ToolSpec(
            name = "write_file",
            description = "Write or append text to a file on the device using root privileges.",
            properties = JSONObject().apply {
                put("path", prop("string", "Absolute destination file path."))
                put("content", prop("string", "Text content to write."))
                put("append", prop("boolean", "If true, append instead of overwrite."))
                put("reason", prop("string", "Short Arabic explanation of this file edit."))
            },
            required = listOf("path", "content")
        ),
        ToolSpec(
            name = "get_device_context",
            description = "Collect a fast comprehensive snapshot of the Android device: root status, Android/kernel version, CPU governors & freqs, GPU, I/O, RAM/ZRAM, battery, boot props, Magisk modules, and last lines of /data/adb/x6837_toolbox/service.log.",
            properties = JSONObject(),
            required = emptyList()
        ),
        ToolSpec(
            name = "web_search",
            description = "Search the public web for up-to-date facts, Android/Magisk/Linux troubleshooting, GitHub repos, documentation, or news.",
            properties = JSONObject().apply {
                put("query", prop("string", "Search query."))
                put("max_results", prop("integer", "Max number of results (1-10, default 6)."))
            },
            required = listOf("query")
        ),
        ToolSpec(
            name = "http_request",
            description = "Send an HTTP/HTTPS request to any external URL or API (GET, POST, PUT, DELETE). Automatically strips HTML tags when receiving webpages.",
            properties = JSONObject().apply {
                put("url", prop("string", "Full http:// or https:// URL."))
                put("method", prop("string", "HTTP method: GET, POST, PUT, DELETE (default GET)."))
                put("headers_json", prop("string", "Optional JSON object of HTTP headers."))
                put("body", prop("string", "Optional request body for POST/PUT."))
            },
            required = listOf("url")
        ),
        ToolSpec(
            name = "memory_save",
            description = "Save a persistent preference, device quirk, or fact to long-term local memory so the agent remembers it in future conversations.",
            properties = JSONObject().apply {
                put("key", prop("string", "Short unique key name."))
                put("value", prop("string", "Fact or preference to remember."))
            },
            required = listOf("key", "value")
        ),
        ToolSpec(
            name = "memory_list",
            description = "List all facts currently stored in the agent's persistent local memory.",
            properties = JSONObject(),
            required = emptyList()
        )
    )

    private fun prop(type: String, desc: String): JSONObject =
        JSONObject().put("type", type).put("description", desc)

    fun toOpenAiToolsJson(): JSONArray {
        val arr = JSONArray()
        for (s in specs()) {
            val req = JSONArray().apply { s.required.forEach { put(it) } }
            val params = JSONObject()
                .put("type", "object")
                .put("properties", s.properties)
            if (s.required.isNotEmpty()) params.put("required", req)
            arr.put(
                JSONObject()
                    .put("type", "function")
                    .put(
                        "function",
                        JSONObject()
                            .put("name", s.name)
                            .put("description", s.description)
                            .put("parameters", params)
                    )
            )
        }
        return arr
    }

    fun toGeminiToolsJson(): JSONArray {
        val decls = JSONArray()
        for (s in specs()) {
            val params = JSONObject()
                .put("type", "object")
                .put("properties", s.properties)
            if (s.required.isNotEmpty()) {
                params.put("required", JSONArray().apply { s.required.forEach { put(it) } })
            }
            decls.put(
                JSONObject()
                    .put("name", s.name)
                    .put("description", s.description)
                    .put("parameters", params)
            )
        }
        return JSONArray().put(JSONObject().put("functionDeclarations", decls))
    }

    fun describeCall(call: WireToolCall): Triple<String, String, CommandAssessment> {
        return when (call.name) {
            "run_shell" -> {
                val cmd = call.args.optString("command")
                val reason = call.args.optString("reason")
                val assess = CommandGuard.assessShell(cmd)
                Triple("أمر Shell (روت)", cmd, if (reason.isNotBlank()) assess.copy(reasonAr = "$reason — ${assess.reasonAr}") else assess)
            }
            "read_file" -> {
                val path = call.args.optString("path")
                Triple("قراءة ملف", path, CommandAssessment(RiskLevel.SAFE_READ, "قراءة فقط بدون تعديل."))
            }
            "write_file" -> {
                val path = call.args.optString("path")
                val append = call.args.optBoolean("append", false)
                val content = call.args.optString("content")
                val preview = "${if (append) "[إلحاق]" else "[كتابة]"} $path (${content.length} حرف)\n${content.take(260)}"
                val reason = call.args.optString("reason")
                val assess = CommandGuard.assessFileWrite(path)
                Triple("كتابة ملف", preview, if (reason.isNotBlank()) assess.copy(reasonAr = reason) else assess)
            }
            "get_device_context" -> Triple(
                "فحص حالة الجهاز",
                "جمع لقطة شاملة للمعالج والبطارية والخصائص والوحدات والسجل",
                CommandAssessment(RiskLevel.SAFE_READ, "جمع معلومات فقط.")
            )
            "web_search" -> Triple(
                "بحث على الويب",
                call.args.optString("query"),
                CommandAssessment(RiskLevel.SAFE_READ, "بحث للقراءة عبر الإنترنت.")
            )
            "http_request" -> {
                val url = call.args.optString("url")
                val method = call.args.optString("method", "GET").uppercase()
                Triple("طلب HTTP ($method)", "$method $url", CommandGuard.assessHttp(method, url))
            }
            "memory_save" -> Triple(
                "حفظ في الذاكرة",
                "${call.args.optString("key")} = ${call.args.optString("value")}",
                CommandAssessment(RiskLevel.SAFE_READ, "حفظ ملاحظة محلية داخل التطبيق فقط.")
            )
            "memory_list" -> Triple(
                "قراءة الذاكرة",
                "عرض جميع الملاحظات المحفوظة",
                CommandAssessment(RiskLevel.SAFE_READ, "قراءة داخلية فقط.")
            )
            else -> Triple(call.name, call.args.toString(), CommandAssessment(RiskLevel.MODIFY, "أداة غير معروفة."))
        }
    }

    suspend fun execute(
        context: Context,
        call: WireToolCall,
        onSaveMemory: (String, String) -> Unit,
        onListMemories: () -> List<MemoryEntry>
    ): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        try {
            when (call.name) {
                "run_shell" -> {
                    val cmd = call.args.optString("command")
                    if (cmd.isBlank()) return@withContext false to "الأمر فارغ."
                    val r = RootShell.exec(cmd, timeoutMs = 30_000L)
                    val text = buildString {
                        appendLine("exit_code=${r.exitCode}${if (r.timedOut) " (TIMEOUT)" else ""}")
                        val body = r.combined
                        append(if (body.isBlank()) "(no output)" else body.take(10_000))
                    }
                    r.isSuccess to text
                }

                "read_file" -> {
                    val path = call.args.optString("path")
                    val maxBytes = call.args.optInt("max_bytes", 8_000).coerceIn(200, 30_000)
                    val r = RootShell.exec("head -c $maxBytes ${RootShell.shQuote(path)} 2>&1")
                    r.isSuccess to r.combined.ifBlank { "(empty file)" }
                }

                "write_file" -> {
                    val path = call.args.optString("path")
                    val content = call.args.optString("content")
                    val append = call.args.optBoolean("append", false)
                    if (path.isBlank()) return@withContext false to "المسار فارغ."
                    val dir = path.substringBeforeLast('/', "")
                    val op = if (append) ">>" else ">"
                    val marker = "EOF_AGENT_${System.currentTimeMillis()}"
                    val cmd = buildString {
                        if (dir.isNotBlank()) appendLine("mkdir -p ${RootShell.shQuote(dir)} 2>/dev/null || true")
                        appendLine("cat <<'$marker' $op ${RootShell.shQuote(path)}")
                        appendLine(content)
                        appendLine(marker)
                    }
                    val r = RootShell.exec(cmd, timeoutMs = 15_000L)
                    r.isSuccess to if (r.isSuccess) "تم الحفظ بنجاح في $path (${content.length} حرف)." else r.combined
                }

                "get_device_context" -> true to collectDeviceContext(context)

                "web_search" -> {
                    val query = call.args.optString("query")
                    val max = call.args.optInt("max_results", 6).coerceIn(1, 10)
                    webSearchDuckDuckGo(query, max)
                }

                "http_request" -> {
                    val url = call.args.optString("url")
                    val method = call.args.optString("method", "GET").uppercase()
                    val headersJson = call.args.optString("headers_json", "")
                    val body = call.args.optString("body", "")
                    performHttp(url, method, headersJson, body)
                }

                "memory_save" -> {
                    val key = call.args.optString("key").trim()
                    val value = call.args.optString("value").trim()
                    if (key.isBlank()) return@withContext false to "المفتاح فارغ."
                    onSaveMemory(key, value)
                    true to "تم حفظ المعلومة في الذاكرة الدائمة: [$key] = $value"
                }

                "memory_list" -> {
                    val list = onListMemories()
                    if (list.isEmpty()) true to "(الذاكرة فارغة حالياً)"
                    else true to list.joinToString("\n") { "- ${it.key}: ${it.value}" }
                }

                else -> false to "أداة غير مدعومة: ${call.name}"
            }
        } catch (e: Exception) {
            false to "خطأ أثناء تنفيذ الأداة: ${e.message}"
        }
    }

    private suspend fun collectDeviceContext(@Suppress("UNUSED_PARAMETER") context: Context): String {
        val r = RootShell.exec(
            """
            echo "UID=$(id -u) | SELinux=$(getenforce 2>/dev/null)"
            echo "MODEL=${Build.MANUFACTURER} ${Build.MODEL} | Android=${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})"
            echo "KERNEL=$(uname -r) | SOC=$(getprop ro.board.platform)/$(getprop ro.hardware)"
            echo "UPTIME=$(uptime -p 2>/dev/null || cat /proc/uptime)"
            echo "--- PROPS ---"
            for p in ro.boot.verifiedbootstate ro.boot.vbmeta.device_state ro.boot.flash.locked ro.warranty_bit ro.product.model ro.debuggable; do
                echo "${'$'}p=$(getprop ${'$'}p)"
            done
            echo "--- CPU ---"
            for p in /sys/devices/system/cpu/cpufreq/policy*; do
                [ -d "${'$'}p" ] || continue
                echo "$(basename ${'$'}p): gov=$(cat ${'$'}p/scaling_governor 2>/dev/null) cur=$(cat ${'$'}p/scaling_cur_freq 2>/dev/null)kHz max=$(cat ${'$'}p/scaling_max_freq 2>/dev/null)kHz"
            done
            echo "--- RAM & STORAGE ---"
            free -m 2>/dev/null | head -n 3
            df -h /data 2>/dev/null | tail -n 1
            echo "--- BATTERY ---"
            dumpsys battery 2>/dev/null | grep -E 'level|temperature|voltage|status|health' | head -n 8
            echo "--- MODULES ---"
            ls -1 /data/adb/modules 2>/dev/null | head -n 25
            echo "--- TOOLBOX LOG (tail 15) ---"
            tail -n 15 /data/adb/x6837_toolbox/service.log 2>/dev/null || echo "(no service.log)"
            """.trimIndent(),
            timeoutMs = 12_000L
        )
        return r.combined.take(9_000).ifBlank { "تعذّر جمع بيانات الجهاز (تأكد من صلاحية الروت)." }
    }

    private fun webSearchDuckDuckGo(query: String, maxResults: Int): Pair<Boolean, String> {
        if (query.isBlank()) return false to "عبارة البحث فارغة."
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = URL("https://html.duckduckgo.com/html/?q=$encoded")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 12_000
            readTimeout = 15_000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
            setRequestProperty("Accept-Language", "ar,en;q=0.8")
        }
        return try {
            val html = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
            val resultRegex = Regex("""class="result__a"[^>]*href="([^"]+)"[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
            val snippetRegex = Regex("""class="result__snippet"[^>]*>(.*?)</(?:a|div)>""", RegexOption.DOT_MATCHES_ALL)
            val titles = resultRegex.findAll(html).toList()
            val snippets = snippetRegex.findAll(html).toList()
            if (titles.isEmpty()) {
                return false to "لم يتم العثور على نتائج بحث مباشرة (قد يكون الموقع محجوباً أو يطلب تحقق)."
            }
            val out = buildString {
                appendLine("نتائج البحث عن: $query")
                titles.take(maxResults).forEachIndexed { idx, m ->
                    val rawHref = m.groupValues[1]
                    val cleanUrl = if (rawHref.contains("uddg=")) {
                        URLDecoder.decode(rawHref.substringAfter("uddg=").substringBefore("&"), "UTF-8")
                    } else rawHref
                    val title = stripHtml(m.groupValues[2])
                    val snip = snippets.getOrNull(idx)?.groupValues?.get(1)?.let(::stripHtml).orEmpty()
                    appendLine("${idx + 1}. $title")
                    appendLine("   URL: $cleanUrl")
                    if (snip.isNotBlank()) appendLine("   $snip")
                }
            }
            true to out.take(7_000)
        } catch (e: Exception) {
            false to "فشل البحث عبر الويب: ${e.message}"
        } finally {
            conn.disconnect()
        }
    }

    private fun performHttp(urlStr: String, method: String, headersJson: String, body: String): Pair<Boolean, String> {
        if (!urlStr.startsWith("http://") && !urlStr.startsWith("https://")) {
            return false to "الرابط يجب أن يبدأ بـ http:// أو https://"
        }
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "X6837-AI-Agent/1.0 (Android)")
            if (headersJson.isNotBlank()) {
                try {
                    val h = JSONObject(headersJson)
                    val keys = h.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        setRequestProperty(k, h.optString(k))
                    }
                } catch (_: Exception) {
                }
            }
            if (body.isNotBlank() && (method == "POST" || method == "PUT" || method == "PATCH")) {
                doOutput = true
                if (getRequestProperty("Content-Type") == null) {
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                }
                OutputStreamWriter(outputStream, Charsets.UTF_8).use { it.write(body) }
            }
        }
        return try {
            val code = conn.responseCode
            val contentType = conn.contentType.orEmpty().lowercase()
            val stream = if (code in 200..399) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val raw = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            val cleaned = if (contentType.contains("html") || raw.trimStart().startsWith("<html", true) || raw.trimStart().startsWith("<!doctype", true)) {
                stripHtml(raw)
            } else {
                raw
            }
            (code in 200..399) to "HTTP $code\n${cleaned.take(9_000)}"
        } catch (e: Exception) {
            false to "خطأ HTTP: ${e.message}"
        } finally {
            conn.disconnect()
        }
    }

    private fun stripHtml(html: String): String {
        return html
            .replace(Regex("<script[^>]*>.*?</script>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), " ")
            .replace(Regex("<style[^>]*>.*?</style>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), " ")
            .replace(Regex("<[^>]+>"), " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
