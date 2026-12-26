package com.sanatanai.android.core

private val IMAGES = setOf("image/png", "image/jpeg", "image/webp", "image/heic", "image/heif")

/**
 * The type to send a file as, or null when the API cannot take it. JSON goes as plain text, as the website
 * sends it. Some file providers only say "binary" for a .json file, so its name decides then.
 */
fun attachmentType(mimeType: String, name: String): String? {
    val mime = mimeType.lowercase()
    val json = mime == "application/json" ||
        ((mime.isEmpty() || mime == "application/octet-stream") && name.endsWith(".json", ignoreCase = true))
    return when {
        json -> "text/plain"
        mime.startsWith("text/") || mime == "application/pdf" || mime in IMAGES -> mime
        else -> null
    }
}
