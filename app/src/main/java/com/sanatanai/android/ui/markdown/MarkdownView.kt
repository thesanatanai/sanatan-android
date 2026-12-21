package com.sanatanai.android.ui.markdown

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.sanatanai.android.core.BadgeKind
import com.sanatanai.android.core.Block
import com.sanatanai.android.core.CellAlign
import com.sanatanai.android.core.Gita
import com.sanatanai.android.core.Inline
import com.sanatanai.android.core.InlineParser
import com.sanatanai.android.core.Markdown
import com.sanatanai.android.core.MathRun
import com.sanatanai.android.core.MathText
import com.sanatanai.android.core.MeterLevel
import com.sanatanai.android.core.MeterSpec
import com.sanatanai.android.core.SyntaxHighlighter
import com.sanatanai.android.core.TimelineItem
import com.sanatanai.android.core.fraction
import com.sanatanai.android.core.level
import com.sanatanai.android.core.plainText
import com.sanatanai.android.ui.LocalStrings
import com.sanatanai.android.ui.common.copyToClipboard
import com.sanatanai.android.ui.common.hairline
import com.sanatanai.android.ui.theme.CodePalette
import com.sanatanai.android.ui.theme.NotoSerifDevanagari
import com.sanatanai.android.ui.theme.cardColor
import com.sanatanai.android.ui.theme.rememberCodePalette
import com.sanatanai.android.ui.theme.successColor
import com.sanatanai.android.ui.theme.warningColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Draws a reply. [streaming] makes half-written Markdown look right while the text is still
 * arriving. [onChatButton] is called with the text of a tapped `<chat-btn>`.
 */
@Composable
fun MarkdownView(
    text: String,
    streaming: Boolean,
    onChatButton: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val blocks = remember(text, streaming) { Markdown.parse(text, streaming) }
    BlocksColumn(blocks, onChatButton, modifier)
}

@Composable
private fun BlocksColumn(blocks: List<Block>, onChatButton: (String) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        blocks.forEach { BlockView(it, onChatButton) }
    }
}

@Composable
private fun BlockView(block: Block, onChatButton: (String) -> Unit) {
    val type = MaterialTheme.typography
    when (block) {
        is Block.Heading -> {
            // Levels 1 and 2 are set in The Seasons; smaller headings stay in the interface face.
            val base = when (block.level) {
                1 -> type.headlineSmall
                2 -> type.titleLarge
                3 -> type.titleMedium
                else -> type.titleSmall
            }
            Box(Modifier.padding(top = if (block.level <= 2) 8.dp else 4.dp)) {
                ParagraphView(block.inlines, base, onChatButton)
            }
        }
        is Block.Paragraph -> ParagraphView(block.inlines, type.bodyLarge, onChatButton)
        is Block.CodeBlock -> CodeBlockView(block.language, block.code)
        is Block.MermaidBlock ->
            if (block.complete) MermaidView(block.code) else CodeBlockView("mermaid", block.code)
        // A formula still being written (no closing `$$` yet) is shown as source until it is complete.
        is Block.MathBlock ->
            if (block.complete) MathBlockView(block.latex) else CodeBlockView("latex", block.latex)
        is Block.Quote -> QuoteView(block.blocks, onChatButton)
        is Block.ListBlock -> ListView(block, onChatButton)
        is Block.Table -> TableView(block)
        is Block.Rule -> HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        is Block.GitaBlock -> GitaView(block.gita)
        is Block.CanvasBlock -> CanvasView(block, onChatButton)
        is Block.TimelineBlock -> TimelineView(block.items)
    }
}

// --- inline text -------------------------------------------------------------------------------

private class InlineStyle(val link: Color, val codeBackground: Color)

@Composable
private fun rememberInlineStyle(): InlineStyle {
    val colors = MaterialTheme.colorScheme
    return remember(colors) { InlineStyle(colors.primary, colors.surfaceVariant) }
}

