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
        Regex("""rm\s+(-[a-zA-Z]*[rf][a-zA-Z]*\s+)+(/(\s|$|\*)|/data(\s|$|/\*)|/system(\s|$|/\*)|/vendor(\s|$|/\*)|/data/adb(\s|$|/\*)|/sdcard(\s|$|/\*))"""),
        Regex("""\bdd\b.*\bof=/dev/block"""),
        Regex("""\b(mkfs|mke2fs|make_ext4fs|newfs|format)\b"""),
        Regex("""\bfastboot\b|\bflash_image\b|\bflashall\b"""),
        Regex("""\b(wipe|factory_reset|recovery\s+--wipe)\b"""),
        Regex("""chmod\s+-R\s+777\s+/(\s|$)"""),
        Regex("""\b(killall|pkill)\b.*\b(init|zygote|system_server)\b"""),
        Regex("""\b(reboot|svc\s+power|poweroff)\b"""),
        Regex(""">\s*/dev/block/"""),
        Regex("""\bpm\s+uninstall\b.*--user\s+0\b.*(systemui|settings|launcher|magisk|kernelsu)"""),
        Regex("""\brm\s+.*(/data/system|/data/misc/keystore|/efs|/nvram|/nvdata)""")
    )

    private val readOnlyCommands = setOf(
        "id", "whoami", "pwd", "date", "uname", "uptime", "hostname",
        "getprop", "getenforce", "df", "free", "du", "ls", "stat",
        "cat", "head", "tail", "wc", "grep", "egrep", "fgrep", "rg", "cut",
        "sort", "uniq", "tr", "ps", "top", "which", "command", "file",
        "readlink", "basename", "dirname", "env", "printenv", "echo", "print",
        "dmesg", "dumpsys", "md5sum", "sha256sum", "ip", "ifconfig", "ss", "netstat",
        "ping", "nslookup", "getconf", "lscpu", "lsblk", "blkid", "mount", "printf", "test", "["
    )

    private val writeTokens = listOf(
        ">", ">>", "rm ", "mv ", "cp ", "mkdir ", "rmdir ", "touch ", "chmod ", "chown ",
        "chcon ", "ln ", "dd ", "tee ", "sed -i", "awk -i", "resetprop ", "setprop ",
        "settings put", "settings delete", "pm disable", "pm enable", "pm uninstall",
        "pm install", "pm clear", "am start", "am force-stop", "kill ", "killall ", "pkill ",
        "stop ", "start ", "umount ", "fstrim", "sysctl -w", "logcat -G", "logcat -c",
        "svc ", "reboot", "su ", "sh ", "bash ", "python", "node ", "eval ", "exec ",
        "iptables ", "ip6tables ", "curl -x", "curl --data", "wget -o", "magisk --"
    )

    fun assessShell(command: String): CommandAssessment {
        val cmd = command.trim()
        val lower = cmd.lowercase()

        if (criticalPatterns.any { it.containsMatchIn(lower) }) {
            return CommandAssessment(
                RiskLevel.CRITICAL,
                "قد يمسح بيانات حساسة أو يكتب على أقسام النظام أو يعيد تشغيل الجهاز أو يؤثر على عمليات أساسية."
            )
        }

        // Allow safe syntax check `sh -n ...`
        if (Regex("""^sh\s+-n\s+[^;&|]+$""").matches(lower)) {
            return CommandAssessment(RiskLevel.SAFE_READ, "فحص صياغة (Syntax) فقط بدون تنفيذ.")
        }

        if (lower.contains("$(") || lower.contains("`")) {
            if (writeTokens.any { lower.contains(it) }) {
                return CommandAssessment(RiskLevel.MODIFY, "يحتوي على استبدال أمر قد يعدّل النظام.")
            }
        }

        val sanitizedFull = lower.replace("2>/dev/null", "").replace("2>&1", "").replace("1>&2", "")
        if (writeTokens.any { sanitizedFull.contains(it) }) {
            // `mount` without args or `-o` check
            val isMountWrite = sanitizedFull.contains("mount ") && (sanitizedFull.contains("-o ") || sanitizedFull.contains("remount"))
            val hasRealWrite = writeTokens.any { token ->
                if (token == "mount ") isMountWrite else sanitizedFull.contains(token)
            }
            if (hasRealWrite) {
                return CommandAssessment(RiskLevel.MODIFY, "أمر يعدّل إعدادات أو ملفات أو حالة النظام.")
            }
        }

        val segments = cmd.split(Regex("""\s*(\|\||&&|;|\|)\s*""")).filter { it.isNotBlank() }
        if (segments.isEmpty()) {
            return CommandAssessment(RiskLevel.SAFE_READ, "أمر فارغ.")
        }

        val allReadOnly = segments.all { seg ->
            val clean = seg.trim()
                .replace(Regex("""\s+2>/dev/null"""), "")
                .replace(Regex("""\s+2>&1"""), "")
            val tokens = clean.split(Regex("""\s+"""))
            val bin = tokens.firstOrNull()?.substringAfterLast('/')?.lowercase().orEmpty()
            val arg1 = tokens.getOrNull(1)?.lowercase().orEmpty()
            when (bin) {
                in readOnlyCommands -> {
                    when (bin) {
                        "echo", "print", "printf" -> !clean.contains(">")
                        "ip" -> arg1 in setOf("addr", "a", "route", "r", "link", "neigh", "rule", "")
                        "mount" -> tokens.size == 1 || ("remount" !in tokens && "-o" !in tokens)
                        else -> true
                    }
                }
                "logcat" -> "-d" in tokens || "-g" in tokens || "-t" in tokens
                "settings" -> arg1 == "get" || arg1 == "list"
                "pm" -> arg1 in setOf("list", "path", "dump", "resolve-activity")
                "dumpsys" -> true
                "find" -> "-delete" !in tokens && "-exec" !in tokens && "-execdir" !in tokens
                "awk" -> "-i" !in tokens && "system(" !in clean.lowercase()
                "sed" -> "-i" !in tokens
                "sh" -> arg1 == "-n"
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
            p.startsWith("/dev/block") || p.startsWith("/system/") || p.startsWith("/vendor/") ||
                p.startsWith("/data/system/") || p.startsWith("/efs/") || p.startsWith("/nvram") ||
                p == "/data/adb/magisk" ->
                CommandAssessment(RiskLevel.CRITICAL, "الكتابة مباشرةً في مسار نظام/قسم حرج قد تسبب تعطّل الجهاز (Bootloop).")
            p.startsWith("/data/adb/service.d") || p.startsWith("/data/adb/post-fs-data.d") ->
                CommandAssessment(RiskLevel.MODIFY, "تعديل سكربت إقلاع — سيُنسخ احتياطياً وتُفحص صياغته تلقائياً.")
            else ->
                CommandAssessment(RiskLevel.MODIFY, "كتابة أو تعديل ملف: $path")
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

    fun assessAppAction(action: String, pkg: String): CommandAssessment {
        return when (action.lowercase()) {
            "list", "info", "path", "permissions" -> CommandAssessment(RiskLevel.SAFE_READ, "قراءة معلومات التطبيقات فقط.")
            "uninstall" -> CommandAssessment(RiskLevel.CRITICAL, "إزالة تثبيت التطبيق $pkg.")
            "clear_data" -> CommandAssessment(RiskLevel.CRITICAL, "مسح جميع بيانات التطبيق $pkg نهائياً.")
            else -> CommandAssessment(RiskLevel.MODIFY, "تنفيذ إجراء ($action) على التطبيق $pkg.")
        }
    }
}
