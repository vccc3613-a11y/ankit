package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import com.example.data.model.ImageAspectOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.random.Random

private const val TAG = "FreeImageApiManager"
private const val FLUX_SCHNELL_CALL_URL = "https://black-forest-labs-flux-1-schnell.hf.space/gradio_api/call/infer"
private const val FLUX_KREA_DEV_CALL_URL = "https://black-forest-labs-flux-1-krea-dev.hf.space/gradio_api/call/infer"
private const val FLUX_DEV_CALL_URL = "https://black-forest-labs-flux-1-dev.hf.space/gradio_api/call/infer"
private const val POLLINATIONS_BASE = "https://image.pollinations.ai/prompt"
private const val AI_HORDE_BASE = "https://aihorde.net/api/v2"
private const val ANONYMOUS_API_KEY = "0000000000"
private const val CLIENT_AGENT = "LoomChat:1.0:android"
private const val FLUX_TIMEOUT_MS = 38_000L
private const val POLLINATIONS_TOTAL_TIMEOUT_MS = 100_000L
private const val AI_HORDE_TIMEOUT_MS = 180_000L
private const val CHECK_POLL_INTERVAL_MS = 5_000L

/**
 * Free, zero-API-key text-to-image and image-to-image client:
 * 1) FLUX.1 Schnell / Krea Dev / Dev (~2-10s when ZeroGPU quota is available)
 * 2) Pollinations.ai fast generator (~3-10s, with smart Retry-After cooldown handling)
 * 3) AI Horde quality community models + img2img photo editing fallback.
 */
class FreeImageApiManager(private val context: Context) {

    @Volatile
    private var pollinationsNextAllowedAtMs: Long = 0L

