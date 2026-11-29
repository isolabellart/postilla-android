package com.darkwisp.app.util

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream

object MediaDownloader {
    private const val MAX_MEDIA_BYTES = 200L * 1024L * 1024L

    private val mimeTypes = mapOf(
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "png" to "image/png",
        "gif" to "image/gif",
        "webp" to "image/webp",
        "mp4" to "video/mp4",
        "mov" to "video/quicktime",
        "webm" to "video/webm"
    )

    private val httpClient
        get() = com.darkwisp.app.relay.HttpClientFactory.getDownloadClient()

    private fun copyBounded(input: InputStream, output: OutputStream, maxBytes: Long = MAX_MEDIA_BYTES) {
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) error("File exceeds the 200 MB download limit")
            output.write(buffer, 0, read)
        }
    }

    suspend fun downloadMedia(context: Context, url: String) {
        try {
            withContext(Dispatchers.IO) {
                val parsedUrl = url.toHttpUrlOrNull() ?: error("Invalid media URL")
                require(com.darkwisp.app.relay.HttpClientFactory.isAllowedHttpUrl(parsedUrl)) {
                    "Media URL must use HTTPS"
                }
                val request = Request.Builder().url(parsedUrl).build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) error("Download failed: ${response.code}")
                    val responseMimeType = response.header("Content-Type")?.substringBefore(';')?.trim()
                    val body = response.body ?: error("Empty response")
                    if (body.contentLength() > MAX_MEDIA_BYTES) {
                        error("File exceeds the 200 MB download limit")
                    }

                    val rawSegment = parsedUrl.pathSegments.lastOrNull()?.takeIf { it.isNotBlank() } ?: "download"
                    val sanitizedBase = rawSegment
                        .replace(Regex("[^A-Za-z0-9._-]"), "_")
                        .trimStart('.')
                        .take(100)
                        .ifBlank { "download" }
                    val ext = sanitizedBase.substringAfterLast('.', "").lowercase()
                    val mimeType = mimeTypes[ext] ?: responseMimeType ?: "application/octet-stream"
                    val fileName = if (ext.isEmpty() || ext == sanitizedBase) {
                        val guessedExt = mimeTypes.entries.firstOrNull { it.value == mimeType }?.key ?: "bin"
                        "$sanitizedBase.$guessedExt"
                    } else sanitizedBase

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                        val values = ContentValues().apply {
                            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                            put(MediaStore.MediaColumns.IS_PENDING, 1)
                        }
                        val uri = context.contentResolver.insert(collection, values)
                            ?: error("Failed to create MediaStore entry")
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            body.byteStream().use { input -> copyBounded(input, out) }
                        } ?: error("Failed to open output stream")
                        values.clear()
                        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                        context.contentResolver.update(uri, values, null, null)
                    } else {
                        @Suppress("DEPRECATION")
                        val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                        dir.mkdirs()
                        val file = File(dir, fileName)
                        FileOutputStream(file).use { out ->
                            body.byteStream().use { input -> copyBounded(input, out) }
                        }
                    }
                }
            }

            withContext(Dispatchers.Main) {
                Toast.makeText(context, "Saved to Downloads", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            withContext(Dispatchers.Main) {
                Toast.makeText(context, "Download failed: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    suspend fun saveImageBytes(context: Context, bytes: ByteArray, format: String) {
        try {
            val fileName = "wisp_image_${System.currentTimeMillis()}.$format"
            val mimeType = "image/$format"

            withContext(Dispatchers.IO) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                        put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                        put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES)
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                    val uri = context.contentResolver.insert(collection, values)
                        ?: error("Failed to create MediaStore entry")
                    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    values.clear()
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    context.contentResolver.update(uri, values, null, null)
                } else {
                    @Suppress("DEPRECATION")
                    val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
                    dir.mkdirs()
                    val file = File(dir, fileName)
                    FileOutputStream(file).use { it.write(bytes) }
                }
            }

            withContext(Dispatchers.Main) {
                Toast.makeText(context, "Saved to Pictures", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            withContext(Dispatchers.Main) {
                Toast.makeText(context, "Save failed: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
