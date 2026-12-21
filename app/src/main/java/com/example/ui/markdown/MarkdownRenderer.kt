package com.example.ui.markdown

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CodeDarkMuted
import com.example.ui.theme.LocalLoomColors
import com.example.ui.theme.MonoFontFamily
import kotlinx.coroutines.delay

sealed class MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock()
    data class Paragraph(val text: String) : MarkdownBlock()
    data class CodeBlock(val language: String, val code: String) : MarkdownBlock()
    data class MathBlock(val latex: String) : MarkdownBlock()
    data class BlockQuote(val text: String) : MarkdownBlock()
    data class BulletItem(val marker: String, val text: String) : MarkdownBlock()
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MarkdownBlock()
    data object Divider : MarkdownBlock()
}

object MarkdownParser {
    private val headingRegex = Regex("""^(#{1,4})\s+(.*)$""")
    private val bulletRegex = Regex("""^(\s*[-*•]|\s*\d+\.)\s+(.*)$""")
    private val dividerRegex = Regex("""^([-*_])\1{2,}\s*$""")

    fun parse(markdown: String): List<MarkdownBlock> {
        val lines = markdown.replace("\r\n", "\n").split("\n")
        val blocks = mutableListOf<MarkdownBlock>()
        var i = 0

        while (i < lines.size) {
            val rawLine = lines[i]
            val trimmed = rawLine.trim()

            // Blank line
            if (trimmed.isEmpty()) {
                i++
                continue
            }

            // Fenced code block (handles unclosed blocks cleanly while streaming)
            if (trimmed.startsWith("```")) {
                val lang = trimmed.removePrefix("```").trim()
                val codeLines = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    codeLines.add(lines[i])
                    i++
                }
                if (i < lines.size) i++ // consume closing fence
                blocks.add(MarkdownBlock.CodeBlock(lang, codeLines.joinToString("\n")))
                continue
            }

            // Display math block $$ ... $$ or \[ ... \]
            if (trimmed.startsWith("$$") || trimmed.startsWith("\\[")) {
                val isBracket = trimmed.startsWith("\\[")
                val openToken = if (isBracket) "\\[" else "$$"
                val closeToken = if (isBracket) "\\]" else "$$"
                val singleLineInner = trimmed.removePrefix(openToken)
                if (singleLineInner.contains(closeToken)) {
                    val expr = singleLineInner.substringBefore(closeToken).trim()
                    if (expr.isNotEmpty()) blocks.add(MarkdownBlock.MathBlock(expr))
                    i++
                    continue
                } else {
                    val mathLines = mutableListOf<String>()
                    if (singleLineInner.isNotBlank()) mathLines.add(singleLineInner)
                    i++
                    while (i < lines.size && !lines[i].trim().contains(closeToken)) {
                        mathLines.add(lines[i])
                        i++
                    }
                    if (i < lines.size) {
                        val last = lines[i].substringBefore(closeToken)
                        if (last.isNotBlank()) mathLines.add(last)
                        i++
                    }
                    blocks.add(MarkdownBlock.MathBlock(mathLines.joinToString("\n").trim()))
                    continue
                }
            }

            // Horizontal rule
            if (dividerRegex.matches(trimmed)) {
                blocks.add(MarkdownBlock.Divider)
                i++
                continue
            }

            // Heading
            val headingMatch = headingRegex.matchEntire(trimmed)
            if (headingMatch != null) {
                blocks.add(
                    MarkdownBlock.Heading(
                        level = headingMatch.groupValues[1].length,
                        text = headingMatch.groupValues[2].trim()
                    )
                )
                i++
                continue
            }

            // Table
            if (trimmed.contains("|") && i + 1 < lines.size && isTableSeparator(lines[i + 1].trim())) {
                val headers = splitTableRow(trimmed)
                i += 2
                val rows = mutableListOf<List<String>>()
                while (i < lines.size && lines[i].trim().contains("|") && lines[i].trim().isNotEmpty()) {
                    rows.add(splitTableRow(lines[i].trim()))
                    i++
                }
                blocks.add(MarkdownBlock.Table(headers, rows))
                continue
            }

            // Blockquote
            if (trimmed.startsWith(">")) {
                val quoteLines = mutableListOf<String>()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    quoteLines.add(lines[i].trim().removePrefix(">").trim())
                    i++
                }
                blocks.add(MarkdownBlock.BlockQuote(quoteLines.joinToString("\n")))
                continue
            }