    suspend fun generateImage(
        promptText: String,
        aspect: ImageAspectOption,
        inputImageFilePaths: List<String> = emptyList(),
        customApiKey: String = "",
        onStatusUpdate: (String) -> Unit = {}
    ): GeneratedImageResult {
        val startMs = System.currentTimeMillis()
        val trimmedKey = customApiKey.trim()
        val hfToken = if (trimmedKey.startsWith("hf_")) trimmedKey else ""
        val hordeApiKey = if (trimmedKey.isNotBlank() && !trimmedKey.startsWith("hf_")) {
            trimmedKey
        } else {
            ANONYMOUS_API_KEY
        }

        if (inputImageFilePaths.isEmpty()) {
            val schnellAttempt = try {
                onStatusUpdate("Creating photo with FLUX.1 Schnell…")
                generateViaFluxSpace(
                    callUrl = FLUX_SCHNELL_CALL_URL,
                    modelLabel = "FLUX.1 Schnell",
                    promptText = promptText,
                    aspect = aspect,
                    guidanceScale = null,
                    steps = 4,
                    hfToken = hfToken,
                    startMs = startMs
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: Exception) {
                Log.w(TAG, "FLUX.1-schnell unavailable: ${e.message}")
                null
            }
            if (schnellAttempt != null) {
                return schnellAttempt
            }

            val kreaAttempt = try {
                onStatusUpdate("Creating photo with FLUX.1 Krea Dev…")
                generateViaFluxSpace(
                    callUrl = FLUX_KREA_DEV_CALL_URL,
                    modelLabel = "FLUX.1 Krea Dev",
                    promptText = promptText,
                    aspect = aspect,
                    guidanceScale = 4.5,
                    steps = 16,
                    hfToken = hfToken,
                    startMs = startMs
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: Exception) {
                Log.w(TAG, "FLUX.1-krea-dev unavailable: ${e.message}")
                null
            }
            if (kreaAttempt != null) {
                return kreaAttempt
            }

            val devAttempt = try {
                onStatusUpdate("Creating photo with FLUX.1 Dev…")
                generateViaFluxSpace(
                    callUrl = FLUX_DEV_CALL_URL,
                    modelLabel = "FLUX.1 Dev",
                    promptText = promptText,
                    aspect = aspect,
                    guidanceScale = 3.5,
                    steps = 12,
                    hfToken = hfToken,
                    startMs = startMs
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: Exception) {
                Log.w(TAG, "FLUX.1-dev unavailable, switching to Pollinations: ${e.message}")
                null
            }
            if (devAttempt != null) {
                return devAttempt
            }

            val pollinationsAttempt = try {
                generateViaPollinationsWithCooldown(
                    promptText = promptText,
                    aspect = aspect,
                    startMs = startMs,
                    onStatusUpdate = onStatusUpdate
                )
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: Exception) {
                Log.w(TAG, "Pollinations unavailable, falling back to AI Horde: ${e.message}")
                null
            }
            if (pollinationsAttempt != null) {
                return pollinationsAttempt
            }

            onStatusUpdate("Switching to community GPU queue…")
        }

        return generateViaAiHorde(
            promptText = promptText,
            aspect = aspect,
            inputImageFilePaths = inputImageFilePaths,
            hordeApiKey = hordeApiKey,
            startMs = startMs,
            onStatusUpdate = onStatusUpdate
        )
    }

    private suspend fun generateViaFluxSpace(
        callUrl: String,
        modelLabel: String,
        promptText: String,
        aspect: ImageAspectOption,
        guidanceScale: Double?,
        steps: Int,
        hfToken: String,
        startMs: Long
    ): GeneratedImageResult = withTimeout(FLUX_TIMEOUT_MS) {
        val (width, height) = aspect.toFluxDimensions()
        val eventId = withContext(Dispatchers.IO) {
            val dataArray = JSONArray().apply {
                put(promptText.trim())
                put(0)
                put(true)
                put(width)
                put(height)
                if (guidanceScale != null) {
                    put(guidanceScale)
                }
                put(steps)
            }
            val payload = JSONObject().put("data", dataArray)
            val conn = (URL(callUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 12_000
                readTimeout = 15_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", CLIENT_AGENT)
                if (hfToken.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer $hfToken")
                }
            }
            try {
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val body = readStreamText(if (code in 200..299) conn.inputStream else conn.errorStream)
                if (code !in 200..299) {
                    throw IllegalStateException("$modelLabel submit HTTP $code")
                }
                val id = JSONObject(body).optString("event_id", "")
                if (id.isBlank()) throw IllegalStateException("$modelLabel did not return event_id")
                id
            } finally {
                conn.disconnect()
            }
        }

        val imageUrl = withContext(Dispatchers.IO) {
            val conn = (URL("$callUrl/$eventId").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 12_000
                readTimeout = 30_000
                setRequestProperty("Accept", "text/event-stream")
                setRequestProperty("User-Agent", CLIENT_AGENT)
                if (hfToken.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer $hfToken")
                }
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("$modelLabel stream HTTP $code")
                }
                var lastEvent = ""
                var resultUrl: String? = null
                var errorMessage: String? = null
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.startsWith("event:")) {
                            lastEvent = line.removePrefix("event:").trim()
                        } else if (line.startsWith("data:")) {
                            val dataPart = line.removePrefix("data:").trim()
                            if (lastEvent == "error") {
                                errorMessage = dataPart.ifBlank { "$modelLabel worker error" }
                                break
                            } else if (lastEvent == "complete") {
                                val arr = runCatching { JSONArray(dataPart) }.getOrNull()
                                val firstObj = arr?.optJSONObject(0)
                                val url = firstObj?.optString("url", "")?.takeIf { it.isNotBlank() }
                                if (url != null) {
                                    resultUrl = url
                                    break
                                }
                            }
                        }
                    }
                }
                if (errorMessage != null) {
                    throw IllegalStateException(errorMessage)
                }
                resultUrl ?: throw IllegalStateException("$modelLabel stream ended without an image URL")
            } finally {
                conn.disconnect()
            }
        }

        val rawBytes = withContext(Dispatchers.IO) { downloadBytes(imageUrl) }
        decodeAndSavePng(
            rawBytes = rawBytes,
            modelUsed = modelLabel,
            startMs = startMs
        )
    }

