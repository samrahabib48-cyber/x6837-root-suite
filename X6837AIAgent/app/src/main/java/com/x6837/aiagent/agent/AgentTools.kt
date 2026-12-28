package com.x6837.aiagent.agent

import android.content.Context
import android.os.Build
import com.x6837.aiagent.core.CommandAssessment
import com.x6837.aiagent.core.CommandGuard
import com.x6837.aiagent.core.DiffGenerator
import com.x6837.aiagent.core.RiskLevel
import com.x6837.aiagent.core.RootShell
import com.x6837.aiagent.core.SecureStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ToolSpec(
    val name: String,
    val description: String,
    val properties: JSONObject,
    val required: List<String> = emptyList()
)

data class ToolExecResult(
    val success: Boolean,
    val output: String,
    val diffPreview: String = "",
    val backupId: String? = null,
    val durationMs: Long = 0L,
    val exitCode: Int? = null,
    val filePath: String? = null
)

object AgentTools {

    fun specs(includeInteractive: Boolean = true): List<ToolSpec> = buildList {
        if (includeInteractive) {
            add(
                ToolSpec(
                    name = "update_plan",
                    description = "Create or update the live step-by-step task checklist shown to the user. Always use this at the start of multi-step tasks and update statuses as you progress.",
                    properties = JSONObject().apply {
                        put(
                            "steps",
                            JSONObject()
                                .put("type", "array")
                                .put("description", "Full ordered list of steps.")
                                .put(
                                    "items",
                                    JSONObject()
                                        .put("type", "object")
                                        .put(
                                            "properties",
                                            JSONObject()
                                                .put("title", prop("string", "Short Arabic step title (2-7 words)."))
                                                .put("status", prop("string", "One of: pending, in_progress, done, failed, skipped"))
                                        )
                                        .put("required", JSONArray().put("title").put("status"))
                                )
                        )
                    },
                    required = listOf("steps")
                )
            )
            add(
                ToolSpec(
                    name = "ask_user",
                    description = "Ask the user a clarifying question with clickable choices when requirements are ambiguous or you need them to pick an approach.",
                    properties = JSONObject().apply {
                        put("question", prop("string", "Clear Arabic question."))
                        put(
                            "options",
                            JSONObject()
                                .put("type", "array")
                                .put("description", "2 to 5 concise Arabic choice labels.")
                                .put("items", JSONObject().put("type", "string"))
                        )
                    },
                    required = listOf("question", "options")
                )
            )
            add(
                ToolSpec(
                    name = "run_subagent",
                    description = "Delegate a focused research or deep log/file analysis task to an autonomous sub-agent with isolated context. Returns a crisp summary so the main chat stays clean.",
                    properties = JSONObject().apply {
                        put("role", prop("string", "Short Arabic role name (e.g. محلل سجلات, باحث ويب)."))
                        put("task", prop("string", "Detailed self-contained task prompt for the sub-agent."))
                    },
                    required = listOf("role", "task")
                )
            )
        }
        add(
            ToolSpec(
                name = "run_shell",
                description = "Execute any Android shell command as root (su) with sanitized PATH including /system/bin, /data/adb/magisk, /data/adb/ksu/bin, and Termux usr/bin.",
                properties = JSONObject().apply {
                    put("command", prop("string", "The exact shell command to run."))
                    put("cwd", prop("string", "Optional working directory."))
                    put("timeout_sec", prop("integer", "Timeout in seconds (5-120, default 45)."))
                    put("reason", prop("string", "Short Arabic explanation of why this command is needed."))
                },
                required = listOf("command")
            )
        )
        add(
            ToolSpec(
                name = "read_file",
                description = "Read a file with line numbers and optional line range pagination (supports root-only files like /data/adb/*, /sys, /proc).",
                properties = JSONObject().apply {
                    put("path", prop("string", "Absolute file path."))
                    put("start_line", prop("integer", "Optional 1-indexed start line."))
                    put("end_line", prop("integer", "Optional 1-indexed end line (inclusive)."))
                },
                required = listOf("path")
            )
        )
        add(
            ToolSpec(
                name = "edit_file",
                description = "Surgically replace an exact substring in an existing file. Automatically creates a rollback backup snapshot, generates a unified diff, and checks sh -n syntax for shell scripts.",
                properties = JSONObject().apply {
                    put("path", prop("string", "Absolute path to the existing file."))
                    put("old_text", prop("string", "Exact existing text to replace."))
                    put("new_text", prop("string", "Replacement text."))
                    put("replace_all", prop("boolean", "Replace all occurrences (default false)."))
                    put("reason", prop("string", "Short Arabic explanation of this edit."))
                },
                required = listOf("path", "old_text", "new_text")
            )
        )
        add(
            ToolSpec(
                name = "write_file",
                description = "Create, overwrite, or append text to a file as root. Automatically backs up the previous file if overwriting and verifies syntax for shell scripts.",
                properties = JSONObject().apply {
                    put("path", prop("string", "Absolute destination file path."))
                    put("content", prop("string", "Text content to write."))
                    put("append", prop("boolean", "If true, append instead of overwrite."))
                    put("chmod", prop("string", "Optional octal permission like 755 or 644."))
                    put("reason", prop("string", "Short Arabic explanation of this file write."))
                },
                required = listOf("path", "content")
            )
        )
        add(
            ToolSpec(
                name = "create_boot_script",
                description = "Safely create a Magisk/KernelSU/APatch boot script in /data/adb/service.d or post-fs-data.d with automatic boot_count bootloop protection, logging, chmod 755, backup, and sh -n syntax check.",
                properties = JSONObject().apply {
                    put("name", prop("string", "Script filename (e.g. 99_battery_tune.sh)."))
                    put("stage", prop("string", "service.d (default) or post-fs-data.d"))
                    put("body", prop("string", "Shell script commands to run safely after boot."))
                    put("description", prop("string", "Short Arabic description placed as header comment."))
                },
                required = listOf("name", "body")
            )
        )
        add(
            ToolSpec(
                name = "rollback_file",
                description = "List backup snapshots or restore a file from a backup ID created before edit_file/write_file/create_boot_script.",
                properties = JSONObject().apply {
                    put("action", prop("string", "list or restore"))
                    put("backup_id", prop("string", "Backup ID to restore (required when action=restore)."))
                },
                required = listOf("action")
            )
        )
        add(
            ToolSpec(
                name = "list_dir",
                description = "List directory contents with permissions, sizes, types, and timestamps.",
                properties = JSONObject().apply {
                    put("path", prop("string", "Absolute directory path."))
                    put("max_entries", prop("integer", "Max items to return (default 80)."))
                },
                required = listOf("path")
            )
        )
        add(
            ToolSpec(
                name = "search_files",
                description = "Search file contents (grep -rnI) or search filenames (find) under a directory.",
                properties = JSONObject().apply {
                    put("path", prop("string", "Root directory to search."))
                    put("query", prop("string", "Text/pattern to search for."))
                    put("mode", prop("string", "content (default) or filename"))
                    put("max_results", prop("integer", "Max matches (default 50)."))
                },
                required = listOf("path", "query")
            )
        )
        add(
            ToolSpec(
                name = "get_device_context",
                description = "Collect a deep snapshot of the Android device: root manager, Android/SDK/kernel/SoC, SELinux, CPU governors & freqs, thermal zones, RAM/ZRAM, storage, battery health/temp, boot props, Magisk/KSU modules, service.d scripts, and tail of service.log.",
                properties = JSONObject(),
                required = emptyList()
            )
        )
        add(
            ToolSpec(
                name = "app_manager",
                description = "Inspect or manage Android apps via root pm/dumpsys: list (user/system/disabled/all), info, path, freeze, unfreeze, force_stop, clear_cache, clear_data, uninstall.",
                properties = JSONObject().apply {
                    put("action", prop("string", "list, info, path, freeze, unfreeze, force_stop, clear_cache, clear_data, uninstall"))
                    put("package_name", prop("string", "Target package name (required except for list)."))
                    put("filter", prop("string", "For list: user, system, disabled, or keyword filter."))
                },
                required = listOf("action")
            )
        )
        add(
            ToolSpec(
                name = "logcat_analyze",
                description = "Smart Android Logcat / crash / ANR / kernel dmesg analyzer with optional tag, package, level, or keyword filtering.",
                properties = JSONObject().apply {
                    put("source", prop("string", "logcat (default), crash, or dmesg"))
                    put("lines", prop("integer", "Lines to inspect (default 150, max 500)."))
                    put("filter", prop("string", "Optional keyword, package, or tag regex filter."))
                    put("level", prop("string", "For logcat: E (default errors), W, I, D, V"))
                },
                required = emptyList()
            )
        )
        add(
            ToolSpec(
                name = "web_search",
                description = "Resilient multi-backend web search (Tavily/Brave if API key configured, else DuckDuckGo Lite + HTML + Wikipedia fallback).",
                properties = JSONObject().apply {
                    put("query", prop("string", "Search query."))
                    put("max_results", prop("integer", "Max results (1-10, default 6)."))
                },
                required = listOf("query")
            )
        )
        add(
            ToolSpec(
                name = "fetch_webpage",
                description = "Fetch a webpage URL and extract clean readable text (headings, paragraphs, code blocks) stripped of ads/scripts/navigation.",
                properties = JSONObject().apply {
                    put("url", prop("string", "Full http:// or https:// URL."))
                    put("max_chars", prop("integer", "Max characters to return (default 10000)."))
                },
                required = listOf("url")
            )
        )
        add(
            ToolSpec(
                name = "http_request",
                description = "Send an HTTP/HTTPS REST API request (GET, POST, PUT, PATCH, DELETE) with optional headers and body.",
                properties = JSONObject().apply {
                    put("url", prop("string", "Full http:// or https:// URL."))
                    put("method", prop("string", "HTTP method (default GET)."))
                    put("headers_json", prop("string", "Optional JSON object of headers."))
                    put("body", prop("string", "Optional body for POST/PUT/PATCH."))
                },
                required = listOf("url")
            )
        )
        add(
            ToolSpec(
                name = "memory_save",
                description = "Save a persistent fact, preference, or device quirk to long-term local memory.",
                properties = JSONObject().apply {
                    put("key", prop("string", "Short unique key name."))
                    put("value", prop("string", "Fact or preference to remember."))
                },
                required = listOf("key", "value")
            )
        )
        add(
            ToolSpec(
                name = "memory_list",
                description = "List all facts stored in long-term local memory.",
                properties = JSONObject(),
                required = emptyList()
            )
        )
        add(
            ToolSpec(
                name = "memory_delete",
                description = "Delete a key from long-term local memory.",
                properties = JSONObject().apply {
                    put("key", prop("string", "Key name to remove."))
                },
                required = listOf("key")
            )
        )
    }

