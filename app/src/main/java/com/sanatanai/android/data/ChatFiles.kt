package com.sanatanai.android.data

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The API takes no larger body than this. */
const val MAX_CHAT_FILE_BYTES = 20 * 1024 * 1024

/** Reads and writes exported chats, in the places the person picks. */
class ChatFiles(private val resolver: ContentResolver) {

    /** The file's bytes, or null when it is too large to import. */
    suspend fun read(uri: Uri): ByteArray? = withContext(Dispatchers.IO) {
        val input = resolver.openInputStream(uri) ?: throw IOException("Cannot open $uri")
        input.use {
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val n = it.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                if (out.size() > MAX_CHAT_FILE_BYTES) return@withContext null
            }
            out.toByteArray()
        }
    }

    suspend fun write(uri: Uri, content: String) = withContext(Dispatchers.IO) {
        // "wt" empties a file that is being replaced.
        val output = resolver.openOutputStream(uri, "wt") ?: throw IOException("Cannot open $uri")
        output.use { it.write(content.toByteArray()) }
    }

    /** Removes a file the picker created that nothing could be written to. */
    suspend fun discard(uri: Uri) = withContext(Dispatchers.IO) {
        try {
            DocumentsContract.deleteDocument(resolver, uri)
        } catch (e: Exception) {
            // Some providers cannot delete; an empty file is then left behind.
        }
    }
}
