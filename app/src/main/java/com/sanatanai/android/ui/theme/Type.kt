package com.sanatanai.android.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.sanatanai.android.R

/** The interface face: clean, even and easy to read at small sizes. */
val Manrope = FontFamily(
    Font(R.font.manrope_regular, FontWeight.Normal),
    Font(R.font.manrope_medium, FontWeight.Medium),
    Font(R.font.manrope_semibold, FontWeight.SemiBold),
    Font(R.font.manrope_bold, FontWeight.Bold),
)

/**
 * The Seasons is the brand's display serif. It is reserved for the few places that should feel
 * premium: the wordmark, greetings, page titles, headings in replies and shlokas.
 */
val TheSeasons = FontFamily(
    Font(R.font.the_seasons_light, FontWeight.Light),
    Font(R.font.the_seasons_regular, FontWeight.Normal),
    Font(R.font.the_seasons_bold, FontWeight.Bold),
    Font(R.font.the_seasons_italic, FontWeight.Normal, FontStyle.Italic),
)

/** Hindi interface face: Noto Sans Devanagari, which also carries Latin so mixed text stays even. */
val NotoSansDevanagari = FontFamily(
    Font(R.font.noto_sans_devanagari_regular, FontWeight.Normal),
    Font(R.font.noto_sans_devanagari_medium, FontWeight.Medium),
    Font(R.font.noto_sans_devanagari_semibold, FontWeight.SemiBold),
    Font(R.font.noto_sans_devanagari_bold, FontWeight.Bold),
)

/** Hindi display face, standing in for The Seasons (which has no Devanagari) and used for shlokas. */
val NotoSerifDevanagari = FontFamily(
    Font(R.font.noto_serif_devanagari_regular, FontWeight.Normal),
    Font(R.font.noto_serif_devanagari_bold, FontWeight.Bold),
)

/**
 * Display and headline roles use The Seasons; everything else uses Manrope. In Hindi the same
 * roles use Noto Serif and Noto Sans Devanagari, with taller lines because Devanagari needs room
 * for its headline bar and vowel marks.
 */
internal fun sanatanTypography(hindi: Boolean): Typography {
    val displayFamily = if (hindi) NotoSerifDevanagari else TheSeasons
    val uiFamily = if (hindi) NotoSansDevanagari else Manrope
    val lines = if (hindi) 1.15f else 1f

    fun display(size: Int, line: Int) = TextStyle(
        fontFamily = displayFamily,
        fontWeight = FontWeight.Normal,
        fontSize = size.sp,
        lineHeight = (line * lines).sp,
        letterSpacing = 0.sp,
    )

    fun ui(size: Int, line: Int, weight: FontWeight) = TextStyle(
        fontFamily = uiFamily,
        fontWeight = weight,
        fontSize = size.sp,
        lineHeight = (line * lines).sp,
        letterSpacing = 0.sp,
    )

    return Typography(
        displayLarge = display(52, 58),
        displayMedium = display(44, 50),
        displaySmall = display(38, 44),
        headlineLarge = display(34, 40),
        headlineMedium = display(30, 36),
        headlineSmall = display(25, 31),
        titleLarge = display(22, 28),
        titleMedium = ui(16, 22, FontWeight.SemiBold),
        titleSmall = ui(14, 20, FontWeight.SemiBold),
        bodyLarge = ui(16, 26, FontWeight.Normal),
        bodyMedium = ui(14, 22, FontWeight.Normal),
        bodySmall = ui(12, 18, FontWeight.Normal),
        labelLarge = ui(14, 20, FontWeight.SemiBold),
        labelMedium = ui(12, 16, FontWeight.SemiBold),
        labelSmall = ui(11, 16, FontWeight.Medium),
    )
}
