package com.sanatanai.android.core

/** A stretch of an inline formula that is drawn in one style. */
data class MathRun(
    val text: String,
    val italic: Boolean = false,
    val bold: Boolean = false,
    val mono: Boolean = false,
    /** Size relative to the surrounding text: 1 is full size, 0.7 a first-level script. */
    val scale: Float = 1f,
    /** How far the baseline is raised, in em of the surrounding text. Below zero it is lowered. */
    val raise: Float = 0f,
)

/**
 * Turns the LaTeX of an inline formula into styled text that flows and wraps with the paragraph around it.
 *
 * This is deliberately not a typesetter. It reads the formula the way TeX's text style sets it: variables in
 * italics, real superscripts and subscripts (any depth), Greek letters and operators as Unicode, `\mathbb`
 * and `\mathcal` alphabets, accents as combining marks, and spaces around relations and operators. A
 * fraction is set as a vulgar fraction when there is one (`\frac12` gives ½), as a small slanted fraction
 * when it is short, and as `(a)/(b)` otherwise; a square root is `√x` or `√(x+1)`.
 *
 * Anything that needs two-dimensional layout (matrices, `\begin{...}` environments, `\overset`,
 * `\underbrace`) or that is not known makes [render] return null, and the caller shows the source instead.
 * Display formulas never come through here: they are drawn by KaTeX.
 */
object MathText {

    /** The runs for [latex], or null when it uses something plain text cannot show faithfully. */
    fun render(latex: String): List<MathRun>? = try {
        val nodes = Parser(latex).parseAll()
        Emitter().also { it.walk(Grp(nodes), Ctx()) }.finish().takeIf { it.isNotEmpty() }
    } catch (e: Unsupported) {
        null
    }

    /** The text of [runs] without any styling. */
    fun plain(runs: List<MathRun>): String = runs.joinToString("") { it.text }
}

private class Unsupported(message: String) : RuntimeException(message)

private const val THIN = "\u2009"
private const val MEDIUM = "\u2005"
private const val THICK = "\u2004"

// --- syntax tree ---------------------------------------------------------------------------------------

private enum class Kind { Ord, Var, Op, Rel, Open, Close, Punct, Big, Func }

private enum class Alpha { Math, Roman, Bold, BoldItalic, Italic, Mono, Blackboard, Calligraphic, Fraktur }

private sealed interface N

/** A symbol. [letter] marks the ones that take the alphabet of the surrounding style (x, y, alpha). */
private class Sym(val text: String, val kind: Kind, val letter: Boolean = false) : N

private class Grp(val items: List<N>) : N

private class Gap(val text: String) : N

/** [scripts] holds each script in source order; true is a superscript, false a subscript. */
private class Scripts(val base: N?, val scripts: List<Pair<Boolean, N>>) : N

private class Frac(val num: N, val den: N, val binom: Boolean) : N

private class Root(val index: N?, val body: N) : N

private class Styled(val alpha: Alpha, val body: N) : N

private class Words(val text: String, val bold: Boolean = false, val italic: Boolean = false, val mono: Boolean = false) : N

/** A combining [mark] on [body]: on every letter when [all] is set (overline), otherwise on the last one. */
private class Accent(val mark: String, val all: Boolean, val body: N) : N

// --- tables --------------------------------------------------------------------------------------------

private fun table(kind: Kind, vararg pairs: Pair<String, String>) = pairs.associate { (k, v) -> k to Sym(v, kind) }

private val GREEK_LOWER: Map<String, String> = mapOf(
    "alpha" to "α", "beta" to "β", "gamma" to "γ", "delta" to "δ", "epsilon" to "ϵ", "varepsilon" to "ε",
    "zeta" to "ζ", "eta" to "η", "theta" to "θ", "vartheta" to "ϑ", "iota" to "ι", "kappa" to "κ",
    "varkappa" to "ϰ", "lambda" to "λ", "mu" to "μ", "nu" to "ν", "xi" to "ξ", "omicron" to "ο", "pi" to "π",
    "varpi" to "ϖ", "rho" to "ρ", "varrho" to "ϱ", "sigma" to "σ", "varsigma" to "ς", "tau" to "τ",
    "upsilon" to "υ", "phi" to "ϕ", "varphi" to "φ", "chi" to "χ", "psi" to "ψ", "omega" to "ω",
)

