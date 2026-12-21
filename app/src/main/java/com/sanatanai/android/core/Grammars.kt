package com.sanatanai.android.core

import com.sanatanai.android.core.TokenType as T

// Characters that are awkward in a raw string are written as hex escapes in the patterns below:
// \x22 is ", \x27 is ', \x60 is ` and \x24 is $.

private const val DQ = """\x22[^\x22\\\n]*+(?:\\.[^\x22\\\n]*+)*+(?:\x22|(?=\n)|\z)"""
private const val SQ = """\x27[^\x27\\\n]*+(?:\\.[^\x27\\\n]*+)*+(?:\x27|(?=\n)|\z)"""
private const val BT = """\x60[^\x60\\]*+(?:\\[\s\S][^\x60\\]*+)*+(?:\x60|\z)"""
private const val TDQ = """\x22{3}[\s\S]*?(?:\x22{3}|\z)"""
private const val TSQ = """\x27{3}[\s\S]*?(?:\x27{3}|\z)"""
private const val LINE = """//[^\n]*"""
private const val BLOCK = """/\*[\s\S]*?(?:\*/|\z)"""
private const val HASH = """#[^\n]*"""
private const val NUMBER =
    """(?<![\w.])(?:0[xX][0-9a-fA-F][0-9a-fA-F_]*|0[bB][01][01_]*|0[oO][0-7][0-7_]*|""" +
        """(?:\d[\d_]*(?:\.\d[\d_]*)?|\.\d[\d_]*)(?:[eE][+-]?\d+)?)[uUlLfFdDjJnN]{0,3}(?!\w)"""
private const val DIGITS = "0123456789."

/** At the start of a line, ignoring indentation. */
private const val LINE_START = """(?m)(?<=^[ \t]{0,100})"""

/** At the start of a YAML entry: after the indentation and up to two `- ` list markers. */
private const val YAML_START =
    """(?m)(?<=^[ \t]{0,100}|^[ \t]{0,100}-[ \t]{1,10}|^[ \t]{0,100}-[ \t]{1,10}-[ \t]{1,10})"""

private fun rule(pattern: String, type: T, starts: String? = null): Rule =
    Rule(Regex(pattern), starts) { m, sink -> sink.add(m.range.first, m.range.last + 1, type) }

/** One token per capture group, in order; null skips a group. */
private fun groups(pattern: String, vararg types: T?, starts: String? = null): Rule =
    Rule(Regex(pattern), starts) { m, sink ->
        types.forEachIndexed { index, type ->
            val group = m.groups[index + 1]
            if (type != null && group != null) sink.add(group.range.first, group.range.last + 1, type)
        }
    }

private fun custom(pattern: String, starts: String? = null, emit: (MatchResult, Sink) -> Unit): Rule =
    Rule(Regex(pattern), starts, emit)

private fun words(list: String): Set<String> = list.split(' ', '\n').filter { it.isNotEmpty() }.toSet()

private val comment = rule(LINE, T.Comment, "/")
private val blockComment = rule(BLOCK, T.Comment, "/")
private val dq = rule(DQ, T.String, "\"")
private val sq = rule(SQ, T.String, "'")
private val backtick = rule(BT, T.String, "`")
private val number = rule(NUMBER, T.Number, DIGITS)
private val annotation = rule("""@[A-Za-z_]\w*(?:\.[A-Za-z_]\w*)*""", T.Annotation, "@")