    private fun prop(type: String, desc: String): JSONObject =
        JSONObject().put("type", type).put("description", desc)

    fun toOpenAiToolsJson(includeInteractive: Boolean = true): JSONArray {
        val arr = JSONArray()
        for (s in specs(includeInteractive)) {
            val params = JSONObject().put("type", "object").put("properties", s.properties)
            if (s.required.isNotEmpty()) params.put("required", JSONArray().apply { s.required.forEach { put(it) } })
            arr.put(
                JSONObject()
                    .put("type", "function")
                    .put("function", JSONObject().put("name", s.name).put("description", s.description).put("parameters", params))
            )
        }
        return arr
    }

    fun toGeminiToolsJson(includeInteractive: Boolean = true): JSONArray {
        val decls = JSONArray()
        for (s in specs(includeInteractive)) {
            val params = JSONObject().put("type", "object").put("properties", s.properties)
            if (s.required.isNotEmpty()) params.put("required", JSONArray().apply { s.required.forEach { put(it) } })
            decls.put(JSONObject().put("name", s.name).put("description", s.description).put("parameters", params))
        }
        return JSONArray().put(JSONObject().put("functionDeclarations", decls))
    }

    fun toAnthropicToolsJson(includeInteractive: Boolean = true): JSONArray {
        val arr = JSONArray()
        for (s in specs(includeInteractive)) {
            val params = JSONObject().put("type", "object").put("properties", s.properties)
            if (s.required.isNotEmpty()) params.put("required", JSONArray().apply { s.required.forEach { put(it) } })
            arr.put(
                JSONObject()
                    .put("name", s.name)
                    .put("description", s.description)
                    .put("input_schema", params)
            )
        }
        return arr
    }

