package com.sanatanai.android.core

import com.sanatanai.android.core.TokenType as T
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyntaxHighlighterTest {
    private fun tokens(code: String, language: String): List<Pair<T, String>> =
        SyntaxHighlighter.highlight(code, language).map { it.type to code.substring(it.start, it.end) }

    private fun assertHas(code: String, language: String, type: T, text: String) {
        val found = tokens(code, language)
        assertTrue("expected $type '$text' in $found", (type to text) in found)
    }

    private fun assertNot(code: String, language: String, type: T, text: String) {
        val found = tokens(code, language)
        assertFalse("did not expect $type '$text' in $found", (type to text) in found)
    }

    @Test
    fun kotlin() {
        val code = "@Composable\nfun greet(name: String) {\n    val n = 0x1F // note\n    println(\"hi \$name\")\n}\nclass Foo : Bar()"
        assertHas(code, "kotlin", T.Annotation, "@Composable")
        assertHas(code, "kotlin", T.Keyword, "fun")
        assertHas(code, "kotlin", T.Function, "greet")
        assertHas(code, "kotlin", T.Type, "String")
        assertHas(code, "kotlin", T.Number, "0x1F")
        assertHas(code, "kotlin", T.Comment, "// note")
        assertHas(code, "kotlin", T.Builtin, "println")
        assertHas(code, "kotlin", T.String, "\"hi \$name\"")
        assertHas(code, "kotlin", T.Type, "Foo")
        assertHas(code, "kotlin", T.Type, "Bar")
    }

    @Test
    fun aliasesAndFenceSuffixes() {
        for (alias in listOf("kt", "KOTLIN", "language-kotlin", " kts ")) assertTrue(alias, SyntaxHighlighter.isHighlighted(alias))
        assertHas("def f(): pass", "py", T.Keyword, "def")
        assertHas("def f(): pass", "python:main.py", T.Keyword, "def")
        assertHas("def f(): pass", "python{1,3}", T.Keyword, "def")
        assertHas("const a = 1", "JS", T.Keyword, "const")
        assertHas("int main() {}", "c++", T.Type, "int")
    }

    @Test
    fun plainTextAndEmptyLanguagesAreNotColoured() {
        assertTrue(tokens("if x then 1", "").isEmpty())
        assertTrue(tokens("if x then 1", "text").isEmpty())
        assertTrue(tokens("Output: 42", "output").isEmpty())
        assertFalse(SyntaxHighlighter.isHighlighted("plaintext"))
        // A diagram that failed to draw is shown as it came, not coloured by the generic grammar.
        assertTrue(tokens("graph TD\n  A --> B", "mermaid").isEmpty())
        assertEquals("Mermaid", SyntaxHighlighter.displayName("mermaid"))
        assertTrue(tokens("   ", "kotlin").isEmpty())
    }

    @Test
    fun unknownLanguagesGetTheGenericColouring() {
        val code = "-- not generic\nfunc main() { return \"x\" + 42 } // done"
        assertHas(code, "haskell-ish", T.Keyword, "func")
        assertHas(code, "haskell-ish", T.String, "\"x\"")
        assertHas(code, "haskell-ish", T.Number, "42")
        assertHas(code, "haskell-ish", T.Comment, "// done")
    }

    @Test
    fun displayNames() {
        assertEquals("Kotlin", SyntaxHighlighter.displayName("kt"))
        assertEquals("C++", SyntaxHighlighter.displayName("cpp"))
        assertEquals("JavaScript", SyntaxHighlighter.displayName("js"))
        assertEquals("code", SyntaxHighlighter.displayName(""))
        assertEquals("haskell", SyntaxHighlighter.displayName("haskell"))
    }

    @Test
    fun keywordsAfterADotAreJustNames() {
        assertNot("x.class\nx.default", "javascript", T.Keyword, "class")
        assertHas("list.map(f)", "kotlin", T.Function, "map")
    }

    @Test
    fun pythonStringsDecoratorsAndDefinitions() {
        val code = "@app.route('/')\ndef index(self, x=None):\n    s = f\"{x}\" + '''doc'''\n    return True  # ok"
        assertHas(code, "python", T.Annotation, "@app.route")
        assertHas(code, "python", T.Function, "index")
        assertHas(code, "python", T.Builtin, "self")
        assertHas(code, "python", T.Constant, "None")
        assertHas(code, "python", T.String, "f\"{x}\"")
        assertHas(code, "python", T.String, "'''doc'''")
        assertHas(code, "python", T.Comment, "# ok")
    }

    @Test
    fun javascriptRegexIsNotDivision() {
        assertHas("const re = /ab+c\\/[a-z]/gi;", "js", T.String, "/ab+c\\/[a-z]/gi")
        val division = tokens("const half = total / 2 / count;", "js")
        assertTrue(division.none { it.first == T.String })
        assertHas("x = `a \${b} c`", "js", T.String, "`a \${b} c`")
    }

    @Test
    fun htmlColoursTagsAttributesAndEmbeddedCode() {
        val code = "<div class=\"a\" hidden data-n=5><script>const x = 1;</script><style>p { color: red; }</style></div>"
        assertHas(code, "html", T.Tag, "div")
        assertHas(code, "html", T.Attribute, "class")
        assertHas(code, "html", T.String, "\"a\"")
        assertHas(code, "html", T.Attribute, "hidden")
        assertHas(code, "html", T.String, "5")
        assertHas(code, "html", T.Keyword, "const")
        assertHas(code, "html", T.Property, "color")
    }

    @Test
    fun cssSelectorsAreNotProperties() {
        val code = "a:hover,\na:focus { color:red; margin: -4px 1.5em; }"
        assertHas(code, "css", T.Property, "color")
        assertNot(code, "css", T.Property, "a")
        assertHas(code, "css", T.Number, "-4px")
        assertHas(code, "css", T.Number, "1.5em")
    }

    @Test
    fun jsonKeysDifferFromValues() {
        val code = "{\"name\": \"x\", \"n\": -1.5e3, \"ok\": true, \"v\": null}"
        assertHas(code, "json", T.Property, "\"name\"")
        assertHas(code, "json", T.String, "\"x\"")
        assertHas(code, "json", T.Number, "-1.5e3")
        assertHas(code, "json", T.Constant, "true")
        assertHas(code, "json", T.Constant, "null")
    }

    @Test
    fun yamlKeysAndListItems() {
        val code = "name: app\nitems:\n  - id: 1\n    ok: true # fine\nurl: http://x.y"
        assertHas(code, "yaml", T.Property, "name")
        assertHas(code, "yaml", T.Property, "id")
        assertHas(code, "yaml", T.Number, "1")
        assertHas(code, "yaml", T.Constant, "true")
        assertHas(code, "yaml", T.Comment, "# fine")
        assertHas(code, "yaml", T.Property, "url")
    }

    @Test
    fun shellVariablesFlagsAndPrompts() {
        val code = "# build\n\$ ls -la --color\necho \"hi \$USER\" | grep x\nname=\${HOME}"
        assertHas(code, "bash", T.Comment, "# build")
        assertHas(code, "bash", T.Attribute, "-la")
        assertHas(code, "bash", T.Attribute, "--color")
        assertHas(code, "bash", T.Builtin, "echo")
        assertHas(code, "bash", T.Variable, "\${HOME}")
    }

    @Test
    fun sqlIsCaseInsensitive() {
        val code = "select count(*) from t where a >= 1 -- c"
        assertHas(code, "sql", T.Keyword, "select")
        assertHas(code, "sql", T.Keyword, "from")
        assertHas(code, "sql", T.Function, "count")
        assertHas(code, "sql", T.Comment, "-- c")
        assertHas("CREATE TABLE t (id INT)", "sql", T.Type, "INT")
    }

    @Test
    fun cIncludesAndMacros() {
        val code = "#include <stdio.h>\n#define N 3\nint main(void) { printf(\"%d\", N); }"
        assertHas(code, "c", T.Meta, "#include")
        assertHas(code, "c", T.String, "<stdio.h>")
        assertHas(code, "c", T.Meta, "#define")
        assertHas(code, "c", T.Type, "int")
        assertHas(code, "c", T.Function, "main")
    }

    @Test
    fun rustLifetimesMacrosAndRawStrings() {
        val code = "fn f<'a>(x: &'a str) { println!(\"{}\", x != y); let c = 'z'; let r = r#\"raw\"#; }"
        assertHas(code, "rust", T.Variable, "'a")
        assertHas(code, "rust", T.Function, "println!")
        assertHas(code, "rust", T.String, "'z'")
        assertHas(code, "rust", T.String, "r#\"raw\"#")
        assertNot(code, "rust", T.Function, "y!")
    }

    @Test
    fun diffLines() {
        val code = "--- a/x\n+++ b/x\n@@ -1 +1 @@\n-old\n+new\n same"
        assertHas(code, "diff", T.Deleted, "-old")
        assertHas(code, "diff", T.Inserted, "+new")
        assertHas(code, "diff", T.Meta, "+++ b/x")
        assertHas(code, "diff", T.Annotation, "@@ -1 +1 @@")
    }

    @Test
    fun markdownAndLatex() {
        assertHas("# Title\nSome **bold** and `code`", "md", T.Keyword, "# Title")
        assertHas("# Title\nSome **bold** and `code`", "md", T.String, "`code`")
        assertHas("\\begin{align} x &= \\frac{a}{b} % c\n\\end{align}", "latex", T.Keyword, "\\frac")
        assertHas("\\begin{align} x &= 1\n\\end{align}", "tex", T.Type, "align")
    }

    @Test
    fun unfinishedCodeWhileStreamingStillColours() {
        assertHas("val s = \"hello wor", "kotlin", T.String, "\"hello wor")
        assertHas("fun f() { /* todo", "kotlin", T.Comment, "/* todo")
        assertHas("x = '''abc", "python", T.String, "'''abc")
        assertHas("<div class=\"a", "html", T.String, "\"a")
        assertHas("{\"key", "json", T.String, "\"key")
    }

    @Test
    fun tokensAreOrderedAndNeverOverlap() {
        val samples = mapOf(
            "kotlin" to "class A { fun f(x: Int = 1) = \"s\$x\" /* c */ }",
            "html" to "<a href=\"x\" b>t</a><script>f(1)</script><!-- c -->",
            "yaml" to "a:\n  - b: 1\n  - c: [d]",
            "css" to ".a:hover { color: #fff; margin: 1px }",
            "bash" to "echo \"\$X\" | grep -i y; # c",
            "markdown" to "# h\n- [l](http://x) **b** *i*",
            "rust" to "fn main() { let x = r#\"a\"#; }",
            "sql" to "select 'a''b' from t -- c",
            "diff" to "+a\n-b\n@@ x @@",
            "latex" to "\\frac{a}{b}_2^3 % c",
        )
        for ((language, code) in samples) {
            val all = SyntaxHighlighter.highlight(code, language)
            assertTrue("$language produced tokens", all.isNotEmpty())
            var end = 0
            for (t in all) {
                assertTrue("$language: ${t.start}..${t.end} after $end", t.start >= end && t.end > t.start && t.end <= code.length)
                end = t.end
            }
        }
    }

    @Test
    fun anyTextInAnyLanguageIsHandled() {
        val languages = listOf(
            "kotlin", "java", "scala", "groovy", "swift", "dart", "go", "rust", "c", "cpp", "csharp", "php", "js", "ts", "python",
            "ruby", "lua", "r", "bash", "powershell", "sql", "json", "yaml", "toml", "html", "xml", "css", "scss", "markdown",
            "diff", "dockerfile", "makefile", "latex", "nonsense",
        )
        val pieces = listOf(
            "\"", "'", "`", "/*", "*/", "//", "#", "<", ">", "</", "<!--", "-->", "\\", "{", "}", "(", ")", "\n", " ", "x", "1",
            "if", "fun", "@", "\$", "=", ":", "-", "r#\"", "'''", "\"\"\"", "%", "&", "[", "]", "!", "?", ";", "é", "क",
        )
        val random = java.util.Random(11)
        repeat(300) {
            val sb = StringBuilder()
            repeat(random.nextInt(40)) { sb.append(pieces[random.nextInt(pieces.size)]) }
            val code = sb.toString()
            for (language in languages) {
                var end = 0
                for (t in SyntaxHighlighter.highlight(code, language)) {
                    assertTrue("$language on '$code'", t.start >= end && t.end > t.start && t.end <= code.length)
                    end = t.end
                }
            }
        }
    }

    @Test
    fun longInputsAreFastAndNeverOverflowTheStack() {
        val bigString = "val s = \"" + "a\\\"b".repeat(8_000) + "\"\n"
        val bigComment = "/* " + "word ".repeat(7_000) + "*/\n"
        val manyLines = "val x = listOf(1, 2, 3) // c\n".repeat(1_000)
        val started = System.nanoTime()
        for (language in listOf("kotlin", "js", "python", "html", "css", "yaml", "bash")) {
            SyntaxHighlighter.highlight(bigString + bigComment + manyLines, language)
        }
        val ms = (System.nanoTime() - started) / 1_000_000
        assertTrue("took ${ms}ms", ms < 8_000)
        // Past the cap nothing is coloured at all.
        assertTrue(SyntaxHighlighter.highlight("x".repeat(SyntaxHighlighter.MAX_LENGTH + 1), "kotlin").isEmpty())
    }
}