/** The usual shape of a C-family language: `//` and `/* */` comments, strings, annotations, numbers. */
private fun cLike(
    keywords: String,
    types: String = "",
    constants: String = "true false null",
    builtins: String = "",
    functionDecl: String = "",
    typeDecl: String = "class interface enum struct",
    before: List<Rule> = emptyList(),
    annotations: Boolean = true,
    triple: Boolean = false,
    backticks: Boolean = false,
    nameChars: String = "",
    ignoreCase: Boolean = false,
    hashComment: Boolean = false,
): Grammar = Grammar(
    rules = buildList {
        addAll(before)
        add(comment)
        add(blockComment)
        if (hashComment) add(rule(HASH, T.Comment, "#"))
        if (triple) add(rule(TDQ, T.String, "\""))
        add(dq)
        add(sq)
        if (backticks) add(backtick)
        if (annotations) add(annotation)
        add(number)
    },
    keywords = words(keywords),
    types = words(types),
    constants = words(constants),
    builtins = words(builtins),
    functionDecl = words(functionDecl),
    typeDecl = words(typeDecl),
    nameChars = nameChars,
    ignoreCase = ignoreCase,
)

private val JAVA = cLike(
    keywords = """abstract assert break case catch class const continue default do else enum extends final finally for goto
        if implements import instanceof interface native new package private protected public return static strictfp
        super switch synchronized this throw throws transient try volatile while record sealed permits yield""",
    types = "boolean byte char double float int long short void var",
    nameChars = "$",
    triple = true,
)

private val KOTLIN = cLike(
    keywords = """as break class continue do else for fun if in interface is object package return super this throw try
        typealias val var when while by catch constructor dynamic finally get import init set where abstract actual
        annotation companion const crossinline data enum expect external final infix inline inner internal lateinit
        noinline open operator out override private protected public reified sealed suspend tailrec vararg value""",
    builtins = """it println print listOf mapOf setOf mutableListOf mutableMapOf mutableSetOf arrayOf emptyList emptyMap
        require check error lazy run let apply also with repeat TODO""",
    functionDecl = "fun",
    typeDecl = "class interface object typealias",
    triple = true,
)

private val SCALA = cLike(
    keywords = """abstract case catch class def do else extends final finally for forSome if implicit import lazy match
        new object override package private protected return sealed super this throw trait try type val var while with
        yield given using enum then export extension opaque inline""",
    types = "Int Long Short Byte Float Double Boolean Char String Unit Any AnyRef Nothing",
    constants = "true false null None",
    builtins = "println print Some Left Right",
    functionDecl = "def",
    typeDecl = "class trait object type enum",
    triple = true,
)

private val GROOVY = cLike(
    keywords = """as assert break case catch class const continue def default do else enum extends final finally for goto
        if implements import in instanceof interface new package private protected public return static super switch
        this throw throws trait try while var plugins""",
    builtins = """println apply implementation api compileOnly runtimeOnly testImplementation dependencies repositories
        task tasks version id""",
    functionDecl = "def",
    typeDecl = "class interface trait enum",
    triple = true,
    nameChars = "$",
)

private val SWIFT = cLike(
    keywords = """associatedtype class deinit enum extension fileprivate func import init inout internal let open operator
        private precedencegroup protocol public rethrows static struct subscript typealias var break case catch continue
        default defer do else fallthrough for guard if in repeat return throw switch where while as await async is
        super self Self throws try lazy mutating nonmutating override required weak unowned final convenience dynamic
        indirect some any actor nonisolated""",
    constants = "true false nil",
    builtins = "print debugPrint fatalError precondition assert min max",
    functionDecl = "func",
    typeDecl = "class struct enum protocol extension actor typealias",
    triple = true,
    before = listOf(rule("""#[a-zA-Z]+""", T.Meta, "#")),
)

private val DART = cLike(
    keywords = """abstract as assert async await break case catch class const continue covariant default deferred do dynamic
        else enum export extends extension external factory final finally for Function get hide if implements import in
        interface is late library mixin new on operator part required rethrow return sealed set show static super switch
        sync this throw try typedef var void while with yield""",
    types = "int double num bool String List Map Set Future Stream Object Iterable",
    builtins = "print",
    typeDecl = "class mixin enum extension typedef",
    triple = true,
)

private val GO = cLike(
    keywords = """break case chan const continue default defer else fallthrough for func go goto if import interface map
        package range return select struct switch type var""",
    types = """bool byte complex64 complex128 error float32 float64 int int8 int16 int32 int64 rune string uint uint8 uint16
        uint32 uint64 uintptr any comparable""",
    constants = "true false nil iota",
    builtins = "append cap clear close complex copy delete imag len make max min new panic print println real recover",
    functionDecl = "func",
    typeDecl = "type",
    annotations = false,
    backticks = true,
)

private val RUST = cLike(
    keywords = """as async await break const continue crate dyn else enum extern fn for if impl in let loop match mod move mut
        pub ref return self Self static struct super trait type unsafe use where while union macro_rules""",
    types = "i8 i16 i32 i64 i128 isize u8 u16 u32 u64 u128 usize f32 f64 bool char str",
    constants = "true false",
    builtins = "Some None Ok Err",
    functionDecl = "fn",
    typeDecl = "struct enum trait type union mod",
    annotations = false,
    before = listOf(
        rule("""[bc]?r(#*)\x22[\s\S]*?(?:\x22\1|\z)""", T.String, "rbc"),
        rule("""#!?\[[^\]\n]*\]?""", T.Annotation, "#"),
        rule("""\x27(?:\\[^\x27\n]*|[^\x27\\\n])\x27""", T.String, "'"),
        rule("""\x27[A-Za-z_]\w*(?!\x27)""", T.Variable, "'"),
        rule("""[A-Za-z_]\w*!(?!=)""", T.Function, "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ_"),
    ),
)

private val C_TYPES = """int8_t int16_t int32_t int64_t uint8_t uint16_t uint32_t uint64_t size_t ssize_t ptrdiff_t intptr_t
    uintptr_t wchar_t char16_t char32_t bool string vector map set unordered_map unordered_set list deque array pair tuple
    optional variant unique_ptr shared_ptr weak_ptr FILE"""

private val INCLUDE = groups(
    """(?m)(?<=^[ \t]{0,100})(#[ \t]*include(?:_next)?)([ \t]*)(<[^>\n]*>|\x22[^\x22\n]*\x22)""",
    T.Meta, null, T.String, starts = "#",
)
private val PREPROCESSOR = rule("""(?m)(?<=^[ \t]{0,100})#[ \t]*[a-zA-Z_]+""", T.Meta, "#")

private val C = cLike(
    keywords = """auto break case const continue default do else enum extern for goto if inline register restrict return
        sizeof static struct switch typedef union volatile while _Bool _Complex""",
    types = "char double float int long short signed unsigned void $C_TYPES",
    constants = "true false NULL EOF",
    builtins = "printf scanf malloc calloc realloc free memcpy memset strlen strcmp fopen fclose puts getchar",
    typeDecl = "struct enum union",
    annotations = false,
    before = listOf(INCLUDE, PREPROCESSOR),
)

private val CPP = cLike(
    keywords = """alignas alignof and and_eq asm auto bitand bitor break case catch class compl concept const consteval
        constexpr constinit const_cast continue co_await co_return co_yield decltype default delete do dynamic_cast
        else enum explicit export extern for friend goto if inline mutable namespace new noexcept not not_eq operator
        or or_eq private protected public register reinterpret_cast requires return sizeof static static_assert
        static_cast struct switch template this thread_local throw try typedef typeid typename union using virtual
        volatile while xor xor_eq override final""",
    types = "char double float int long short signed unsigned void auto $C_TYPES",
    constants = "true false NULL nullptr",
    builtins = "cout cin cerr endl printf scanf malloc free move forward make_unique make_shared",
    typeDecl = "class struct enum union namespace",
    annotations = false,
    before = listOf(INCLUDE, PREPROCESSOR, rule("""\[\[[^\]\n]*\]\]""", T.Annotation, "[")),
)

private val CSHARP = cLike(
    keywords = """abstract as base break case catch checked class const continue default delegate do else enum event explicit
        extern finally fixed for foreach goto if implicit in interface internal is lock namespace new operator out
        override params private protected public readonly ref return sealed sizeof stackalloc static struct switch
        this throw try typeof unchecked unsafe using virtual volatile while add alias async await by dynamic equals
        from get global group init into join let nameof on orderby partial record remove required select set value
        var when where with yield and or not file scoped""",
    types = """bool byte char decimal double float int long object sbyte short string uint ulong ushort void nint nuint""",
    typeDecl = "class interface struct enum record namespace",
    annotations = false,
    before = listOf(
        rule("""[\x24@]{1,2}\x22[^\x22]*+(?:\x22\x22[^\x22]*+)*+(?:\x22|\z)""", T.String, "$@"),
        rule("""#[ \t]*[a-z]+[^\n]*""", T.Meta, "#"),
        rule("""(?m)(?<=^[ \t]{0,100})\[[A-Za-z_][\w.]*(?:\([^\n]*\))?\]""", T.Annotation, "["),
    ),
)

private val PHP = cLike(
    keywords = """abstract and array as break callable case catch class clone const continue declare default die do echo else
        elseif empty enddeclare endfor endforeach endif endswitch endwhile eval exit extends final finally fn for
        foreach function global goto if implements include include_once instanceof insteadof interface isset list match
        namespace new or print private protected public readonly require require_once return static switch throw trait
        try unset use var while xor yield enum""",
    types = "int float string bool array void mixed object iterable callable never self parent",
    constants = "true false null",
    builtins = "count strlen isset empty array_map array_filter in_array implode explode json_encode json_decode var_dump",
    functionDecl = "function fn",
    typeDecl = "class interface trait enum namespace",
    ignoreCase = true,
    annotations = false,
    hashComment = true,
    before = listOf(
        rule("""#\[[^\]\n]*\]?""", T.Annotation, "#"),
        rule("""<\?(?:php|=)?|\?>""", T.Meta, "<?"),
        rule("""\x24[A-Za-z_]\w*""", T.Variable, "$"),
    ),
)

private val JS_KEYWORDS = """break case catch class const continue debugger default delete do else export extends finally for
    function if import in instanceof new return super switch this throw try typeof var void while with yield let static
    async await of get set from as"""

private val JS_REGEX = rule(
    """(?<=[(,=:\[!&|?{};+\-*%<>~^]\s{0,5}|\breturn\s{0,5}|\btypeof\s{0,5}|^\s{0,100})/(?![*/])""" +
        """(?:[^/\\\n\[]|\\.|\[(?:[^\]\\\n]|\\.)*\])+/[dgimsuvy]*""",
    T.String,
    "/",
)

private val JAVASCRIPT = cLike(
    keywords = JS_KEYWORDS,
    constants = "true false null undefined NaN Infinity",
    builtins = """console window document require module exports process globalThis setTimeout setInterval clearTimeout
        fetch parseInt parseFloat isNaN""",
    functionDecl = "function",
    typeDecl = "class",
    annotations = false,
    backticks = true,
    nameChars = "$",
    before = listOf(JS_REGEX),
)

private val TYPESCRIPT = cLike(
    keywords = JS_KEYWORDS + """ interface type enum implements namespace declare abstract readonly private protected public
        keyof infer is satisfies override module unique asserts""",
    types = "string number boolean any unknown never void object symbol bigint",
    constants = "true false null undefined NaN Infinity",
    builtins = """console window document require module exports process globalThis setTimeout setInterval clearTimeout
        fetch parseInt parseFloat isNaN""",
    functionDecl = "function",
    typeDecl = "class interface enum type namespace",
    annotations = true,
    backticks = true,
    nameChars = "$",
    before = listOf(JS_REGEX),
)

private val PYTHON = Grammar(
    rules = listOf(
        rule(HASH, T.Comment, "#"),
        rule("""(?i:[rbfu]{1,2})?(?:$TDQ|$TSQ)""", T.String, "rRbBfFuU\"'"),
        rule("""(?i:[rbfu]{1,2})?(?:$DQ|$SQ)""", T.String, "rRbBfFuU\"'"),
        rule("""@[A-Za-z_][\w.]*""", T.Annotation, "@"),
        number,
    ),
    keywords = words(
        """and as assert async await break class continue def del elif else except finally for from global if import in is
        lambda nonlocal not or pass raise return try while with yield match case""",
    ),
    constants = words("True False None Ellipsis NotImplemented"),
    builtins = words(
        """print len range int str float bool list dict set tuple type isinstance issubclass super open enumerate zip map
        filter sorted sum min max abs any all input self cls id iter next repr reversed round format hasattr getattr
        setattr callable property staticmethod classmethod object bytes frozenset""",
    ),
    functionDecl = words("def"),
    typeDecl = words("class"),
)

private val RUBY = Grammar(
    rules = listOf(
        rule("""(?m)(?<=^)=begin[\s\S]*?(?:^=end[^\n]*|\z)""", T.Comment, "="),
        rule(HASH, T.Comment, "#"),
        rule(DQ, T.String, "\""),
        rule(SQ, T.String, "'"),
        rule(BT, T.String, "`"),
        rule("""(?<![\w:]):[A-Za-z_]\w*[?!=]?""", T.Constant, ":"),
        rule("""@@?[A-Za-z_]\w*|\x24[A-Za-z_]\w*""", T.Variable, "@$"),
        number,
    ),
    keywords = words(
        """alias and begin break case class def defined? do else elsif end ensure for if in module next not or redo rescue
        retry return self super then undef unless until when while yield""",
    ),
    constants = words("true false nil"),
    builtins = words("puts print p require require_relative attr_accessor attr_reader attr_writer include extend raise lambda proc loop"),
    functionDecl = words("def"),
    typeDecl = words("class module"),
    nameSuffix = "?!",
)

