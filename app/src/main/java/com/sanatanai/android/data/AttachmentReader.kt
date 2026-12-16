package com.sanatanai.android.data

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

const val MAX_ATTACHMENTS = 3
const val MAX_ATTACHMENT_BYTES = 4_000_000

sealed interface AttachmentResult {
    data class Ok(val attachment: Attachment) : AttachmentResult
    data object TooLarge : AttachmentResult
    data object Unsupported : AttachmentResult
    data object Failed : AttachmentResult
}

/** Reads a file the person picked and prepares it for the API (base64, limited in size and type). */
class AttachmentReader(private val resolver: ContentResolver) {

    suspend fun read(uri: Uri): AttachmentResult = withContext(Dispatchers.IO) {
        try {
            val mime = resolver.getType(uri)?.lowercase().orEmpty()
            if (!isSupported(mime)) return@withContext AttachmentResult.Unsupported

            var name = "file"
            var size = -1L
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { name = c.getString(it) ?: name }
                    c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { size = c.getLong(it) }
                }
            }
            if (size > MAX_ATTACHMENT_BYTES) return@withContext AttachmentResult.TooLarge

            val bytes = resolver.openInputStream(uri)?.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    if (out.size() > MAX_ATTACHMENT_BYTES) return@withContext AttachmentResult.TooLarge
                }
                out.toByteArray()
            } ?: return@withContext AttachmentResult.Failed

            AttachmentResult.Ok(Attachment(name, mime, Base64.encodeToString(bytes, Base64.NO_WRAP)))
        } catch (e: IOException) {
            AttachmentResult.Failed
        } catch (e: SecurityException) {
            AttachmentResult.Failed
        }
    }

    private fun isSupported(mime: String) =
        mime.startsWith("text/") || mime == "application/pdf" || mime in SUPPORTED_IMAGES

    private companion object {
        val SUPPORTED_IMAGES = setOf("image/png", "image/jpeg", "image/webp", "image/heic", "image/heif")
    }
}