private val SYMBOLS: Map<String, Sym> = buildMap {
    GREEK_LOWER.forEach { (k, v) -> put(k, Sym(v, Kind.Ord, letter = true)) }
    putAll(
        table(
            Kind.Ord,
            "Gamma" to "Γ", "Delta" to "Δ", "Theta" to "Θ", "Lambda" to "Λ", "Xi" to "Ξ", "Pi" to "Π",
            "Sigma" to "Σ", "Upsilon" to "Υ", "Phi" to "Φ", "Psi" to "Ψ", "Omega" to "Ω",
            "infty" to "∞", "partial" to "∂", "nabla" to "∇", "hbar" to "ℏ", "ell" to "ℓ", "Re" to "ℜ", "Im" to "ℑ",
            "aleph" to "ℵ", "wp" to "℘", "emptyset" to "∅", "varnothing" to "∅", "forall" to "∀", "exists" to "∃",
            "nexists" to "∄", "neg" to "¬", "lnot" to "¬", "angle" to "∠", "measuredangle" to "∡",
            "triangle" to "△", "square" to "□", "Box" to "□", "blacksquare" to "■", "prime" to "′",
            "degree" to "°", "checkmark" to "✓", "S" to "§", "P" to "¶", "copyright" to "©", "pounds" to "£",
            "imath" to "ı", "jmath" to "ȷ", "mho" to "℧", "flat" to "♭", "natural" to "♮", "sharp" to "♯",
            "clubsuit" to "♣", "diamondsuit" to "♢", "heartsuit" to "♡", "spadesuit" to "♠", "top" to "⊤",
            "bot" to "⊥", "complement" to "∁", "backslash" to "\\", "slash" to "/", "vert" to "|", "Vert" to "‖",
            "lvert" to "|", "rvert" to "|", "lVert" to "‖", "rVert" to "‖", "mid" to "∣", "nmid" to "∤",
            "dots" to "…", "ldots" to "…", "dotsc" to "…", "cdots" to "⋯", "dotsb" to "⋯", "vdots" to "⋮",
            "ddots" to "⋱", "therefore" to "∴", "because" to "∵", "textdollar" to "$", "colon" to ":",
        ),
    )
    putAll(
        table(
            Kind.Op,
            "times" to "×", "div" to "÷", "cdot" to "⋅", "pm" to "±", "mp" to "∓", "ast" to "∗", "star" to "⋆",
            "circ" to "∘", "bullet" to "•", "oplus" to "⊕", "ominus" to "⊖", "otimes" to "⊗", "oslash" to "⊘",
            "odot" to "⊙", "cup" to "∪", "cap" to "∩", "setminus" to "∖", "wedge" to "∧", "land" to "∧",
            "vee" to "∨", "lor" to "∨", "sqcup" to "⊔", "sqcap" to "⊓", "uplus" to "⊎", "dagger" to "†",
            "ddagger" to "‡", "diamond" to "⋄",
        ),
    )
    putAll(
        table(
            Kind.Rel,
            "leq" to "≤", "le" to "≤", "geq" to "≥", "ge" to "≥", "neq" to "≠", "ne" to "≠", "approx" to "≈",
            "sim" to "∼", "simeq" to "≃", "cong" to "≅", "ncong" to "≇", "nsim" to "≁", "equiv" to "≡",
            "propto" to "∝", "ll" to "≪", "gg" to "≫", "subset" to "⊂", "supset" to "⊃", "subseteq" to "⊆",
            "supseteq" to "⊇", "subsetneq" to "⊊", "supsetneq" to "⊋", "in" to "∈", "notin" to "∉", "ni" to "∋",
            "prec" to "≺", "succ" to "≻", "preceq" to "⪯", "succeq" to "⪰", "perp" to "⊥", "parallel" to "∥",
            "nparallel" to "∦", "vdash" to "⊢", "models" to "⊨", "doteq" to "≐", "asymp" to "≍", "bowtie" to "⋈",
            "lesssim" to "≲", "gtrsim" to "≳", "nless" to "≮", "ngtr" to "≯", "nleq" to "≰", "ngeq" to "≱",
            "to" to "→", "rightarrow" to "→", "leftarrow" to "←", "gets" to "←", "leftrightarrow" to "↔",
            "Rightarrow" to "⇒", "Leftarrow" to "⇐", "Leftrightarrow" to "⇔", "implies" to "⟹",
            "impliedby" to "⟸", "iff" to "⟺", "mapsto" to "↦", "longmapsto" to "⟼", "longrightarrow" to "⟶",
            "longleftarrow" to "⟵", "longleftrightarrow" to "⟷", "Longrightarrow" to "⟹", "Longleftarrow" to "⟸",
            "Longleftrightarrow" to "⟺", "uparrow" to "↑", "downarrow" to "↓", "updownarrow" to "↕",
            "Uparrow" to "⇑", "Downarrow" to "⇓", "nearrow" to "↗", "searrow" to "↘", "swarrow" to "↙",
            "nwarrow" to "↖", "rightleftharpoons" to "⇌", "leftrightharpoons" to "⇋", "hookrightarrow" to "↪",
            "hookleftarrow" to "↩", "rightharpoonup" to "⇀", "twoheadrightarrow" to "↠", "rightsquigarrow" to "⇝",
        ),
    )
    putAll(
        table(
            Kind.Big,
            "sum" to "∑", "prod" to "∏", "coprod" to "∐", "int" to "∫", "iint" to "∬", "iiint" to "∭",
            "oint" to "∮", "bigcup" to "⋃", "bigcap" to "⋂", "bigvee" to "⋁", "bigwedge" to "⋀",
            "bigoplus" to "⨁", "bigotimes" to "⨂", "bigsqcup" to "⨆",
        ),
    )
    putAll(
        table(
            Kind.Open,
            "langle" to "⟨", "lbrace" to "{", "lbrack" to "[", "lceil" to "⌈", "lfloor" to "⌊", "lparen" to "(",
        ),
    )
    putAll(
        table(
            Kind.Close,
            "rangle" to "⟩", "rbrace" to "}", "rbrack" to "]", "rceil" to "⌉", "rfloor" to "⌋", "rparen" to ")",
        ),
    )
}

