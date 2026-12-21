package com.sanatanai.android.core

enum class BadgeKind { Success, Error, Neutral }
enum class CellAlign { Start, Center, End }

/** Text-level pieces of a paragraph, heading, list item or table cell. */
sealed interface Inline {
    data class Text(val text: String) : Inline
    data class Bold(val children: List<Inline>) : Inline
    data class Italic(val children: List<Inline>) : Inline
    data class Strike(val children: List<Inline>) : Inline
    data class Code(val code: String) : Inline
    data class Link(val children: List<Inline>, val url: String) : Inline

    /** A formula inside a line of text: `$x^2$` or `\(x^2\)`. [latex] is the source without its delimiters. */
    data class Math(val latex: String) : Inline

    /** `<chat-btn>`: a follow-up the reader can tap to send as their next message. */
    data class ChatButton(val text: String) : Inline

    /** `<badge type="success|error|neutral">` */
    data class Badge(val kind: BadgeKind, val text: String) : Inline

    /** `<meter ...>` */
    data class Meter(val spec: MeterSpec) : Inline
}

data class ListItem(val blocks: List<Block>)

/** Block-level pieces of a reply. */
sealed interface Block {
    data class Heading(val level: Int, val inlines: List<Inline>) : Block
    data class Paragraph(val inlines: List<Inline>) : Block
    data class CodeBlock(val language: String, val code: String) : Block

    /**
     * A display formula: `$$ ... $$`, `\[ ... \]` or a bare `\begin{align} ... \end{align}`. [complete] is false
     * while the closing delimiter is still being streamed, or when it never came.
     */
    data class MathBlock(val latex: String, val complete: Boolean = true) : Block

    /** A ```mermaid fence. [complete] is false while the closing fence is still being streamed. */
    data class MermaidBlock(val code: String, val complete: Boolean) : Block
    data class Quote(val blocks: List<Block>) : Block
    data class ListBlock(val ordered: Boolean, val start: Int, val items: List<ListItem>) : Block
    data class Table(
        val header: List<List<Inline>>,
        val aligns: List<CellAlign>,
        val rows: List<List<List<Inline>>>,
    ) : Block

    data object Rule : Block
    data class GitaBlock(val gita: Gita) : Block
    data class CanvasBlock(val blocks: List<Block>, val raw: String) : Block
    data class TimelineBlock(val items: List<TimelineItem>) : Block
}

/** The text of [this] without any formatting, for sizing table columns and similar. */
fun List<Inline>.plainText(): String = joinToString("") { node ->
    when (node) {
        is Inline.Text -> node.text
        is Inline.Bold -> node.children.plainText()
        is Inline.Italic -> node.children.plainText()
        is Inline.Strike -> node.children.plainText()
        is Inline.Code -> node.code
        is Inline.Link -> node.children.plainText()
        is Inline.Math -> node.latex
        is Inline.ChatButton -> node.text
        is Inline.Badge -> node.text
        is Inline.Meter -> ""
    }
}
