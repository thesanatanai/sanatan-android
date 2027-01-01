package com.sanatanai.main.ui.common

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.util.Base64

private const val PNG_URL = "data:image/png;base64,"

/**
 * Keeps the picture of a shloka card and returns it ready to share. The reply page draws it (web/src/capture.ts),
 * so it looks like the card on screen, and hands it over as a PNG `data:` URL. Call off the main thread.
 */
fun shlokaImage(context: Context, dataUrl: String): Uri {
    require(dataUrl.startsWith(PNG_URL)) { "No picture" }
    val file = sharedFile(context, "shloka.png")
    file.writeBytes(Base64.getDecoder().decode(dataUrl.substring(PNG_URL.length)))
    return sharedUri(context, file)
}

/** Opens the system share sheet for an image from [shlokaImage]. */
fun shareImage(context: Context, uri: Uri, title: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("image/png")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(null, uri)
    context.startActivity(Intent.createChooser(send, title))
}