private val LUA = Grammar(
    rules = listOf(
        rule("""--\[(=*)\[[\s\S]*?(?:\]\1\]|\z)""", T.Comment, "-"),
        rule("""--[^\n]*""", T.Comment, "-"),
        rule("""\[(=*)\[[\s\S]*?(?:\]\1\]|\z)""", T.String, "["),
        dq, sq, number,
    ),
    keywords = words("and break do else elseif end for function goto if in local not or repeat return then until while"),
    constants = words("true false nil"),
    builtins = words(
        """print require pairs ipairs type tostring tonumber setmetatable getmetatable select error assert pcall xpcall
        unpack self string table math os io""",
    ),
    functionDecl = words("function"),
    typeByCase = false,
)

private val R = Grammar(
    rules = listOf(
        rule(HASH, T.Comment, "#"),
        dq, sq,
        rule("""%[^%\n]*%""", T.Operator, "%"),
        number,
    ),
    keywords = words("if else for while repeat function return break next in"),
    constants = words("TRUE FALSE NULL NA NA_integer_ NA_real_ NA_character_ Inf NaN"),
    builtins = words(
        """library require print cat paste paste0 c list vector matrix seq length sum mean median sd var min max round names
        nrow ncol apply lapply sapply data.frame""",
    ),
    functionDecl = words("function"),
    typeByCase = false,
    nameChars = ".",
)

