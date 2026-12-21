package com.sanatanai.android.core

private val FENCE = Regex("""^\s*(`{3,}|~{3,})\s*([^\s`]*).*$""")
private val FENCE_CLOSE = Regex("""^\s*(`{3,}|~{3,})\s*$""")
private val HEADING = Regex("""^ {0,3}(#{1,6})\s+(.+?)(?:\s+#+)?\s*$""")
private val RULE = Regex("""^ {0,3}([-*_])(?:\s*\1){2,}\s*$""")
private val QUOTE_LINE = Regex("""^ {0,3}>.*$""")
private val QUOTE_PREFIX = Regex("""^ {0,3}> ?""")
private val BULLET = Regex("""^(\s*)([-*+])\s+(.*)$""")
private val ORDERED = Regex("""^(\s*)(\d{1,9})[.)]\s+(.*)$""")
private val TABLE_SEPARATOR = Regex("""^\s*\|?\s*:?-+:?\s*(\|\s*:?-+:?\s*)*\|?\s*$""")
private const val DOLLARS = "$$"
private const val BRACKET_OPEN = "\\["
private const val BRACKET_CLOSE = "\\]"

/** `\begin{align}` and friends, which LaTeX allows without any `$$` around them. */
private val MATH_ENV = Regex("""^\\begin\{(equation|align|alignat|flalign|gather|multline|eqnarray)(\*?)\}.*$""")

private class Marker(val indent: Int, val ordered: Boolean, val number: Int, val contentOffset: Int, val content: String)

private fun listMarker(line: String): Marker? {
    BULLET.matchEntire(line)?.let { m ->
        return Marker(m.groupValues[1].length, false, 0, m.groups[3]!!.range.first, m.groupValues[3])
    }
    ORDERED.matchEntire(line)?.let { m ->
        return Marker(m.groupValues[1].length, true, m.groupValues[2].toIntOrNull() ?: 1, m.groups[3]!!.range.first, m.groupValues[3])
    }
    return null
}

private fun indentOf(line: String) = line.length - line.trimStart().length

/** Block-level Markdown, one line at a time. */
internal class BlockParser(private val streaming: Boolean) {
    private val inline = InlineParser(autoClose = streaming)

    private fun inlines(text: String) = inline.parse(text)

    fun parse(lines: List<String>): List<Block> {
        val out = ArrayList<Block>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.isBlank()) { i++; continue }

            val fence = FENCE.matchEntire(line)
            if (fence != null) {
                val marker = fence.groupValues[1]
                val body = ArrayList<String>()
                var j = i + 1
                var closed = false
                while (j < lines.size) {
                    val close = FENCE_CLOSE.matchEntire(lines[j])
                    if (close != null && close.groupValues[1][0] == marker[0] && close.groupValues[1].length >= marker.length) {
                        closed = true
                        break
                    }
                    body += lines[j]
                    j++
                }
                val language = fence.groupValues[2]
                val code = body.joinToString("\n")
                out += if (language.equals("mermaid", ignoreCase = true) && code.isNotBlank()) {
                    // A reply that simply ends without a closing fence is still finished.
                    Block.MermaidBlock(code, complete = closed || !streaming)
                } else {
                    Block.CodeBlock(language, code)
                }
                i = if (closed) j + 1 else j
                continue
            }

            val math = mathBlockAt(lines, i)
            if (math != null) {
                out += math.first
                i = math.second
                continue
            }

            val heading = HEADING.matchEntire(line)
            if (heading != null) {
                out += Block.Heading(heading.groupValues[1].length, inlines(heading.groupValues[2]))
                i++
                continue
            }

            if (RULE.matches(line)) { out += Block.Rule; i++; continue }

            if (QUOTE_LINE.matches(line)) {
                val inner = ArrayList<String>()
                while (i < lines.size && QUOTE_LINE.matches(lines[i])) {
                    inner += lines[i].replaceFirst(QUOTE_PREFIX, "")
                    i++
                }
                out += Block.Quote(parse(inner))
                continue
            }

