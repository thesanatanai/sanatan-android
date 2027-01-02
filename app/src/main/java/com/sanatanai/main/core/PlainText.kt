package com.sanatanai.main.core

/** Elements of `<gita>` and `<timeline>` whose text stands on a line of its own. */
private val LINE_TAGS = setOf("h1", "h2", "meaning", "time", "p")

/**
 * What a reply says, without its Markdown and tags, one paragraph line or table row per entry. Search and
 * read aloud use this; the reply itself is drawn by the page built from web/.
 *
 * Diagrams, display formulas, meters and follow-up buttons are left out, and code too unless [code].
 */
fun plainLines(markdown: String, code: Boolean): List<String> {
    val out = mutableListOf<String>()
    var fence = ""
    var diagram = false
    var math = false
    val text = markdown.without("<chat-btn", "</chat-btn>").without("<meter", "</meter>")
    for (line in text.lineSequence()) {
        val trimmed = line.trim()
        when {
            fence.isNotEmpty() ->
                if (trimmed.startsWith(fence)) fence = "" else if (code && !diagram) out += line
            trimmed.startsWith("```") || trimmed.startsWith("~~~") -> {
                fence = trimmed.take(3)
                diagram = trimmed.drop(3).trim().equals("mermaid", ignoreCase = true)
            }
            trimmed == "$$" -> math = !math
            !math -> out += readable(trimmed).split('\n').map { it.trim() }.filter { it.isNotEmpty() }
        }
    }
    return out
}

/** Takes out every element from [open] to [close]; one that is never closed takes the rest with it. */
private fun String.without(open: String, close: String): String {
    var rest = this
    while (true) {
        val start = rest.indexOf(open)
        if (start < 0) return rest
        val end = rest.indexOf(close, start)
        rest = rest.substring(0, start) + if (end < 0) "" else rest.substring(end + close.length)
    }
}

private fun readable(line: String): String {
    // A table's divider row, or a horizontal rule.
    if (line.isNotEmpty() && line.all { it in "|-:*_ " }) return ""
    var text = line
    if (text.startsWith("|")) text = text.trim('|').split('|').joinToString(", ") { it.trim() }
    text = text.trimStart('#', '>', ' ')
    if (text.startsWith("- ") || text.startsWith("* ") || text.startsWith("+ ")) text = text.drop(2)
    val digits = text.takeWhile { it.isDigit() }.length
    if (digits > 0 && text.startsWith(". ", digits)) text = text.substring(digits + 2)
    return stripMarks(withoutMath(withoutLinks(withoutTags(text))))
}

private fun withoutTags(line: String): String = buildString {
    var at = 0
    while (at < line.length) {
        val next = line.getOrNull(at + 1)
        val end = if (line[at] == '<' && next != null && (next.isLetter() || next == '/')) line.indexOf('>', at) else -1
        if (end < 0) {
            append(line[at])
            at++
        } else {
            if (line.substring(at + 1, end).removePrefix("/") in LINE_TAGS) append('\n')
            at = end + 1
        }
    }
}

/** `[label](address)` and `![label](address)` become the label. */
private fun withoutLinks(line: String): String {
    var text = line
    var middle = text.indexOf("](")
    while (middle >= 0) {
        val open = text.lastIndexOf('[', middle)
        val close = text.indexOf(')', middle)
        if (open < 0 || close < 0) break
        val start = if (open > 0 && text[open - 1] == '!') open - 1 else open
        text = text.substring(0, start) + text.substring(open + 1, middle) + text.substring(close + 1)
        middle = text.indexOf("](")
    }
    return text
}

/** Drops formulas between dollar signs; the page does not search them either. */
private fun withoutMath(line: String): String {
    val parts = line.replace("$$", "$").split('$')
    // An even number of parts means a lone dollar sign, which is just text.
    if (parts.size % 2 == 0) return line
    return parts.filterIndexed { index, _ -> index % 2 == 0 }.joinToString("")
}

/** Drops the Markdown marks around words. */
private fun stripMarks(text: String): String =
    text.replace("__", "").replace("~~", "").replace("*", "").replace("`", "")
