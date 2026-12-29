package com.sanatanai.main.ui.common

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.SegmentedButtonColors
import androidx.compose.runtime.Composable
import com.sanatanai.main.ui.theme.cardColor
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sanatanai.main.BuildConfig
import com.sanatanai.main.R

@Composable
fun Logo(size: Dp = 96.dp, modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.logo),
        contentDescription = null,
        modifier = modifier.size(size),
    )
}

/** The Google "G" and a label, for every button that signs in or verifies with Google. */
@Composable
fun GoogleButtonLabel(text: String) {
    Image(painterResource(R.drawable.ic_google), contentDescription = null, modifier = Modifier.size(20.dp))
    Spacer(Modifier.width(12.dp))
    Text(text, style = MaterialTheme.typography.labelLarge)
}

/** Outlined fields: a quiet hairline that turns saffron on focus. */
@Composable
fun sanatanFieldColors(): TextFieldColors {
    val colors = MaterialTheme.colorScheme
    return OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colors.primary,
        unfocusedBorderColor = colors.outlineVariant,
        focusedContainerColor = cardColor(),
        unfocusedContainerColor = cardColor(),
        focusedLabelColor = colors.primary,
        cursorColor = colors.primary,
    )
}

/** Segmented choices with a soft saffron tint for the selected option. */
@ExperimentalMaterial3Api
@Composable
fun sanatanSegmentedColors(): SegmentedButtonColors {
    val colors = MaterialTheme.colorScheme
    return SegmentedButtonDefaults.colors(
        activeContainerColor = colors.primary.copy(alpha = 0.12f),
        activeContentColor = colors.primary,
        activeBorderColor = colors.primary.copy(alpha = 0.5f),
        inactiveContainerColor = Color.Transparent,
        inactiveContentColor = colors.onSurfaceVariant,
        inactiveBorderColor = colors.outlineVariant,
    )
}

/** Copies [text]. Android 13 and newer confirm it themselves; on older versions a toast says [confirmation]. */
fun Context.copyToClipboard(text: String, confirmation: String? = null) {
    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("Sanatan AI", text))
    if (confirmation != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(this, confirmation, Toast.LENGTH_SHORT).show()
    }
}

/** The website's legal pages. They exist in English and Hindi. */
fun termsUrl(language: String): String =
    BuildConfig.SITE_URL.trimEnd('/') + if (language == "hi") "/terms/hi" else "/terms"

fun privacyUrl(language: String): String =
    BuildConfig.SITE_URL.trimEnd('/') + if (language == "hi") "/privacy/hi" else "/privacy"

/** The website's Panchang calendar and Bhagavad Gita viewer, the same pages the web app links to. */
const val CALENDAR_URL = "https://calendar.shivam.click"
const val GITA_URL = "https://shivamsharma999.github.io/gita"

/**
 * Opens [url] in the browser. Returns false when the phone has nothing that can open it.
 * These addresses are not on `sanatan.shivam.click`, so they can never come back to this app.
 */
fun Context.openInBrowser(url: String): Boolean =
    try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    }
