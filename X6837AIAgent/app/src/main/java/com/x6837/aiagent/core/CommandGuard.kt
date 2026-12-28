package com.x6837.aiagent.core

enum class RiskLevel(val labelAr: String) {
    SAFE_READ("قراءة آمنة"),
    MODIFY("أمر تعديل"),
    CRITICAL("أمر حرج / خطر")
}

data class CommandAssessment(
    val level: RiskLevel,
    val reasonAr: String
)

object CommandGuard {

    private val criticalPatterns = listOf(
        Regex("""rm\s+(-[a-zA-Z]*[rf][a-zA-Z]*\s+)+(/(\s|$|\*)|/data(\s|$|/\*)|/system(\s|$|/\*)|/vendor(\s|$|/\*)|/data/adb(\s|$|/\*))"""),
        Regex("""\bdd\b.*\bof=/dev/block"""),
        Regex("""\b(mkfs|mke2fs|make_ext4fs|newfs|format)\b"""),
        Regex("""\bfastboot\b|\bflash_image\b|\bflashall\b"""),
        Regex("""\b(wipe|factory_reset|recovery\s+--wipe)\b"""),
        Regex("""chmod\s+-R\s+777\s+/(\s|$)"""),
        Regex("""\b(killall|pkill)\b.*\binit\b"""),
        Regex("""\b(reboot|svc\s+power)\b"""),
        Regex(""">\s*/dev/block/""")
    )

    private val readOnlyCommands = setOf(
        "id", "whoami", "pwd", "date", "uname", "uptime", "hostname",
        "getprop", "getenforce", "df", "free", "du", "ls", "stat",
        "cat", "head", "tail", "wc", "grep", "egrep", "fgrep", "cut",
        "sort", "uniq", "tr", "ps", "top", "which", "command", "file",
        "readlink", "basename", "dirname", "env", "printenv", "echo", "print",
        "dmesg", "dumpsys", "md5sum", "sha256sum", "ip", "ifconfig", "ss", "netstat", "ping"
    )

    private val writeTokens = listOf(
        ">", ">>", "rm ", "mv ", "cp ", "mkdir ", "rmdir ", "touch ", "chmod ", "chown ",
        "chcon ", "ln ", "dd ", "tee ", "sed -i", "awk -i", "resetprop ", "setprop ",
        "settings put", "settings delete", "pm disable", "pm enable", "pm uninstall",
        "pm install", "pm clear", "am start", "am force-stop", "kill ", "killall ", "pkill ",
        "stop ", "start ", "mount ", "umount ", "fstrim", "sysctl -w", "logcat -G", "logcat -c",
        "svc ", "reboot", "su ", "sh ", "bash ", "python", "node ", "eval ", "exec "
    )

    fun assessShell(command: String): CommandAssessment {
        val cmd = command.trim()
        val lower = cmd.lowercase()

        if (criticalPatterns.any { it.containsMatchIn(lower) }) {
            return CommandAssessment(
                RiskLevel.CRITICAL,
                "قد يمسح بيانات حساسة أو يكتب على أقسام النظام أو يعيد تشغيل الجهاز."
            )
        }

        if (lower.contains("$( ") || lower.contains("$(") || lower.contains("`")) {
            val inner = lower
            if (writeTokens.any { inner.contains(it) }) {
                return CommandAssessment(RiskLevel.MODIFY, "يحتوي على استبدال أمر يعدّل النظام.")
            }
        }

        // Split pipelines/chains and verify every segment is read-only
        val segments = cmd.split(Regex("""\s*(\|\||&&|;|\|)\s*""")).filter { it.isNotBlank() }
        if (segments.isEmpty()) {
            return CommandAssessment(RiskLevel.SAFE_READ, "أمر فارغ.")
        }

        if (writeTokens.any { lower.contains(it) }) {
            // Allow read-only `logcat -d`, `pm list`, `settings get`, `find` without -delete/-exec, stderr redirect 2>/dev/null
            val sanitized = lower.replace("2>/dev/null", "").replace("2>&1", "")
            val hasRealWrite = writeTokens.any { sanitized.contains(it) }
            if (hasRealWrite) {
                return CommandAssessment(RiskLevel.MODIFY, "أمر يعدّل إعدادات أو ملفات أو حالة النظام.")
            }
        }

        val allReadOnly = segments.all { seg ->
            val clean = seg.trim().replace(Regex("""\s+2>/dev/null"""), "").replace(Regex("""\s+2>&1"""), "")
            val tokens = clean.split(Regex("""\s+"""))
            val bin = tokens.firstOrNull()?.substringAfterLast('/')?.lowercase().orEmpty()
            val arg1 = tokens.getOrNull(1)?.lowercase().orEmpty()
            when (bin) {
                in readOnlyCommands -> {
                    if (bin == "echo" || bin == "print") !clean.contains(">")
                    else if (bin == "ip") arg1 in setOf("addr", "a", "route", "r", "link", "neigh", "")
                    else true
                }
                "logcat" -> "-d" in tokens || "-g" in tokens
                "settings" -> arg1 == "get" || arg1 == "list"
                "pm" -> arg1 == "list" || arg1 == "path" || arg1 == "dump"
                "find" -> "-delete" !in tokens && "-exec" !in tokens && "-execdir" !in tokens
                "awk" -> "-i" !in tokens && "system(" !in clean.lowercase()
                "sed" -> "-i" !in tokens
                else -> false
            }
        }

        return if (allReadOnly) {
            CommandAssessment(RiskLevel.SAFE_READ, "أمر قراءة وفحص فقط.")
        } else {
            CommandAssessment(RiskLevel.MODIFY, "أمر قد يغيّر حالة الجهاز أو يشغّل برنامجاً خارجياً.")
        }
    }

    fun assessFileWrite(path: String): CommandAssessment {
        val p = path.trim().lowercase()
        return when {
            p.startsWith("/dev/block") || p.startsWith("/system/") || p.startsWith("/vendor/") || p == "/data/adb/magisk" ->
                CommandAssessment(RiskLevel.CRITICAL, "الكتابة مباشرةً في مسار نظام/قسم حرج قد تسبب تعطّل الجهاز.")
            else ->
                CommandAssessment(RiskLevel.MODIFY, "كتابة أو تعديل ملف على الجهاز: $path")
        }
    }

    fun assessHttp(method: String, url: String): CommandAssessment {
        val m = method.uppercase()
        return if (m == "GET" || m == "HEAD") {
            CommandAssessment(RiskLevel.SAFE_READ, "طلب قراءة من الإنترنت ($m).")
        } else {
            CommandAssessment(RiskLevel.MODIFY, "طلب إرسال/تعديل خارجي ($m) إلى: $url")
        }
    }
}