private fun List<Inline>.toAnnotated(style: InlineStyle): AnnotatedString =
    buildAnnotatedString { appendInlines(this@toAnnotated, style) }

private fun AnnotatedString.Builder.appendInlines(nodes: List<Inline>, style: InlineStyle) {
    for (node in nodes) {
        when (node) {
            is Inline.Text -> append(node.text)
            is Inline.Bold -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { appendInlines(node.children, style) }
            is Inline.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { appendInlines(node.children, style) }
            is Inline.Strike -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                appendInlines(node.children, style)
            }
            is Inline.Code -> withStyle(
                SpanStyle(fontFamily = FontFamily.Monospace, background = style.codeBackground, fontSize = 14.sp),
            ) { append(node.code) }
            is Inline.Math -> appendMath(node.latex, style)
            is Inline.Link -> withLink(
                LinkAnnotation.Url(
                    node.url,
                    TextLinkStyles(SpanStyle(color = style.link, textDecoration = TextDecoration.Underline)),
                ),
            ) { appendInlines(node.children, style) }
            // Buttons, badges and meters are drawn as widgets; this is only their fallback text.
            is Inline.ChatButton -> append(node.text)
            is Inline.Badge -> append(node.text)
            is Inline.Meter -> Unit
        }
    }
}

/**
 * Inline maths as styled text. [MathText] covers what turns up in running text (Greek letters, scripts,
 * fractions, roots, operators); anything else comes back null and is shown as its LaTeX source in code style
 * rather than half-converted.
 */
private fun AnnotatedString.Builder.appendMath(latex: String, style: InlineStyle) {
    val runs = MathText.render(latex)
    if (runs == null) {
        withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = style.codeBackground, fontSize = 14.sp)) {
            append(latex.trim())
        }
        return
    }
    for (run in runs) {
        if (run.text.isEmpty()) continue
        withStyle(run.toSpanStyle()) { append(run.text) }
    }
}

private fun MathRun.toSpanStyle(): SpanStyle = SpanStyle(
    fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
    fontWeight = if (bold) FontWeight.Bold else null,
    fontFamily = if (mono) FontFamily.Monospace else null,
    fontSize = if (scale == 1f) TextUnit.Unspecified else scale.em,
    // BaselineShift is a fraction of the span's own ascent (about 0.9 of its, already scaled, font size),
    // while `raise` is in em of the surrounding text.
    baselineShift = if (raise == 0f) null else BaselineShift(raise / (0.9f * scale)),
)

private sealed interface Segment {
    class Words(val inlines: List<Inline>) : Segment
    class Widget(val inline: Inline) : Segment
}

private fun isWidget(node: Inline) = node is Inline.ChatButton || node is Inline.Badge || node is Inline.Meter

private fun splitSegments(inlines: List<Inline>): List<Segment> {
    val out = ArrayList<Segment>()
    val pending = ArrayList<Inline>()
    fun flush() {
        if (pending.plainText().isNotBlank()) out += Segment.Words(pending.toList())
        pending.clear()
    }
    for (node in inlines) {
        if (isWidget(node)) {
            flush()
            out += Segment.Widget(node)
        } else {
            pending += node
        }
    }
    flush()
    return out
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ParagraphView(inlines: List<Inline>, style: TextStyle, onChatButton: (String) -> Unit) {
    val inlineStyle = rememberInlineStyle()
    if (inlines.none(::isWidget)) {
        val text = remember(inlines, inlineStyle) { inlines.toAnnotated(inlineStyle) }
        if (text.isNotEmpty()) Text(text, style = style)
        return
    }
    val segments = remember(inlines) { splitSegments(inlines) }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        segments.forEach { segment ->
            when (segment) {
                is Segment.Words -> Text(segment.inlines.toAnnotated(inlineStyle).trimmed(), style = style)
                is Segment.Widget -> WidgetView(segment.inline, onChatButton)
            }
        }
    }
}