            // Bullet / numbered list
            val bulletMatch = bulletRegex.matchEntire(rawLine)
            if (bulletMatch != null) {
                val rawMarker = bulletMatch.groupValues[1].trim()
                val marker = if (rawMarker.endsWith(".")) rawMarker else "•"
                blocks.add(MarkdownBlock.BulletItem(marker, bulletMatch.groupValues[2].trim()))
                i++
                continue
            }

            // Paragraph
            val paraLines = mutableListOf<String>()
            while (i < lines.size) {
                val next = lines[i]
                val nt = next.trim()
                if (nt.isEmpty() ||
                    nt.startsWith("```") ||
                    nt.startsWith("$$") ||
                    nt.startsWith("\\[") ||
                    nt.startsWith(">") ||
                    headingRegex.matches(nt) ||
                    dividerRegex.matches(nt) ||
                    bulletRegex.matches(next) ||
                    (nt.contains("|") && i + 1 < lines.size && isTableSeparator(lines[i + 1].trim()))
                ) {
                    break
                }
                paraLines.add(next)
                i++
            }
            blocks.add(MarkdownBlock.Paragraph(paraLines.joinToString("\n")))
        }

        return blocks
    }

    private fun isTableSeparator(line: String): Boolean {
        val clean = line.removePrefix("|").removeSuffix("|")
        val cells = clean.split("|")
        return cells.isNotEmpty() && cells.all { cell ->
            val t = cell.trim()
            t.isNotEmpty() && t.all { it == '-' || it == ':' }
        }
    }

    private fun splitTableRow(line: String): List<String> {
        return line.trim()
            .removePrefix("|")
            .removeSuffix("|")
            .split("|")
            .map { it.trim() }
    }
}

@Suppress("DEPRECATION")
@Composable
fun MarkdownMessageContent(
    content: String,
    modifier: Modifier = Modifier,
    isStreaming: Boolean = false
) {
    val blocks = remember(content) { MarkdownParser.parse(content) }
    val uriHandler = LocalUriHandler.current
    val bodyStyle = MaterialTheme.typography.bodyLarge.copy(
        color = MaterialTheme.colorScheme.onBackground
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Heading -> {
                    val style = when (block.level) {
                        1 -> MaterialTheme.typography.headlineSmall
                        2 -> MaterialTheme.typography.titleLarge
                        3 -> MaterialTheme.typography.titleMedium
                        else -> MaterialTheme.typography.titleSmall
                    }.copy(color = MaterialTheme.colorScheme.onBackground)
                    SelectionContainer {
                        RichInlineText(
                            raw = block.text,
                            baseStyle = style,
                            onLinkClick = { url -> openSafeUrl(url, uriHandler) }
                        )
                    }
                }

                is MarkdownBlock.Paragraph -> {
                    SelectionContainer {
                        RichInlineText(
                            raw = block.text,
                            baseStyle = bodyStyle,
                            onLinkClick = { url -> openSafeUrl(url, uriHandler) }
                        )
                    }
                }

                is MarkdownBlock.BulletItem -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = block.marker,
                            style = bodyStyle.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier.width(24.dp)
                        )
                        Box(modifier = Modifier.weight(1f)) {
                            SelectionContainer {
                                RichInlineText(
                                    raw = block.text,
                                    baseStyle = bodyStyle,
                                    onLinkClick = { url -> openSafeUrl(url, uriHandler) }
                                )
                            }
                        }
                    }
                }

                is MarkdownBlock.BlockQuote -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(topEnd = 10.dp, bottomEnd = 10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                            .padding(vertical = 8.dp, horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(22.dp)
                                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp))
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        SelectionContainer {
                            RichInlineText(
                                raw = block.text,
                                baseStyle = bodyStyle.copy(
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontStyle = FontStyle.Italic
                                ),
                                onLinkClick = { url -> openSafeUrl(url, uriHandler) }
                            )
                        }
                    }
                }

                is MarkdownBlock.CodeBlock -> {
                    CodeBlockCard(language = block.language, code = block.code)
                }

                is MarkdownBlock.MathBlock -> {
                    MathBlockCard(rawLatex = block.latex)
                }

                is MarkdownBlock.Table -> {
                    MarkdownTableCard(headers = block.headers, rows = block.rows)
                }

                MarkdownBlock.Divider -> {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 4.dp),
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                }
            }
        }

        if (isStreaming) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp))
            )
        }
    }
}

