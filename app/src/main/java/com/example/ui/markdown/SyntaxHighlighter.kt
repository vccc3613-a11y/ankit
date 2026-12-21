package com.example.ui.markdown

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import com.example.ui.theme.CodeComment
import com.example.ui.theme.CodeDarkInk
import com.example.ui.theme.CodeKeyword
import com.example.ui.theme.CodeNumber
import com.example.ui.theme.CodeString
import com.example.ui.theme.CodeType

object SyntaxHighlighter {
    private val commonKeywords = setOf(
        "fun", "val", "var", "class", "object", "interface", "enum", "data", "sealed", "override",
        "suspend", "return", "if", "else", "when", "for", "while", "do", "try", "catch", "finally",
        "import", "package", "private", "public", "internal", "protected", "abstract", "open",
        "companion", "true", "false", "null", "this", "super", "is", "in", "as", "by",
        "def", "lambda", "elif", "except", "with", "yield", "async", "await", "from", "None", "True", "False",
        "function", "const", "let", "export", "default", "new", "typeof", "switch", "case", "break", "continue",
        "struct", "impl", "fn", "mut", "pub", "match", "use", "mod", "where", "type", "void", "int", "float",
        "double", "bool", "boolean", "char", "static", "final", "SELECT", "FROM", "WHERE", "INSERT", "INTO",
        "UPDATE", "DELETE", "JOIN", "CREATE", "TABLE", "ORDER", "BY", "GROUP", "LIMIT", "select", "from", "where"
    )

    private val commentPrefixByLang = mapOf(
        "python" to "#", "py" to "#", "bash" to "#", "sh" to "#", "shell" to "#",
        "yaml" to "#", "yml" to "#", "ruby" to "#", "sql" to "--"
    )

    private val tokenRegex = Regex(
        """(//[^\n]*|/\*[\s\S]*?\*/|#[^\n]*|"([^"\\]|\\.)*"|'([^'\\]|\\.)*'|`([^`\\]|\\.)*`|\b\d+(\.\d+)?\b|\b[A-Za-z_][A-Za-z0-9_]*\b)"""
    )

    fun highlight(code: String, language: String?): AnnotatedString {
        val normLang = language?.trim()?.lowercase().orEmpty()
        val hashComment = commentPrefixByLang[normLang] == "#"

        return buildAnnotatedString {
            append(code)
            addStyle(SpanStyle(color = CodeDarkInk), 0, code.length)

            for (match in tokenRegex.findAll(code)) {
                val value = match.value
                val start = match.range.first
                val end = match.range.last + 1

                val style = when {
                    value.startsWith("//") || value.startsWith("/*") ->
                        SpanStyle(color = CodeComment)
                    value.startsWith("#") && (hashComment || normLang.isEmpty()) ->
                        SpanStyle(color = CodeComment)
                    value.startsWith("\"") || value.startsWith("'") || value.startsWith("`") ->
                        SpanStyle(color = CodeString)
                    value.first().isDigit() ->
                        SpanStyle(color = CodeNumber)
                    value in commonKeywords ->
                        SpanStyle(color = CodeKeyword, fontWeight = FontWeight.Medium)
                    value.first().isUpperCase() && value.any { it.isLowerCase() } ->
                        SpanStyle(color = CodeType)
                    else -> null
                }
                if (style != null) {
                    addStyle(style, start, end)
                }
            }
        }
    }
}
