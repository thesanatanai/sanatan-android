package com.sanatanai.android.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import com.sanatanai.android.core.TokenType

/** The colours of syntax highlighting. Comments are also set in italics. */
@Immutable
class CodePalette(colors: Map<TokenType, Color>) {
    private val styles: Map<TokenType, SpanStyle> = TokenType.entries.associateWith { type ->
        SpanStyle(
            color = colors[type] ?: Color.Unspecified,
            fontStyle = if (type == TokenType.Comment) FontStyle.Italic else null,
        )
    }

    fun style(type: TokenType): SpanStyle = styles.getValue(type)
}

// Tuned for the white card (light) and the dark brown card (dark) that code blocks sit on.
private val LightCode = CodePalette(
    mapOf(
        TokenType.Keyword to Color(0xFFA626A4),
        TokenType.Type to Color(0xFF8A5700),
        TokenType.Constant to Color(0xFFB45309),
        TokenType.Builtin to Color(0xFF0369A1),
        TokenType.Function to Color(0xFF2F5FD0),
        TokenType.Variable to Color(0xFFC2410C),
        TokenType.Property to Color(0xFFB91C1C),
        TokenType.Attribute to Color(0xFFB45309),
        TokenType.Tag to Color(0xFFB91C1C),
        TokenType.String to Color(0xFF3F7D20),
        TokenType.Number to Color(0xFFB45309),
        TokenType.Comment to Color(0xFF7A7F89),
        TokenType.Operator to Color(0xFF0F766E),
        TokenType.Punctuation to Color(0xFF6B7280),
        TokenType.Annotation to Color(0xFF8A5700),
        TokenType.Meta to Color(0xFF6D4FC4),
        TokenType.Inserted to Color(0xFF1A7F37),
        TokenType.Deleted to Color(0xFFCF222E),
    ),
)

private val DarkCode = CodePalette(
    mapOf(
        TokenType.Keyword to Color(0xFFC678DD),
        TokenType.Type to Color(0xFFE5C07B),
        TokenType.Constant to Color(0xFFD19A66),
        TokenType.Builtin to Color(0xFF4DB5E8),
        TokenType.Function to Color(0xFF61AFEF),
        TokenType.Variable to Color(0xFFE5906B),
        TokenType.Property to Color(0xFFE06C75),
        TokenType.Attribute to Color(0xFFD19A66),
        TokenType.Tag to Color(0xFFE06C75),
        TokenType.String to Color(0xFF98C379),
        TokenType.Number to Color(0xFFD19A66),
        TokenType.Comment to Color(0xFF7F848E),
        TokenType.Operator to Color(0xFF56B6C2),
        TokenType.Punctuation to Color(0xFF9DA5B4),
        TokenType.Annotation to Color(0xFFE5C07B),
        TokenType.Meta to Color(0xFFB59CF0),
        TokenType.Inserted to Color(0xFF98C379),
        TokenType.Deleted to Color(0xFFE06C75),
    ),
)

/** The syntax colours for the current theme. */
@Composable
fun rememberCodePalette(): CodePalette {
    val dark = isDarkColors()
    return remember(dark) { if (dark) DarkCode else LightCode }
}