private val FUNCTIONS = setOf(
    "sin", "cos", "tan", "cot", "sec", "csc", "arcsin", "arccos", "arctan", "sinh", "cosh", "tanh", "coth",
    "log", "ln", "lg", "exp", "lim", "limsup", "liminf", "max", "min", "sup", "inf", "det", "dim", "ker",
    "gcd", "deg", "arg", "hom", "Pr", "tr", "rank", "sgn",
)

private val ACCENTS: Map<String, Pair<String, Boolean>> = mapOf(
    "hat" to ("\u0302" to false), "widehat" to ("\u0302" to false), "check" to ("\u030C" to false),
    "tilde" to ("\u0303" to false), "widetilde" to ("\u0303" to false), "acute" to ("\u0301" to false),
    "grave" to ("\u0300" to false), "dot" to ("\u0307" to false), "ddot" to ("\u0308" to false),
    "dddot" to ("\u20DB" to false), "breve" to ("\u0306" to false), "bar" to ("\u0304" to false),
    "vec" to ("\u20D7" to false), "overrightarrow" to ("\u20D7" to false), "overleftarrow" to ("\u20D6" to false),
    "mathring" to ("\u030A" to false), "overline" to ("\u0305" to true), "underline" to ("\u0332" to true),
)

private val STYLES = mapOf(
    "mathrm" to Alpha.Roman, "mathsf" to Alpha.Roman, "mathnormal" to Alpha.Math, "mathbf" to Alpha.Bold,
    "boldsymbol" to Alpha.BoldItalic, "bm" to Alpha.BoldItalic, "mathit" to Alpha.Italic, "mathtt" to Alpha.Mono,
    "mathbb" to Alpha.Blackboard, "Bbb" to Alpha.Blackboard, "mathcal" to Alpha.Calligraphic,
    "mathscr" to Alpha.Calligraphic, "mathfrak" to Alpha.Fraktur,
)

