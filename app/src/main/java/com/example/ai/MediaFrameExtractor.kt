package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class ExtractedVideoMedia(
    val framePaths: List<String>,
    val durationMs: Long
)

/**
 * Prepares photos and sampled video keyframes locally in cacheDir/media/
 * with memory-safe downscaling for on-device multimodal LiteRT-LM inference.
 */
object MediaFrameExtractor {
    private const val MAX_IMAGE_DIM = 768
    private const val MAX_VIDEO_FRAME_DIM = 512
    private const val VIDEO_FRAME_COUNT = 3

    private fun mediaDir(context: Context): File =
        File(context.cacheDir, "media").apply { mkdirs() }

    suspend fun prepareImageFile(context: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            // First decode bounds only
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return@withContext Result.failure(IllegalArgumentException("Could not decode image dimensions."))
            }

            val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, MAX_IMAGE_DIM)
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = resolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return@withContext Result.failure(IllegalStateException("Could not read image data."))

            val scaled = scaleDownIfNeeded(decoded, MAX_IMAGE_DIM)
            val outFile = File(mediaDir(context), "img_${UUID.randomUUID()}.jpg")
            FileOutputStream(outFile).use { fos ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 82, fos)
                fos.flush()
            }
            if (scaled !== decoded) decoded.recycle()
            scaled.recycle()

            Result.success(outFile.absolutePath)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun extractVideoKeyframes(context: Context, uri: Uri): Result<ExtractedVideoMedia> =
        withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            val savedPaths = mutableListOf<String>()
            try {
                retriever.setDataSource(context, uri)
                val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L

                val samplePointsMs: List<Long> = if (durationMs > 1200L) {
                    listOf(
                        (durationMs * 0.12).toLong(),
                        (durationMs * 0.50).toLong(),
                        (durationMs * 0.85).toLong()
                    )
                } else {
                    listOf(0L)
                }

                val dir = mediaDir(context)
                for ((idx, timeMs) in samplePointsMs.take(VIDEO_FRAME_COUNT).withIndex()) {
                    val frame = retriever.getFrameAtTime(
                        timeMs * 1000L,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                    ) ?: continue
                    val scaled = scaleDownIfNeeded(frame, MAX_VIDEO_FRAME_DIM)
                    val outFile = File(dir, "vid_${UUID.randomUUID()}_$idx.jpg")
                    FileOutputStream(outFile).use { fos ->
                        scaled.compress(Bitmap.CompressFormat.JPEG, 78, fos)
                        fos.flush()
                    }
                    if (scaled !== frame) frame.recycle()
                    scaled.recycle()
                    savedPaths.add(outFile.absolutePath)
                }

                if (savedPaths.isEmpty()) {
                    return@withContext Result.failure(IllegalStateException("Could not extract frames from this video."))
                }
                Result.success(ExtractedVideoMedia(savedPaths, durationMs))
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                runCatching { retriever.release() }
            }
        }

    fun formatDuration(durationMs: Long): String {
        val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
        val min = totalSec / 60L
        val sec = totalSec % 60L
        return if (min > 0) "${min}m ${sec}s" else "${sec}s"
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var inSampleSize = 1
        while (width / inSampleSize > maxDim * 2 || height / inSampleSize > maxDim * 2) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    private fun scaleDownIfNeeded(src: Bitmap, maxDim: Int): Bitmap {
        val maxSide = maxOf(src.width, src.height)
        if (maxSide <= maxDim) return src
        val ratio = maxDim.toFloat() / maxSide.toFloat()
        val w = (src.width * ratio).toInt().coerceAtLeast(1)
        val h = (src.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }
}
