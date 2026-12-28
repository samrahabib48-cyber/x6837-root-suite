package com.x6837.aiagent.core

object DiffGenerator {
    fun unifiedDiff(oldText: String, newText: String, filePath: String = "", maxLines: Int = 80): String {
        val oldLines = oldText.lines()
        val newLines = newText.lines()
        if (oldText == newText) return "(لا توجد تغييرات)"

        val out = StringBuilder()
        if (filePath.isNotBlank()) {
            out.appendLine("--- a/$filePath")
            out.appendLine("+++ b/$filePath")
        }

        // Fast prefix/suffix trim for clean surgical diff display
        var start = 0
        while (start < oldLines.size && start < newLines.size && oldLines[start] == newLines[start]) {
            start++
        }
        var oldEnd = oldLines.lastIndex
        var newEnd = newLines.lastIndex
        while (oldEnd >= start && newEnd >= start && oldLines[oldEnd] == newLines[newEnd]) {
            oldEnd--
            newEnd--
        }

        val ctxStart = (start - 2).coerceAtLeast(0)
        val ctxOldEnd = (oldEnd + 2).coerceAtMost(oldLines.lastIndex)
        val ctxNewEnd = (newEnd + 2).coerceAtMost(newLines.lastIndex)
        out.appendLine("@@ -${ctxStart + 1},${(ctxOldEnd - ctxStart + 1).coerceAtLeast(0)} +${ctxStart + 1},${(ctxNewEnd - ctxStart + 1).coerceAtLeast(0)} @@")

        var count = 0
        for (i in ctxStart until start) {
            if (count++ >= maxLines) break
            out.appendLine("  ${oldLines[i]}")
        }
        for (i in start..oldEnd) {
            if (count++ >= maxLines) break
            out.appendLine("- ${oldLines[i]}")
        }
        for (i in start..newEnd) {
            if (count++ >= maxLines) break
            out.appendLine("+ ${newLines[i]}")
        }
        for (i in (oldEnd + 1)..ctxOldEnd) {
            if (count++ >= maxLines) break
            if (i in oldLines.indices) out.appendLine("  ${oldLines[i]}")
        }
        if (count >= maxLines) out.appendLine("... (تم اختصار باقي الفروقات)")
        return out.toString().trimEnd()
    }
}