/** Commands that only change TeX's sizing or spacing, which text has no use for. */
private val IGNORED = setOf(
    "displaystyle", "textstyle", "scriptstyle", "scriptscriptstyle", "limits", "nolimits", "relax", "nonumber",
    "notag", "strut",
)

/** Commands for a delimiter whose size TeX would adapt. The delimiter that follows is drawn as it is. */
private val SIZERS = setOf(
    "left", "right", "middle", "big", "Big", "bigg", "Bigg", "bigl", "bigr", "Bigl", "Bigr", "biggl", "biggr",
    "Biggl", "Biggr",
)

private val VULGAR = mapOf(
    "1/2" to "½", "1/3" to "⅓", "2/3" to "⅔", "1/4" to "¼", "3/4" to "¾", "1/5" to "⅕", "2/5" to "⅖",
    "3/5" to "⅗", "4/5" to "⅘", "1/6" to "⅙", "5/6" to "⅚", "1/7" to "⅐", "1/8" to "⅛", "3/8" to "⅜",
    "5/8" to "⅝", "7/8" to "⅞", "1/9" to "⅑", "0/3" to "↉",
)

private val NEGATED = mapOf(
    "=" to "≠", "∈" to "∉", "∋" to "∌", "⊂" to "⊄", "⊃" to "⊅", "⊆" to "⊈", "⊇" to "⊉", "≡" to "≢",
    "≈" to "≉", "∼" to "≁", "≤" to "≰", "≥" to "≱", "<" to "≮", ">" to "≯", "∃" to "∄", "→" to "↛",
    "←" to "↚", "⇒" to "⇏", "⇔" to "⇎", "∣" to "∤", "∥" to "∦", "|" to "∤",
)

// --- reading -------------------------------------------------------------------------------------------

private fun isAsciiLetter(c: Char) = c in 'a'..'z' || c in 'A'..'Z'

private class Parser(private val s: String) {
    private var p = 0

    fun parseAll(): List<N> = parseSeq(inBraces = false)

    private fun skipSpace() {
        while (p < s.length && s[p].isWhitespace()) p++
    }

    private fun parseSeq(inBraces: Boolean): List<N> {
        val out = ArrayList<N>()
        while (true) {
            skipSpace()
            if (p >= s.length) {
                if (inBraces) throw Unsupported("unclosed brace")
                return out
            }
            if (s[p] == '}') {
                if (!inBraces) throw Unsupported("stray brace")
                p++
                return out
            }
            parseTerm()?.let { out += it }
        }
    }

    /** An atom with the `^` and `_` that follow it. */
    private fun parseTerm(): N? {
        var base: N? = null
        if (s[p] != '^' && s[p] != '_') base = parseAtom() ?: return null
        val scripts = ArrayList<Pair<Boolean, N>>()
        while (true) {
            skipSpace()
            if (p >= s.length || (s[p] != '^' && s[p] != '_')) break
            val sup = s[p] == '^'
            p++
            scripts += sup to parseArg()
        }
        return if (scripts.isEmpty()) base else Scripts(base, scripts)
    }

    /** What follows `^`, `_` or a command that takes an argument: a `{group}` or one token. */
    private fun parseArg(): N {
        skipSpace()
        if (p >= s.length) throw Unsupported("missing argument")
        return when (s[p]) {
            '{' -> { p++; Grp(parseSeq(inBraces = true)) }
            '}', '^', '_' -> throw Unsupported("missing argument")
            else -> parseAtom() ?: Grp(emptyList())
        }
    }

