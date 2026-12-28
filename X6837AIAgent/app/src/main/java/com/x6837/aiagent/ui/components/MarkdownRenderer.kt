package com.x6837.aiagent.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.x6837.aiagent.ui.theme.*

private sealed class MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock()
    data class CodeBlock(val lang: String, val code: String) : MdBlock()
    data class Bullet(val text: String, val orderedPrefix: String? = null) : MdBlock()
    data class Quote(val text: String) : MdBlock()
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MdBlock()
    data object Divider : MdBlock()
    data class Paragraph(val text: String) : MdBlock()
}

@Composable
fun MarkdownText(
    markdown: String,
    modifier: Modifier = Modifier,
    onCopyCode: (String) -> Unit = {}
) {
    val blocks = remember(markdown) { parseMarkdown(markdown) }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> {
                    val size = when (block.level) {
                        1 -> 17.sp
                        2 -> 15.5.sp
                        else -> 14.sp
                    }
                    val color = if (block.level <= 2) CyanBright else TextPrimary
                    Text(
                        text = parseInline(block.text),
                        fontSize = size,
                        fontWeight = FontWeight.Bold,
                        color = color,
                        lineHeight = (size.value + 6).sp,
                        modifier = Modifier.padding(top = if (block.level == 1) 4.dp else 2.dp)
                    )
                }

                is MdBlock.CodeBlock -> CodeBlockView(
                    language = block.lang,
                    code = block.code,
                    onCopy = { onCopyCode(block.code) }
                )

                is MdBlock.Bullet -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = block.orderedPrefix ?: "•",
                            color = CyanPrimary,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 1.dp)
                        )
                        Text(
                            text = parseInline(block.text),
                            color = TextPrimary,
                            fontSize = 13.5.sp,
                            lineHeight = 21.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is MdBlock.Quote -> {
                    Surface(
                        color = CyanSoft.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, CyanPrimary.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
                            Text(
                                text = parseInline(block.text),
                                color = TextSecondary,
                                fontSize = 12.5.sp,
                                lineHeight = 19.sp
                            )
                        }
                    }
                }

                is MdBlock.Table -> TableBlockView(block.headers, block.rows)

                is MdBlock.Divider -> HorizontalDivider(
                    color = BorderSubtle,
                    modifier = Modifier.padding(vertical = 4.dp)
                )

                is MdBlock.Paragraph -> {
                    Text(
                        text = parseInline(block.text),
                        color = TextPrimary,
                        fontSize = 13.5.sp,
                        lineHeight = 21.5.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun CodeBlockView(language: String, code: String, onCopy: () -> Unit) {
    Surface(
        color = BgCodeBlock,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BgElevated.copy(alpha = 0.7f))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = language.ifBlank { "code" }.uppercase(),
                    color = CyanPrimary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                Row(
                    modifier = Modifier.clickable(onClick = onCopy),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Rounded.ContentCopy, "نسخ", tint = TextSecondary, modifier = Modifier.size(13.dp))
                    Text("نسخ", fontSize = 10.5.sp, color = TextSecondary)
                }
            }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    text = highlightCode(code),
                    fontSize = 11.5.sp,
                    lineHeight = 17.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(10.dp)
                )
            }
        }
    }
}