    private suspend fun generateViaPollinationsWithCooldown(
        promptText: String,
        aspect: ImageAspectOption,
        startMs: Long,
        onStatusUpdate: (String) -> Unit
    ): GeneratedImageResult = withTimeout(POLLINATIONS_TOTAL_TIMEOUT_MS) {
        val (width, height) = aspect.toFluxDimensions()
        val encodedPrompt = withContext(Dispatchers.IO) {
            URLEncoder.encode(promptText.trim(), "UTF-8").replace("+", "%20")
        }

        var attempt = 0
        val maxAttempts = 3
        while (true) {
            attempt++
            val now = System.currentTimeMillis()
            val waitUntil = pollinationsNextAllowedAtMs
            if (waitUntil > now) {
                waitWithCountdown(
                    totalMs = (waitUntil - now).coerceAtMost(50_000L),
                    prefix = "Pollinations fast server ready in",
                    onStatusUpdate = onStatusUpdate
                )
            }

            onStatusUpdate("Creating photo with Pollinations (fast)…")
            val seed = Random.nextInt(1, 999_999_999)
            val requestUrl = "$POLLINATIONS_BASE/$encodedPrompt?width=$width&height=$height&nologo=true&seed=$seed"

            val outcome = withContext(Dispatchers.IO) {
                val conn = (URL(requestUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    instanceFollowRedirects = true
                    setRequestProperty("Accept", "image/*")
                    setRequestProperty("User-Agent", CLIENT_AGENT)
                }
                try {
                    val code = conn.responseCode
                    if (code in 200..299) {
                        val contentType = conn.contentType.orEmpty().lowercase()
                        if (contentType.isNotBlank() && !contentType.startsWith("image/")) {
                            throw IllegalStateException("Unexpected response type: $contentType")
                        }
                        val used = conn.getHeaderField("x-model-used")?.trim()?.takeIf { it.isNotBlank() }
                        val bytes = conn.inputStream.use { it.readBytes() }
                        if (bytes.isEmpty()) {
                            throw IllegalStateException("Empty image bytes returned.")
                        }
                        PollinationsResult.Success(bytes, used)
                    } else if (code == 402 || code == 429 || code == 503) {
                        val retryAfterSecs = conn.getHeaderField("retry-after")?.trim()?.toLongOrNull()
                            ?: if (code == 503) 10L else 30L
                        PollinationsResult.Cooldown(code, retryAfterSecs.coerceIn(2L, 50L))
                    } else {
                        throw IllegalStateException("Pollinations HTTP $code")
                    }
                } finally {
                    conn.disconnect()
                }
            }

            when (outcome) {
                is PollinationsResult.Success -> {
                    val modelLabel = if (outcome.modelHeader != null) {
                        "Pollinations · ${outcome.modelHeader}"
                    } else {
                        "Pollinations"
                    }
                    return@withTimeout decodeAndSavePng(
                        rawBytes = outcome.bytes,
                        modelUsed = modelLabel,
                        startMs = startMs
                    )
                }
                is PollinationsResult.Cooldown -> {
                    val cooldownMs = (outcome.retryAfterSeconds + 1L) * 1000L
                    pollinationsNextAllowedAtMs = System.currentTimeMillis() + cooldownMs
                    if (attempt >= maxAttempts) {
                        throw IllegalStateException("Pollinations busy (HTTP ${outcome.httpCode})")
                    }
                    waitWithCountdown(
                        totalMs = cooldownMs,
                        prefix = "Pollinations fast server ready in",
                        onStatusUpdate = onStatusUpdate
                    )
                }
            }
        }
        @Suppress("UNREACHABLE_CODE")
        throw IllegalStateException("Pollinations failed")
    }

    private suspend fun waitWithCountdown(
        totalMs: Long,
        prefix: String,
        onStatusUpdate: (String) -> Unit
    ) {
        var remainingMs = totalMs
        while (remainingMs > 0L) {
            val secs = ((remainingMs + 999L) / 1000L).toInt()
            onStatusUpdate("$prefix ${secs}s…")
            val step = minOf(1_000L, remainingMs)
            delay(step)
            remainingMs -= step
        }
    }

    private sealed interface PollinationsResult {
        data class Success(val bytes: ByteArray, val modelHeader: String?) : PollinationsResult
        data class Cooldown(val httpCode: Int, val retryAfterSeconds: Long) : PollinationsResult
    }

    private suspend fun generateViaAiHorde(
        promptText: String,
        aspect: ImageAspectOption,
        inputImageFilePaths: List<String>,
        hordeApiKey: String,
        startMs: Long,
        onStatusUpdate: (String) -> Unit
    ): GeneratedImageResult {
        val (targetWidth, targetHeight) = aspect.toHordeDimensions()

        val sourceImageBase64: String? = if (inputImageFilePaths.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                encodeInputBitmapBase64(inputImageFilePaths.first(), targetWidth, targetHeight)
            }
        } else {
            null
        }

        val qualityModels = if (sourceImageBase64 == null) {
            runCatching { fetchQualityHordeModels() }.getOrDefault(emptyList())
        } else {
            emptyList()
        }

        var jobId: String? = null
        try {
            return withTimeout(AI_HORDE_TIMEOUT_MS) {
                onStatusUpdate("Submitting to community GPU queue…")
                val createdId = submitAsyncJobWithRetry(
                    promptText = promptText,
                    width = targetWidth,
                    height = targetHeight,
                    sourceImageBase64 = sourceImageBase64,
                    preferredModels = qualityModels,
                    hordeApiKey = hordeApiKey,
                    onStatusUpdate = onStatusUpdate
                )
                jobId = createdId

                var isDone = false
                var pollFailures = 0
                while (!isDone) {
                    delay(CHECK_POLL_INTERVAL_MS)
                    val check = runCatching { fetchJobCheck(createdId) }.getOrElse { err ->
                        pollFailures++
                        if (pollFailures > 10) {
                            throw err
                        }
                        onStatusUpdate("Queue busy, waiting ($pollFailures/10)…")
                        null
                    } ?: continue
                    pollFailures = 0

                    if (check.optBoolean("faulted", false)) {
                        throw IllegalStateException("The free image worker encountered an error. Please try again.")
                    }
                    if (!check.optBoolean("is_possible", true)) {
                        throw IllegalStateException("No free GPU worker is currently available for this request. Please try again shortly.")
                    }
                    if (check.optBoolean("done", false)) {
                        isDone = true
                    } else {
                        val queuePos = check.optInt("queue_position", 0)
                        val waitSecs = check.optInt("wait_time", 0)
                        val msg = when {
                            check.optInt("processing", 0) > 0 -> "Rendering free photo…"
                            queuePos > 0 && waitSecs > 0 -> "In free queue (#$queuePos · ~${waitSecs}s)…"
                            queuePos > 0 -> "In free queue (#$queuePos)…"
                            else -> "Waiting for free GPU worker…"
                        }
                        onStatusUpdate(msg)
                    }
                }

                onStatusUpdate("Downloading generated photo…")
                val finalStatus = fetchJobStatusWithRetry(createdId, hordeApiKey)
                val generationsJson = finalStatus.optJSONArray("generations")
                if (generationsJson == null || generationsJson.length() == 0) {
                    throw IllegalStateException("The free worker did not return an image.")
                }
                val firstGen = generationsJson.getJSONObject(0)
                val imgRef = firstGen.optString("img", "")
                if (imgRef.isBlank()) {
                    throw IllegalStateException("The free worker returned an empty image.")
                }
                val workerModel = firstGen.optString("model", "").ifBlank { "AI Horde" }

                val rawBytes = withContext(Dispatchers.IO) {
                    if (imgRef.startsWith("http://") || imgRef.startsWith("https://")) {
                        downloadBytes(imgRef)
                    } else {
                        Base64.decode(imgRef, Base64.DEFAULT)
                    }
                }

                decodeAndSavePng(
                    rawBytes = rawBytes,
                    modelUsed = workerModel,
                    startMs = startMs
                )
            }
        } catch (e: TimeoutCancellationException) {
            jobId?.let { cancelJobBestEffort(it, hordeApiKey) }
            throw e
        } catch (e: CancellationException) {
            jobId?.let { cancelJobBestEffort(it, hordeApiKey) }
            throw e
        }
    }

