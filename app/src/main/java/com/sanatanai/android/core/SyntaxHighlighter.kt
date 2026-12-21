package com.sanatanai.android.core

/** What a stretch of code is, which the UI turns into a colour. Code that is not listed is plain. */
enum class TokenType {
    Keyword, Type, Constant, Builtin, Function, Variable, Property, Attribute, Tag,
    String, Number, Comment, Operator, Punctuation, Annotation, Meta, Inserted, Deleted,
}

/** [start] until [end] of the code is of [type]. Tokens never overlap and come in order. */
data class Token(val start: Int, val end: Int, val type: TokenType)

/**
 * Finds the syntax of a fenced code block. It is a small lexer, not a parser: each language lists the patterns
 * that matter (comments, strings, numbers, keywords, ...) and the first one that matches at the current
 * position wins. That is enough for good colouring, copes with half-written code while a reply is still
 * streaming (an unfinished string or comment simply runs to the end), and never fails: code in a language
 * it does not know is shown plain.
 */
object SyntaxHighlighter {
    /** Longer code is shown plain: colouring it would cost more than it is worth. */
    const val MAX_LENGTH = 40_000

    /** The tokens of [code], written in [language] (as in the opening fence: `kotlin`, `py`, `c++`, ...). */
    fun highlight(code: String, language: String): List<Token> {
        if (code.isBlank() || code.length > MAX_LENGTH) return emptyList()
        return try {
            val grammar = Grammars.forLanguage(language) ?: return emptyList()
            val out = ArrayList<Token>()
            Lexer.lex(code, grammar, 0, out)
            out
        } catch (e: Exception) {
            emptyList() // colours are a nicety: if a pattern misbehaves on this device's regex engine, show plain code
        } catch (e: LinkageError) {
            emptyList() // the grammars failed to load
        } catch (e: StackOverflowError) {
            emptyList() // a pathological line
        }
    }

    /** True when code in [language] gets colours. */
    fun isHighlighted(language: String): Boolean = try {
        Grammars.forLanguage(language) != null
    } catch (e: LinkageError) {
        false
    }

    /** How to show the language name in the header of a code block: `kt` becomes `Kotlin`. */
    fun displayName(language: String): String = try {
        Grammars.displayName(language)
    } catch (e: LinkageError) {
        language.ifBlank { "code" }
    }
}

// --- engine --------------------------------------------------------------------------------------------

internal class Sink(val out: MutableList<Token>, val base: Int) {
    fun add(start: Int, end: Int, type: TokenType) {
        if (end > start) out += Token(base + start, base + end, type)
    }

    /** Colours [text] (found at [at]) as a different language, such as the script inside an HTML page. */
    fun embed(text: String, at: Int, grammar: Grammar) {
        if (text.isNotBlank()) Lexer.lex(text, grammar, base + at, out)
    }
}

/** A pattern and what it produces. [starts] lists the characters a match can begin with, to skip it quickly. */
internal class Rule(val regex: Regex, val starts: String?, val emit: (MatchResult, Sink) -> Unit)

internal class Grammar(
    val rules: List<Rule>,
    val keywords: Set<String> = emptySet(),
    val types: Set<String> = emptySet(),
    val constants: Set<String> = emptySet(),
    val builtins: Set<String> = emptySet(),
    /** After one of these a name is being defined: `fun name`, `def name`. */
    val functionDecl: Set<String> = emptySet(),
    /** After one of these a type is being defined: `class Name`. */
    val typeDecl: Set<String> = emptySet(),
    val ignoreCase: Boolean = false,
    /** Words are only looked up when this is set. Markup and data formats leave it off. */
    val words: Boolean = true,
    /** Capitalised words are types, and ALL_CAPS words constants. */
    val typeByCase: Boolean = true,
    /** Characters besides letters, digits and `_` that may be part of a name. */
    val nameChars: String = "",
    /** Characters that may end a name (`empty?` in Ruby). */
    val nameSuffix: String = "",
    /** Whether `name (` is a call. SQL writes `CREATE TABLE t (` and `COUNT(*)`, so there it is not. */
    val callAfterSpace: Boolean = true,
    val operators: String = "+-*/%=<>!&|^~?",
)

internal object Lexer {
    fun lex(code: String, grammar: Grammar, base: Int, out: MutableList<Token>) {
        val sink = Sink(out, base)
        val n = code.length
        var i = 0
        var declares: TokenType? = null // what the next name defines, after `fun`, `class`, ...

        outer@ while (i < n) {
            val c = code[i]
            if (c.isWhitespace()) { i++; continue }

            for (rule in grammar.rules) {
                val starts = rule.starts
                if (starts != null && starts.indexOf(c) < 0) continue
                val m = rule.regex.matchAt(code, i) ?: continue
                val end = m.range.last + 1
                if (end <= i) continue
                rule.emit(m, sink)
                declares = null
                i = end
                continue@outer
            }

            if (c.isLetter() || c == '_' || grammar.nameChars.indexOf(c) >= 0) {
                var j = i + 1
                while (j < n && (code[j].isLetterOrDigit() || code[j] == '_' || grammar.nameChars.indexOf(code[j]) >= 0)) j++
                if (grammar.nameSuffix.isNotEmpty() && j < n && grammar.nameSuffix.indexOf(code[j]) >= 0 &&
                    (j + 1 >= n || code[j + 1] != '=')
                ) j++
                if (grammar.words) {
                    val (type, next) = classify(code, i, j, grammar, declares)
                    if (type != null) sink.add(i, j, type)
                    declares = next
                } else {
                    declares = null
                }
                i = j
                continue
            }

            if (grammar.operators.indexOf(c) >= 0) {
                var j = i + 1
                while (j < n && grammar.operators.indexOf(code[j]) >= 0) j++
                sink.add(i, j, TokenType.Operator)
                declares = null
                i = j
                continue
            }

            declares = null
            i++
        }
    }

    private fun classify(code: String, start: Int, end: Int, g: Grammar, declares: TokenType?): Pair<TokenType?, TokenType?> {
        val word = code.substring(start, end)
        val key = if (g.ignoreCase) word.lowercase() else word
        val afterDot = previousChar(code, start) == '.'
        val call = (if (g.callAfterSpace) nextChar(code, end) else code.getOrNull(end)) == '('

        if (!afterDot && key in g.keywords) {
            val next = when (key) {
                in g.functionDecl -> TokenType.Function
                in g.typeDecl -> TokenType.Type
                else -> null
            }
            return TokenType.Keyword to next
        }
        if (!afterDot && declares != null) return declares to null
        if (!afterDot && key in g.constants) return TokenType.Constant to null
        if (!afterDot && key in g.types) return TokenType.Type to null
        if (!afterDot && key in g.builtins) return TokenType.Builtin to null
        if (afterDot && call) return TokenType.Function to null

        val first = word[0]
        if (g.typeByCase && first.isUpperCase()) {
            val shouting = word.length > 1 && word.all { it.isUpperCase() || it.isDigit() || it == '_' }
            return (if (shouting) TokenType.Constant else TokenType.Type) to null
        }
        if (call) return TokenType.Function to null
        return null to null
    }

    private fun previousChar(code: String, at: Int): Char? {
        var k = at - 1
        while (k >= 0 && (code[k] == ' ' || code[k] == '\t')) k--
        return if (k >= 0) code[k] else null
    }

    private fun nextChar(code: String, from: Int): Char? {
        var k = from
        while (k < code.length && (code[k] == ' ' || code[k] == '\t')) k++
        return if (k < code.length) code[k] else null
    }
}
