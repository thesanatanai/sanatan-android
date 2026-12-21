package com.sanatanai.android.core

private class Match(val node: Inline, val end: Int)

private val ESCAPABLE = "\\`*_{}[]()#+-.!|~<>$\"'&".toSet()
private val SAFE_URL = Regex("""^(https?://|mailto:|tel:)""", RegexOption.IGNORE_CASE)
private val OPEN_CHAT_BTN = Regex("""^<chat-btn\s*>""", RegexOption.IGNORE_CASE)
private val OPEN_BADGE = Regex("""^<badge\b([^>]*)>""", RegexOption.IGNORE_CASE)
private val OPEN_METER = Regex("""^<meter\b([^>]*?)(/?)>""", RegexOption.IGNORE_CASE)
private val BR = Regex("""^<br\s*/?>""", RegexOption.IGNORE_CASE)
private val AUTOLINK = Regex("""^<(https?://[^\s<>]+)>""", RegexOption.IGNORE_CASE)
private val ENTITIES = mapOf(
    "&amp;" to "&", "&lt;" to "<", "&gt;" to ">", "&quot;" to "\"", "&#39;" to "'", "&nbsp;" to "\u00A0",
)
private val ENTITY = Regex("&(amp|lt|gt|quot|#39|nbsp);")

private fun decodeEntities(text: String) =
    if ('&' in text) ENTITY.replace(text) { ENTITIES[it.value] ?: it.value } else text

/** Returns the URL if it is safe to open, otherwise null (no `javascript:`, `intent:`, ...). */
internal fun safeUrl(url: String): String? = url.trim().takeIf { it.isNotEmpty() && SAFE_URL.containsMatchIn(it) }

/**
 * A small inline Markdown reader for chat replies.
 *
 * With [autoClose] (used while a reply is still streaming) an emphasis or code span that has
 * not been closed yet is shown formatted to the end of the text, so `**bold` does not flash
 * as raw asterisks.
 */
internal class InlineParser(private val autoClose: Boolean) {