    private fun parseAtom(): N? {
        val c = s[p]
        when (c) {
            '{' -> { p++; return Grp(parseSeq(inBraces = true)) }
            '\\' -> return parseCommand()
            '%' -> {
                while (p < s.length && s[p] != '\n') p++
                return null
            }
            '&' -> throw Unsupported("alignment")
            '~' -> { p++; return Gap("\u00A0") }
            '\'' -> {
                var n = 0
                while (p < s.length && s[p] == '\'') { n++; p++ }
                return Sym(when (n) { 1 -> "′"; 2 -> "″"; 3 -> "‴"; else -> "⁗" }, Kind.Ord)
            }
        }
        p++
        return when {
            isAsciiLetter(c) || c in 'α'..'ω' -> Sym(c.toString(), Kind.Var, letter = true)
            c == '+' -> Sym("+", Kind.Op)
            c == '-' -> Sym("−", Kind.Op)
            c == '*' -> Sym("∗", Kind.Op)
            c == '=' || c == '<' || c == '>' || c == ':' -> Sym(c.toString(), Kind.Rel)
            c == ',' || c == ';' -> Sym(c.toString(), Kind.Punct)
            c == '(' || c == '[' -> Sym(c.toString(), Kind.Open)
            c == ')' || c == ']' -> Sym(c.toString(), Kind.Close)
            else -> Sym(c.toString(), Kind.Ord)
        }
    }

    private fun parseCommand(): N? {
        p++ // the backslash
        if (p >= s.length) throw Unsupported("dangling backslash")
        val first = s[p]
        if (!isAsciiLetter(first)) {
            p++
            return controlSymbol(first)
        }
        val start = p
        while (p < s.length && isAsciiLetter(s[p])) p++
        val name = s.substring(start, p)
        if (p < s.length && s[p] == '*') p++ // \operatorname*, \hspace*
        return command(name)
    }

    private fun controlSymbol(c: Char): N? = when (c) {
        ',' -> Gap(THIN)
        ':', '>' -> Gap(MEDIUM)
        ';' -> Gap(THICK)
        ' ' -> Gap(" ")
        '!', '/', '-' -> Gap("")
        '{' -> Sym("{", Kind.Open)
        '}' -> Sym("}", Kind.Close)
        '|' -> Sym("‖", Kind.Ord)
        '%', '$', '#', '&', '_' -> Sym(c.toString(), Kind.Ord)
        else -> throw Unsupported("\\$c")
    }

    private fun command(name: String): N? {
        SYMBOLS[name]?.let { return it }
        if (name in FUNCTIONS) return Sym(name, Kind.Func)
        STYLES[name]?.let { return Styled(it, parseArg()) }
        ACCENTS[name]?.let { (mark, all) -> return Accent(mark, all, parseArg()) }
        return when (name) {
            "frac", "dfrac", "tfrac", "cfrac" -> Frac(parseArg(), parseArg(), binom = false)
            "binom", "dbinom", "tbinom" -> Frac(parseArg(), parseArg(), binom = true)
            "sqrt" -> {
                skipSpace()
                var index: N? = null
                if (p < s.length && s[p] == '[') {
                    val end = s.indexOf(']', p)
                    if (end < 0) throw Unsupported("root index")
                    index = Grp(Parser(s.substring(p + 1, end)).parseAll())
                    p = end + 1
                }
                Root(index, parseArg())
            }
            "text", "textrm", "textnormal", "mbox", "hbox", "textsf" -> Words(rawArg())
            "textbf" -> Words(rawArg(), bold = true)
            "textit", "emph" -> Words(rawArg(), italic = true)
            "texttt" -> Words(rawArg(), mono = true)
            "operatorname" -> Sym(rawArg().trim(), Kind.Func)
            "mathop", "mathrel", "mathbin", "mathord", "mathpunct", "mathinner", "mathopen", "mathclose" -> parseArg()
            "not" -> negated()
            "quad" -> Gap("\u2003")
            "qquad" -> Gap("\u2003\u2003")
            "space" -> Gap(" ")
            "enspace" -> Gap("\u2002")
            "thinspace" -> Gap(THIN)
            "negthinspace" -> Gap("")
            "hspace", "mspace" -> { rawArg(); Gap(" ") }
            "phantom", "hphantom", "vphantom" -> { parseArg(); Gap(" ") }
            "textcolor" -> { rawArg(); parseArg() }
            "color" -> { rawArg(); null }
            "bmod" -> Grp(listOf(Gap(" "), Words("mod"), Gap(" ")))
            "pmod" -> Grp(listOf(Gap(" "), Sym("(", Kind.Open), Words("mod"), Gap(THIN), parseArg(), Sym(")", Kind.Close)))
            "mod" -> Grp(listOf(Gap(" "), Words("mod"), Gap(" "), parseArg()))
            in IGNORED -> null
            in SIZERS -> {
                skipSpace()
                if (p < s.length && s[p] == '.') p++ // \left. and \right. are invisible
                null
            }
            else -> throw Unsupported("\\$name")
        }
    }