// --- shell ---------------------------------------------------------------------------------------------

private val BASH = Grammar(
    rules = listOf(
        rule("""(?<![^\s])#[^\n]*""", T.Comment, "#"),
        rule("""(?m)(?<=^[ \t]{0,100})\$(?=[ \t])""", T.Punctuation, "$"),
        rule(DQ.replace("(?=\\n)|", ""), T.String, "\""),
        rule("""\x27[^\x27]*+(?:\x27|\z)""", T.String, "'"),
        rule("""\x24(?:\{[^}\n]*\}?|\([^)\n]*\)?|[A-Za-z_]\w*|[0-9@#?$!*-])""", T.Variable, "$"),
        rule("""(?<=\s)--?[A-Za-z][\w-]*""", T.Attribute, "-"),
        number,
    ),
    keywords = words(
        """if then else elif fi for while until do done case esac in function select time return exit break continue export
        local readonly declare unset source alias""",
    ),
    constants = words("true false"),
    builtins = words(
        """echo printf cd pwd read test eval exec set shift trap wait kill sudo ls cat grep sed awk find cp mv rm mkdir touch
        chmod chown curl wget tar git npm pip docker""",
    ),
    typeByCase = false,
    nameChars = "-.",
    operators = "|&;<>=!",
)

private val POWERSHELL = Grammar(
    rules = listOf(
        rule("""<#[\s\S]*?(?:#>|\z)""", T.Comment, "<"),
        rule("""#[^\n]*""", T.Comment, "#"),
        rule("""\x22[^\x22`]*+(?:`[\s\S][^\x22`]*+)*+(?:\x22|\z)""", T.String, "\""),
        rule("""\x27[^\x27]*+(?:\x27\x27[^\x27]*+)*+(?:\x27|\z)""", T.String, "'"),
        rule("""\x24(?:\{[^}\n]*\}?|[A-Za-z_][\w:]*|\?|\^|\x24)""", T.Variable, "$"),
        rule("""\b[A-Z][a-z]+-[A-Z][A-Za-z]+\b""", T.Function, "ABCDEFGHIJKLMNOPQRSTUVWXYZ"),
        rule("""(?<=\s)-[A-Za-z]\w*""", T.Attribute, "-"),
        number,
    ),
    keywords = words(
        """if else elseif switch for foreach while do until break continue return function filter param begin process end try
        catch finally throw trap in exit class enum using""",
    ),
    constants = words("true false null"),
    ignoreCase = true,
    typeByCase = false,
)