private fun AnnotatedString.trimmed(): AnnotatedString {
    val start = text.indexOfFirst { !it.isWhitespace() }.let { if (it < 0) 0 else it }
    val end = text.indexOfLast { !it.isWhitespace() }.let { if (it < 0) 0 else it + 1 }
    return subSequence(start, end)
}

@Composable
private fun WidgetView(node: Inline, onChatButton: (String) -> Unit) {
    when (node) {
        is Inline.ChatButton -> Surface(
            onClick = { onChatButton(node.text) },
            shape = CircleShape,
            color = Color.Transparent,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        ) {
            Text(node.text, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp))
        }
        is Inline.Badge -> BadgeView(node.kind, node.text)
        is Inline.Meter -> MeterView(node.spec)
        else -> Unit
    }
}

@Composable
private fun BadgeView(kind: BadgeKind, text: String) {
    val colors = MaterialTheme.colorScheme
    val tint = when (kind) {
        BadgeKind.Success -> successColor()
        BadgeKind.Error -> colors.error
        BadgeKind.Neutral -> colors.primary
    }
    Row(
        Modifier
            .background(tint.copy(alpha = 0.10f), CircleShape)
            .border(1.dp, tint.copy(alpha = 0.35f), CircleShape)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(6.dp).background(tint, CircleShape))
        Text(text, style = MaterialTheme.typography.labelMedium, color = tint)
    }
}

@Composable
private fun MeterView(spec: MeterSpec) {
    val color = when (spec.level()) {
        MeterLevel.Good -> successColor()
        MeterLevel.Warning -> warningColor()
        MeterLevel.Bad -> MaterialTheme.colorScheme.error
    }
    var target by remember { mutableStateOf(0f) }
    LaunchedEffect(spec) { target = spec.fraction() }
    val fill by animateFloatAsState(target, tween(900), label = "meter")
    Column(Modifier.widthIn(min = 200.dp, max = 320.dp)) {
        Box(Modifier.fillMaxWidth().height(8.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)) {
            Box(Modifier.fillMaxWidth(fill).fillMaxHeight().background(color, CircleShape))
        }
        Text(
            "${spec.value.pretty()} / ${spec.max.pretty()}",
            style = MaterialTheme.typography.labelMedium,
            color = color,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

private fun Double.pretty(): String = if (this % 1.0 == 0.0) toLong().toString() else "%.1f".format(this)

// --- blocks ------------------------------------------------------------------------------------

/** Code in a bordered box with its language and a copy button. [note] adds a line under the header. */
@Composable
internal fun CodeBlockView(language: String, code: String, note: String? = null) {
    val context = LocalContext.current
    val strings = LocalStrings.current
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.small,
        color = cardColor(),
        border = BorderStroke(1.dp, colors.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().background(colors.surfaceContainerLow).padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    remember(language) { SyntaxHighlighter.displayName(language) },
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { context.copyToClipboard(code, strings.copied) }, modifier = Modifier.size(40.dp)) {
                    Icon(
                        Icons.Filled.ContentCopy,
                        contentDescription = strings.copy,
                        modifier = Modifier.size(16.dp),
                        tint = colors.onSurfaceVariant,
                    )
                }
            }
            HorizontalDivider(color = colors.outlineVariant)
            if (note != null) {
                Text(
                    note,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp),
                )
            }
            Box(Modifier.horizontalScroll(rememberScrollState()).padding(14.dp)) {
                Text(
                    rememberHighlighted(code, language),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                )
            }
        }
    }
}

@Composable
private fun QuoteView(blocks: List<Block>, onChatButton: (String) -> Unit) {
    Row(Modifier.height(IntrinsicSize.Min)) {
        Box(
            Modifier
                .width(2.dp)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.5f), RoundedCornerShape(1.dp)),
        )
        Spacer(Modifier.width(14.dp))
        BlocksColumn(blocks, onChatButton, Modifier.weight(1f))
    }
}

