package com.example.ai

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Free, 100% on-device multilingual Text-to-Speech manager using Android's built-in TTS engine.
 */
class TextToSpeechManager(context: Context) {
    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private var initialized = false
    private var pendingUtterance: Pair<String, String>? = null
    private var pendingLocaleTag: String = ""

    private val _speakingMessageId = MutableStateFlow<String?>(null)
    val speakingMessageId: StateFlow<String?> = _speakingMessageId.asStateFlow()

    private fun ensureInitialized(onReady: () -> Unit) {
        if (initialized && tts != null) {
            onReady()
            return
        }
        tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                initialized = true
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _speakingMessageId.value = utteranceId
                    }

                    override fun onDone(utteranceId: String?) {
                        if (_speakingMessageId.value == utteranceId) {
                            _speakingMessageId.value = null
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        if (_speakingMessageId.value == utteranceId) {
                            _speakingMessageId.value = null
                        }
                    }
                })
                onReady()
            } else {
                _speakingMessageId.value = null
            }
        }
    }

    fun toggleSpeak(messageId: String, markdownText: String, localeTag: String) {
        if (_speakingMessageId.value == messageId) {
            stop()
            return
        }
        val cleanText = stripMarkdownForSpeech(markdownText)
        if (cleanText.isBlank()) return

        pendingUtterance = messageId to cleanText
        pendingLocaleTag = localeTag
        ensureInitialized {
            val pair = pendingUtterance ?: return@ensureInitialized
            pendingUtterance = null
            applyLocale(pendingLocaleTag)
            _speakingMessageId.value = pair.first
            tts?.speak(pair.second, TextToSpeech.QUEUE_FLUSH, null, pair.first)
        }
    }

    private fun applyLocale(localeTag: String) {
        val engine = tts ?: return
        val desired = if (localeTag.isNotBlank()) Locale.forLanguageTag(localeTag) else Locale.getDefault()
        val result = engine.setLanguage(desired)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.getDefault())
        }
    }

    fun stop() {
        runCatching { tts?.stop() }
        _speakingMessageId.value = null
    }

    fun shutdown() {
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
        initialized = false
        _speakingMessageId.value = null
    }

    private fun stripMarkdownForSpeech(raw: String): String {
        return raw
            .replace(Regex("""```[\s\S]*?```"""), " code snippet omitted. ")
            .replace(Regex("""\$\$[\s\S]*?\$\$"""), " mathematical expression. ")
            .replace(Regex("""[#*_`~>|]"""), " ")
            .replace(Regex("""\[([^\]]+)\]\([^)]+\)"""), "$1")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(3800)
    }
}