private fun openSafeUrl(url: String, handler: androidx.compose.ui.platform.UriHandler) {
    val clean = url.trim()
    if (clean.startsWith("https://", ignoreCase = true) || clean.startsWith("http://", ignoreCase = true)) {
        runCatching { handler.openUri(clean) }
    }
}

@Composable
private fun CodeBlockCard(language: String, code: String) {
    val loom = LocalLoomColors.current
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }

    val highlighted = remember(code, language) {
        SyntaxHighlighter.highlight(code, language)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp)),
        color = loom.codeBackground,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(loom.codeHeader)
                    .padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = language.ifBlank { "code" }.lowercase(),
                    style = MaterialTheme.typography.labelSmall.copy(color = CodeDarkMuted)
                )
                IconButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(code))
                        copied = true
                    },
                    modifier = Modifier.testTag("copy_code_button")
                ) {
                    Icon(
                        imageVector = if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                        contentDescription = if (copied) "Code copied" else "Copy code",
                        tint = if (copied) MaterialTheme.colorScheme.primary else CodeDarkMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            SelectionContainer {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(14.dp)
                ) {
                    Text(
                        text = highlighted,
                        style = TextStyle(
                            fontFamily = MonoFontFamily,
                            fontSize = 13.sp,
                            lineHeight = 20.sp
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun MathBlockCard(rawLatex: String) {
    val formatted = remember(rawLatex) { LatexFormatter.format(rawLatex) }
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState())
            ) {
                SelectionContainer {
                    Text(
                        text = formatted,
                        style = TextStyle(
                            fontFamily = FontFamily.Serif,
                            fontStyle = FontStyle.Italic,
                            fontSize = 18.sp,
                            lineHeight = 26.sp,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    )
                }
            }
            IconButton(
                onClick = {
                    clipboard.setText(AnnotatedString(rawLatex))
                    copied = true
                },
                modifier = Modifier.testTag("copy_math_button")
            ) {
                Icon(
                    imageVector = if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                    contentDescription = "Copy LaTeX expression",
                    tint = if (copied) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun MarkdownTableCard(headers: List<String>, rows: List<List<String>>) {
    val colCount = maxOf(headers.size, rows.maxOfOrNull { it.size } ?: 0)
    val outline = MaterialTheme.colorScheme.outlineVariant
    val uriHandler = LocalUriHandler.current

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, outline)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        ) {
            Column {
                // Header
                Row(
                    modifier = Modifier.background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                ) {
                    for (c in 0 until colCount) {
                        Box(
                            modifier = Modifier
                                .width(136.dp)
                                .border(0.5.dp, outline)
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            RichInlineText(
                                raw = headers.getOrElse(c) { "" },
                                baseStyle = MaterialTheme.typography.labelLarge.copy(
                                    color = MaterialTheme.colorScheme.onBackground
                                ),
                                onLinkClick = { url -> openSafeUrl(url, uriHandler) }
                            )
                        }
                    }
                }
                // Body rows
                rows.forEach { row ->
                    Row {
                        for (c in 0 until colCount) {
                            Box(
                                modifier = Modifier
                                    .width(136.dp)
                                    .border(0.5.dp, outline)
                                    .padding(horizontal = 12.dp, vertical = 9.dp)
                            ) {
                                RichInlineText(
                                    raw = row.getOrElse(c) { "" },
                                    baseStyle = MaterialTheme.typography.bodyMedium.copy(
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    onLinkClick = { url -> openSafeUrl(url, uriHandler) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun RichInlineText(
    raw: String,
    baseStyle: TextStyle,
    onLinkClick: (String) -> Unit
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val codeBg = MaterialTheme.colorScheme.surfaceVariant
    val codeFg = MaterialTheme.colorScheme.onSurface

    val annotated = remember(raw, primaryColor, codeBg, codeFg) {
        buildInlineAnnotatedString(raw, primaryColor, codeBg, codeFg)
    }

    val hasLinks = remember(annotated) {
        annotated.getStringAnnotations("URL", 0, annotated.length).isNotEmpty()
    }

    if (hasLinks) {
        ClickableText(
            text = annotated,
            style = baseStyle,
            onClick = { offset ->
                annotated.getStringAnnotations("URL", offset, offset).firstOrNull()?.let {
                    onLinkClick(it.item)
                }
            }
        )
    } else {
        Text(text = annotated, style = baseStyle)
    }
}

private val inlineTokenRegex = Regex(
    """(`[^`]+`|\$\$[^$]+\$\$|\$[^$\n]+\$|\\\([^)]+\\\)|\*\*[^*]+\*\*|~~[^~]+~~|\[[^\]]+\]\([^)]+\)|(?<!\*)\*[^*\n]+\*(?!\*))"""
)

private fun buildInlineAnnotatedString(
    raw: String,
    primaryColor: androidx.compose.ui.graphics.Color,
    codeBg: androidx.compose.ui.graphics.Color,
    codeFg: androidx.compose.ui.graphics.Color
): AnnotatedString {
    return buildAnnotatedString {
        var cursor = 0
        for (match in inlineTokenRegex.findAll(raw)) {
            if (match.range.first > cursor) {
                append(raw.substring(cursor, match.range.first))
            }
            val token = match.value
            val start = length
            when {
                token.startsWith("`") && token.endsWith("`") -> {
                    val inner = token.removeSurrounding("`")
                    append(" $inner ")
                    addStyle(
                        SpanStyle(
                            fontFamily = MonoFontFamily,
                            fontSize = 13.sp,
                            background = codeBg,
                            color = codeFg
                        ),
                        start,
                        length
                    )
                }
                token.startsWith("$$") && token.endsWith("$$") -> {
                    val expr = LatexFormatter.format(token.removeSurrounding("$$"))
                    append(expr)
                    addStyle(
                        SpanStyle(fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic),
                        start,
                        length
                    )
                }
                token.startsWith("$") && token.endsWith("$") -> {
                    val expr = LatexFormatter.format(token.removeSurrounding("$"))
                    append(expr)
                    addStyle(
                        SpanStyle(fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic),
                        start,
                        length
                    )
                }
                token.startsWith("\\(") && token.endsWith("\\)") -> {
                    val expr = LatexFormatter.format(token.removePrefix("\\(").removeSuffix("\\)"))
                    append(expr)
                    addStyle(
                        SpanStyle(fontFamily = FontFamily.Serif, fontStyle = FontStyle.Italic),
                        start,
                        length
                    )
                }
                token.startsWith("**") && token.endsWith("**") -> {
                    append(token.removeSurrounding("**"))
                    addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), start, length)
                }
                token.startsWith("~~") && token.endsWith("~~") -> {
                    append(token.removeSurrounding("~~"))
                    addStyle(SpanStyle(textDecoration = TextDecoration.LineThrough), start, length)
                }
                token.startsWith("[") && token.contains("](") && token.endsWith(")") -> {
                    val label = token.substringAfter("[").substringBefore("](")
                    val url = token.substringAfter("](").substringBeforeLast(")")
                    append(label)
                    addStyle(
                        SpanStyle(color = primaryColor, textDecoration = TextDecoration.Underline),
                        start,
                        length
                    )
                    addStringAnnotation("URL", url, start, length)
                }
                token.startsWith("*") && token.endsWith("*") -> {
                    append(token.removeSurrounding("*"))
                    addStyle(SpanStyle(fontStyle = FontStyle.Italic), start, length)
                }
                else -> append(token)
            }
            cursor = match.range.last + 1
        }
        if (cursor < raw.length) {
            append(raw.substring(cursor))
        }
    }
}