@Composable
private fun ListView(list: Block.ListBlock, onChatButton: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        list.items.forEachIndexed { index, item ->
            Row {
                Text(
                    if (list.ordered) "${list.start + index}." else "\u2022",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.widthIn(min = 28.dp),
                )
                BlocksColumn(item.blocks, onChatButton, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun TableView(table: Block.Table) {
    val inlineStyle = rememberInlineStyle()
    val border = MaterialTheme.colorScheme.outlineVariant
    val shape = MaterialTheme.shapes.small
    val widths = remember(table) { columnWidths(table) }
    Box(Modifier.horizontalScroll(rememberScrollState())) {
        Column(
            Modifier
                .clip(shape)
                .background(cardColor())
                .border(1.dp, border, shape),
        ) {
            TableRow(table.header, table.aligns, widths, header = true, style = inlineStyle)
            table.rows.forEach { row ->
                HorizontalDivider(color = border)
                TableRow(row, table.aligns, widths, header = false, style = inlineStyle)
            }
        }
    }
}

private fun columnWidths(table: Block.Table): List<Dp> = table.header.indices.map { column ->
    val longest = (listOf(table.header[column]) + table.rows.map { it[column] }).maxOf { it.plainText().length }
    (longest * 8 + 24).coerceIn(72, 240).dp
}

@Composable
private fun TableRow(
    cells: List<List<Inline>>,
    aligns: List<CellAlign>,
    widths: List<Dp>,
    header: Boolean,
    style: InlineStyle,
) {
    val background = if (header) MaterialTheme.colorScheme.surfaceContainerLow else Color.Transparent
    Row(Modifier.background(background)) {
        cells.forEachIndexed { column, cell ->
            Box(Modifier.width(widths[column]).padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(
                    cell.toAnnotated(style),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (header) FontWeight.SemiBold else FontWeight.Normal,
                    textAlign = when (aligns.getOrElse(column) { CellAlign.Start }) {
                        CellAlign.Start -> TextAlign.Start
                        CellAlign.Center -> TextAlign.Center
                        CellAlign.End -> TextAlign.End
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** Inline Markdown for text that lives inside custom blocks. */
@Composable
private fun RichText(
    text: String,
    style: TextStyle,
    color: Color = Color.Unspecified,
    align: TextAlign = TextAlign.Unspecified,
) {
    val inline = rememberInlineStyle()
    val rich = remember(text, inline) { InlineParser(autoClose = true).parse(text).toAnnotated(inline) }
    Text(rich, style = style, color = color, textAlign = align)
}

/** A shloka: set in The Seasons on a bordered card with a faint saffron wash at the top. */
@Composable
private fun GitaView(gita: Gita) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val strings = LocalStrings.current
    val shape = MaterialTheme.shapes.large
    Column(
        Modifier
            .fillMaxWidth()
            .background(cardColor(), shape)
            .background(Brush.verticalGradient(listOf(colors.primary.copy(alpha = 0.08f), Color.Transparent)), shape)
            .hairline(shape)
            .padding(horizontal = 20.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("\u0950", style = MaterialTheme.typography.displaySmall, color = colors.primary)
        if (gita.heading.isNotBlank()) {
            RichText(gita.heading, MaterialTheme.typography.labelLarge, colors.primary, TextAlign.Center)
        }
        if (gita.shloka.isNotBlank()) {
            Text(
                gita.shloka,
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = NotoSerifDevanagari, lineHeight = 38.sp),
                textAlign = TextAlign.Center,
            )
        }
        if (gita.meaning.isNotBlank()) {
            HorizontalDivider(Modifier.width(40.dp), thickness = 1.dp, color = colors.primary.copy(alpha = 0.6f))
            RichText(gita.meaning, MaterialTheme.typography.bodyLarge, colors.onSurfaceVariant, TextAlign.Center)
        }
        IconButton(onClick = { context.copyToClipboard(gita.shloka + "\n\n" + gita.meaning, strings.copied) }) {
            Icon(
                Icons.Filled.ContentCopy,
                contentDescription = strings.copy,
                modifier = Modifier.size(16.dp),
                tint = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CanvasView(canvas: Block.CanvasBlock, onChatButton: (String) -> Unit) {
    val context = LocalContext.current
    val strings = LocalStrings.current
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.large,
        color = cardColor(),
        border = BorderStroke(1.dp, colors.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().background(colors.surfaceContainerLow).padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    strings.canvas,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { context.copyToClipboard(canvas.raw, strings.copied) }, modifier = Modifier.size(40.dp)) {
                    Icon(
                        Icons.Filled.ContentCopy,
                        contentDescription = strings.copy,
                        modifier = Modifier.size(16.dp),
                        tint = colors.onSurfaceVariant,
                    )
                }
            }
            HorizontalDivider(color = colors.outlineVariant)
            BlocksColumn(canvas.blocks, onChatButton, Modifier.padding(16.dp))
        }
    }
}

@Composable
private fun TimelineView(items: List<TimelineItem>) {
    val colors = MaterialTheme.colorScheme
    val line = colors.outline.copy(alpha = 0.45f)
    val cardShape = MaterialTheme.shapes.small
    val card = cardColor()
    Column {
        items.forEachIndexed { index, item ->
            val first = index == 0
            val last = index == items.lastIndex
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                Box(
                    Modifier.width(24.dp).fillMaxHeight().drawBehind {
                        val x = size.width / 2
                        val nodeY = 22.dp.toPx()
                        drawLine(
                            color = line,
                            start = Offset(x, if (first) nodeY else 0f),
                            end = Offset(x, if (last) nodeY else size.height),
                            strokeWidth = 2.dp.toPx(),
                        )
                        drawCircle(colors.primary, 5.dp.toPx(), Offset(x, nodeY))
                    },
                )
                Column(
                    Modifier
                        .weight(1f)
                        .padding(start = 8.dp, bottom = 10.dp)
                        .background(card, cardShape)
                        .hairline(cardShape)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    item.time?.let { RichText(it, MaterialTheme.typography.labelLarge, colors.primary) }
                    item.heading?.let { RichText(it, MaterialTheme.typography.titleMedium) }
                    item.text?.let { RichText(it, MaterialTheme.typography.bodyMedium, colors.onSurfaceVariant) }
                }
            }
        }
    }
}

/** Code up to this long is coloured while composing; longer code is coloured off the main thread. */
private const val SYNC_HIGHLIGHT_LIMIT = 4_000

/**
 * [code] with syntax colours. Short code (nearly all of it) is coloured right away, so a block never flashes
 * plain. Long code shows plain text first and is coloured on a background thread. While a reply streams, the
 * block's code changes with every chunk, so a result for older code is dropped instead of shown.
 */
@Composable
private fun rememberHighlighted(code: String, language: String): AnnotatedString {
    val palette = rememberCodePalette()
    if (code.length <= SYNC_HIGHLIGHT_LIMIT) {
        return remember(code, language, palette) { highlighted(code, language, palette) }
    }
    val result by produceState(AnnotatedString(code), code, language, palette) {
        value = AnnotatedString(code)
        value = withContext(Dispatchers.Default) { highlighted(code, language, palette) }
    }
    return if (result.text == code) result else AnnotatedString(code)
}

private fun highlighted(code: String, language: String, palette: CodePalette): AnnotatedString {
    val tokens = SyntaxHighlighter.highlight(code, language)
    if (tokens.isEmpty()) return AnnotatedString(code)
    return buildAnnotatedString {
        append(code)
        for (token in tokens) addStyle(palette.style(token.type), token.start, token.end)
    }
}
