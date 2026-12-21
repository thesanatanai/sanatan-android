package com.sanatanai.android.core

import org.junit.Assert.assertEquals
import org.junit.Test

class MathParsingTest {
    private fun parse(text: String, streaming: Boolean = false) = Markdown.parse(text, streaming)
    private fun inlines(text: String, streaming: Boolean = false): List<Inline> =
        (parse(text, streaming).single() as Block.Paragraph).inlines

    // --- inline ------------------------------------------------------------------------------

    @Test
    fun singleDollarsMakeInlineMaths() {
        assertEquals(
            listOf(Inline.Text("Energy is "), Inline.Math("E = mc^2"), Inline.Text(" in total.")),
            inlines("Energy is \$E = mc^2\$ in total."),
        )
    }

    @Test
    fun parenthesesMakeInlineMaths() {
        assertEquals(
            listOf(Inline.Text("Let "), Inline.Math("x_1"), Inline.Text(" and "), Inline.Math("y"), Inline.Text(" be real.")),
            inlines("Let \\(x_1\\) and \\( y \\) be real."),
        )
    }

    @Test
    fun underscoresAndStarsInsideMathsAreNotEmphasis() {
        assertEquals(listOf(Inline.Math("a_i * b_i")), inlines("\$a_i * b_i\$"))
        assertEquals(
            listOf(Inline.Bold(listOf(Inline.Text("sum "), Inline.Math("x_1 + x_2")))),
            inlines("**sum \$x_1 + x_2\$**"),
        )
    }

    @Test
    fun pricesAreNotMaths() {
        assertEquals(listOf(Inline.Text("It costs \$5.")), inlines("It costs \$5."))
        assertEquals(listOf(Inline.Text("Pay \$5 now and \$10 later")), inlines("Pay \$5 now and \$10 later"))
        assertEquals(listOf(Inline.Text("Between \$5-\$10 a month")), inlines("Between \$5-\$10 a month"))
        assertEquals(listOf(Inline.Text("a \$ b \$ c")), inlines("a \$ b \$ c"))
    }

    @Test
    fun aPriceBeforeARealFormulaDoesNotSwallowIt() {
        assertEquals(
            listOf(Inline.Text("It costs \$5 and "), Inline.Math("x"), Inline.Text(" is unknown")),
            inlines("It costs \$5 and \$x\$ is unknown"),
        )
    }

    @Test
    fun escapedDollarsAreLiteral() {
        assertEquals(listOf(Inline.Text("\$x\$ stays")), inlines("\\\$x\\\$ stays"))
        assertEquals(listOf(Inline.Math("a \\\$ b")), inlines("\$a \\\$ b\$"))
    }

    @Test
    fun codeSpansWinOverMaths() {
        assertEquals(
            listOf(Inline.Code("\$HOME"), Inline.Text(" and "), Inline.Code("\$PATH")),
            inlines("`\$HOME` and `\$PATH`"),
        )
    }

    @Test
    fun doubleDollarsInsideAParagraphAreInlineMaths() {
        assertEquals(
            listOf(Inline.Text("where "), Inline.Math("x^2"), Inline.Text(" is the square")),
            inlines("where \$\$x^2\$\$ is the square"),
        )
    }

    @Test
    fun mathsWorkInHeadingsListsAndTables() {
        val heading = parse("## Area \$\\pi r^2\$").single() as Block.Heading
        assertEquals(Inline.Math("\\pi r^2"), heading.inlines[1])

        val list = parse("- first \$a\$\n- second \$b\$").single() as Block.ListBlock
        assertEquals(Inline.Math("b"), (list.items[1].blocks[0] as Block.Paragraph).inlines[1])

        val table = parse("| f | value |\n|---|---|\n| \$x^2\$ | 4 |").single() as Block.Table
        assertEquals(listOf<Inline>(Inline.Math("x^2")), table.rows[0][0])
    }

