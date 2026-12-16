package com.sanatanai.android.ui.welcome

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import com.sanatanai.android.ui.LocalStrings
import com.sanatanai.android.ui.common.Logo
import com.sanatanai.android.ui.common.SacredButton
import com.sanatanai.android.ui.common.Wordmark
import com.sanatanai.android.ui.common.dawnGlow
import com.sanatanai.android.ui.common.entrance
import com.sanatanai.android.ui.common.privacyUrl
import com.sanatanai.android.ui.common.sanatanSegmentedColors
import com.sanatanai.android.ui.common.termsUrl

/** First launch: pick a language and accept the terms before signing in. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WelcomeScreen(language: String, onLanguage: (String) -> Unit, onAgree: () -> Unit) {
    val strings = LocalStrings.current
    var agreed by rememberSaveable { mutableStateOf(false) }
    val primary = MaterialTheme.colorScheme.primary
    val linkStyle = TextLinkStyles(SpanStyle(color = primary, textDecoration = TextDecoration.Underline))

    val legal = buildAnnotatedString {
        append(strings.agreePrefix)
        withLink(LinkAnnotation.Url(termsUrl(language), linkStyle)) { append(strings.termsLink) }
        append(strings.agreeAnd)
        withLink(LinkAnnotation.Url(privacyUrl(language), linkStyle)) { append(strings.privacyLink) }
        append(strings.agreeSuffix)
    }

    Column(
        Modifier
            .fillMaxSize()
            .dawnGlow()
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 28.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(40.dp))
        Column(Modifier.entrance(0), horizontalAlignment = Alignment.CenterHorizontally) {
            Logo(size = 72.dp)
            Spacer(Modifier.height(20.dp))
            Wordmark(strings.appName, style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(
                strings.tagline,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(48.dp))

        Column(
            Modifier.widthIn(max = 420.dp).entrance(1),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(strings.welcomeTitle, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Text(
                strings.welcomeSubtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                strings.chooseLanguage,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = language == "en",
                    onClick = { onLanguage("en") },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    colors = sanatanSegmentedColors(),
                ) { Text("English") }
                SegmentedButton(
                    selected = language == "hi",
                    onClick = { onLanguage("hi") },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    colors = sanatanSegmentedColors(),
                ) { Text("हिन्दी") }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = agreed,
                    onCheckedChange = { agreed = it },
                    colors = CheckboxDefaults.colors(checkedColor = primary),
                )
                Text(legal, style = MaterialTheme.typography.bodySmall)
            }
            SacredButton(onClick = onAgree, enabled = agreed, modifier = Modifier.fillMaxWidth()) {
                Text(strings.agreeAndContinue, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