    fun describeCall(call: WireToolCall): Triple<String, String, CommandAssessment> {
        return when (call.name) {
            "update_plan" -> {
                val n = call.args.optJSONArray("steps")?.length() ?: 0
                Triple("تحديث خطة العمل", "$n خطوات", CommandAssessment(RiskLevel.SAFE_READ, "تنظيم قائمة المهام المرئية."))
            }
            "ask_user" -> Triple(
                "سؤال للمستخدم",
                call.args.optString("question"),
                CommandAssessment(RiskLevel.SAFE_READ, "طلب توضيح قبل المتابعة.")
            )
            "run_subagent" -> Triple(
                "وكيل فرعي: ${call.args.optString("role", "مساعد")}",
                call.args.optString("task"),
                CommandAssessment(RiskLevel.SAFE_READ, "تفويض مهمة بحث أو تحليل معزولة.")
            )
            "run_shell" -> {
                val cmd = call.args.optString("command")
                val reason = call.args.optString("reason")
                val assess = CommandGuard.assessShell(cmd)
                Triple("أمر Shell (روت)", cmd, if (reason.isNotBlank()) assess.copy(reasonAr = "$reason — ${assess.reasonAr}") else assess)
            }
            "read_file" -> {
                val p = call.args.optString("path")
                val s = call.args.optInt("start_line", 0)
                val e = call.args.optInt("end_line", 0)
                val range = if (s > 0 || e > 0) " [أسطر ${if (s > 0) s else 1}–${if (e > 0) e else "نهاية"}]" else ""
                Triple("قراءة ملف", "$p$range", CommandAssessment(RiskLevel.SAFE_READ, "قراءة فقط بدون تعديل."))
            }
            "edit_file" -> {
                val p = call.args.optString("path")
                val oldT = call.args.optString("old_text")
                val newT = call.args.optString("new_text")
                val reason = call.args.optString("reason")
                val assess = CommandGuard.assessFileWrite(p)
                val preview = "$p\n- ${oldT.take(120)}\n+ ${newT.take(120)}"
                Triple("تعديل ملف (Diff)", preview, if (reason.isNotBlank()) assess.copy(reasonAr = reason) else assess)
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
            "create_boot_script" -> {
                val name = call.args.optString("name")
                val stage = call.args.optString("stage", "service.d")
                val path = "/data/adb/$stage/$name"
                Triple(
                    "إنشاء سكربت إقلاع محمي",
                    path,
                    CommandAssessment(RiskLevel.MODIFY, "يتضمن حماية boot_count ضد Bootloop وفحص sh -n تلقائي.")
                )
            }
            "rollback_file" -> {
                val action = call.args.optString("action", "list")
                val risk = if (action == "restore") RiskLevel.MODIFY else RiskLevel.SAFE_READ
                Triple(
                    if (action == "restore") "استعادة نسخة احتياطية" else "عرض النسخ الاحتياطية",
                    call.args.optString("backup_id").ifBlank { "جميع اللقطات المحفوظة" },
                    CommandAssessment(risk, if (action == "restore") "استرجاع الملف من النسخة الاحتياطية." else "قراءة قائمة النسخ فقط.")
                )
            }
            "list_dir" -> Triple(
                "استكشاف مجلد",
                call.args.optString("path"),
                CommandAssessment(RiskLevel.SAFE_READ, "عرض محتويات المجلد فقط.")
            )
            "search_files" -> Triple(
                "بحث في الملفات",
                "${call.args.optString("query")} في ${call.args.optString("path")}",
                CommandAssessment(RiskLevel.SAFE_READ, "بحث للقراءة فقط.")
            )
            "get_device_context" -> Triple(
                "فحص حالة الجهاز الشامل",
                "المعالج • الحرارة • RAM/ZRAM • البطارية • SELinux • الوحدات • service.log",
                CommandAssessment(RiskLevel.SAFE_READ, "جمع معلومات فقط.")
            )
            "app_manager" -> {
                val act = call.args.optString("action")
                val pkg = call.args.optString("package_name").ifBlank { call.args.optString("filter") }
                Triple("إدارة التطبيقات ($act)", pkg.ifBlank { act }, CommandGuard.assessAppAction(act, pkg))
            }
            "logcat_analyze" -> Triple(
                "تحليل سجلات الأعطال",
                "${call.args.optString("source", "logcat")} • filter=${call.args.optString("filter", "all")}",
                CommandAssessment(RiskLevel.SAFE_READ, "قراءة وتحليل السجلات فقط.")
            )
            "web_search" -> Triple(
                "بحث على الويب",
                call.args.optString("query"),
                CommandAssessment(RiskLevel.SAFE_READ, "بحث عبر الإنترنت.")
            )
            "fetch_webpage" -> Triple(
                "قراءة صفحة ويب",
                call.args.optString("url"),
                CommandAssessment(RiskLevel.SAFE_READ, "قراءة نص الصفحة.")
            )
            "http_request" -> {
                val url = call.args.optString("url")
                val method = call.args.optString("method", "GET").uppercase()
                Triple("طلب HTTP ($method)", "$method $url", CommandGuard.assessHttp(method, url))
            }
            "memory_save" -> Triple(
                "حفظ في الذاكرة",
                "${call.args.optString("key")} = ${call.args.optString("value")}",
                CommandAssessment(RiskLevel.SAFE_READ, "حفظ ملاحظة محلية داخل التطبيق.")
            )
            "memory_list" -> Triple("قراءة الذاكرة", "عرض الملاحظات المحفوظة", CommandAssessment(RiskLevel.SAFE_READ, "قراءة داخلية."))
            "memory_delete" -> Triple("حذف من الذاكرة", call.args.optString("key"), CommandAssessment(RiskLevel.SAFE_READ, "حذف ملاحظة محلية."))
            else -> Triple(call.name, call.args.toString(), CommandAssessment(RiskLevel.MODIFY, "أداة غير معروفة."))
        }
    }

    suspend fun execute(
        context: Context,
        config: AgentConfig,
        call: WireToolCall,
        onSaveMemory: (String, String) -> Unit,
        onDeleteMemory: (String) -> Unit,
        onListMemories: () -> List<MemoryEntry>,
        onBackupCreated: (FileBackupEntry) -> Unit,
        onLiveOutput: (String) -> Unit = {}
    ): ToolExecResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        try {
            when (call.name) {
                "run_shell" -> {
                    val cmd = call.args.optString("command")
                    if (cmd.isBlank()) return@withContext ToolExecResult(false, "الأمر فارغ.")
                    val cwd = call.args.optString("cwd").takeIf { it.isNotBlank() }
                    val timeoutSec = call.args.optInt("timeout_sec", 45).coerceIn(5, 120)
                    val liveBuf = StringBuilder()
                    val r = RootShell.exec(cmd, timeoutMs = timeoutSec * 1000L, cwd = cwd) { line ->
                        if (liveBuf.length < 10_000) {
                            liveBuf.append(line).append('\n')
                            onLiveOutput(liveBuf.toString())
                        }
                    }
                    val text = buildString {
                        appendLine("exit_code=${r.exitCode} | duration=${r.durationMs}ms${if (r.timedOut) " (TIMEOUT)" else ""}")
                        val body = r.combined
                        append(if (body.isBlank()) "(no output)" else body.take(14_000))
                    }
                    ToolExecResult(r.isSuccess, text, durationMs = r.durationMs, exitCode = r.exitCode)
                }

                "read_file" -> {
                    val path = call.args.optString("path").trim()
                    if (path.isBlank()) return@withContext ToolExecResult(false, "المسار فارغ.")
                    val startLine = call.args.optInt("start_line", 0)
                    val endLine = call.args.optInt("end_line", 0)
                    val cmd = if (startLine > 0 || endLine > 0) {
                        val s = if (startLine > 0) startLine else 1
                        val e = if (endLine > 0) endLine else s + 299
                        "nl -ba ${RootShell.shQuote(path)} 2>&1 | sed -n '${s},${e}p'"
                    } else {
                        "head -c 16000 ${RootShell.shQuote(path)} 2>&1 | nl -ba"
                    }
                    val r = RootShell.exec(cmd, 15_000L)
                    ToolExecResult(
                        success = r.isSuccess,
                        output = r.combined.ifBlank { "(empty file)" }.take(16_000),
                        durationMs = System.currentTimeMillis() - start,
                        exitCode = r.exitCode,
                        filePath = path
                    )
                }

                "edit_file" -> {
                    val path = call.args.optString("path").trim()
                    val oldText = call.args.optString("old_text")
                    val newText = call.args.optString("new_text")
                    val replaceAll = call.args.optBoolean("replace_all", false)
                    val reason = call.args.optString("reason", "edit_file")
                    if (path.isBlank() || oldText.isEmpty()) {
                        return@withContext ToolExecResult(false, "المسار أو النص القديم فارغ.")
                    }
                    val readRes = RootShell.exec("cat ${RootShell.shQuote(path)}", 15_000L)
                    if (!readRes.isSuccess) {
                        return@withContext ToolExecResult(false, "تعذّر قراءة الملف الأصلي: ${readRes.combined}", filePath = path)
                    }
                    val original = readRes.stdout
                    if (!original.contains(oldText)) {
                        return@withContext ToolExecResult(
                            false,
                            "لم يُعثر على النص المطلوب استبداله حرفياً داخل $path. استخدم `read_file` أولاً للتأكد من المطابقة الدقيقة.",
                            filePath = path
                        )
                    }
                    val updated = if (replaceAll) original.replace(oldText, newText) else original.replaceFirst(oldText, newText)
                    val backup = SecureStore.createBackupSnapshot(context, path, original, reason)
                    onBackupCreated(backup)
                    val diff = DiffGenerator.unifiedDiff(original, updated, path)
                    val writeRes = writeRawRoot(path, updated, append = false, chmod = null)
                    var verifyMsg = ""
                    if (writeRes.isSuccess && config.autoVerifyScripts && path.endsWith(".sh")) {
                        val chk = RootShell.exec("sh -n ${RootShell.shQuote(path)} 2>&1", 8_000L)
                        verifyMsg = if (chk.isSuccess) "\n[تحقق sh -n: صياغة سليمة ✓]" else "\n[تحذير sh -n: ${chk.combined}]"
                    }
                    ToolExecResult(
                        success = writeRes.isSuccess,
                        output = (if (writeRes.isSuccess) "تم تعديل الملف بنجاح ($path) وحفظ نسخة احتياطية (${backup.id}).$verifyMsg" else writeRes.combined),
                        diffPreview = diff,
                        backupId = backup.id,
                        durationMs = System.currentTimeMillis() - start,
                        exitCode = writeRes.exitCode,
                        filePath = path
                    )
                }

                "write_file" -> {
                    val path = call.args.optString("path").trim()
                    val content = call.args.optString("content")
                    val append = call.args.optBoolean("append", false)
                    val chmod = call.args.optString("chmod").takeIf { it.isNotBlank() }
                    val reason = call.args.optString("reason", "write_file")
                    if (path.isBlank()) return@withContext ToolExecResult(false, "المسار فارغ.")

                    var backup: FileBackupEntry? = null
                    var diff = ""
                    if (!append) {
                        val existing = RootShell.exec("test -f ${RootShell.shQuote(path)} && cat ${RootShell.shQuote(path)}", 10_000L)
                        if (existing.isSuccess) {
                            backup = SecureStore.createBackupSnapshot(context, path, existing.stdout, reason)
                            onBackupCreated(backup)
                            diff = DiffGenerator.unifiedDiff(existing.stdout, content, path)
                        } else {
                            diff = DiffGenerator.unifiedDiff("", content, path)
                        }
                    }

                    val r = writeRawRoot(path, content, append, chmod)
                    var verifyMsg = ""
                    if (r.isSuccess && config.autoVerifyScripts && path.endsWith(".sh")) {
                        val chk = RootShell.exec("sh -n ${RootShell.shQuote(path)} 2>&1", 8_000L)
                        verifyMsg = if (chk.isSuccess) "\n[تحقق sh -n: صياغة سليمة ✓]" else "\n[تحذير sh -n: ${chk.combined}]"
                    }
                    val bkNote = backup?.let { " • نسخة احتياطية: ${it.id}" }.orEmpty()
                    ToolExecResult(
                        success = r.isSuccess,
                        output = if (r.isSuccess) "تم الحفظ بنجاح في $path (${content.length} حرف)$bkNote$verifyMsg" else r.combined,
                        diffPreview = diff,
                        backupId = backup?.id,
                        durationMs = System.currentTimeMillis() - start,
                        exitCode = r.exitCode,
                        filePath = path
                    )
                }

                "create_boot_script" -> {
                    val rawName = call.args.optString("name").trim().replace(Regex("[^a-zA-Z0-9._-]"), "_")
                    val name = if (rawName.endsWith(".sh")) rawName else "$rawName.sh"
                    val stage = if (call.args.optString("stage") == "post-fs-data.d") "post-fs-data.d" else "service.d"
                    val body = call.args.optString("body")
                    val desc = call.args.optString("description", "Auto-generated safe boot script")
                    val path = "/data/adb/$stage/$name"

                    val safeScript = buildString {
                        appendLine("#!/system/bin/sh")
                        appendLine("# $desc")
                        appendLine("# Generated by X6837 AI Agent Pro with bootloop protection")
                        appendLine("MODDIR=/data/adb/x6837_agent_logs")
                        appendLine("mkdir -p \"\$MODDIR\" 2>/dev/null || true")
                        appendLine("LOG=\"\$MODDIR/${name}.log\"")
                        appendLine("FLAG=\"\$MODDIR/${name}.boot_guard\"")
                        appendLine("if [ -f \"\$FLAG\" ]; then")
                        appendLine("  COUNT=\$(cat \"\$FLAG\" 2>/dev/null || echo 0)")
                        appendLine("  if [ \"\$COUNT\" -ge 2 ] 2>/dev/null; then")
                        appendLine("    echo \"[\$(date)] BOOT GUARD TRIGGERED — skipping $name\" >> \"\$LOG\"")
                        appendLine("    exit 0")
                        appendLine("  fi")
                        appendLine("  echo \$((COUNT + 1)) > \"\$FLAG\"")
                        appendLine("else")
                        appendLine("  echo 1 > \"\$FLAG\"")
                        appendLine("fi")
                        if (stage == "service.d") {
                            appendLine("while [ \"\$(getprop sys.boot_completed)\" != \"1\" ]; do sleep 2; done")
                            appendLine("sleep 5")
                        }
                        appendLine("echo \"[\$(date)] START $name\" >> \"\$LOG\"")
                        appendLine("{")
                        appendLine(body.trim())
                        appendLine("} >> \"\$LOG\" 2>&1")
                        appendLine("rm -f \"\$FLAG\" 2>/dev/null || true")
                        appendLine("echo \"[\$(date)] DONE $name\" >> \"\$LOG\"")
                    }

                    val existing = RootShell.exec("test -f ${RootShell.shQuote(path)} && cat ${RootShell.shQuote(path)}", 8_000L)
                    val backup = if (existing.isSuccess) {
                        SecureStore.createBackupSnapshot(context, path, existing.stdout, "create_boot_script").also(onBackupCreated)
                    } else null
                    val diff = DiffGenerator.unifiedDiff(if (existing.isSuccess) existing.stdout else "", safeScript, path)
                    val r = writeRawRoot(path, safeScript, append = false, chmod = "755")
                    val chk = RootShell.exec("sh -n ${RootShell.shQuote(path)} 2>&1", 8_000L)
                    val syntaxOk = chk.isSuccess
                    ToolExecResult(
                        success = r.isSuccess && syntaxOk,
                        output = buildString {
                            appendLine("المسار: $path (chmod 755)")
                            appendLine("حماية Bootloop: مفعّلة (تتخطى السكربت تلقائياً إذا فشل الإقلاع مرتين)")
                            appendLine(if (syntaxOk) "فحص الصياغة sh -n: سليم ✓" else "خطأ في الصياغة sh -n:\n${chk.combined}")
                            if (!r.isSuccess) appendLine(r.combined)
                        },
                        diffPreview = diff,
                        backupId = backup?.id,
                        durationMs = System.currentTimeMillis() - start,
                        filePath = path
                    )
                }

                "rollback_file" -> {
                    val action = call.args.optString("action", "list")
                    val backups = SecureStore.loadBackups(context)
                    if (action == "list") {
                        if (backups.isEmpty()) {
                            return@withContext ToolExecResult(true, "(لا توجد نسخ احتياطية محفوظة بعد)")
                        }
                        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
                        val txt = backups.take(25).joinToString("\n") {
                            "- [${it.id}] ${it.originalPath} (${it.sizeBytes}B) • ${fmt.format(Date(it.timestamp))} • ${it.reason}"
                        }
                        ToolExecResult(true, txt, durationMs = System.currentTimeMillis() - start)
                    } else {
                        val id = call.args.optString("backup_id").trim()
                        val entry = backups.firstOrNull { it.id == id }
                            ?: return@withContext ToolExecResult(false, "لم يتم العثور على نسخة احتياطية بالمعرف: $id")
                        val f = File(entry.backupPath)
                        if (!f.exists()) return@withContext ToolExecResult(false, "ملف النسخة الاحتياطية غير موجود على القرص.")
                        val content = f.readText(Charsets.UTF_8)
                        val r = writeRawRoot(entry.originalPath, content, append = false, chmod = null)
                        ToolExecResult(
                            r.isSuccess,
                            if (r.isSuccess) "تمت استعادة ${entry.originalPath} بنجاح من النسخة ${entry.id}." else r.combined,
                            durationMs = System.currentTimeMillis() - start,
                            filePath = entry.originalPath
                        )
                    }
                }

                "list_dir" -> {
                    val path = call.args.optString("path").trim().ifBlank { "/" }
                    val max = call.args.optInt("max_entries", 80).coerceIn(10, 300)
                    val r = RootShell.exec("ls -la ${RootShell.shQuote(path)} 2>&1 | head -n ${max + 1}", 12_000L)
                    ToolExecResult(r.isSuccess, r.combined.ifBlank { "(empty directory)" }, durationMs = r.durationMs, exitCode = r.exitCode)
                }

                "search_files" -> {
                    val path = call.args.optString("path").trim().ifBlank { "/data/adb" }
                    val query = call.args.optString("query")
                    val mode = call.args.optString("mode", "content")
                    val max = call.args.optInt("max_results", 50).coerceIn(5, 150)
                    if (query.isBlank()) return@withContext ToolExecResult(false, "كلمة البحث فارغة.")
                    val cmd = if (mode == "filename") {
                        "find ${RootShell.shQuote(path)} -maxdepth 5 -iname ${RootShell.shQuote("*$query*")} 2>/dev/null | head -n $max"
                    } else {
                        "grep -rnI --color=never -m 3 ${RootShell.shQuote(query)} ${RootShell.shQuote(path)} 2>/dev/null | head -n $max"
                    }
                    val r = RootShell.exec(cmd, 25_000L)
                    ToolExecResult(true, r.combined.ifBlank { "(لا توجد نتائج مطابقة)" }.take(12_000), durationMs = r.durationMs, exitCode = r.exitCode)
                }

                "get_device_context" -> {
                    val out = collectDeviceContext()
                    ToolExecResult(true, out, durationMs = System.currentTimeMillis() - start)
                }

                "app_manager" -> {
                    val action = call.args.optString("action").lowercase()
                    val pkg = call.args.optString("package_name").trim()
                    val filter = call.args.optString("filter").trim()
                    val cmd = when (action) {
                        "list" -> when (filter.lowercase()) {
                            "user", "3rd" -> "pm list packages -3 | sort | head -n 150"
                            "system" -> "pm list packages -s | sort | head -n 150"
                            "disabled" -> "pm list packages -d | sort | head -n 150"
                            else -> if (filter.isNotBlank()) "pm list packages | grep -i ${RootShell.shQuote(filter)} | sort | head -n 100"
                            else "pm list packages -3 | sort | head -n 120"
                        }
                        "info" -> "dumpsys package ${RootShell.shQuote(pkg)} | grep -E 'versionName|versionCode|firstInstallTime|lastUpdateTime|enabled=|userId=|targetSdk|codePath' | head -n 25"
                        "path" -> "pm path ${RootShell.shQuote(pkg)}"
                        "freeze" -> "pm disable-user --user 0 ${RootShell.shQuote(pkg)}"
                        "unfreeze" -> "pm enable ${RootShell.shQuote(pkg)}"
                        "force_stop" -> "am force-stop ${RootShell.shQuote(pkg)} && echo OK"
                        "clear_cache" -> "rm -rf /data/data/${RootShell.shQuote(pkg)}/cache/* /data/user/0/${RootShell.shQuote(pkg)}/cache/* 2>&1; echo DONE"
                        "clear_data" -> "pm clear ${RootShell.shQuote(pkg)}"
                        "uninstall" -> "pm uninstall --user 0 ${RootShell.shQuote(pkg)}"
                        else -> return@withContext ToolExecResult(false, "إجراء غير معروف: $action")
                    }
                    val r = RootShell.exec(cmd, 20_000L)
                    ToolExecResult(r.isSuccess, r.combined.ifBlank { "(no output)" }.take(10_000), durationMs = r.durationMs, exitCode = r.exitCode)
                }

                "logcat_analyze" -> {
                    val source = call.args.optString("source", "logcat").lowercase()
                    val lines = call.args.optInt("lines", 150).coerceIn(30, 500)
                    val filter = call.args.optString("filter").trim()
                    val level = call.args.optString("level", "E").uppercase().take(1).ifBlank { "E" }
                    val cmd = when (source) {
                        "crash" -> {
                            val base = "logcat -b crash -d -t $lines"
                            if (filter.isNotBlank()) "$base | grep -iE ${RootShell.shQuote(filter)} | tail -n $lines" else base
                        }
                        "dmesg" -> {
                            val base = "dmesg | tail -n ${lines * 2}"
                            if (filter.isNotBlank()) "$base | grep -iE ${RootShell.shQuote(filter)} | tail -n $lines"
                            else "$base | grep -iE 'error|fail|panic|oom|kill|warn|thermal|avc:' | tail -n $lines"
                        }
                        else -> {
                            val base = "logcat -d *:$level -t $lines"
                            if (filter.isNotBlank()) "logcat -d *:$level | grep -iE ${RootShell.shQuote(filter)} | tail -n $lines" else base
                        }
                    }
                    val r = RootShell.exec(cmd, 15_000L)
                    ToolExecResult(true, r.combined.ifBlank { "(لا توجد سجلات مطابقة)" }.take(12_000), durationMs = r.durationMs, exitCode = r.exitCode)
                }

                "web_search" -> {
                    val query = call.args.optString("query")
                    val max = call.args.optInt("max_results", 6).coerceIn(1, 10)
                    val (ok, out) = performMultiSearch(config, query, max)
                    ToolExecResult(ok, out, durationMs = System.currentTimeMillis() - start)
                }

                "fetch_webpage" -> {
                    val url = call.args.optString("url")
                    val maxChars = call.args.optInt("max_chars", 10_000).coerceIn(1000, 24_000)
                    val (ok, out) = fetchReadablePage(url, maxChars)
                    ToolExecResult(ok, out, durationMs = System.currentTimeMillis() - start)
                }

                "http_request" -> {
                    val url = call.args.optString("url")
                    val method = call.args.optString("method", "GET").uppercase()
                    val headersJson = call.args.optString("headers_json", "")
                    val body = call.args.optString("body", "")
                    val (ok, out) = performHttp(url, method, headersJson, body)
                    ToolExecResult(ok, out, durationMs = System.currentTimeMillis() - start)
                }

                "memory_save" -> {
                    val key = call.args.optString("key").trim()
                    val value = call.args.optString("value").trim()
                    if (key.isBlank()) return@withContext ToolExecResult(false, "المفتاح فارغ.")
                    onSaveMemory(key, value)
                    ToolExecResult(true, "تم حفظ المعلومة في الذاكرة الدائمة: [$key] = $value")
                }

                "memory_list" -> {
                    val list = onListMemories()
                    val txt = if (list.isEmpty()) "(الذاكرة فارغة حالياً)"
                    else list.joinToString("\n") { "- ${it.key}: ${it.value}" }
                    ToolExecResult(true, txt)
                }

                "memory_delete" -> {
                    val key = call.args.optString("key").trim()
                    onDeleteMemory(key)
                    ToolExecResult(true, "تم حذف المفتاح من الذاكرة: $key")
                }

                else -> ToolExecResult(false, "أداة غير مدعومة: ${call.name}")
            }
        } catch (e: Exception) {
            ToolExecResult(false, "خطأ أثناء تنفيذ الأداة: ${e.message}", durationMs = System.currentTimeMillis() - start)
        }
    }

