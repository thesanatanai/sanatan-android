package com.sanatanai.android.data

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Base64
import com.sanatanai.android.core.attachmentType
import com.sanatanai.android.core.fitWithin
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

const val MAX_ATTACHMENTS = 3
const val MAX_ATTACHMENT_BYTES = 4_000_000
private const val MAX_IMAGE_SIDE = 2048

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
            var name = "file"
            var size = -1L
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { name = c.getString(it) ?: name }
                    c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { size = c.getLong(it) }
                }
            }
            val mime = attachmentType(resolver.getType(uri).orEmpty(), name)
                ?: return@withContext AttachmentResult.Unsupported
            // Camera photos are far over the limit, so large images are made smaller before it is checked.
            if (mime.startsWith("image/")) {
                shrink(uri, size)?.let { jpeg ->
                    if (jpeg.size > MAX_ATTACHMENT_BYTES) return@withContext AttachmentResult.TooLarge
                    val renamed = name.substringBeforeLast('.') + ".jpg"
                    val data = Base64.encodeToString(jpeg, Base64.NO_WRAP)
                    return@withContext AttachmentResult.Ok(Attachment(renamed, "image/jpeg", data))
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
        } catch (e: OutOfMemoryError) {
            AttachmentResult.Failed
        }
    }

    /** The image as a smaller JPEG, or null when it can be sent as it is or cannot be decoded here. */
    private fun shrink(uri: Uri, size: Long): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val long = maxOf(bounds.outWidth, bounds.outHeight)
        if (long <= 0) return null
        if (long <= MAX_IMAGE_SIDE && size in 0..MAX_ATTACHMENT_BYTES.toLong()) return null

        val bitmap = decodeScaled(uri, long) ?: return null
        // JPEG has no transparency: without a white page it would turn black.
        val flat = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        Canvas(flat).apply {
            drawColor(Color.WHITE)
            drawBitmap(bitmap, 0f, 0f, null)
        }
        bitmap.recycle()

        var jpeg = ByteArray(0)
        for (quality in intArrayOf(85, 70, 55)) {
            val out = ByteArrayOutputStream()
            flat.compress(Bitmap.CompressFormat.JPEG, quality, out)
            jpeg = out.toByteArray()
            if (jpeg.size <= MAX_ATTACHMENT_BYTES) break
        }
        flat.recycle()
        return jpeg
    }

    /** Decodes upright (cameras often only note the rotation) with the long side within the limit. */
    private fun decodeScaled(uri: Uri, long: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val (width, height) = fitWithin(info.size.width, info.size.height, MAX_IMAGE_SIDE)
                decoder.setTargetSize(width, height)
            }
        }
        var sample = 1
        while (long / (sample * 2) >= MAX_IMAGE_SIDE) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
        val orientation = resolver.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }
        val (width, _) = fitWithin(decoded.width, decoded.height, MAX_IMAGE_SIDE)
        val matrix = Matrix().apply {
            val scale = width.toFloat() / decoded.width
            setScale(scale, scale)
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
            }
        }
        return Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    }
}
