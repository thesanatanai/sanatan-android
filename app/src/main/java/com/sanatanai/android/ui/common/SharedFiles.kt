package com.sanatanai.android.ui.common

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/** The one cache folder other apps may be given a file from (res/xml/file_paths.xml). */
fun sharedFile(context: Context, name: String): File =
    File(File(context.cacheDir, "shared").apply { mkdirs() }, name)

fun sharedUri(context: Context, file: File): Uri =
    FileProvider.getUriForFile(context, "${context.packageName}.files", file)

/** Where the camera writes the next photo. Earlier photos have been read by now, so they go. */
fun newPhotoUri(context: Context): Uri {
    val file = sharedFile(context, "photo-${System.currentTimeMillis()}.jpg")
    file.parentFile?.listFiles()?.filter { it.name.startsWith("photo-") }?.forEach { it.delete() }
    return sharedUri(context, file)
}
