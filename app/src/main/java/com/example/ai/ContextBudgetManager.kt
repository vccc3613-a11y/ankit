package com.example.ai

import com.example.data.local.MessageEntity
import com.example.data.local.MessageRole
import com.example.data.model.AiMode
import com.example.data.model.AppLanguage

data class ContextWindowReport(
    val systemInstruction: String,
    val promptText: String,
    val includedMessages: Int,
    val droppedMessages: Int,
    val estimatedTokens: Int,
    val maxBudgetTokens: Int
)

object ContextBudgetManager {
    private const val CHARS_PER_TOKEN = 3.8
    private const val SAFETY_RESERVE_TOKENS = 700 // reserved for response & model template tokens

    fun estimateTokens(text: String): Int =
        if (text.isEmpty()) 0 else kotlin.math.ceil(text.length / CHARS_PER_TOKEN).toInt()

    fun buildSystemInstruction(mode: AiMode, language: AppLanguage): String {
        return buildString {
            append(mode.systemPrompt)
            append("\n")
            append(language.promptHint)
        }
    }

    /**
     * Builds a token-budgeted prompt containing recent history plus the latest user message,
     * ensuring total context stays well inside the model's 4,096 token KV cache limit.
     */
    fun buildPromptWithHistory(
        mode: AiMode,
        language: AppLanguage,
        historyBeforeCurrent: List<MessageEntity>,
        currentUserMessage: String,
        modelContextLimit: Int = 4096
    ): ContextWindowReport {
        val systemInstruction = buildSystemInstruction(mode, language)
        val systemTokens = estimateTokens(systemInstruction)
        val currentTokens = estimateTokens(currentUserMessage) + 24

        val effectiveBudget = minOf(mode.maxContextTokens, modelContextLimit - SAFETY_RESERVE_TOKENS)
            .coerceAtLeast(512)
        val availableHistoryTokens = (effectiveBudget - systemTokens - currentTokens).coerceAtLeast(0)

        val validHistory = historyBeforeCurrent.filter { !it.isError && it.content.isNotBlank() }
        val selectedReversed = mutableListOf<String>()
        var usedHistoryTokens = 0

        for (msg in validHistory.asReversed()) {
            val roleTag = if (msg.role == MessageRole.USER) "User" else "Assistant"
            val contentBlock = buildString {
                if (!msg.attachmentText.isNullOrBlank()) {
                    append("[Attached file: ").append(msg.attachmentLabel ?: "file").append("]\n")
                    append(msg.attachmentText.take(1600)).append("\n")
                }
                append(msg.content)
            }
            val line = "$roleTag: $contentBlock"
            val lineTokens = estimateTokens(line) + 6
            if (usedHistoryTokens + lineTokens > availableHistoryTokens) {
                break
            }
            selectedReversed.add(line)
            usedHistoryTokens += lineTokens
        }

        val includedCount = selectedReversed.size
        val droppedCount = validHistory.size - includedCount

        val promptText = if (selectedReversed.isEmpty()) {
            currentUserMessage
        } else {
            val orderedHistory = selectedReversed.asReversed().joinToString("\n\n")
            buildString {
                append("Prior conversation context (oldest to newest):\n")
                append(orderedHistory)
                append("\n\nCurrent user message:\n")
                append(currentUserMessage)
            }
        }

        return ContextWindowReport(
            systemInstruction = systemInstruction,
            promptText = promptText,
            includedMessages = includedCount,
            droppedMessages = droppedCount,
            estimatedTokens = systemTokens + usedHistoryTokens + currentTokens,
            maxBudgetTokens = effectiveBudget
        )
    }
}