@Composable
private fun TableBlockView(headers: List<String>, rows: List<List<String>>) {
    Surface(
        color = BgCodeBlock,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.horizontalScroll(rememberScrollState()).padding(6.dp)) {
            Row(modifier = Modifier.background(CyanSoft.copy(alpha = 0.6f))) {
                headers.forEach { h ->
                    Text(
                        text = parseInline(h),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = CyanBright,
                        modifier = Modifier.widthIn(min = 84.dp, max = 180.dp).padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }
            }
            rows.forEachIndexed { idx, row ->
                HorizontalDivider(color = BorderSubtle.copy(alpha = 0.6f))
                Row(modifier = Modifier.background(if (idx % 2 == 0) Color.Transparent else BgSurface.copy(alpha = 0.5f))) {
                    headers.indices.forEach { cIdx ->
                        Text(
                            text = parseInline(row.getOrNull(cIdx).orEmpty()),
                            fontSize = 11.5.sp,
                            color = TextPrimary,
                            modifier = Modifier.widthIn(min = 84.dp, max = 180.dp).padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DiffBlockView(diff: String, modifier: Modifier = Modifier) {
    val lines = remember(diff) { diff.lines() }
    Surface(
        color = BgCodeBlock,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = modifier.fillMaxWidth()
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Column(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 6.dp)
            ) {
                lines.forEach { line ->
                    val bg = when {
                        line.startsWith("+ ") || (line.startsWith("+") && !line.startsWith("+++")) -> DiffAddBg
                        line.startsWith("- ") || (line.startsWith("-") && !line.startsWith("---")) -> DiffDelBg
                        line.startsWith("@@") -> VioletSoft
                        else -> Color.Transparent
                    }
                    val fg = when {
                        line.startsWith("+ ") || (line.startsWith("+") && !line.startsWith("+++")) -> DiffAddText
                        line.startsWith("- ") || (line.startsWith("-") && !line.startsWith("---")) -> DiffDelText
                        line.startsWith("@@") -> VioletPrimary
                        line.startsWith("---") || line.startsWith("+++") -> TextMuted
                        else -> TextSecondary
                    }
                    Text(
                        text = line.ifEmpty { " " },
                        color = fg,
                        fontSize = 10.5.sp,
                        lineHeight = 15.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(bg)
                            .padding(horizontal = 8.dp, vertical = 1.dp)
                    )
                }
            }
        }
    }
}

private fun parseMarkdown(raw: String): List<MdBlock> {
    val lines = raw.replace("\r\n", "\n").lines()
    val blocks = mutableListOf<MdBlock>()
    val paraBuf = mutableListOf<String>()
    var i = 0

    fun flushPara() {
        if (paraBuf.isNotEmpty()) {
            blocks += MdBlock.Paragraph(paraBuf.joinToString("\n"))
            paraBuf.clear()
        }
    }

    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()

        if (trimmed.startsWith("```")) {
            flushPara()
            val lang = trimmed.removePrefix("```").trim()
            val codeBuf = mutableListOf<String>()
            i++
            while (i < lines.size && !lines[i].trim().startsWith("```")) {
                codeBuf += lines[i]
                i++
            }
            blocks += MdBlock.CodeBlock(lang, codeBuf.joinToString("\n"))
            i++
            continue
        }

        if (trimmed.isEmpty()) {
            flushPara()
            i++
            continue
        }

        if (Regex("^[-*_]{3,}$").matches(trimmed)) {
            flushPara()
            blocks += MdBlock.Divider
            i++
            continue
        }

        val hMatch = Regex("^(#{1,4})\\s+(.*)$").find(trimmed)
        if (hMatch != null) {
            flushPara()
            blocks += MdBlock.Heading(hMatch.groupValues[1].length, hMatch.groupValues[2])
            i++
            continue
        }

        // Table detection
        if (trimmed.startsWith("|") && i + 1 < lines.size && lines[i + 1].trim().matches(Regex("""^\|?[\s:\-|]+\|?$"""))) {
            flushPara()
            val headers = splitTableRow(trimmed)
            i += 2
            val rows = mutableListOf<List<String>>()
            while (i < lines.size && lines[i].trim().startsWith("|")) {
                rows += splitTableRow(lines[i].trim())
                i++
            }
            blocks += MdBlock.Table(headers, rows)
            continue
        }

        if (trimmed.startsWith("> ")) {
            flushPara()
            blocks += MdBlock.Quote(trimmed.removePrefix("> ").trim())
            i++
            continue
        }

        val bulletMatch = Regex("^[-*+]\\s+(.*)$").find(trimmed)
        if (bulletMatch != null) {
            flushPara()
            blocks += MdBlock.Bullet(bulletMatch.groupValues[1])
            i++
            continue
        }

        val ordMatch = Regex("^(\\d+[.)])\\s+(.*)$").find(trimmed)
        if (ordMatch != null) {
            flushPara()
            blocks += MdBlock.Bullet(ordMatch.groupValues[2], orderedPrefix = ordMatch.groupValues[1])
            i++
            continue
        }

        paraBuf += line
        i++
    }
    flushPara()
    return blocks
}

private fun splitTableRow(line: String): List<String> =
    line.trim().removePrefix("|").removeSuffix("|").split("|").map { it.trim() }

private fun parseInline(text: String): AnnotatedString {
    val pattern = Regex("(`[^`]+`|\\*\\*[^*]+\\*\\*|__[^_]+__|~~[^~]+~~|\\*[^*\\n]+\\*)")
    return buildAnnotatedString {
        var idx = 0
        for (m in pattern.findAll(text)) {
            if (m.range.first > idx) append(text.substring(idx, m.range.first))
            val tok = m.value
            when {
                tok.startsWith("`") -> withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        color = EmeraldBright,
                        background = BgCodeBlock
                    )
                ) { append(" ${tok.removeSurrounding("`")} ") }

                tok.startsWith("**") || tok.startsWith("__") -> withStyle(
                    SpanStyle(fontWeight = FontWeight.Bold, color = TextPrimary)
                ) { append(tok.substring(2, tok.length - 2)) }

                tok.startsWith("~~") -> withStyle(
                    SpanStyle(textDecoration = TextDecoration.LineThrough, color = TextMuted)
                ) { append(tok.substring(2, tok.length - 2)) }

                tok.startsWith("*") -> withStyle(
                    SpanStyle(fontStyle = FontStyle.Italic, color = TextPrimary)
                ) { append(tok.substring(1, tok.length - 1)) }
            }
            idx = m.range.last + 1
        }
        if (idx < text.length) append(text.substring(idx))
    }
}

private fun highlightCode(code: String): AnnotatedString {
    val keywords = setOf(
        "if", "then", "else", "elif", "fi", "for", "while", "do", "done", "case", "esac",
        "return", "exit", "echo", "export", "local", "fun", "val", "var", "class", "object",
        "suspend", "import", "package", "true", "false", "null", "try", "catch", "def", "function"
    )
    return buildAnnotatedString {
        code.lines().forEachIndexed { lineIdx, line ->
            if (lineIdx > 0) append('\n')
            val t = line.trimStart()
            if (t.startsWith("#") || t.startsWith("//")) {
                withStyle(SpanStyle(color = TextMuted, fontStyle = FontStyle.Italic)) { append(line) }
                return@forEachIndexed
            }
            val tokRegex = Regex("""("[^"]*"|'[^']*'|\b[a-zA-Z_][a-zA-Z0-9_]*\b|\b\d+\b|\$[a-zA-Z0-9_{}]+)""")
            var pos = 0
            for (m in tokRegex.findAll(line)) {
                if (m.range.first > pos) append(line.substring(pos, m.range.first))
                val v = m.value
                val color = when {
                    v.startsWith("\"") || v.startsWith("'") -> EmeraldBright
                    v.startsWith("$") -> AmberWarn
                    v in keywords -> VioletPrimary
                    v.all { it.isDigit() } -> CyanBright
                    else -> TextPrimary
                }
                withStyle(SpanStyle(color = color)) { append(v) }
                pos = m.range.last + 1
            }
            if (pos < line.length) append(line.substring(pos))
        }
    }
}
