package com.example

import com.example.ai.ContextBudgetManager
import com.example.data.local.MessageEntity
import com.example.data.local.MessageRole
import com.example.data.model.AiMode
import com.example.data.model.AppLanguage
import com.example.ui.markdown.LatexFormatter
import com.example.ui.markdown.MarkdownBlock
import com.example.ui.markdown.MarkdownParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownAndContextTest {

    @Test
    fun latexFormatterConvertsCommonExpressions() {
        assertEquals("x² + y² = r²", LatexFormatter.format("x^2 + y^2 = r^2"))
        assertEquals("(a) / (b) + √(c)", LatexFormatter.format("\\frac{a}{b} + \\sqrt{c}"))
        assertTrue(LatexFormatter.format("\\sum_{i=1}^n \\alpha_i").contains("∑"))
        assertTrue(LatexFormatter.format("\\sum_{i=1}^n \\alpha_i").contains("α"))
    }

    @Test
    fun markdownParserHandlesHeadingsCodeTablesMathAndLists() {
        val sample = """
            # Heading One

            Here is a paragraph with **bold** and `code`.

            ```kotlin
            fun greet() = "hi"
            ```

            | Col A | Col B |
            | --- | --- |
            | 1 | 2 |

            $$
            E = mc^2
            $$

            - Item one
            - Item two

            > A calm quote
        """.trimIndent()

        val blocks = MarkdownParser.parse(sample)
        assertTrue(blocks.any { it is MarkdownBlock.Heading && it.level == 1 && it.text == "Heading One" })
        assertTrue(blocks.any { it is MarkdownBlock.CodeBlock && it.language == "kotlin" })
        assertTrue(blocks.any { it is MarkdownBlock.Table && it.headers == listOf("Col A", "Col B") && it.rows.size == 1 })
        assertTrue(blocks.any { it is MarkdownBlock.MathBlock && it.latex == "E = mc^2" })
        assertEquals(2, blocks.count { it is MarkdownBlock.BulletItem })
        assertTrue(blocks.any { it is MarkdownBlock.BlockQuote && it.text == "A calm quote" })
    }

    @Test
    fun contextBudgetManagerTrimsOldestMessagesWhenOverLimit() {
        val longHistory = (1..40).map { i ->
            MessageEntity(
                conversationId = "c1",
                role = if (i % 2 == 1) MessageRole.USER else MessageRole.ASSISTANT,
                content = "Message $i: " + "lorem ipsum dolor sit amet ".repeat(18),
                timestamp = i.toLong()
            )
        }
        val report = ContextBudgetManager.buildPromptWithHistory(
            mode = AiMode.FAST,
            language = AppLanguage.ENGLISH,
            historyBeforeCurrent = longHistory,
            currentUserMessage = "What did we discuss most recently?",
            modelContextLimit = 4096
        )
        assertTrue("Expected older messages to be trimmed", report.droppedMessages > 0)
        assertTrue("Expected recent messages to remain", report.includedMessages > 0)
        assertTrue("Prompt should stay within budget", report.estimatedTokens <= report.maxBudgetTokens)
        assertTrue("Latest history message should be included", report.promptText.contains("Message 40:"))
    }
}
