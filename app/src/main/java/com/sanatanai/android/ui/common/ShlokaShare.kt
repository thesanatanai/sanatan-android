package com.sanatanai.android.ui.common

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.sanatanai.android.core.stripMarks

private const val WIDTH = 1080
private const val PAD = 90
private const val GAP = 56
private const val FOOTER = 110
private const val MAX_HEIGHT = 6000
private const val SAFFRON = 0xFFFF9933.toInt()

/** Draws the shloka card, with the app's name, and returns it ready to share. Call off the main thread. */
fun shlokaImage(context: Context, heading: String, shloka: String, meaning: String): Uri {
    fun layout(text: String, size: Float, color: Int, bold: Boolean): StaticLayout {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = Typeface.create(Typeface.SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, WIDTH - PAD * 2)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(0f, 1.3f)
            .build()
    }

    val blocks = listOfNotNull(
        stripMarks(heading).takeIf { it.isNotBlank() }?.let { layout(it, 46f, SAFFRON, true) },
        shloka.takeIf { it.isNotBlank() }?.let { layout(it, 52f, 0xFFFFF7ED.toInt(), false) },
        stripMarks(meaning).takeIf { it.isNotBlank() }?.let { layout(it, 36f, 0xFFD6C7B8.toInt(), false) },
    )
    val text = blocks.sumOf { it.height + GAP } - GAP
    val height = (text + PAD * 2 + FOOTER).coerceIn(WIDTH, MAX_HEIGHT)
    val bitmap = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val fill = Paint().apply {
        shader = LinearGradient(0f, 0f, WIDTH.toFloat(), height.toFloat(), 0xFF3A220F.toInt(), 0xFF140D08.toInt(), Shader.TileMode.CLAMP)
    }
    canvas.drawRect(0f, 0f, WIDTH.toFloat(), height.toFloat(), fill)
    canvas.drawRect(0f, 0f, 14f, height.toFloat(), Paint().apply { color = SAFFRON })

    var y = ((height - FOOTER - text) / 2).coerceAtLeast(PAD).toFloat()
    for (block in blocks) {
        canvas.save()
        canvas.translate(PAD.toFloat(), y)
        block.draw(canvas)
        canvas.restore()
        y += block.height + GAP
    }
    val footer = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = SAFFRON
        textSize = 32f
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    canvas.drawText("Sanatan AI \u00b7 sanatan.shivam.click", WIDTH / 2f, height - 50f, footer)

    val file = sharedFile(context, "shloka.png")
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    bitmap.recycle()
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