    private suspend fun writeRawRoot(path: String, content: String, append: Boolean, chmod: String?) =
        RootShell.exec(
            buildString {
                val dir = path.substringBeforeLast('/', "")
                val op = if (append) ">>" else ">"
                val marker = "EOF_AG_${System.currentTimeMillis()}"
                if (dir.isNotBlank()) appendLine("mkdir -p ${RootShell.shQuote(dir)} 2>/dev/null || true")
                appendLine("cat <<'$marker' $op ${RootShell.shQuote(path)}")
                appendLine(content)
                appendLine(marker)
                if (!chmod.isNullOrBlank() && Regex("^[0-7]{3,4}$").matches(chmod)) {
                    appendLine("chmod $chmod ${RootShell.shQuote(path)}")
                }
            },
            timeoutMs = 20_000L
        )

    private suspend fun collectDeviceContext(): String {
        val r = RootShell.exec(
            """
            echo "UID=$(id -u) | SELinux=$(getenforce 2>/dev/null)"
            echo "MODEL=${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE}) | Android=${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})"
            echo "PATCH=$(getprop ro.build.version.security_patch) | KERNEL=$(uname -r)"
            echo "SOC=$(getprop ro.board.platform) / $(getprop ro.hardware) | ABI=$(getprop ro.product.cpu.abi)"
            echo "UPTIME=$(uptime -p 2>/dev/null || cat /proc/uptime)"
            echo "--- BOOT PROPS ---"
            for p in ro.boot.verifiedbootstate ro.boot.vbmeta.device_state ro.boot.flash.locked ro.warranty_bit ro.debuggable sys.boot_completed; do
                echo "${'$'}p=$(getprop ${'$'}p)"
            done
            echo "--- CPU ---"
            for p in /sys/devices/system/cpu/cpufreq/policy*; do
                [ -d "${'$'}p" ] || continue
                echo "$(basename ${'$'}p): gov=$(cat ${'$'}p/scaling_governor 2>/dev/null) cur=$(cat ${'$'}p/scaling_cur_freq 2>/dev/null) max=$(cat ${'$'}p/scaling_max_freq 2>/dev/null)"
            done
            echo "--- THERMAL ---"
            for t in /sys/class/thermal/thermal_zone*; do
                [ -d "${'$'}t" ] || continue
                type=$(cat "${'$'}t/type" 2>/dev/null)
                temp=$(cat "${'$'}t/temp" 2>/dev/null)
                case "${'$'}type" in *cpu*|*soc*|*batt*|*skin*|*gpu*|*mtktscpu*) echo "${'$'}type=${'$'}temp" ;; esac
            done | head -n 10
            echo "--- RAM / ZRAM / STORAGE ---"
            free -m 2>/dev/null | head -n 3
            df -h /data /system 2>/dev/null | tail -n 2
            echo "--- BATTERY ---"
            dumpsys battery 2>/dev/null | grep -E 'level|temperature|voltage|status|health|current' | head -n 8
            echo "--- MODULES ---"
            ls -1 /data/adb/modules 2>/dev/null | head -n 30
            echo "--- SERVICE.D ---"
            ls -la /data/adb/service.d 2>/dev/null | head -n 20
            echo "--- SERVICE.LOG (tail 20) ---"
            tail -n 20 /data/adb/x6837_toolbox/service.log 2>/dev/null || echo "(no service.log)"
            """.trimIndent(),
            timeoutMs = 15_000L
        )
        return r.combined.take(11_000).ifBlank { "تعذّر جمع بيانات الجهاز (تأكد من منح صلاحية الروت)." }
    }

