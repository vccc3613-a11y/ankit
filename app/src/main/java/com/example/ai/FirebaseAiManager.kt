package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import com.example.data.local.MessageEntity
import com.example.data.local.MessageRole
import com.example.data.model.AiMode
import com.example.data.model.AppLanguage
import com.example.data.model.ImageAspectOption
import com.example.data.model.OnlineModelCatalog
import com.example.data.model.OnlineModelSpec
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ImageSize
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.FileOutputStream

private const val TAG = "FirebaseAiManager"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val IMAGE_TIMEOUT_MS = 60_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class OnlineGenerationResult(
    val text: String,
    val modelUsed: String,
    val usedFallback: Boolean,
    val durationMs: Long
)

data class GeneratedImageResult(
    val filePath: String,
    val width: Int,
    val height: Int,
    val modelUsed: String,
    val durationMs: Long
)

/**
 * Lightweight online Gemini engine powered by Firebase AI Logic.
 * Requires zero model downloads and uses App Check instead of API keys.
 */
class FirebaseAiManager(private val context: Context) {
    private val ai by lazy {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        check(FirebaseApp.getApps(context).isNotEmpty()) {
            "Firebase is not configured in this APK (app/google-services.json was missing when the APK was built). Add app/google-services.json in GitHub and rebuild the APK."
        }
        Firebase.ai
    }
    private val modelCache = mutableMapOf<String, GenerativeModel>()
    private val imageModelCache = mutableMapOf<ImageAspectOption, GenerativeModel>()

    fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun getOrCreateModel(
        modelName: String,
        thinkingLevel: ThinkingLevel,
        mode: AiMode,
        language: AppLanguage
    ): GenerativeModel {
        val key = "$modelName|${mode.id}|${language.id}"
        return synchronized(modelCache) {
            modelCache.getOrPut(key) {
                val systemText = buildString {
                    append(mode.systemPrompt)
                    append("\n")
                    append(language.promptHint)
                }
                ai.generativeModel(
                    modelName = modelName,
                    generationConfig = generationConfig {
                        temperature = mode.temperature.toFloat()
                        topP = mode.topP.toFloat()
                        topK = mode.topK
                        thinkingConfig = thinkingConfig {
                            this.thinkingLevel = thinkingLevel
                        }
                    },
                    systemInstruction = content { text(systemText) }
                )
            }
        }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private fun defaultThinkingLevel(modelId: String): ThinkingLevel =
        if (modelId == OnlineModelCatalog.flashLite.id) ThinkingLevel.MINIMAL
        else ThinkingLevel.LOW

    suspend fun generateStreaming(
        selectedModel: OnlineModelSpec,
        mode: AiMode,
        language: AppLanguage,
        history: List<MessageEntity>,
        promptText: String,
        imageFilePaths: List<String> = emptyList(),
        onPartialText: (accumulatedText: String, activeModelName: String) -> Unit
    ): OnlineGenerationResult {
        val startMs = System.currentTimeMillis()

        val historyContents: List<Content> = history
            .filter { !it.isError && it.content.isNotBlank() }
            .map { msg ->
                val role = if (msg.role == MessageRole.USER) "user" else "model"
                content(role) { text(msg.content) }
            }

        // Decode image / sampled video keyframe files off the main thread
        val bitmaps: List<Bitmap> = withContext(Dispatchers.IO) {
            imageFilePaths.mapNotNull { path ->
                val f = File(path)
                if (!f.exists()) null
                else runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
            }
        }

        val promptContent: Content = content("user") {
            bitmaps.forEach { bmp -> image(bmp) }
            text(promptText)
        }

        try {
            val primary = getOrCreateModel(
                modelName = selectedModel.id,
                thinkingLevel = defaultThinkingLevel(selectedModel.id),
                mode = mode,
                language = language
            )

            // Only attach fallback when primary is not already the lite model
            val hasFallback = selectedModel.id != OnlineModelCatalog.flashLite.id
            var usedFallback = false
            var modelUsed = selectedModel.id

            val fullText: String = try {
                withTimeout(PRIMARY_TIMEOUT_MS) {
                    streamFromModel(
                        model = primary,
                        modelName = selectedModel.id,
                        history = historyContents,
                        promptContent = promptContent,
                        onPartialText = onPartialText
                    )
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                if (!hasFallback) throw e
                Log.w(TAG, "Primary model ${selectedModel.id} timed out; falling back to ${OnlineModelCatalog.flashLite.id}", e)
                usedFallback = true
                modelUsed = OnlineModelCatalog.flashLite.id
                onPartialText("", modelUsed)
                val fallback = getOrCreateModel(
                    modelName = OnlineModelCatalog.flashLite.id,
                    thinkingLevel = ThinkingLevel.MINIMAL,
                    mode = mode,
                    language = language
                )
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    streamFromModel(
                        model = fallback,
                        modelName = modelUsed,
                        history = historyContents,
                        promptContent = promptContent,
                        onPartialText = onPartialText
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!hasFallback || !isTransientAiFailure(e)) {
                    throw e
                }
                Log.w(TAG, "Primary model ${selectedModel.id} hit transient error; falling back to ${OnlineModelCatalog.flashLite.id}", e)
                usedFallback = true
                modelUsed = OnlineModelCatalog.flashLite.id
                onPartialText("", modelUsed)
                val fallback = getOrCreateModel(
                    modelName = OnlineModelCatalog.flashLite.id,
                    thinkingLevel = ThinkingLevel.MINIMAL,
                    mode = mode,
                    language = language
                )
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    streamFromModel(
                        model = fallback,
                        modelName = modelUsed,
                        history = historyContents,
                        promptContent = promptContent,
                        onPartialText = onPartialText
                    )
                }
            }

            if (fullText.isBlank()) {
                throw IllegalStateException("The AI returned an empty response. Please try again.")
            }

            return OnlineGenerationResult(
                text = fullText,
                modelUsed = modelUsed,
                usedFallback = usedFallback,
                durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            )
        } finally {
            bitmaps.forEach { bmp ->
                if (!bmp.isRecycled) {
                    runCatching { bmp.recycle() }
                }
            }
        }
    }

    private suspend fun streamFromModel(
        model: GenerativeModel,
        modelName: String,
        history: List<Content>,
        promptContent: Content,
        onPartialText: (accumulatedText: String, activeModelName: String) -> Unit
    ): String {
        val chat = model.startChat(history = history)
        val buffer = StringBuilder()
        var lastEmitMs = 0L
        chat.sendMessageStream(promptContent).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                buffer.append(delta)
                val now = System.currentTimeMillis()
                if (lastEmitMs == 0L || now - lastEmitMs >= 50L) {
                    lastEmitMs = now
                    onPartialText(buffer.toString(), modelName)
                }
            }
        }
        val finalText = buffer.toString()
        if (finalText.isNotEmpty()) {
            onPartialText(finalText, modelName)
        }
        return finalText
    }

    private fun ImageAspectOption.toSdkAspectRatio(): AspectRatio = when (this) {
        ImageAspectOption.SQUARE -> AspectRatio.SQUARE_1x1
        ImageAspectOption.PORTRAIT -> AspectRatio.PORTRAIT_3x4
        ImageAspectOption.LANDSCAPE -> AspectRatio.LANDSCAPE_16x9
        ImageAspectOption.TALL -> AspectRatio.PORTRAIT_9x16
    }

    private fun getOrCreateImageModel(aspect: ImageAspectOption): GenerativeModel {
        return synchronized(imageModelCache) {
            imageModelCache.getOrPut(aspect) {
                ai.generativeModel(
                    modelName = OnlineModelCatalog.imageModelId,
                    generationConfig = generationConfig {
                        responseModalities = listOf(ResponseModality.IMAGE)
                        imageConfig = ImageConfig.builder()
                            .setAspectRatio(aspect.toSdkAspectRatio())
                            .setImageSize(ImageSize.SIZE_1K)
                            .build()
                    }
                )
            }
        }
    }

    /**
     * Generates or edits an image using Nano Banana 2 Lite via Firebase AI Logic (no API key).
     * Never falls back to mock or procedural placeholder drawings.
     */
    suspend fun generateImage(
        promptText: String,
        aspect: ImageAspectOption,
        inputImageFilePaths: List<String> = emptyList()
    ): GeneratedImageResult {
        val startMs = System.currentTimeMillis()
        val bitmaps: List<Bitmap> = withContext(Dispatchers.IO) {
            inputImageFilePaths.mapNotNull { path ->
                val f = File(path)
                if (!f.exists()) null
                else runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
            }
        }

        try {
            val model = getOrCreateImageModel(aspect)
            val response = withTimeout(IMAGE_TIMEOUT_MS) {
                if (bitmaps.isNotEmpty()) {
                    val promptContent = content("user") {
                        bitmaps.forEach { bmp -> image(bmp) }
                        text(promptText)
                    }
                    model.generateContent(promptContent)
                } else {
                    model.generateContent(promptText)
                }
            }

            val outputBitmap = response.candidates.firstOrNull()
                ?.content?.parts
                ?.filterIsInstance<ImagePart>()
                ?.firstOrNull()
                ?.image
                ?: throw IllegalStateException("No image was returned by the model. Try adjusting your prompt.")

            val savedFile = withContext(Dispatchers.IO) {
                val outDir = File(context.filesDir, "generated_images").apply { mkdirs() }
                val outFile = File(outDir, "img_${System.currentTimeMillis()}.png")
                FileOutputStream(outFile).use { stream ->
                    if (!outputBitmap.compress(Bitmap.CompressFormat.PNG, 95, stream)) {
                        throw IllegalStateException("Failed to save generated image locally.")
                    }
                }
                outFile
            }

            return GeneratedImageResult(
                filePath = savedFile.absolutePath,
                width = outputBitmap.width,
                height = outputBitmap.height,
                modelUsed = OnlineModelCatalog.imageModelId,
                durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            )
        } finally {
            bitmaps.forEach { bmp ->
                if (!bmp.isRecycled) {
                    runCatching { bmp.recycle() }
                }
            }
        }
    }
}