// --- data and config -----------------------------------------------------------------------------------

private val JSON = Grammar(
    rules = listOf(
        comment, blockComment,
        rule("""\x22[^\x22\\\n]*+(?:\\.[^\x22\\\n]*+)*+\x22(?=[ \t]*:)""", T.Property, "\""),
        dq,
        rule("""-?(?:0|[1-9]\d*)(?:\.\d+)?(?:[eE][+-]?\d+)?""", T.Number, "-0123456789"),
    ),
    constants = words("true false null"),
    typeByCase = false,
    operators = "",
)

private val YAML = Grammar(
    rules = listOf(
        rule("""(?<![^\s])#[^\n]*""", T.Comment, "#"),
        rule("""(?m)(?<=^)(?:---|\.\.\.)(?=[ \t]|\z|\n)""", T.Meta, "-."),
        rule("""(?m)(?<=^[ \t]{0,100}|^[ \t]{0,100}-[ \t]{1,10})-(?=[ \t]|\z|\n)""", T.Punctuation, "-"),
        rule(
            """$YAML_START(?:\x22[^\x22\n]*\x22|\x27[^\x27\n]*\x27|[A-Za-z0-9_./@\x24<>=+ -]+?)(?=[ \t]*:(?:[ \t]|\n|\z))""",
            T.Property,
        ),
        dq, sq,
        rule("""[&*][A-Za-z0-9_-]+""", T.Variable, "&*"),
        rule("""!{1,2}[\w!/-]*""", T.Meta, "!"),
        rule("""[|>][+-]?\d?(?=[ \t]*(?:#[^\n]*)?(?:\n|\z))""", T.Operator, "|>"),
        rule("""(?<![\w.])-?\d[\d_]*(?:\.\d+)?(?:[eE][+-]?\d+)?(?![\w.])""", T.Number, "-0123456789"),
    ),
    constants = words("true false null yes no on off True False Null Yes No On Off TRUE FALSE NULL ~"),
    typeByCase = false,
    operators = "",
)

private val TOML = Grammar(
    rules = listOf(
        rule("""(?<![^\s])[#;][^\n]*""", T.Comment, "#;"),
        rule("""$LINE_START\[\[?[^\]\n]+\]\]?""", T.Type, "["),
        rule("""$LINE_START(?:[A-Za-z0-9_.-]+|\x22[^\x22\n]*\x22|\x27[^\x27\n]*\x27)(?=[ \t]*[=:])""", T.Property),
        rule(TDQ, T.String, "\""),
        rule(TSQ, T.String, "'"),
        dq, sq,
        rule(
            """\d{4}-\d{2}-\d{2}(?:[T ]\d{2}:\d{2}:\d{2}(?:\.\d+)?(?:Z|[+-]\d{2}:\d{2})?)?""",
            T.Number,
            DIGITS,
        ),
        rule("""[+-]?""" + NUMBER.removePrefix("(?<![\\w.])"), T.Number, "+-0123456789."),
    ),
    constants = words("true false"),
    typeByCase = false,
    operators = "=",
)

private val XML = Grammar(rules = markupRules(scripts = false), words = false, operators = "")
private val HTML = Grammar(rules = markupRules(scripts = true), words = false, operators = "")