    fun parse(s: String): List<Inline> {
        val out = ArrayList<Inline>()
        val buf = StringBuilder()
        fun flush() {
            if (buf.isNotEmpty()) {
                out += Inline.Text(decodeEntities(buf.toString()))
                buf.setLength(0)
            }
        }

        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length && (s[i + 1] == '(' || s[i + 1] == '[')) {
                val math = bracketMath(s, i)
                if (math != null) {
                    flush()
                    out += math.node
                    i = math.end
                    continue
                }
            }
            if (c == '\\' && i + 1 < s.length && s[i + 1] in ESCAPABLE) {
                buf.append(s[i + 1])
                i += 2
                continue
            }
            val match = when (c) {
                '`' -> code(s, i)
                '$' -> dollarMath(s, i)
                '*', '_', '~' -> delimited(s, i)
                '[' -> link(s, i)
                '!' -> if (s.startsWith("![", i)) link(s, i + 1, image = true) else null
                '<' -> tag(s, i)
                'h' -> bareUrl(s, i)
                else -> null
            }
            if (match == null) {
                buf.append(c)
                i++
            } else {
                flush()
                out += match.node
                i = match.end
            }
        }
        flush()
        return out
    }

    // --- maths -------------------------------------------------------------------------------

    /**
     * `\( ... \)` and `\[ ... \]` inside a line of text. The text between the delimiters is kept as it is, so
     * nothing in it is read as Markdown.
     */
    private fun bracketMath(s: String, i: Int): Match? {
        val close = if (s[i + 1] == '(') "\\)" else "\\]"
        val end = s.indexOf(close, i + 2)
        if (end < 0) return null
        val latex = s.substring(i + 2, end).trim()
        return if (latex.isEmpty()) null else Match(Inline.Math(latex), end + close.length)
    }

    /**
     * `$ ... $` and `$$ ... $$`. A dollar sign is only a delimiter when it clearly is one, so prices do not turn
     * into formulas: the opening one must be followed by something other than a space, the closing one must
     * follow something other than a space and must not be followed by a digit, and the formula ends at the
     * first unescaped dollar sign. So `costs $5 or $10` and `$5-$10` stay plain text, `\$` is a literal dollar
     * sign, and `$x_1$` is a formula whose underscore is not emphasis.
     */
    private fun dollarMath(s: String, i: Int): Match? {
        val double = s.startsWith("$$", i)
        val start = i + if (double) 2 else 1
        if (start >= s.length || s[start].isWhitespace()) return null

        var j = start
        while (j < s.length) {
            val c = s[j]
            if (c == '\\') { j += 2; continue }
            if (c == '$') break
            j++
        }
        if (j >= s.length) return null

        if (double) {
            if (!s.startsWith("$$", j)) return null
            val latex = s.substring(start, j).trim()
            return if (latex.isEmpty()) null else Match(Inline.Math(latex), j + 2)
        }
        val validCloser = s[j - 1] !in " \t\n" && (j + 1 >= s.length || !s[j + 1].isDigit())
        if (!validCloser) return null
        return Match(Inline.Math(s.substring(start, j)), j + 1)
    }

    private fun runLength(s: String, i: Int, c: Char): Int {
        var n = 0
        while (i + n < s.length && s[i + n] == c) n++
        return n
    }

    private fun code(s: String, i: Int): Match? {
        val n = runLength(s, i, '`')
        var j = i + n
        while (j < s.length) {
            val k = s.indexOf('`', j)
            if (k < 0) break
            val m = runLength(s, k, '`')
            if (m == n) {
                var body = s.substring(i + n, k)
                if (body.length > 1 && body.startsWith(" ") && body.endsWith(" ") && body.isNotBlank()) {
                    body = body.substring(1, body.length - 1)
                }
                return Match(Inline.Code(body), k + n)
            }
            j = k + m
        }
        if (autoClose && n == 1 && i + 1 < s.length) return Match(Inline.Code(s.substring(i + 1)), s.length)
        return null
    }

    private fun delimited(s: String, i: Int): Match? {
        val c = s[i]
        val run = runLength(s, i, c)
        val len = when (c) {
            '~' -> if (run >= 2) 2 else return null
            else -> if (run >= 3) 3 else run
        }
        val contentStart = i + len
        if (contentStart >= s.length || s[contentStart].isWhitespace()) return null
        if (c == '_' && i > 0 && s[i - 1].isLetterOrDigit()) return null // snake_case, not emphasis

        val delimiter = c.toString().repeat(len)
        var from = contentStart
        while (true) {
            val j = s.indexOf(delimiter, from)
            if (j < 0) break
            val content = s.substring(contentStart, j)
            val beforeOk = content.isNotEmpty() && !content.last().isWhitespace()
            val after = if (j + len < s.length) s[j + len] else ' '
            val afterOk = when {
                c == '_' -> !after.isLetterOrDigit()
                len < 3 -> after != c && (j == 0 || s[j - 1] != c || len == 2)
                else -> true
            }
            if (beforeOk && afterOk) return Match(wrap(c, len, parse(content)), j + len)
            from = j + 1
        }
        if (autoClose) {
            val content = s.substring(contentStart)
            if (content.isNotBlank()) return Match(wrap(c, len, parse(content)), s.length)
        }
        return null
    }

    private fun wrap(c: Char, len: Int, children: List<Inline>): Inline = when {
        c == '~' -> Inline.Strike(children)
        len == 3 -> Inline.Bold(listOf(Inline.Italic(children)))
        len == 2 -> Inline.Bold(children)
        else -> Inline.Italic(children)
    }

    private fun link(s: String, i: Int, image: Boolean = false): Match? {
        // s[i] == '['
        var depth = 0
        var close = -1
        var j = i
        while (j < s.length) {
            when (s[j]) {
                '\\' -> j++
                '[' -> depth++
                ']' -> { depth--; if (depth == 0) { close = j; break } }
            }
            j++
        }
        if (close < 0 || close + 1 >= s.length || s[close + 1] != '(') return null
        var pd = 0
        var end = -1
        j = close + 1
        while (j < s.length) {
            when (s[j]) {
                '(' -> pd++
                ')' -> { pd--; if (pd == 0) { end = j; break } }
            }
            j++
        }
        if (end < 0) return null
        val target = s.substring(close + 2, end).trim().substringBefore(' ').trim('<', '>')
        val url = safeUrl(target) ?: return null
        val label = s.substring(i + 1, close)
        val children = if (image) listOf(Inline.Text(label.ifBlank { url })) else parse(label)
        return Match(Inline.Link(children, url), end + 1)
    }

    private fun bareUrl(s: String, i: Int): Match? {
        if (!s.startsWith("http://", i) && !s.startsWith("https://", i)) return null
        if (i > 0 && s[i - 1].isLetterOrDigit()) return null
        var j = i
        while (j < s.length && !s[j].isWhitespace() && s[j] !in "<>\"") j++
        while (j > i && s[j - 1] in ".,;:!?'") j--
        while (j > i && s[j - 1] == ')' && s.substring(i, j).count { it == '(' } < s.substring(i, j).count { it == ')' }) j--
        if (j - i < "https://x".length - 1) return null
        val url = safeUrl(s.substring(i, j)) ?: return null
        return Match(Inline.Link(listOf(Inline.Text(url)), url), j)
    }

    private fun tag(s: String, i: Int): Match? {
        val rest = s.substring(i)
        AUTOLINK.find(rest)?.let {
            val url = safeUrl(it.groupValues[1]) ?: return null
            return Match(Inline.Link(listOf(Inline.Text(url)), url), i + it.value.length)
        }
        BR.find(rest)?.let { return Match(Inline.Text("\n"), i + it.value.length) }

        OPEN_CHAT_BTN.find(rest)?.let { open ->
            val bodyStart = i + open.value.length
            val close = s.indexOf("</chat-btn>", bodyStart, ignoreCase = true)
            // An unfinished button (still streaming) only loses its opening tag for now.
            if (close < 0) return Match(Inline.Text(""), bodyStart)
            val label = s.substring(bodyStart, close).trim()
            val end = close + "</chat-btn>".length
            return if (label.isEmpty()) Match(Inline.Text(""), end) else Match(Inline.ChatButton(label), end)
        }
        OPEN_BADGE.find(rest)?.let { open ->
            val bodyStart = i + open.value.length
            val close = s.indexOf("</badge>", bodyStart, ignoreCase = true)
            if (close < 0) return Match(Inline.Text(""), bodyStart)
            val kind = when (parseAttributes(open.groupValues[1])["type"]?.lowercase()) {
                "error" -> BadgeKind.Error
                "neutral" -> BadgeKind.Neutral
                else -> BadgeKind.Success
            }
            val label = s.substring(bodyStart, close).trim()
            val end = close + "</badge>".length
            return if (label.isEmpty()) Match(Inline.Text(""), end) else Match(Inline.Badge(kind, label), end)
        }
        OPEN_METER.find(rest)?.let { open ->
            var end = i + open.value.length
            if (open.groupValues[2].isEmpty() && s.startsWith("</meter>", end, ignoreCase = true)) end += "</meter>".length
            return Match(Inline.Meter(meterFrom(parseAttributes(open.groupValues[1]))), end)
        }
        return null
    }
}
