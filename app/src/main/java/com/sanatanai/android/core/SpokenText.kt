package com.sanatanai.android.core

/** A piece of a reply to read out, and whether it needs the Hindi voice. */
data class SpokenChunk(val text: String, val hindi: Boolean)

/**
 * A reply as it should be heard: no Markdown, code, diagrams or follow-up buttons. Each line is one chunk, so a
 * Sanskrit shloka inside an English answer is still read by the Hindi voice. [maxLength] is what a speech engine
 * takes in one go.
 */
fun spokenChunks(markdown: String, maxLength: Int = 3500): List<SpokenChunk> =
    spokenLines(Markdown.parse(markdown))
        .flatMap { it.split('\n') }
        .map { it.trim() }
        .filter { line -> line.any { it.isLetterOrDigit() } }
        .flatMap { pieces(it, maxLength) }
        .map { SpokenChunk(it, isMostlyDevanagari(it)) }

private fun spokenLines(blocks: List<Block>): List<String> = blocks.flatMap { block ->
    when (block) {
        is Block.Heading -> listOf(spoken(block.inlines))
        is Block.Paragraph -> listOf(spoken(block.inlines))
        is Block.Quote -> spokenLines(block.blocks)
        is Block.CanvasBlock -> spokenLines(block.blocks)
        is Block.ListBlock -> block.items.flatMap { spokenLines(it.blocks) }
        is Block.Table -> (listOf(block.header) + block.rows).map { row -> row.joinToString(", ") { spoken(it) } }
        is Block.GitaBlock -> listOf(block.gita.heading, block.gita.shloka, block.gita.meaning).map(::stripMarks)
        is Block.TimelineBlock -> block.items.flatMap { listOfNotNull(it.time, it.heading, it.text) }.map(::stripMarks)
        is Block.CodeBlock, is Block.MathBlock, is Block.MermaidBlock, Block.Rule -> emptyList()
    }
}

private fun spoken(inlines: List<Inline>): String = inlines.filterNot { it is Inline.ChatButton }.plainText()

/** For the parts of custom blocks, which keep their Markdown marks. */
fun stripMarks(text: String): String = text.replace("**", "").replace("__", "").replace("*", "").replace("`", "")

private fun isMostlyDevanagari(text: String): Boolean {
    val devanagari = text.count { it in '\u0900'..'\u097F' }
    val latin = text.count { it in 'a'..'z' || it in 'A'..'Z' }
    return devanagari > 0 && devanagari >= latin
}

/** Splits an over-long line between words. */
private fun pieces(line: String, maxLength: Int): List<String> {
    val out = mutableListOf<String>()
    var rest = line
    while (rest.length > maxLength) {
        val space = rest.lastIndexOf(' ', maxLength)
        val cut = if (space > 0) space else maxLength
        out += rest.substring(0, cut).trim()
        rest = rest.substring(cut).trim()
    }
    if (rest.isNotEmpty()) out += rest
    return out
}
