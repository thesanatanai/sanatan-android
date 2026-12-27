package com.sanatanai.android.core

/** Words the chat page shows on its buttons and cards. */
data class HtmlLabels(val copy: String, val canvas: String, val diagram: String, val expand: String, val share: String = "Share")

/**
 * Turns parsed blocks into HTML for the chat WebView. All text from the model is escaped here, so a reply can
 * never add markup or script of its own. Code, maths and diagrams are left as source for the page to draw.
 */
class HtmlRenderer(private val labels: HtmlLabels) {

    /** One string per top-level block, so the page only redraws the blocks that changed. */
    fun render(blocks: List<Block>): List<String> = blocks.map(::block)

    private fun all(blocks: List<Block>) = blocks.joinToString("") { block(it) }

    private fun block(b: Block): String = when (b) {
        is Block.Heading -> "<h${b.level.coerceIn(1, 6)}>${inlines(b.inlines)}</h${b.level.coerceIn(1, 6)}>"
        is Block.Paragraph -> paragraph(b.inlines)
        is Block.CodeBlock -> code(b.language, b.code)
        is Block.MermaidBlock -> if (b.complete) mermaid(b.code) else code("mermaid", b.code)
        is Block.MathBlock ->
            if (b.complete) "<div class=\"math display\">${esc(b.latex)}</div>" else code("latex", b.latex)
        is Block.Quote -> "<blockquote>${all(b.blocks)}</blockquote>"
        is Block.ListBlock -> {
            val items = b.items.joinToString("") { "<li>${all(it.blocks)}</li>" }
            if (b.ordered) "<ol start=\"${b.start}\">$items</ol>" else "<ul>$items</ul>"
        }
        is Block.Table -> table(b)
        is Block.Rule -> "<hr>"
        is Block.GitaBlock -> gita(b.gita)
        is Block.CanvasBlock ->
            "<div class=\"card canvas\">${header(labels.canvas, copyButton(b.raw))}<div class=\"body\">${all(b.blocks)}</div></div>"
        is Block.TimelineBlock -> "<div class=\"timeline\">" + b.items.joinToString("") { item ->
            "<div class=\"step\"><div class=\"card\">" +
                item.time?.let { "<div class=\"time\">${rich(it)}</div>" }.orEmpty() +
                item.heading?.let { "<div class=\"title\">${rich(it)}</div>" }.orEmpty() +
                item.text?.let { "<div class=\"muted\">${rich(it)}</div>" }.orEmpty() +
                "</div></div>"
        } + "</div>"
    }

    private fun paragraph(nodes: List<Inline>): String {
        val flow = nodes.any { it is Inline.ChatButton || it is Inline.Badge || it is Inline.Meter }
        if (!flow) return "<p>${inlines(nodes)}</p>"
        // Line breaks between buttons must not stack them one per line.
        val body = nodes.joinToString("") { if (it is Inline.Text && it.text.isBlank()) " " else inline(it) }
        return "<p class=\"flow\">$body</p>"
    }

    private fun inlines(nodes: List<Inline>): String = nodes.joinToString("") { inline(it) }

    private fun inline(n: Inline): String = when (n) {
        is Inline.Text -> esc(n.text)
        is Inline.Bold -> "<strong>${inlines(n.children)}</strong>"
        is Inline.Italic -> "<em>${inlines(n.children)}</em>"
        is Inline.Strike -> "<s>${inlines(n.children)}</s>"
        is Inline.Code -> "<code>${esc(n.code)}</code>"
        is Inline.Link -> "<a href=\"${esc(n.url)}\">${inlines(n.children)}</a>"
        is Inline.Math -> "<span class=\"math\">${esc(n.latex)}</span>"
        is Inline.ChatButton -> "<button class=\"chat-btn\" data-send=\"${esc(n.text)}\">${esc(n.text)}</button>"
        is Inline.Badge -> "<span class=\"badge ${n.kind.name.lowercase()}\">${esc(n.text)}</span>"
        is Inline.Meter -> meter(n.spec)
    }

    private fun meter(spec: MeterSpec): String {
        fun pretty(v: Double) = if (v % 1.0 == 0.0) v.toLong().toString() else "%.1f".format(java.util.Locale.ROOT, v)
        return "<span class=\"meter ${spec.level().name.lowercase()}\"><span class=\"track\">" +
            "<span style=\"width:${(spec.fraction() * 100).toInt()}%\"></span></span>" +
            "<small>${pretty(spec.value)} / ${pretty(spec.max)}</small></span>"
    }

    private fun rich(text: String) = inlines(InlineParser(autoClose = true).parse(text))

    private fun copyButton(text: String) =
        tool("copy", labels.copy, "data-copy=\"${esc(text)}\"")

    /** An icon button. The icon is drawn by message.css from the class; [label] is read by screen readers. */
    private fun tool(icon: String, label: String, data: String) =
        "<button class=\"tool $icon\" $data aria-label=\"${esc(label)}\" title=\"${esc(label)}\"></button>"

    private fun header(title: String, buttons: String) =
        "<div class=\"head\"><span>${esc(title)}</span>$buttons</div>"

    private fun code(language: String, code: String): String {
        val lang = language.trim().lowercase()
        return "<div class=\"card codeblock\" data-lang=\"${esc(lang)}\">" +
            header(lang.ifEmpty { "code" }, tool("copy", labels.copy, "data-copy-code")) +
            "<pre><code class=\"hljs\">${esc(code)}</code></pre></div>"
    }

    private fun mermaid(code: String) =
        "<div class=\"card diagram\" data-source=\"${esc(code)}\">" +
            header(labels.diagram, copyButton(code) + tool("expand", labels.expand, "data-expand")) +
            "<div class=\"canvas-area\"></div></div>"

    private fun table(t: Block.Table): String {
        fun row(cells: List<List<Inline>>, tag: String) = cells.mapIndexed { i, cell ->
            val align = when (t.aligns.getOrNull(i)) {
                CellAlign.Center -> "center"
                CellAlign.End -> "right"
                else -> "left"
            }
            "<$tag style=\"text-align:$align\">${inlines(cell)}</$tag>"
        }.joinToString("", "<tr>", "</tr>")
        return "<div class=\"table\"><table>${row(t.header, "th")}${t.rows.joinToString("") { row(it, "td") }}</table></div>"
    }

    private fun gita(g: Gita) = "<div class=\"card gita\"><div class=\"om\">\u0950</div>" +
        (if (g.heading.isNotBlank()) "<div class=\"time\">${rich(g.heading)}</div>" else "") +
        (if (g.shloka.isNotBlank()) "<div class=\"shloka\">${esc(g.shloka)}</div>" else "") +
        (if (g.meaning.isNotBlank()) "<hr><div class=\"muted\">${rich(g.meaning)}</div>" else "") +
        "<div class=\"actions\">" + copyButton(g.shloka + "\n\n" + g.meaning) +
        tool(
            "share",
            labels.share,
            "data-share=\"${esc(g.shloka)}\" data-heading=\"${esc(g.heading)}\" data-meaning=\"${esc(g.meaning)}\"",
        ) + "</div></div>"

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("\"", "&quot;").replace("'", "&#39;")
}
