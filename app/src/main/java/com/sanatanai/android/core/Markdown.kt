package com.sanatanai.android.core

/**
 * Turns a chat reply into blocks the UI can draw.
 *
 * It understands the Markdown that Gemini writes (headings, emphasis, lists, quotes, tables,
 * fenced code, links) plus the custom tags Sanatan AI replies use: `<gita>`, `<canvas>`,
 * `<timeline>`, `<badge>`, `<meter>` and `<chat-btn>`. Half-written text is fine: pass
 * `streaming = true` while the reply is still arriving.
 */
object Markdown {

    fun parse(text: String, streaming: Boolean = false): List<Block> {
        val prepared = if (streaming) dropPartialTag(text) else text
        val out = ArrayList<Block>()
        for (segment in splitCustomBlocks(prepared)) {
            when (segment) {
                is Segment.Md -> out += BlockParser(streaming).parse(segment.text.lines().map(::expandLeadingTabs))
                is Segment.Custom -> customBlock(segment, streaming)?.let { out += it }
            }
        }
        return out
    }

    private fun customBlock(segment: Segment.Custom, streaming: Boolean): Block? {
        val content = segment.content
        return when (segment.name) {
            "gita" -> parseGita(content)?.let { Block.GitaBlock(it) }
                ?: content.trim().takeIf { it.isNotEmpty() }?.let { Block.Paragraph(listOf(Inline.Text(it))) }
            "canvas" -> {
                val inner = content.trim('\n', '\r')
                if (inner.isBlank()) null else Block.CanvasBlock(parse(inner, streaming), inner.trim())
            }
            else -> { // timeline
                val items = parseTimeline(content)
                when {
                    items == null -> content.trim().takeIf { it.isNotEmpty() }?.let { Block.CodeBlock("json", it) }
                    items.isEmpty() -> null
                    else -> Block.TimelineBlock(items)
                }
            }
        }
    }

    // --- custom block splitting --------------------------------------------------------------

    internal sealed interface Segment {
        data class Md(val text: String) : Segment
        data class Custom(val name: String, val content: String, val complete: Boolean) : Segment
    }

    private val OPEN_BLOCK = Regex("""<(gita|canvas|timeline)(?:\s[^>]*)?>""", RegexOption.IGNORE_CASE)
    private val FENCE_OPEN = Regex("""^\s*(`{3,}|~{3,})""")
    private val KNOWN_TAGS = listOf("gita", "canvas", "timeline", "badge", "meter", "chat-btn")

    /** Splits the text around `<gita>`, `<canvas>` and `<timeline>` blocks, ignoring code fences. */
    internal fun splitCustomBlocks(text: String): List<Segment> {
        val out = ArrayList<Segment>()
        val md = StringBuilder()
        fun flushMd() {
            if (md.isNotBlank()) out += Segment.Md(md.toString())
            md.setLength(0)
        }

        var i = 0
        var fenceChar = ' '
        var fenceLen = 0
        while (i < text.length) {
            val eol = text.indexOf('\n', i).let { if (it < 0) text.length else it }
            val line = text.substring(i, eol)

            val fence = FENCE_OPEN.find(line)?.groupValues?.get(1)
            if (fence != null) {
                if (fenceLen == 0) {
                    fenceChar = fence[0]; fenceLen = fence.length
                } else if (fence[0] == fenceChar && fence.length >= fenceLen && line.trim().all { it == fenceChar }) {
                    fenceLen = 0
                }
            }
            if (fenceLen == 0 && fence == null) {
                val open = OPEN_BLOCK.find(line)
                if (open != null) {
                    val name = open.groupValues[1].lowercase()
                    md.append(line, 0, open.range.first)
                    flushMd()
                    val contentStart = i + open.range.last + 1
                    val closeTag = "</$name>"
                    val close = text.indexOf(closeTag, contentStart, ignoreCase = true)
                    if (close >= 0) {
                        out += Segment.Custom(name, text.substring(contentStart, close), complete = true)
                        i = close + closeTag.length
                        continue
                    }
                    out += Segment.Custom(name, text.substring(contentStart), complete = false)
                    return out
                }
            }
            md.append(line)
            if (eol < text.length) md.append('\n')
            i = eol + 1
        }
        flushMd()
        return out
    }

    /**
     * While streaming, the text may end in half a tag such as `<chat-b` or `</canv`. Hide it
     * until it is complete so it never flashes as raw text.
     */
    internal fun dropPartialTag(text: String): String {
        val lt = text.lastIndexOf('<')
        if (lt < 0 || text.indexOf('>', lt) >= 0) return text
        val after = text.substring(lt + 1)
        // "a < b" is just text: a tag name starts right after the "<" (or after "</").
        if (after.isNotEmpty() && !(after[0].isLetter() || after[0] == '/')) return text
        val name = after.substringBefore(' ').removePrefix("/").lowercase()
        val tail = text.length - lt
        return if (tail <= 40 && KNOWN_TAGS.any { it.startsWith(name) }) text.substring(0, lt) else text
    }
}

internal fun expandLeadingTabs(line: String): String {
    if (!line.startsWith("\t") && !line.contains("\t")) return line
    val n = line.takeWhile { it == '\t' || it == ' ' }
    return n.replace("\t", "    ") + line.substring(n.length)
}