/** Colours one tag, `<a href="x" hidden>`: its name, attribute names and values. */
private fun lexTag(tag: String, at: Int, sink: Sink) {
    var i = 0
    val n = tag.length
    fun punct(from: Int, to: Int) = sink.add(at + from, at + to, T.Punctuation)

    i = if (tag.startsWith("</")) 2 else 1
    punct(0, i)
    var j = i
    while (j < n && !tag[j].isWhitespace() && tag[j] != '>' && tag[j] != '/') j++
    sink.add(at + i, at + j, T.Tag)
    i = j
    var value = false // right after `=`: whatever comes next is the attribute's value
    while (i < n) {
        val c = tag[i]
        when {
            c.isWhitespace() -> i++
            c == '>' || (c == '/' && !value) -> { punct(i, i + 1); i++ }
            c == '"' || c == '\'' -> {
                val close = tag.indexOf(c, i + 1).let { if (it < 0) n - 1 else it }
                sink.add(at + i, at + close + 1, T.String)
                i = close + 1
                value = false
            }
            c == '=' -> { sink.add(at + i, at + i + 1, T.Operator); i++; value = true }
            else -> {
                var k = i
                while (k < n && !tag[k].isWhitespace() && tag[k] != '=' && tag[k] != '>' && (value || tag[k] != '/')) k++
                if (k == i) k++
                sink.add(at + i, at + k, if (value) T.String else T.Attribute)
                i = k
                value = false
            }
        }
    }
}

private const val TAG =
    """</?[A-Za-z][\w:.-]*+(?:[^>\x22\x27]++|\x22[^\x22]*+\x22?|\x27[^\x27]*+\x27?)*+>?"""

private fun markupRules(scripts: Boolean): List<Rule> = buildList {
    add(rule("""<!--[\s\S]*?(?:-->|\z)""", T.Comment, "<"))
    add(rule("""<!\[CDATA\[[\s\S]*?(?:\]\]>|\z)""", T.String, "<"))
    add(rule("""<\?[\s\S]*?(?:\?>|\z)|<![A-Za-z][^>]*>?""", T.Meta, "<"))
    if (scripts) {
        for ((name, grammar) in listOf("script" to { Grammars.javascript }, "style" to { Grammars.css })) {
            add(
                custom("""(<$name\b[^>]*+>)([\s\S]*?)(</$name\s*>|\z)""", "<") { m, sink ->
                    val open = m.groups[1]!!
                    lexTag(open.value, open.range.first, sink)
                    val body = m.groups[2]!!
                    sink.embed(body.value, body.range.first, grammar())
                    m.groups[3]?.takeIf { it.value.isNotEmpty() }?.let { lexTag(it.value, it.range.first, sink) }
                },
            )
        }
    }
    add(custom(TAG, "<") { m, sink -> lexTag(m.value, m.range.first, sink) })
    add(rule("""&#?[A-Za-z0-9]+;""", T.Constant, "&"))
}

private val CSS = cssGrammar(scss = false)
private val SCSS = cssGrammar(scss = true)

private fun cssGrammar(scss: Boolean) = Grammar(
    rules = buildList {
        add(blockComment)
        if (scss) add(comment)
        add(dq)
        add(sq)
        add(rule("""url\([^)\x22\x27\s][^)]*\)""", T.String, "u"))
        add(rule("""@[A-Za-z-]+""", T.Keyword, "@"))
        add(rule("""!\s*important""", T.Keyword, "!"))
        add(rule("""#(?:[0-9a-fA-F]{8}|[0-9a-fA-F]{6}|[0-9a-fA-F]{3,4})(?![\w-])""", T.Number, "#"))
        add(rule("""#[A-Za-z_-][\w-]*""", T.Type, "#"))
        add(rule("""\.[A-Za-z_-][\w-]*""", T.Type, "."))
        add(groups("""([A-Za-z-][\w-]*)(\s*:)(?!:)(?=[^;{}]*(?:;|\}))""", T.Property, T.Operator))
        add(rule("""--[\w-]+|\x24[\w-]+""", T.Variable, "-$"))
        add(rule("""::?[A-Za-z-]+""", T.Builtin, ":"))
        add(rule("""[A-Za-z-][\w-]*(?=\()""", T.Function))
        add(rule("""(?<![\w-])[-+]?(?:\d+\.?\d*|\.\d+)(?:%|[A-Za-z]{1,4})?(?![\w-])""", T.Number, "+-0123456789."))
    },
    words = false,
    operators = "",
)

// --- text formats --------------------------------------------------------------------------------------

