package com.example.ai

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Zero-permission helpers for saving AI-generated photos to the device gallery
 * and sharing them through Android's system share sheet.
 */
object ImageExportHelper {

    suspend fun saveToGallery(context: Context, filePath: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val source = File(filePath)
                require(source.exists()) { "Image file is no longer available locally." }

                val fileName = "LoomChat_${System.currentTimeMillis()}.png"
                val resolver = context.contentResolver

                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(
                            MediaStore.Images.Media.RELATIVE_PATH,
                            "${Environment.DIRECTORY_PICTURES}/LoomChat"
                        )
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                }

                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: error("Could not create gallery entry on this device.")

                try {
                    resolver.openOutputStream(uri)?.use { out ->
                        source.inputStream().use { input ->
                            input.copyTo(out)
                        }
                    } ?: error("Could not open gallery output stream.")

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val done = ContentValues().apply {
                            put(MediaStore.Images.Media.IS_PENDING, 0)
                        }
                        resolver.update(uri, done, null, null)
                    }
                    "Saved to Pictures/LoomChat"
                } catch (e: Exception) {
                    runCatching { resolver.delete(uri, null, null) }
                    throw e
                }
            }
        }

    fun shareImage(context: Context, filePath: String, prompt: String): Result<Unit> =
        runCatching {
            val source = File(filePath)
            require(source.exists()) { "Image file is no longer available locally." }
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                source
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                if (prompt.isNotBlank()) {
                    putExtra(Intent.EXTRA_TEXT, prompt)
                }
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(intent, "Share photo").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
        }
}