    /** `\not=` is ≠, and so on; other symbols get a slash drawn through them. */
    private fun negated(): N {
        val target = parseArg()
        val sym = target as? Sym
        val composed = sym?.let { NEGATED[it.text] }
        return if (sym != null && composed != null) Sym(composed, sym.kind) else Accent("\u0338", all = false, body = target)
    }

    /** The text of a `{...}` argument that is not maths, such as `\text{ if }`. Spaces are kept. */
    private fun rawArg(): String {
        skipSpace()
        if (p >= s.length || s[p] != '{') throw Unsupported("missing text argument")
        p++
        val out = StringBuilder()
        var depth = 1
        while (p < s.length) {
            val c = s[p]
            when {
                c == '\\' && p + 1 < s.length -> {
                    val n = s[p + 1]
                    when {
                        n in "%$#&_{}" -> out.append(n)
                        n == ' ' || n == ',' -> out.append(if (n == ' ') ' ' else THIN)
                        else -> throw Unsupported("command inside text")
                    }
                    p += 2
                    continue
                }
                c == '{' -> { depth++; out.append(c) }
                c == '}' -> { depth--; if (depth == 0) { p++; return out.toString() }; out.append(c) }
                else -> out.append(c)
            }
            p++
        }
        throw Unsupported("unclosed text")
    }
}

// --- writing -------------------------------------------------------------------------------------------

private data class Ctx(val alpha: Alpha = Alpha.Math, val scale: Float = 1f, val raise: Float = 0f) {
    val inScript get() = scale < 0.99f
}

private fun scriptScale(scale: Float) = if (scale > 0.8f) 0.7f else 0.5f

private class Emitter {
    private val segments = ArrayList<MathRun>()
    private var prev: Kind? = null
    private var pendingThin = false

    fun finish(): List<MathRun> {
        val merged = ArrayList<MathRun>()
        for (run in segments) {
            if (run.text.isEmpty()) continue
            val last = merged.lastOrNull()
            if (last != null && last.sameStyle(run)) merged[merged.lastIndex] = last.copy(text = last.text + run.text) else merged += run
        }
        // Spacing that ended up at either edge only pushes the formula away from its neighbours.
        while (merged.isNotEmpty() && merged.first().text.isBlank()) merged.removeAt(0)
        while (merged.isNotEmpty() && merged.last().text.isBlank()) merged.removeAt(merged.lastIndex)
        if (merged.isNotEmpty()) {
            merged[0] = merged[0].let { it.copy(text = it.text.trimStart()) }
            merged[merged.lastIndex] = merged.last().let { it.copy(text = it.text.trimEnd()) }
        }
        return merged
    }

    private fun MathRun.sameStyle(o: MathRun) =
        italic == o.italic && bold == o.bold && mono == o.mono && scale == o.scale && raise == o.raise

    private fun add(text: String, ctx: Ctx, italic: Boolean = false, bold: Boolean = false, mono: Boolean = false) {
        if (text.isNotEmpty()) segments += MathRun(text, italic, bold, mono, ctx.scale, ctx.raise)
    }

    fun walk(n: N, ctx: Ctx) {
        when (n) {
            is Grp -> n.items.forEach { walk(it, ctx) }
            is Gap -> add(n.text, ctx)
            is Sym -> symbol(n, ctx)
            is Words -> {
                pendingThin = false
                add(n.text, ctx, italic = n.italic, bold = n.bold, mono = n.mono)
                prev = Kind.Ord
            }
            is Styled -> walk(n.body, ctx.copy(alpha = n.alpha))
            is Scripts -> scripts(n, ctx)
            is Frac -> fraction(n, ctx)
            is Root -> root(n, ctx)
            is Accent -> accent(n, ctx)
        }
    }

