package com.sanatanai.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownTest {
    private fun parse(text: String, streaming: Boolean = false) = Markdown.parse(text, streaming)
    private fun inlines(text: String, streaming: Boolean = false): List<Inline> =
        (parse(text, streaming).single() as Block.Paragraph).inlines

    @Test
    fun headingsAndParagraphs() {
        val blocks = parse("# Title\n\nFirst line\nsecond line\n\n### Small")
        assertEquals(Block.Heading(1, listOf(Inline.Text("Title"))), blocks[0])
        assertEquals(Block.Paragraph(listOf(Inline.Text("First line\nsecond line"))), blocks[1])
        assertEquals(3, (blocks[2] as Block.Heading).level)
    }

    @Test
    fun emphasisCodeAndLinks() {
        val nodes = inlines("a **bold** and *it* and ~~gone~~ and `code` and [site](https://example.com)")
        assertEquals(Inline.Bold(listOf(Inline.Text("bold"))), nodes[1])
        assertEquals(Inline.Italic(listOf(Inline.Text("it"))), nodes[3])
        assertEquals(Inline.Strike(listOf(Inline.Text("gone"))), nodes[5])
        assertEquals(Inline.Code("code"), nodes[7])
        assertEquals(Inline.Link(listOf(Inline.Text("site")), "https://example.com"), nodes[9])
    }

    @Test
    fun boldItalicAndNesting() {
        assertEquals(
            listOf(Inline.Bold(listOf(Inline.Italic(listOf(Inline.Text("both")))))),
            inlines("***both***"),
        )
        assertEquals(
            listOf(Inline.Italic(listOf(Inline.Text("a "), Inline.Bold(listOf(Inline.Text("b"))), Inline.Text(" c")))),
            inlines("*a **b** c*"),
        )
    }

    @Test
    fun plainTextIsNotEmphasis() {
        assertEquals(listOf(Inline.Text("2 * 3 * 4 and snake_case_name")), inlines("2 * 3 * 4 and snake_case_name"))
        assertEquals(listOf(Inline.Text("*literal* stays")), inlines("\\*literal\\* stays"))
    }

    @Test
    fun unsafeLinksAreNotClickable() {
        assertEquals(listOf(Inline.Text("[x](javascript:alert(1))")), inlines("[x](javascript:alert(1))"))
        val nodes = inlines("see https://example.com/a?b=1, ok")
        assertEquals(Inline.Link(listOf(Inline.Text("https://example.com/a?b=1")), "https://example.com/a?b=1"), nodes[1])
        assertEquals(Inline.Text(", ok"), nodes[2])
    }

    @Test
    fun unorderedAndOrderedListsWithNesting() {
        val list = parse("- one\n- two\n    - nested\n- three").single() as Block.ListBlock
        assertEquals(false, list.ordered)
        assertEquals(3, list.items.size)
        val nested = list.items[1].blocks[1] as Block.ListBlock
        assertEquals(listOf(Block.Paragraph(listOf(Inline.Text("nested")))), nested.items.single().blocks)

        val ordered = parse("3. c\n4. d").single() as Block.ListBlock
        assertTrue(ordered.ordered)
        assertEquals(3, ordered.start)
        assertEquals(2, ordered.items.size)
    }

    @Test
    fun aListKeepsGoingAcrossBlankLinesAndNumberedItemsHoldBullets() {
        val list = parse("1. First\n\n2. Second\n   - a\n   - b\n\n3. Third").single() as Block.ListBlock
        assertEquals(3, list.items.size)
        assertEquals(2, ((list.items[1].blocks[1]) as Block.ListBlock).items.size)
    }

    @Test
    fun taskBoxes() {
        val list = parse("- [ ] todo\n- [x] done").single() as Block.ListBlock
        assertEquals(Block.Paragraph(listOf(Inline.Text("\u2610 todo"))), list.items[0].blocks[0])
        assertEquals(Block.Paragraph(listOf(Inline.Text("\u2611 done"))), list.items[1].blocks[0])
    }

    @Test
    fun codeFences() {
        val closed = parse("Intro\n\n```kotlin\nval x = 1\n\nprintln(x)\n```\n\nAfter")
        assertEquals(Block.CodeBlock("kotlin", "val x = 1\n\nprintln(x)"), closed[1])
        assertEquals(3, closed.size)
        val open = parse("```python\nprint('hi')", streaming = true).single()
        assertEquals(Block.CodeBlock("python", "print('hi')"), open)
    }

    @Test
    fun mermaidFencesBecomeDiagrams() {
        val closed = parse("Before\n\n```mermaid\nflowchart TD\n  A --> B\n```\n\nAfter")
        assertEquals(Block.MermaidBlock("flowchart TD\n  A --> B", complete = true), closed[1])
        assertEquals(3, closed.size)
        assertEquals(
            Block.MermaidBlock("graph LR\n  A --> B", complete = true),
            parse("```Mermaid\ngraph LR\n  A --> B\n```").single(),
        )
    }

    @Test
    fun mermaidWaitsForItsClosingFenceWhileStreaming() {
        val open = parse("```mermaid\nflowchart TD\n  A --> B", streaming = true).single()
        assertEquals(Block.MermaidBlock("flowchart TD\n  A --> B", complete = false), open)
        // The same text in a finished reply is drawn even without the closing fence.
        val finished = parse("```mermaid\nflowchart TD\n  A --> B").single()
        assertEquals(Block.MermaidBlock("flowchart TD\n  A --> B", complete = true), finished)
    }

    @Test
    fun emptyMermaidFenceStaysACodeBlock() {
        assertEquals(Block.CodeBlock("mermaid", ""), parse("```mermaid\n```").single())
    }

    @Test
    fun customTagsInsideCodeFencesAreLeftAlone() {
        val blocks = parse("```html\n<canvas>not a canvas</canvas>\n```")
        assertEquals(Block.CodeBlock("html", "<canvas>not a canvas</canvas>"), blocks.single())
    }

    @Test
    fun quotesRulesAndMath() {
        val blocks = parse("> quoted **text**\n> more\n\n---\n\n$$\nx^2\n$$")
        assertTrue(blocks[0] is Block.Quote)
        assertEquals(Block.Rule, blocks[1])
        assertEquals(Block.MathBlock("x^2"), blocks[2])
    }

    @Test
    fun tables() {
        val table = parse("| Name | Qty |\n|:--|--:|\n| Apple | 3 |\n| Pear | 5 |").single() as Block.Table
        assertEquals(listOf(CellAlign.Start, CellAlign.End), table.aligns)
        assertEquals(listOf(Inline.Text("Name")), table.header[0])
        assertEquals(2, table.rows.size)
        assertEquals(listOf(Inline.Text("5")), table.rows[1][1])
    }

    @Test
    fun aParagraphEndsAtTheNextBlock() {
        val blocks = parse("Steps:\n1. one\n2. two")
        assertEquals(2, blocks.size)
        assertTrue(blocks[1] is Block.ListBlock)
    }

    @Test
    fun shlokaTimelineAndCanvasBlocks() {
        val text = "Here:\n\n<gita>[Gita 1.1][line one\\nline two][meaning]</gita>\n\n" +
            "<timeline>[{\"time\":\"6 am\",\"heading\":\"Wake\",\"index\":1}]</timeline>\n\n" +
            "<canvas>\n# Essay\n\nBody with **bold**\n</canvas>\n\nDone?"
        val blocks = parse(text)
        assertEquals(5, blocks.size)
        assertEquals(Gita("Gita 1.1", "line one\nline two", "meaning"), (blocks[1] as Block.GitaBlock).gita)
        assertEquals("Wake", (blocks[2] as Block.TimelineBlock).items.single().heading)
        val canvas = blocks[3] as Block.CanvasBlock
        assertTrue(canvas.blocks[0] is Block.Heading)
        assertEquals("# Essay\n\nBody with **bold**", canvas.raw)
        assertEquals(Block.Paragraph(listOf(Inline.Text("Done?"))), blocks[4])
    }

    @Test
    fun aShlokaWrittenInsideAParagraphIsLiftedOut() {
        val blocks = parse("As said <gita>[Gita 2.47][कर्मण्येवाधिकारस्ते][]</gita> and so on")
        assertEquals(3, blocks.size)
        assertTrue(blocks[1] is Block.GitaBlock)
    }

    @Test
    fun chatButtonsBadgesAndMeters() {
        val nodes = inlines("Modify this? <chat-btn>Yes</chat-btn> <chat-btn>No</chat-btn>")
        assertEquals(Inline.ChatButton("Yes"), nodes[1])
        assertEquals(Inline.ChatButton("No"), nodes[3])

        val badge = inlines("<badge type=\"error\">Wrong formula</badge>").single()
        assertEquals(Inline.Badge(BadgeKind.Error, "Wrong formula"), badge)
        assertEquals(Inline.Badge(BadgeKind.Success, "ok"), inlines("<badge>ok</badge>").single())

        val meter = inlines("<meter min=\"0\" max=\"10\" value=\"7\"></meter>").single() as Inline.Meter
        assertEquals(0.7f, meter.spec.fraction(), 0.0001f)
    }

    @Test
    fun streamingClosesEmphasisAndHidesHalfWrittenTags() {
        assertEquals(listOf(Inline.Bold(listOf(Inline.Text("bol")))), inlines("**bol", streaming = true))
        assertEquals(listOf(Inline.Text("Hello")), inlines("Hello <chat-b", streaming = true))
        assertEquals(listOf(Inline.Text("Hello")), inlines("Hello </canv", streaming = true))
        assertEquals(listOf(Inline.Text("a < b")), inlines("a < b", streaming = true))
        val partial = parse("<gita>[Gita 1.1][धर्मक्षेत्रे", streaming = true).single() as Block.GitaBlock
        assertEquals("धर्मक्षेत्रे", partial.gita.shloka)
        // An unfinished button just shows its text until the closing tag arrives.
        assertEquals(listOf(Inline.Text(""), Inline.Text("Ye")), inlines("<chat-btn>Ye", streaming = true))
    }

    @Test
    fun emptyAndWhitespaceTextGiveNoBlocks() {
        assertTrue(parse("").isEmpty())
        assertTrue(parse("  \n\n ").isEmpty())
    }
}

class PlainTextTest {
    @Test
    fun stripsFormatting() {
        val nodes = Markdown.parse("a **b** `c` [d](https://e.com) <chat-btn>f</chat-btn>").single() as Block.Paragraph
        assertEquals("a b c d f", nodes.inlines.plainText())
    }
}
