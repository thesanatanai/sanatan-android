package com.sanatanai.android.core

/** Where [query] starts in [text], ignoring case. Matches do not overlap. */
fun matchStarts(text: String, query: String): List<Int> {
    if (query.isBlank()) return emptyList()
    return generateSequence(text.indexOf(query, ignoreCase = true).takeIf { it >= 0 }) { at ->
        text.indexOf(query, at + query.length, ignoreCase = true).takeIf { it >= 0 }
    }.toList()
}

/**
 * The searchable pieces of a reply, in the order the chat page draws them. It leaves out what message.js
 * leaves out (formulas, diagrams, card headers, meters and follow-up buttons), so both count the same matches.
 */
fun searchSegments(blocks: List<Block>): List<String> = blocks.flatMap { b ->
    when (b) {
        is Block.Heading -> listOf(b.inlines.searchText())
        is Block.Paragraph -> listOf(b.inlines.searchText())
        is Block.CodeBlock -> listOf(b.code)
        is Block.MermaidBlock -> if (b.complete) emptyList() else listOf(b.code)
        is Block.MathBlock -> if (b.complete) emptyList() else listOf(b.latex)
        is Block.Quote -> searchSegments(b.blocks)
        is Block.ListBlock -> b.items.flatMap { searchSegments(it.blocks) }
        is Block.Table -> (listOf(b.header) + b.rows).flatten().map { it.searchText() }
        is Block.Rule -> emptyList()
        is Block.GitaBlock -> listOf(rich(b.gita.heading), b.gita.shloka, rich(b.gita.meaning))
        is Block.CanvasBlock -> searchSegments(b.blocks)
        is Block.TimelineBlock -> b.items.flatMap { item ->
            listOfNotNull(item.time, item.heading, item.text).map(::rich)
        }
    }
}

private fun rich(text: String) = InlineParser(autoClose = true).parse(text).searchText()

private fun List<Inline>.searchText(): String = joinToString("") { node ->
    when (node) {
        is Inline.Text -> node.text
        is Inline.Bold -> node.children.searchText()
        is Inline.Italic -> node.children.searchText()
        is Inline.Strike -> node.children.searchText()
        is Inline.Link -> node.children.searchText()
        is Inline.Code -> node.code
        is Inline.Badge -> node.text
        is Inline.Math, is Inline.ChatButton, is Inline.Meter -> ""
    }
}