    private fun place(text: String, kind: Kind, ctx: Ctx, italic: Boolean = false, bold: Boolean = false, mono: Boolean = false) {
        var before = ""
        var after = ""
        if (!ctx.inScript) {
            when (kind) {
                Kind.Rel -> { if (prev != null) before = " "; after = " " }
                Kind.Op -> if (prev != null && prev !in UNARY_AFTER) { before = THIN; after = THIN }
                Kind.Punct -> after = THIN
                else -> Unit
            }
            if (pendingThin && (kind == Kind.Ord || kind == Kind.Var || kind == Kind.Big || kind == Kind.Func)) before = THIN + before
        }
        pendingThin = false
        add(before, ctx)
        add(text, ctx, italic, bold, mono)
        add(after, ctx)
        prev = kind
        if (!ctx.inScript && (kind == Kind.Func || kind == Kind.Big)) pendingThin = true
    }

    private fun symbol(sym: Sym, ctx: Ctx) {
        val bold = ctx.alpha == Alpha.Bold || ctx.alpha == Alpha.BoldItalic
        if (sym.letter) {
            when (ctx.alpha) {
                Alpha.Math -> place(sym.text, sym.kind, ctx, italic = true)
                Alpha.Italic -> place(sym.text, sym.kind, ctx, italic = true)
                Alpha.BoldItalic -> place(sym.text, sym.kind, ctx, italic = true, bold = true)
                Alpha.Bold -> place(sym.text, sym.kind, ctx, bold = true)
                Alpha.Roman -> place(sym.text, sym.kind, ctx)
                Alpha.Mono -> place(sym.text, sym.kind, ctx, mono = true)
                Alpha.Blackboard -> place(blackboard(sym.text), sym.kind, ctx)
                Alpha.Calligraphic -> place(calligraphic(sym.text), sym.kind, ctx)
                Alpha.Fraktur -> place(fraktur(sym.text), sym.kind, ctx)
            }
            return
        }
        val text = if (ctx.alpha == Alpha.Blackboard && sym.text.length == 1 && sym.text[0].isDigit()) blackboard(sym.text) else sym.text
        place(text, sym.kind, ctx, bold = bold, mono = ctx.alpha == Alpha.Mono)
    }

    private fun scripts(n: Scripts, ctx: Ctx) {
        n.base?.let { walk(it, ctx) }
        val keepPrev = prev
        val keepThin = pendingThin
        pendingThin = false
        val child = scriptScale(ctx.scale)
        for ((sup, body) in n.scripts) {
            val shift = if (sup) 0.4f else -0.2f
            prev = null
            walk(body, ctx.copy(scale = child, raise = ctx.raise + shift * ctx.scale))
        }
        prev = keepPrev
        pendingThin = keepThin
    }

    // --- fractions and roots -----------------------------------------------------------------------

    private fun fraction(n: Frac, ctx: Ctx) {
        if (n.binom) {
            place("(", Kind.Open, ctx)
            walk(n.num, ctx)
            add(" choose ", ctx)
            prev = null
            walk(n.den, ctx)
            place(")", Kind.Close, ctx)
            return
        }
        val num = flat(n.num)
        val den = flat(n.den)
        val vulgar = if (num != null && den != null) VULGAR["$num/$den"] else null
        when {
            vulgar != null -> place(vulgar, Kind.Ord, ctx)
            num != null && den != null && num.length <= 2 && den.length <= 2 -> {
                // A small slanted fraction: numerator raised, denominator lowered, both smaller.
                val child = scriptScale(ctx.scale)
                prev = null
                walk(n.num, ctx.copy(scale = child, raise = ctx.raise + 0.38f * ctx.scale))
                add("\u2044", ctx)
                prev = null
                walk(n.den, ctx.copy(scale = child, raise = ctx.raise - 0.1f * ctx.scale))
                prev = Kind.Ord
            }
            else -> {
                operand(n.num, ctx)
                add("/", ctx)
                prev = Kind.Ord
                operand(n.den, ctx)
            }
        }
    }

    /** One side of `(a)/(b)`: in parentheses unless it is a single symbol. */
    private fun operand(n: N, ctx: Ctx) {
        val text = flat(n)
        if (text != null && text.length <= 1) {
            walk(n, ctx)
            return
        }
        place("(", Kind.Open, ctx)
        walk(n, ctx)
        place(")", Kind.Close, ctx)
    }