private val MARKDOWN = Grammar(
    rules = listOf(
        rule("""$LINE_START(?:\x60{3}|~{3})[^\n]*""", T.Comment, "`~"),
        rule("""(?m)(?<=^)#{1,6}[ \t][^\n]*""", T.Keyword, "#"),
        rule("""$LINE_START>+""", T.Comment, ">"),
        rule("""$LINE_START(?:[-*+]|\d+[.)])(?=[ \t])""", T.Operator, "-*+0123456789"),
        rule("""\x60[^\x60\n]+\x60""", T.String, "`"),
        groups("""(!?\[)([^\]\n]*)(\]\()([^)\n]*)(\))""", T.Punctuation, T.Function, T.Punctuation, T.String, T.Punctuation, starts = "[!"),
        rule("""\*\*[^*\n]+\*\*|__[^_\n]+__""", T.Constant, "*_"),
        rule("""\*[^*\n]+\*|(?<![\w])_[^_\n]+_(?![\w])""", T.Variable, "*_"),
        rule("""</?[A-Za-z][^>\n]*>""", T.Tag, "<"),
    ),
    words = false,
    operators = "",
)

private val DIFF = Grammar(
    rules = listOf(
        rule("""(?m)^(?:diff|index|new file|deleted file|similarity|rename|old mode|new mode|Binary)[^\n]*""", T.Meta, "dinrnoB"),
        rule("""(?m)^(?:\+\+\+|---)[^\n]*""", T.Meta, "+-"),
        rule("""(?m)^@@[^\n]*""", T.Annotation, "@"),
        rule("""(?m)^\+[^\n]*""", T.Inserted, "+"),
        rule("""(?m)^-[^\n]*""", T.Deleted, "-"),
    ),
    words = false,
    operators = "",
)

private val DOCKERFILE = Grammar(
    rules = listOf(
        rule("""(?<![^\s])#[^\n]*""", T.Comment, "#"),
        rule(
            """(?i)$LINE_START(?:FROM|RUN|CMD|LABEL|MAINTAINER|EXPOSE|ENV|ADD|COPY|ENTRYPOINT|VOLUME|USER|WORKDIR|ARG|ONBUILD|STOPSIGNAL|HEALTHCHECK|SHELL)\b""",
            T.Keyword,
        ),
        rule("""(?i)(?<=\s)AS(?=\s)""", T.Keyword, "aA"),
        dq, sq,
        rule("""\x24(?:\{[^}\n]*\}?|[A-Za-z_]\w*)""", T.Variable, "$"),
        rule("""(?<=\s)--[\w-]+""", T.Attribute, "-"),
        number,
    ),
    words = false,
    operators = "",
)

private val MAKEFILE = Grammar(
    rules = listOf(
        rule("""(?<![^\s])#[^\n]*""", T.Comment, "#"),
        rule(
            """(?m)^(?:ifeq|ifneq|ifdef|ifndef|else|endif|-?include|define|endef|export|unexport|override|vpath)\b""",
            T.Keyword,
        ),
        rule("""(?m)^[A-Za-z_][\w.]*(?=[ \t]*[:+?!]?=)""", T.Property),
        rule("""(?m)^[A-Za-z0-9_.%/-]+(?=[ \t]*:(?![=:]))""", T.Function),
        rule("""\x24\([^)\n]*\)?|\x24\{[^}\n]*\}?|\x24[@<^?*%+|]""", T.Variable, "$"),
        dq, sq,
    ),
    words = false,
    operators = "",
)

private val LATEX = Grammar(
    rules = listOf(
        rule("""%[^\n]*""", T.Comment, "%"),
        groups("""(\\(?:begin|end))(\{)([^}\n]*)(\}?)""", T.Keyword, T.Punctuation, T.Type, T.Punctuation, starts = "\\"),
        rule("""\\[A-Za-z@]+\*?""", T.Keyword, "\\"),
        rule("""\\[^A-Za-z]""", T.Operator, "\\"),
        rule("""\x24\x24?""", T.Constant, "$"),
        rule("""[{}\[\]]""", T.Punctuation, "{}[]"),
        rule("""[_^&]""", T.Operator, "_^&"),
        number,
    ),
    words = false,
    operators = "",
)

private val SQL = Grammar(
    rules = listOf(
        rule("""--[^\n]*""", T.Comment, "-"),
        blockComment,
        rule("""\x27[^\x27]*+(?:\x27\x27[^\x27]*+)*+(?:\x27|\z)""", T.String, "'"),
        rule("""\x22[^\x22\n]*+\x22?|\x60[^\x60\n]*+\x60?""", T.Variable, "\"`"),
        number,
    ),
    keywords = words(
        """select from where and or not in is like between exists distinct group by order having limit offset join inner left
        right full outer cross on as union all insert into values update set delete create table alter drop add column
        index view database schema primary key foreign references unique default check constraint if else case when
        then end begin commit rollback transaction truncate grant revoke with recursive over partition rows range
        unbounded preceding following current row asc desc top using natural returning cascade temporary temp replace
        explain analyze declare cursor fetch while loop for each trigger procedure function returns return call
        execute exec language materialized""",
    ),
    types = words(
        """int integer bigint smallint tinyint serial bigserial decimal numeric float real double precision boolean bool char
        varchar text date time timestamp timestamptz datetime interval blob json jsonb uuid bytea money""",
    ),
    constants = words("true false null"),
    builtins = words("current_date current_time current_timestamp"),
    ignoreCase = true,
    typeByCase = false,
    callAfterSpace = false,
)