    // Multi-backend resilient web search
    private fun performMultiSearch(config: AgentConfig, query: String, maxResults: Int): Pair<Boolean, String> {
        if (query.isBlank()) return false to "عبارة البحث فارغة."

        if (config.searchProvider == SearchProvider.TAVILY && config.searchApiKey.isNotBlank()) {
            val res = searchTavily(query, config.searchApiKey, maxResults)
            if (res.first) return res
        }
        if (config.searchProvider == SearchProvider.BRAVE && config.searchApiKey.isNotBlank()) {
            val res = searchBrave(query, config.searchApiKey, maxResults)
            if (res.first) return res
        }

        // Free resilient chain: DDG HTML -> DDG Lite -> Wikipedia API
        val ddgHtml = searchDuckDuckGoHtml(query, maxResults)
        if (ddgHtml.first) return ddgHtml

        val ddgLite = searchDuckDuckGoLite(query, maxResults)
        if (ddgLite.first) return ddgLite

        val wiki = searchWikipedia(query, maxResults)
        if (wiki.first) return wiki

        return false to "تعذّر جلب نتائج بحث حالياً (يمكنك إضافة مفتاح Tavily أو Brave مجاني في الإعدادات لأفضل دقة)."
    }

    private fun searchTavily(query: String, apiKey: String, max: Int): Pair<Boolean, String> {
        var conn: HttpURLConnection? = null
        return try {
            val body = JSONObject()
                .put("api_key", apiKey.trim())
                .put("query", query)
                .put("max_results", max)
                .put("include_answer", true)
            conn = (URL("https://api.tavily.com/search").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12_000
                readTimeout = 18_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                OutputStreamWriter(outputStream, Charsets.UTF_8).use { it.write(body.toString()) }
            }
            val code = conn.responseCode
            val raw = BufferedReader(InputStreamReader(if (code in 200..299) conn.inputStream else conn.errorStream, Charsets.UTF_8)).use { it.readText() }
            if (code !in 200..299) return false to "Tavily HTTP $code"
            val json = JSONObject(raw)
            val arr = json.optJSONArray("results") ?: JSONArray()
            val out = buildString {
                val ans = json.optString("answer")
                if (ans.isNotBlank()) appendLine("ملخص سريع: $ans\n")
                for (i in 0 until arr.length()) {
                    val r = arr.getJSONObject(i)
                    appendLine("${i + 1}. ${r.optString("title")}")
                    appendLine("   URL: ${r.optString("url")}")
                    appendLine("   ${r.optString("content").take(350)}")
                }
            }
            (arr.length() > 0) to out.take(9_000)
        } catch (e: Exception) {
            false to "Tavily error: ${e.message}"
        } finally {
            conn?.disconnect()
        }
    }

