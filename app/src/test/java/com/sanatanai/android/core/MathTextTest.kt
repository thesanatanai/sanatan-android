package com.sanatanai.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MathTextTest {
    private val thin = "\u2009"

    private fun runs(latex: String) = MathText.render(latex) ?: error("not supported: $latex")
    private fun text(latex: String) = MathText.plain(runs(latex)).replace(thin, "·")

    @Test
    fun variablesAreItalicAndDigitsAreUpright() {
        val r = runs("x2")
        assertEquals(listOf(MathRun("x", italic = true), MathRun("2")), r)
    }

    @Test
    fun superscriptsAreSmallerAndRaised() {
        val r = runs("E = mc^2")
        assertEquals("E = mc2", MathText.plain(r))
        val two = r.last()
        assertEquals("2", two.text)
        assertEquals(0.7f, two.scale, 0.001f)
        assertTrue(two.raise > 0.2f)
        assertEquals(1f, r.first().scale, 0.001f)
    }

    @Test
    fun subscriptsAreLowered() {
        val r = runs("H_2O")
        assertEquals("H2O", MathText.plain(r))
        assertTrue(r[1].raise < 0f)
        assertEquals(0f, r[2].raise, 0.001f)
    }

    @Test
    fun scriptsNestToAnyDepthAndGetSmaller() {
        val r = runs("x^{y^z}")
        assertEquals("xyz", MathText.plain(r))
        assertTrue(r[2].scale < r[1].scale)
        assertTrue(r[2].raise > r[1].raise)
    }

    @Test
    fun bothScriptsKeepTheirSourceOrder() {
        assertEquals("ai,j2", MathText.plain(runs("a_{i,j}^{2}")))
        assertEquals("a21", MathText.plain(runs("a^2_1")))
    }

    @Test
    fun spacesAroundRelationsAndBinaryOperatorsButNotInScriptsOrAfterOperators() {
        assertEquals("x·+·y = z", text("x+y=z"))
        assertEquals("−x", text("-x"))
        assertEquals("a = −1", text("a=-1"))
        assertEquals("(−1)", text("(-1)"))
        assertEquals("n−1", text("n^{-1}"))
        assertEquals("1,·2,·3", text("1,2,3"))
    }

    @Test
    fun greekLettersAndSymbols() {
        assertEquals("α·+·β", text("\\alpha+\\beta"))
        assertEquals("Δt ≥ ħ", text("\\Delta t \\geq \\hbar").replace("ℏ", "ħ"))
        assertEquals("∞", text("\\infty"))
        assertEquals("a ≠ b", text("a \\neq b"))
        assertEquals("x → ∞", text("x \\to \\infty"))
        val alpha = runs("\\alpha").single()
        assertTrue(alpha.italic)
        assertTrue(!runs("\\Omega").single().italic)
    }

    @Test
    fun fractions() {
        assertEquals("½", text("\\frac{1}{2}"))
        assertEquals("¾", text("\\frac34"))
        assertEquals("a⁄b", text("\\frac{a}{b}"))
        val slanted = runs("\\frac{a}{b}")
        assertTrue(slanted[0].raise > 0f && slanted[0].scale < 1f)
        assertTrue(slanted.last().raise < 0f)
        assertEquals("(n(n·+·1))/2", text("\\frac{n(n+1)}{2}"))
        assertEquals("(−b·±·√(b2·−·4ac))/(2a)", text("\\frac{-b \\pm \\sqrt{b^2-4ac}}{2a}"))
        assertEquals("(n choose k)", text("\\binom{n}{k}"))
    }

    @Test
    fun roots() {
        assertEquals("√x", text("\\sqrt{x}"))
        assertEquals("√2", text("\\sqrt2"))
        assertEquals("√(x·+·1)", text("\\sqrt{x+1}"))
        assertEquals("∛27 = 3", text("\\sqrt[3]{27} = 3"))
        val nth = runs("\\sqrt[5]{x}")
        assertEquals("5√x", MathText.plain(nth))
        assertTrue(nth.first().raise > 0f)
    }

    @Test
    fun bigOperatorsKeepTheirLimitsAsScripts() {
        assertEquals("∑i=1n·i", text("\\sum_{i=1}^{n} i"))
        assertEquals("∫01·f(x)·dx", text("\\int_0^1 f(x)\\,dx"))
        assertEquals("limx→0", text("\\lim_{x\\to 0}"))
    }

    @Test
    fun functionNamesAreUpright() {
        val r = runs("\\sin x")
        assertEquals("sin·x", MathText.plain(r).replace(thin, "·"))
        assertTrue(!r[0].italic)
        assertEquals("log2·n", text("\\log_2 n"))
        assertEquals("Var(X)", text("\\operatorname{Var}(X)"))
        assertEquals("sin(x)", text("\\sin(x)"))
    }

    @Test
    fun fontCommands() {
        assertTrue(runs("\\mathbf{v}").single().bold)
        assertTrue(!runs("\\mathrm{d}x")[0].italic)
        assertEquals("ℝn", text("\\mathbb{R}^n"))
        assertEquals("ℕ ⊂ ℤ", text("\\mathbb{N} \\subset \\mathbb{Z}"))
        assertEquals("ℒ", text("\\mathcal{L}"))
        assertEquals("kg·m", text("\\mathrm{kg} \\cdot m").replace("⋅", "").replace("··", "·"))
        assertTrue(runs("\\mathtt{x}").single().mono)
    }

    @Test
    fun textKeepsItsSpacesAndIsUpright() {
        val r = runs("x \\text{ if } y")
        assertEquals("x if y", MathText.plain(r))
        assertTrue(r[0].italic)
        assertTrue(!r[1].italic)
        assertEquals("x", text("\\text{x}"))
    }

    @Test
    fun accentsBecomeCombiningMarks() {
        assertEquals("x\u0302", text("\\hat{x}"))
        assertEquals("v\u20D7", text("\\vec{v}"))
        assertEquals("A\u0305B\u0305", text("\\overline{AB}"))
        assertEquals("\u2209", text("\\not\\in"))
        assertEquals("a\u0338", text("\\not a"))
    }

    @Test
    fun primesSpacingAndSizingCommands() {
        assertEquals("f′(x)", text("f'(x)"))
        assertEquals("f″", text("f''"))
        assertEquals("a b", text("a\\ b"))
        assertEquals("(x)2", text("\\left( x \\right)^2"))
        assertEquals("x", text("\\left. x \\right."))
        assertEquals("x", text("\\displaystyle x"))
        assertEquals("a%", text("a\\%"))
    }

    @Test
    fun spacingCommandsAtTheEdgesAreTrimmed() {
        assertEquals("x", text("\\, x \\;"))
        assertEquals("x", text("  x  "))
    }

    @Test
    fun whatNeedsTwoDimensionsIsNotSupported() {
        assertNull(MathText.render("\\begin{pmatrix} a & b \\\\ c & d \\end{pmatrix}"))
        assertNull(MathText.render("a \\\\ b"))
        assertNull(MathText.render("\\overset{a}{=}"))
        assertNull(MathText.render("\\unknownmacro"))
        assertNull(MathText.render("a & b"))
        assertNull(MathText.render("{a"))
        assertNull(MathText.render("a}"))
        assertNull(MathText.render("x^"))
        assertNull(MathText.render("\\frac{1}"))
        assertNull(MathText.render(""))
    }

    @Test
    fun commentsAreIgnored() {
        assertEquals("a", text("a % the rest of this line"))
    }

    @Test
    fun garbageNeverThrows() {
        val pieces = listOf("\\", "{", "}", "^", "_", "\\frac", "\\sqrt[", "$", "&", "\\text{", "\\left", "x", " ", "\\\\", "'", "~")
        val random = java.util.Random(7)
        repeat(3000) {
            val sb = StringBuilder()
            repeat(random.nextInt(12)) { sb.append(pieces[random.nextInt(pieces.size)]) }
            MathText.render(sb.toString()) // must return runs or null, never throw
        }
    }
}