            val marker = listMarker(line)
            if (marker != null) {
                val (list, next) = parseList(lines, i, marker)
                out += list
                i = next
                continue
            }

            if (isTableStart(lines, i)) {
                val (table, next) = parseTable(lines, i)
                out += table
                i = next
                continue
            }

            val para = ArrayList<String>()
            while (i < lines.size && lines[i].isNotBlank()) {
                if (para.isNotEmpty() && startsBlock(lines, i)) break
                para += lines[i].trim()
                i++
            }
            out += Block.Paragraph(inlines(para.joinToString("\n")))
        }
        return out
    }

    /** True when the line at [i] begins something that ends a running paragraph. */
    private fun startsBlock(lines: List<String>, i: Int): Boolean {
        val line = lines[i]
        if (FENCE.matches(line) || HEADING.matches(line) || RULE.matches(line) || QUOTE_LINE.matches(line)) return true
        if (opensMath(line)) return true
        val m = listMarker(line)
        if (m != null && (!m.ordered || m.number == 1) && m.content.isNotBlank()) return true
        return isTableStart(lines, i)
    }

    // --- display maths ---------------------------------------------------------------------

    private fun opensMath(line: String): Boolean {
        val t = line.trim()
        return t.startsWith(DOLLARS) || t.startsWith(BRACKET_OPEN) || MATH_ENV.matches(t)
    }

    /**
     * A display formula that starts on line [start], and the index of the line after it. It may sit on one
     * line (`$$x$$`) or span several, with the delimiters on their own lines or sharing a line with the
     * formula. Returns null when the line is not a display formula, for example `$$x$$ is the answer`
     * (the paragraph reader then shows `$$x$$` as inline maths) or `$$5 per month`.
     */
    private fun mathBlockAt(lines: List<String>, start: Int): Pair<Block.MathBlock, Int>? {
        val first = lines[start].trim()

        val env = MATH_ENV.matchEntire(first)
        if (env != null) {
            val end = "\\end{" + env.groupValues[1] + env.groupValues[2] + "}"
            val body = ArrayList<String>()
            var j = start
            while (j < lines.size) {
                body += lines[j].trim()
                if (lines[j].contains(end)) {
                    return Block.MathBlock(body.joinToString("\n"), complete = true) to j + 1
                }
                j++
            }
            return Block.MathBlock(body.joinToString("\n"), complete = false) to lines.size
        }

        val (open, close) = when {
            first.startsWith(DOLLARS) -> DOLLARS to DOLLARS
            first.startsWith(BRACKET_OPEN) -> BRACKET_OPEN to BRACKET_CLOSE
            else -> return null
        }
        val rest = first.substring(open.length)

        val sameLine = rest.indexOf(close)
        if (sameLine >= 0) {
            val latex = rest.substring(0, sameLine).trim()
            if (latex.isEmpty() || rest.substring(sameLine + close.length).isNotBlank()) return null
            return Block.MathBlock(latex) to start + 1
        }
        // Text right after the opening delimiter and no closing one in sight: not a formula (`$$5 a month`).
        if (rest.isNotBlank() && !streaming && lines.drop(start + 1).none { it.trimEnd().endsWith(close) }) return null

        val body = ArrayList<String>()
        if (rest.isNotBlank()) body += rest
        var j = start + 1
        while (j < lines.size) {
            val line = lines[j].trimEnd()
            if (line.endsWith(close)) {
                body += line.removeSuffix(close)
                return Block.MathBlock(body.joinToString("\n").trim()) to j + 1
            }
            body += line
            j++
        }
        return Block.MathBlock(body.joinToString("\n").trim(), complete = false) to lines.size
    }

    // --- lists -----------------------------------------------------------------------------

    private fun parseList(lines: List<String>, start: Int, first: Marker): Pair<Block, Int> {
        val items = ArrayList<ListItem>()
        var i = start
        while (i < lines.size) {
            if (lines[i].isBlank()) {
                // A blank line between two items of the same list does not end the list.
                var k = i
                while (k < lines.size && lines[k].isBlank()) k++
                val next = if (k < lines.size) listMarker(lines[k]) else null
                if (next != null && next.ordered == first.ordered && next.indent < first.contentOffset) { i = k } else break
            }
            val m = listMarker(lines[i]) ?: break
            if (m.ordered != first.ordered || m.indent >= first.contentOffset) break

            val body = ArrayList<String>()
            body += m.content
            i++
            while (i < lines.size) {
                val l = lines[i]
                if (l.isBlank()) {
                    var k = i
                    while (k < lines.size && lines[k].isBlank()) k++
                    if (k < lines.size && indentOf(lines[k]) > m.indent) {
                        repeat(k - i) { body += "" }
                        i = k
                        continue
                    }
                    break
                }
                val indent = indentOf(l)
                if (indent > m.indent) {
                    body += l.substring(minOf(indent, m.contentOffset))
                    i++
                    continue
                }
                if (listMarker(l) != null) break // the next item, or a different list
                if (!lines[i - 1].isBlank() && !startsBlock(lines, i)) { // lazy continuation line
                    body += l.trim()
                    i++
                    continue
                }
                break
            }
            items += ListItem(withTaskBox(parse(body)))
        }
        return Block.ListBlock(first.ordered, if (first.ordered) first.number else 1, items) to i
    }

    /** `[ ] todo` and `[x] done` at the start of an item. */
    private fun withTaskBox(blocks: List<Block>): List<Block> {
        val head = blocks.firstOrNull() as? Block.Paragraph ?: return blocks
        val text = head.inlines.firstOrNull() as? Inline.Text ?: return blocks
        val box = when {
            text.text.startsWith("[ ] ") -> "\u2610 "
            text.text.startsWith("[x] ") || text.text.startsWith("[X] ") -> "\u2611 "
            else -> return blocks
        }
        val first = Inline.Text(box + text.text.substring(4))
        return listOf(Block.Paragraph(listOf<Inline>(first) + head.inlines.drop(1))) + blocks.drop(1)
    }

    // --- tables ----------------------------------------------------------------------------

    private fun isTableStart(lines: List<String>, i: Int): Boolean {
        if (i + 1 >= lines.size) return false
        val header = lines[i]
        val sep = lines[i + 1]
        if ('|' !in header || '|' !in sep || !TABLE_SEPARATOR.matches(sep)) return false
        return splitRow(header).size == splitRow(sep).size
    }

    private fun parseTable(lines: List<String>, start: Int): Pair<Block, Int> {
        val header = splitRow(lines[start])
        val aligns = splitRow(lines[start + 1]).map { cell ->
            when {
                cell.startsWith(":") && cell.endsWith(":") -> CellAlign.Center
                cell.endsWith(":") -> CellAlign.End
                else -> CellAlign.Start
            }
        }
        val rows = ArrayList<List<List<Inline>>>()
        var i = start + 2
        while (i < lines.size && lines[i].isNotBlank() && '|' in lines[i]) {
            val cells = splitRow(lines[i])
            rows += List(header.size) { c -> inlines(cells.getOrElse(c) { "" }) }
            i++
        }
        return Block.Table(header.map { inlines(it) }, aligns, rows) to i
    }

    private fun splitRow(line: String): List<String> {
        var s = line.trim()
        if (s.startsWith("|")) s = s.substring(1)
        if (s.endsWith("|") && !s.endsWith("\\|")) s = s.dropLast(1)
        val cells = ArrayList<String>()
        val cur = StringBuilder()
        var k = 0
        while (k < s.length) {
            val c = s[k]
            if (c == '\\' && k + 1 < s.length && s[k + 1] == '|') {
                cur.append('|'); k += 2
            } else if (c == '|') {
                cells += cur.toString().trim(); cur.setLength(0); k++
            } else {
                cur.append(c); k++
            }
        }
        cells += cur.toString().trim()
        return cells
    }
}