    private fun searchBrave(query: String, apiKey: String, max: Int): Pair<Boolean, String> {
        var conn: HttpURLConnection? = null
        return try {
            val enc = URLEncoder.encode(query, "UTF-8")
            conn = (URL("https://api.search.brave.com/res/v1/web/search?q=$enc&count=$max").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 12_000
                readTimeout = 18_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("X-Subscription-Token", apiKey.trim())
            }
            val code = conn.responseCode
            val raw = BufferedReader(InputStreamReader(if (code in 200..299) conn.inputStream else conn.errorStream, Charsets.UTF_8)).use { it.readText() }
            if (code !in 200..299) return false to "Brave HTTP $code"
            val results = JSONObject(raw).optJSONObject("web")?.optJSONArray("results") ?: JSONArray()
            val out = buildString {
                for (i in 0 until results.length()) {
                    val r = results.getJSONObject(i)
                    appendLine("${i + 1}. ${r.optString("title")}")
                    appendLine("   URL: ${r.optString("url")}")
                    appendLine("   ${stripHtml(r.optString("description")).take(350)}")
                }
            }
            (results.length() > 0) to out.take(9_000)
        } catch (e: Exception) {
            false to "Brave error: ${e.message}"
        } finally {
            conn?.disconnect()
        }
    }