    private fun root(n: Root, ctx: Ctx) {
        val indexNode = n.index
        val index = indexNode?.let { flat(it) }
        when {
            indexNode == null || index == "2" -> place("√", Kind.Ord, ctx)
            index == "3" -> place("∛", Kind.Ord, ctx)
            index == "4" -> place("∜", Kind.Ord, ctx)
            else -> {
                prev = null
                walk(indexNode, ctx.copy(scale = scriptScale(ctx.scale), raise = ctx.raise + 0.4f * ctx.scale))
                place("√", Kind.Ord, ctx)
            }
        }
        val body = flat(n.body)
        if (body != null && (body.length <= 1 || (body.length <= 4 && body.all { it.isDigit() }))) {
            walk(n.body, ctx)
        } else {
            place("(", Kind.Open, ctx)
            walk(n.body, ctx)
            place(")", Kind.Close, ctx)
        }
    }

    private fun accent(n: Accent, ctx: Ctx) {
        val start = segments.size
        walk(n.body, ctx)
        val written = segments.subList(start, segments.size)
        if (written.isEmpty()) return
        if (n.all) {
            for (i in written.indices) {
                val run = written[i]
                written[i] = run.copy(text = run.text.map { if (it.isWhitespace()) "$it" else "$it${n.mark}" }.joinToString(""))
            }
            return
        }
        val i = written.indexOfLast { it.text.isNotBlank() }
        if (i >= 0) written[i] = written[i].let { it.copy(text = it.text.trimEnd() + n.mark) }
    }

    /** The plain text of [n] when it is only symbols, or null when it has structure of its own. */
    private fun flat(n: N): String? = when (n) {
        is Sym -> n.text
        is Grp -> n.items.map { flat(it) ?: return null }.joinToString("")
        is Gap -> ""
        else -> null
    }

    private companion object {
        val UNARY_AFTER = setOf(Kind.Op, Kind.Rel, Kind.Open, Kind.Punct, Kind.Big, Kind.Func)
    }
}

// --- alphabets -----------------------------------------------------------------------------------------

private fun mapLetters(text: String, upper: (Char) -> Int?, lower: (Char) -> Int?, digit: ((Char) -> Int?)? = null): String {
    val out = StringBuilder()
    for (c in text) {
        val cp = when (c) {
            in 'A'..'Z' -> upper(c)
            in 'a'..'z' -> lower(c)
            in '0'..'9' -> digit?.invoke(c)
            else -> null
        }
        if (cp != null) out.appendCodePoint(cp) else out.append(c)
    }
    return out.toString()
}

private fun blackboard(text: String) = mapLetters(
    text,
    upper = { c ->
        when (c) {
            'C' -> 0x2102; 'H' -> 0x210D; 'N' -> 0x2115; 'P' -> 0x2119; 'Q' -> 0x211A; 'R' -> 0x211D; 'Z' -> 0x2124
            else -> 0x1D538 + (c - 'A')
        }
    },
    lower = { c -> 0x1D552 + (c - 'a') },
    digit = { c -> 0x1D7D8 + (c - '0') },
)

private fun calligraphic(text: String) = mapLetters(
    text,
    upper = { c ->
        when (c) {
            'B' -> 0x212C; 'E' -> 0x2130; 'F' -> 0x2131; 'H' -> 0x210B; 'I' -> 0x2110; 'L' -> 0x2112
            'M' -> 0x2133; 'R' -> 0x211B
            else -> 0x1D49C + (c - 'A')
        }
    },
    lower = { c ->
        when (c) {
            'e' -> 0x212F; 'g' -> 0x210A; 'o' -> 0x2134
            else -> 0x1D4B6 + (c - 'a')
        }
    },
)

private fun fraktur(text: String) = mapLetters(
    text,
    upper = { c ->
        when (c) {
            'C' -> 0x212D; 'H' -> 0x210C; 'I' -> 0x2111; 'R' -> 0x211C; 'Z' -> 0x2128
            else -> 0x1D504 + (c - 'A')
        }
    },
    lower = { c -> 0x1D51E + (c - 'a') },
)