/** Code in a language that is not listed: comments, strings, numbers and the keywords most languages share. */
private val GENERIC = Grammar(
    rules = listOf(
        comment, blockComment,
        rule("""(?<![^\s])#[^\n]*""", T.Comment, "#"),
        dq, sq, backtick, number,
    ),
    keywords = words(
        """if else elif elsif for foreach while do loop switch case default break continue return function func fn def class
        struct enum interface trait impl import from export package module namespace using use var let val const static
        public private protected try catch except finally throw raise new delete in is as not and or end then begin
        async await yield lambda with where match""",
    ),
    constants = words("true false null nil none True False None NULL"),
)

// --- lookup --------------------------------------------------------------------------------------------

internal object Grammars {
    val javascript: Grammar get() = JAVASCRIPT
    val css: Grammar get() = CSS

    private class Entry(val name: String, val grammar: Grammar?, vararg val aliases: String)

    private val entries = listOf(
        Entry("Kotlin", KOTLIN, "kotlin", "kt", "kts"),
        Entry("Java", JAVA, "java"),
        Entry("Scala", SCALA, "scala", "sc"),
        Entry("Groovy", GROOVY, "groovy", "gradle"),
        Entry("Swift", SWIFT, "swift"),
        Entry("Dart", DART, "dart"),
        Entry("Go", GO, "go", "golang"),
        Entry("Rust", RUST, "rust", "rs"),
        Entry("C", C, "c", "h"),
        Entry("C++", CPP, "cpp", "c++", "cc", "cxx", "hpp", "hh", "hxx"),
        Entry("C#", CSHARP, "csharp", "cs", "c#", "dotnet"),
        Entry("PHP", PHP, "php"),
        Entry("JavaScript", JAVASCRIPT, "javascript", "js", "jsx", "mjs", "cjs", "node", "nodejs"),
        Entry("TypeScript", TYPESCRIPT, "typescript", "ts", "tsx"),
        Entry("Python", PYTHON, "python", "py", "python3", "py3"),
        Entry("Ruby", RUBY, "ruby", "rb"),
        Entry("Lua", LUA, "lua"),
        Entry("R", R, "r"),
        Entry("Bash", BASH, "bash", "sh", "shell", "zsh", "console", "terminal", "shell-session", "shellscript"),
        Entry("PowerShell", POWERSHELL, "powershell", "ps1", "pwsh"),
        Entry("SQL", SQL, "sql", "mysql", "postgresql", "postgres", "pgsql", "sqlite", "plsql", "tsql", "mssql"),
        Entry("JSON", JSON, "json", "jsonc", "json5", "geojson"),
        Entry("YAML", YAML, "yaml", "yml"),
        Entry("TOML", TOML, "toml", "ini", "properties", "cfg", "env", "dotenv"),
        Entry("HTML", HTML, "html", "htm", "xhtml", "vue", "svelte"),
        Entry("XML", XML, "xml", "svg", "xaml", "plist", "rss", "xsd", "xsl"),
        Entry("CSS", CSS, "css"),
        Entry("SCSS", SCSS, "scss", "sass", "less"),
        Entry("Markdown", MARKDOWN, "markdown", "md"),
        Entry("Diff", DIFF, "diff", "patch"),
        Entry("Dockerfile", DOCKERFILE, "dockerfile", "docker"),
        Entry("Makefile", MAKEFILE, "makefile", "make", "mk"),
        Entry("LaTeX", LATEX, "latex", "tex", "math"),
        // Output and prose are not code: nothing to colour.
        Entry("Text", null, "text", "txt", "plain", "plaintext", "output", "log", "none", "csv"),
        // A diagram that could not be drawn (half-written, or the source has an error) is shown as it came.
        Entry("Mermaid", null, "mermaid"),
    )

    private val byAlias: Map<String, Entry> = entries.flatMap { e -> e.aliases.map { it to e } }.toMap()

    /** Strips what follows the language in a fence (`js{1,3}`, `python:app.py`) and lower-cases it. */
    private fun normalise(language: String): String =
        language.trim().lowercase().removePrefix("language-").removePrefix("lang-").takeWhile { it !in ":{ ,[" }

    /** The grammar for [language]: its own, the generic one for languages that are not listed, null for plain text. */
    fun forLanguage(language: String): Grammar? {
        val key = normalise(language)
        if (key.isEmpty()) return null
        val entry = byAlias[key]
        return if (entry != null) entry.grammar else GENERIC
    }

    fun displayName(language: String): String {
        val key = normalise(language)
        if (key.isEmpty()) return "code"
        return byAlias[key]?.name ?: language.trim()
    }
}