    private fun searchDuckDuckGoHtml(query: String, maxResults: Int): Pair<Boolean, String> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val conn = (URL("https://html.duckduckgo.com/html/?q=$encoded").openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 14_000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
            setRequestProperty("Accept-Language", "ar,en;q=0.8")
        }
        return try {
            val html = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
            val resultRegex = Regex("""class="result__a"[^>]*href="([^"]+)"[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
            val snippetRegex = Regex("""class="result__snippet"[^>]*>(.*?)</(?:a|div)>""", RegexOption.DOT_MATCHES_ALL)
            val titles = resultRegex.findAll(html).toList()
            val snippets = snippetRegex.findAll(html).toList()
            if (titles.isEmpty()) return false to ""
            val out = buildString {
                appendLine("نتائج البحث عن: $query")
                titles.take(maxResults).forEachIndexed { idx, m ->
                    val rawHref = m.groupValues[1]
                    val cleanUrl = if (rawHref.contains("uddg=")) {
                        URLDecoder.decode(rawHref.substringAfter("uddg=").substringBefore("&"), "UTF-8")
                    } else rawHref
                    appendLine("${idx + 1}. ${stripHtml(m.groupValues[2])}")
                    appendLine("   URL: $cleanUrl")
                    snippets.getOrNull(idx)?.groupValues?.get(1)?.let(::stripHtml)?.takeIf { it.isNotBlank() }?.let {
                        appendLine("   $it")
                    }
                }
            }
            true to out.take(8_000)
        } catch (_: Exception) {
            false to ""
        } finally {
            conn.disconnect()
        }
    }

    private fun searchDuckDuckGoLite(query: String, maxResults: Int): Pair<Boolean, String> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val conn = (URL("https://lite.duckduckgo.com/lite/?q=$encoded").openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 14_000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14)")
        }
        return try {
            val html = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
            val linkRegex = Regex("""<a[^>]+class='result-link'[^>]+href="([^"]+)"[^>]*>(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
            val matches = linkRegex.findAll(html).toList()
            if (matches.isEmpty()) return false to ""
            val out = buildString {
                appendLine("نتائج البحث عن: $query")
                matches.take(maxResults).forEachIndexed { idx, m ->
                    appendLine("${idx + 1}. ${stripHtml(m.groupValues[2])}")
                    appendLine("   URL: ${m.groupValues[1]}")
                }
            }
            true to out.take(7_000)
        } catch (_: Exception) {
            false to ""
        } finally {
            conn.disconnect()
        }
    }

    private fun searchWikipedia(query: String, maxResults: Int): Pair<Boolean, String> {
        val hasArabic = query.any { it in '\u0600'..'\u06FF' }
        val lang = if (hasArabic) "ar" else "en"
        val enc = URLEncoder.encode(query, "UTF-8")
        val conn = (URL("https://$lang.wikipedia.org/w/api.php?action=query&list=search&srsearch=$enc&format=json&srlimit=$maxResults").openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 12_000
            setRequestProperty("User-Agent", "X6837-AI-Agent/2.0 (Android)")
        }
        return try {
            val raw = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
            val arr = JSONObject(raw).optJSONObject("query")?.optJSONArray("search") ?: JSONArray()
            if (arr.length() == 0) return false to ""
            val out = buildString {
                appendLine("نتائج Wikipedia ($lang) عن: $query")
                for (i in 0 until arr.length()) {
                    val item = arr.getJSONObject(i)
                    val title = item.optString("title")
                    appendLine("${i + 1}. $title")
                    appendLine("   URL: https://$lang.wikipedia.org/wiki/${URLEncoder.encode(title.replace(' ', '_'), "UTF-8")}")
                    appendLine("   ${stripHtml(item.optString("snippet"))}")
                }
            }
            true to out
        } catch (_: Exception) {
            false to ""
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchReadablePage(urlStr: String, maxChars: Int): Pair<Boolean, String> {
        if (!urlStr.startsWith("http://") && !urlStr.startsWith("https://")) {
            return false to "الرابط يجب أن يبدأ بـ http:// أو https://"
        }
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 14_000
            readTimeout = 20_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
            setRequestProperty("Accept-Language", "ar,en;q=0.9")
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..399) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val html = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            val title = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
                .find(html)?.groupValues?.get(1)?.let(::stripHtml).orEmpty()
            val cleaned = html
                .replace(Regex("<(script|style|noscript|svg|nav|footer|header|aside)[^>]*>.*?</\\1>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), "\n")
                .replace(Regex("<h[1-3][^>]*>", RegexOption.IGNORE_CASE), "\n## ")
                .replace(Regex("</h[1-3]>", RegexOption.IGNORE_CASE), "\n")
                .replace(Regex("<pre[^>]*>", RegexOption.IGNORE_CASE), "\n```\n")
                .replace(Regex("</pre>", RegexOption.IGNORE_CASE), "\n```\n")
                .replace(Regex("<(br|p|div|li|tr)[^>]*>", RegexOption.IGNORE_CASE), "\n")
                .replace(Regex("<[^>]+>"), " ")
                .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ")
                .lines()
                .map { it.replace(Regex("[ \t]+"), " ").trim() }
                .filter { it.isNotBlank() }
                .joinToString("\n")
            val result = buildString {
                if (title.isNotBlank()) appendLine("# $title")
                appendLine("Source: $urlStr (HTTP $code)\n")
                append(cleaned.take(maxChars))
            }
            (code in 200..399) to result
        } catch (e: Exception) {
            false to "تعذّر قراءة الصفحة: ${e.message}"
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
            readTimeout = 25_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "X6837-AI-Agent/2.0 (Android)")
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
            } else raw
            (code in 200..399) to "HTTP $code\n${cleaned.take(11_000)}"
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
            .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
            .replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