    @Test
    fun anUnfinishedFormulaStaysPlainTextWhileStreaming() {
        assertEquals(listOf(Inline.Text("so \$x^")), inlines("so \$x^", streaming = true))
    }

    // --- display -----------------------------------------------------------------------------

    @Test
    fun dollarBlocksOnOneOrManyLines() {
        assertEquals(Block.MathBlock("x^2"), parse("\$\$x^2\$\$").single())
        assertEquals(Block.MathBlock("x^2"), parse("\$\$ x^2 \$\$").single())
        assertEquals(Block.MathBlock("a = b\n\\\\ c = d"), parse("\$\$\na = b\n\\\\ c = d\n\$\$").single())
        // Delimiters that share a line with the formula.
        assertEquals(Block.MathBlock("a\nb"), parse("\$\$ a\nb \$\$").single())
    }

    @Test
    fun bracketBlocks() {
        assertEquals(Block.MathBlock("\\int_0^1 x\\,dx"), parse("\\[ \\int_0^1 x\\,dx \\]").single())
        assertEquals(Block.MathBlock("a + b"), parse("\\[\na + b\n\\]").single())
    }

    @Test
    fun bareEnvironmentsAreDisplayMaths() {
        val text = "\\begin{align}\nx &= 1 \\\\\ny &= 2\n\\end{align}"
        assertEquals(Block.MathBlock(text), parse(text).single())
        val starred = "\\begin{align*}\nx &= 1\n\\end{align*}"
        assertEquals(Block.MathBlock(starred), parse("Before\n\n$starred\n\nAfter")[1])
    }

    @Test
    fun blocksBetweenParagraphsAndInsideListsAndQuotes() {
        val blocks = parse("Text\n\$\$\nx\n\$\$\nMore text")
        assertEquals(3, blocks.size)
        assertEquals(Block.MathBlock("x"), blocks[1])

        val list = parse("1. Step\n   \$\$\n   y = 2\n   \$\$\n2. Next").single() as Block.ListBlock
        assertEquals(Block.MathBlock("y = 2"), list.items[0].blocks[1])

        val quote = parse("> \$\$z\$\$").single() as Block.Quote
        assertEquals(Block.MathBlock("z"), quote.blocks.single())
    }

    @Test
    fun blankLinesInsideABlockDoNotEndIt() {
        assertEquals(Block.MathBlock("a\n\nb"), parse("\$\$\na\n\nb\n\$\$").single())
    }

    @Test
    fun anOpenBlockWaitsForItsClosingDelimiter() {
        assertEquals(Block.MathBlock("x^2 +", complete = false), parse("\$\$\nx^2 +", streaming = true).single())
        assertEquals(Block.MathBlock("a", complete = false), parse("\\[\na", streaming = true).single())
        assertEquals(
            Block.MathBlock("\\begin{align}\nx &= 1", complete = false),
            parse("\\begin{align}\nx &= 1", streaming = true).single(),
        )
    }

    @Test
    fun aFormulaFollowedByTextIsInlineMathsNotABlock() {
        val blocks = parse("\$\$x\$\$ is the answer")
        val para = blocks.single() as Block.Paragraph
        assertEquals(Inline.Math("x"), para.inlines[0])
    }

    @Test
    fun doubleDollarPricesAreNotBlocks() {
        val para = parse("\$\$5 a month").single() as Block.Paragraph
        assertEquals(listOf<Inline>(Inline.Text("\$\$5 a month")), para.inlines)
    }

    @Test
    fun mathsInsideCodeFencesAreLeftAlone() {
        val block = parse("```latex\n\$\$\nx\n\$\$\n```").single()
        assertEquals(Block.CodeBlock("latex", "\$\$\nx\n\$\$"), block)
    }

    @Test
    fun plainTextOfAFormulaIsItsSource() {
        assertEquals("see x^2", (parse("see \$x^2\$").single() as Block.Paragraph).inlines.plainText())
    }
}