    private suspend fun fetchQualityHordeModels(): List<String> = withContext(Dispatchers.IO) {
        val conn = (URL("$AI_HORDE_BASE/status/models?type=image").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 8_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Client-Agent", CLIENT_AGENT)
        }
        try {
            if (conn.responseCode !in 200..299) return@withContext emptyList()
            val body = readStreamText(conn.inputStream)
            val arr = JSONArray(body)

            val preferredKeywords = listOf(
                "juggernaut", "albedobase", "realvis", "epicrealism", "icbinp",
                "absolutereality", "dreamshaper", "reliberate", "deliberate",
                "epic diffusion", "neverending dream", "dreamlike"
            )
            val blockedKeywords = listOf(
                "inpainting", "furry", "yiffy", "bb95", "hentai", "nsfw", "babes",
                "waifu", "abyss", "pony", "anime", "zeipher", "flux"
            )

            data class Candidate(val name: String, val eta: Int, val perf: Double, val isPreferred: Boolean)
            val candidates = mutableListOf<Candidate>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val count = obj.optInt("count", 0)
                val eta = obj.optInt("eta", 9999)
                val name = obj.optString("name", "")
                val perf = obj.optDouble("performance", 0.0)
                if (count >= 1 && name.isNotBlank()) {
                    val lower = name.lowercase()
                    if (blockedKeywords.none { lower.contains(it) }) {
                        val isPreferred = preferredKeywords.any { lower.contains(it) }
                        if (isPreferred || eta < 45) {
                            candidates.add(Candidate(name, eta, perf, isPreferred))
                        }
                    }
                }
            }
            val preferredIdle = candidates
                .filter { it.isPreferred && it.eta <= 35 }
                .sortedWith(compareBy<Candidate> { it.eta }.thenByDescending { it.perf })
                .take(8)
                .map { it.name }

            val cleanFast = candidates
                .filter { it.eta <= 30 }
                .sortedWith(compareBy<Candidate> { it.eta }.thenByDescending { it.perf })
                .take(8)
                .map { it.name }

            val preferredModerate = candidates
                .filter { it.isPreferred && it.eta <= 150 }
                .sortedWith(compareBy<Candidate> { it.eta }.thenByDescending { it.perf })
                .take(8)
                .map { it.name }

            when {
                preferredIdle.isNotEmpty() -> preferredIdle
                cleanFast.isNotEmpty() -> cleanFast
                preferredModerate.isNotEmpty() -> preferredModerate
                else -> candidates
                    .sortedWith(compareBy<Candidate> { it.eta }.thenByDescending { it.perf })
                    .take(8)
                    .map { it.name }
            }
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun decodeAndSavePng(
        rawBytes: ByteArray,
        modelUsed: String,
        startMs: Long
    ): GeneratedImageResult {
        val outputBitmap = withContext(Dispatchers.IO) {
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
        } ?: throw IllegalStateException("Could not decode the generated image.")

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

        val w = outputBitmap.width
        val h = outputBitmap.height
        if (!outputBitmap.isRecycled) {
            runCatching { outputBitmap.recycle() }
        }

        return GeneratedImageResult(
            filePath = savedFile.absolutePath,
            width = w,
            height = h,
            modelUsed = modelUsed,
            durationMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        )
    }

    private fun ImageAspectOption.toFluxDimensions(): Pair<Int, Int> = when (this) {
        // 640px base gives crisp quality while preserving free ZeroGPU quota for more photos.
        ImageAspectOption.SQUARE -> 640 to 640
        ImageAspectOption.PORTRAIT -> 576 to 768
        ImageAspectOption.LANDSCAPE -> 768 to 448
        ImageAspectOption.TALL -> 448 to 768
    }

    private fun ImageAspectOption.toHordeDimensions(): Pair<Int, Int> = when (this) {
        // Multiples of 64 kept within 512x512 total pixel budget for zero-kudos anonymous tier.
        ImageAspectOption.SQUARE -> 512 to 512
        ImageAspectOption.PORTRAIT -> 448 to 576
        ImageAspectOption.LANDSCAPE -> 576 to 320
        ImageAspectOption.TALL -> 320 to 576
    }

    private suspend fun submitAsyncJobWithRetry(
        promptText: String,
        width: Int,
        height: Int,
        sourceImageBase64: String?,
        preferredModels: List<String>,
        hordeApiKey: String,
        onStatusUpdate: (String) -> Unit
    ): String {
        var attempts = 0
        val maxAttempts = 4
        var currentModels = preferredModels
        var currentSteps = 20
        while (true) {
            attempts++
            try {
                return submitAsyncJob(
                    promptText = promptText,
                    width = width,
                    height = height,
                    sourceImageBase64 = sourceImageBase64,
                    preferredModels = currentModels,
                    hordeApiKey = hordeApiKey,
                    steps = currentSteps
                )
            } catch (e: Exception) {
                val msg = e.message ?: ""
                val isKudosBudget = msg.contains("KudosUpfront", ignoreCase = true) ||
                    msg.contains("heavy demand", ignoreCase = true) ||
                    msg.contains("kudos", ignoreCase = true)
                val isTransientBusy = msg.contains("429") || msg.contains("busy") ||
                    msg.contains("rate limit") || msg.contains("worker") ||
                    msg.contains("server returned") || msg.contains("TooManyPrompts", ignoreCase = true) ||
                    msg.contains("anonymous", ignoreCase = true)
                if (attempts < maxAttempts && isKudosBudget) {
                    currentModels = emptyList()
                    currentSteps = 16
                    onStatusUpdate("Adjusting for free tier ($attempts/$maxAttempts)…")
                    delay(1_500L)
                } else if (attempts < maxAttempts && isTransientBusy) {
                    onStatusUpdate("Free queue busy, retrying ($attempts/$maxAttempts)…")
                    delay(4_500L * attempts)
                } else {
                    throw e
                }
            }
        }
    }

    private suspend fun submitAsyncJob(
        promptText: String,
        width: Int,
        height: Int,
        sourceImageBase64: String?,
        preferredModels: List<String>,
        hordeApiKey: String,
        steps: Int = 20
    ): String = withContext(Dispatchers.IO) {
        val params = JSONObject().apply {
            put("sampler_name", "k_euler_a")
            put("cfg_scale", 7.0)
            put("width", width)
            put("height", height)
            put("steps", steps)
            put("n", 1)
            if (sourceImageBase64 != null) {
                put("denoising_strength", 0.65)
            }
        }

        val payload = JSONObject().apply {
            put("prompt", promptText)
            put("params", params)
            if (preferredModels.isNotEmpty()) {
                put("models", JSONArray(preferredModels))
            }
            put("nsfw", false)
            put("censor_nsfw", true)
            put("r2", true)
            put("shared", false)
            if (sourceImageBase64 != null) {
                put("source_image", sourceImageBase64)
                put("source_processing", "img2img")
            }
        }

        val conn = (URL("$AI_HORDE_BASE/generate/async").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 20_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("apikey", hordeApiKey)
            setRequestProperty("Client-Agent", CLIENT_AGENT)
        }

        try {
            conn.outputStream.use { os ->
                os.write(payload.toString().toByteArray(Charsets.UTF_8))
            }
            val code = conn.responseCode
            val body = readStreamText(if (code in 200..299) conn.inputStream else conn.errorStream)
            if (code !in 200..299) {
                val errMsg = extractErrorMessage(body, code)
                throw IllegalStateException(errMsg)
            }
            val json = JSONObject(body)
            val id = json.optString("id", "")
            if (id.isBlank()) {
                throw IllegalStateException("Free image server did not return a job ID.")
            }
            id
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun fetchJobCheck(jobId: String): JSONObject = withContext(Dispatchers.IO) {
        val conn = (URL("$AI_HORDE_BASE/generate/check/$jobId").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Client-Agent", CLIENT_AGENT)
        }
        try {
            val code = conn.responseCode
            val body = readStreamText(if (code in 200..299) conn.inputStream else conn.errorStream)
            if (code !in 200..299) {
                throw IllegalStateException(extractErrorMessage(body, code))
            }
            JSONObject(body)
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun fetchJobStatusWithRetry(jobId: String, hordeApiKey: String): JSONObject {
        var attempt = 0
        while (true) {
            attempt++
            try {
                return fetchJobStatus(jobId, hordeApiKey)
            } catch (e: Exception) {
                if (attempt >= 3) throw e
                delay(3_000L * attempt)
            }
        }
    }

    private suspend fun fetchJobStatus(jobId: String, hordeApiKey: String): JSONObject = withContext(Dispatchers.IO) {
        val conn = (URL("$AI_HORDE_BASE/generate/status/$jobId").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("apikey", hordeApiKey)
            setRequestProperty("Client-Agent", CLIENT_AGENT)
        }
        try {
            val code = conn.responseCode
            val body = readStreamText(if (code in 200..299) conn.inputStream else conn.errorStream)
            if (code !in 200..299) {
                throw IllegalStateException(extractErrorMessage(body, code))
            }
            JSONObject(body)
        } finally {
            conn.disconnect()
        }
    }

    private fun downloadBytes(urlString: String): ByteArray {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 25_000
            instanceFollowRedirects = true
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Failed to download generated image (HTTP $code).")
            }
            conn.inputStream.use { it.readBytes() }
        } finally {
            conn.disconnect()
        }
    }

    private fun cancelJobBestEffort(jobId: String, hordeApiKey: String) {
        runCatching {
            val conn = (URL("$AI_HORDE_BASE/generate/status/$jobId").openConnection() as HttpURLConnection).apply {
                requestMethod = "DELETE"
                connectTimeout = 4_000
                readTimeout = 4_000
                setRequestProperty("apikey", hordeApiKey)
                setRequestProperty("Client-Agent", CLIENT_AGENT)
            }
            conn.responseCode
            conn.disconnect()
        }
    }

    private fun encodeInputBitmapBase64(path: String, targetW: Int, targetH: Int): String? {
        val file = File(path)
        if (!file.exists()) return null
        val decoded = runCatching { BitmapFactory.decodeFile(path) }.getOrNull() ?: return null
        return try {
            val scaled = Bitmap.createScaledBitmap(decoded, targetW, targetH, true)
            try {
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 88, out)
                Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            } finally {
                if (scaled !== decoded && !scaled.isRecycled) {
                    scaled.recycle()
                }
            }
        } finally {
            if (!decoded.isRecycled) {
                decoded.recycle()
            }
        }
    }

    private fun readStreamText(stream: java.io.InputStream?): String {
        if (stream == null) return ""
        return stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    private fun extractErrorMessage(body: String, httpCode: Int): String {
        val parsed = runCatching { JSONObject(body) }.getOrNull()
        val msg = parsed?.optString("message", "")?.takeIf { it.isNotBlank() }
        val rc = parsed?.optString("rc", "")?.takeIf { it.isNotBlank() }
        if (httpCode == 429) {
            return "Free image queue is busy right now (rate limit). Please wait a few seconds and try again."
        }
        return when {
            msg != null && rc != null -> "$msg ($rc)"
            msg != null -> msg
            else -> {
                Log.w(TAG, "AI Horde HTTP $httpCode: $body")
                "Free image server returned HTTP $httpCode. Please try again."
            }
        }
    }
}
