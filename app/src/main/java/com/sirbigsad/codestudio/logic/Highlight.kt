package com.sirbigsad.codestudio.logic

/** What kind of code a piece of text is, used to pick its colour. */
enum class Tok { Keyword, Str, Comment, Number, Annotation, Type, Tag, Attr, Key, Heading, Punct }

/** One coloured range of the text: [start] inclusive, [end] exclusive. */
data class Span(val start: Int, val end: Int, val tok: Tok)

enum class Lang {
    Kotlin, Xml, Yaml, Toml, Properties, Markdown, Sql, Json, Plain;

    companion object {
        fun of(path: String): Lang = when (path.substringAfterLast('/').substringAfterLast('.', "").lowercase()) {
            "kt", "kts", "java", "gradle" -> Kotlin
            "xml" -> Xml
            "yml", "yaml" -> Yaml
            "toml" -> Toml
            "properties", "pro", "gitignore" -> Properties
            "md" -> Markdown
            "sql" -> Sql
            "json" -> Json
            else -> Plain
        }
    }
}

/**
 * A small regex highlighter. Each language is one big regex of alternatives; each
 * alternative is a capture group, and [toks] says what colour that group gets.
 * A null entry means "identifier": it becomes a keyword or type, or stays plain.
 * No MULTILINE flag anywhere: `\z` is end of text, `(?<![^\n])` is start of a line.
 */
private class Grammar(
    pattern: String,
    val toks: List<Tok?>,
    val keywords: Set<String> = emptySet(),
    val ignoreCase: Boolean = false,
    val capitalIsType: Boolean = false,
) {
    val regex = Regex(pattern)
}

object Highlighter {
    private const val LINE_START = """(?<![^\n])"""
    private const val DQ = """"(?:\\.|[^"\\\n])*"?"""
    private const val SQ = """'(?:\\.|[^'\\\n])*'?"""
    private const val NUM = """\b(?:0[xX][0-9a-fA-F_]+|\d[\d_]*(?:\.\d+)?(?:[eE][+-]?\d+)?)[fFdDLuU]*\b"""

    private val kotlinWords = setOf(
        "package", "import", "class", "interface", "object", "fun", "val", "var", "if", "else", "when",
        "for", "while", "do", "return", "break", "continue", "try", "catch", "finally", "throw", "in",
        "is", "as", "null", "true", "false", "this", "super", "override", "private", "public",
        "protected", "internal", "open", "abstract", "sealed", "data", "enum", "companion", "const",
        "lateinit", "suspend", "inline", "by", "init", "constructor", "typealias", "operator", "infix",
        "vararg", "reified", "crossinline", "noinline", "annotation", "tailrec", "value", "where", "out",
        "static", "void", "new", "final", "extends", "implements", "int", "boolean", "long", "double",
        "float", "char", "byte", "short",
    )

    private val sqlWords = setOf(
        "select", "from", "where", "and", "or", "not", "insert", "into", "values", "update", "set",
        "delete", "create", "table", "index", "view", "drop", "alter", "add", "primary", "key",
        "foreign", "references", "unique", "default", "null", "is", "in", "as", "on", "join", "left",
        "right", "inner", "outer", "group", "by", "order", "limit", "offset", "having", "distinct",
        "returns", "return", "function", "language", "begin", "end", "if", "exists", "then", "else",
        "case", "when", "trigger", "policy", "using", "with", "check", "enable", "row", "level",
        "security", "grant", "to", "true", "false", "text", "integer", "bigint", "boolean", "uuid",
        "timestamptz", "jsonb", "numeric", "declare", "execute", "for", "each", "after", "before",
        "replace", "or", "cascade", "constraint", "serial", "coalesce", "now",
    )

    private val grammars: Map<Lang, Grammar> = mapOf(
        Lang.Kotlin to Grammar(
            """(//[^\n]*|/\*[\s\S]*?(?:\*/|\z))|("{3}[\s\S]*?(?:"{3}|\z)|$DQ|'(?:\\.|[^'\\\n])')|(@[A-Za-z_][\w.]*)|($NUM)|([A-Za-z_]\w*)""",
            listOf(Tok.Comment, Tok.Str, Tok.Annotation, Tok.Number, null),
            kotlinWords, capitalIsType = true,
        ),
        Lang.Xml to Grammar(
            """(<!--[\s\S]*?(?:-->|\z))|("[^"]*"?|'[^']*'?)|(</?[A-Za-z_][\w:.-]*|/?>)|([A-Za-z_][\w:.-]*(?=\s*=))""",
            listOf(Tok.Comment, Tok.Str, Tok.Tag, Tok.Attr),
        ),
        Lang.Yaml to Grammar(
            """((?<![^\s])#[^\n]*)|($DQ|$SQ)|([A-Za-z_][\w.-]*(?=[ \t]*:(?:\s|\z)))|(\$\{\{[^}\n]*\}\})|($NUM)|([A-Za-z_]\w*)""",
            listOf(Tok.Comment, Tok.Str, Tok.Key, Tok.Annotation, Tok.Number, null),
            setOf("true", "false", "null", "yes", "no", "on"),
        ),
        Lang.Toml to Grammar(
            """(#[^\n]*)|($DQ|$SQ)|($LINE_START[ \t]*\[[^\]\n]*\])|([A-Za-z_][\w.-]*(?=[ \t]*=))|($NUM)|([A-Za-z_]\w*)""",
            listOf(Tok.Comment, Tok.Str, Tok.Tag, Tok.Key, Tok.Number, null),
            setOf("true", "false"),
        ),
        Lang.Properties to Grammar(
            """($LINE_START[ \t]*[#!][^\n]*)|($LINE_START[ \t]*[^=:\s#!][^=:\n]*(?=[=:]))""",
            listOf(Tok.Comment, Tok.Key),
        ),
        Lang.Markdown to Grammar(
            """($LINE_START#{1,6} [^\n]*)|(`{3}[\s\S]*?(?:`{3}|\z)|`[^`\n]+`)|(\*\*[^*\n]+\*\*)|(\[[^\]\n]+\]\([^)\n]+\))|($LINE_START[ \t]*(?:[-*+]|\d+\.) )""",
            listOf(Tok.Heading, Tok.Str, Tok.Keyword, Tok.Attr, Tok.Punct),
        ),
        Lang.Sql to Grammar(
            """(--[^\n]*|/\*[\s\S]*?(?:\*/|\z))|('(?:''|[^'])*'?)|($NUM)|([A-Za-z_]\w*)""",
            listOf(Tok.Comment, Tok.Str, Tok.Number, null),
            sqlWords, ignoreCase = true,
        ),
        Lang.Json to Grammar(
            """($DQ(?=\s*:))|($DQ)|($NUM)|([A-Za-z_]\w*)""",
            listOf(Tok.Key, Tok.Str, Tok.Number, null),
            setOf("true", "false", "null"),
        ),
    )

    /** Coloured ranges for [text], in order and never overlapping. */
    fun spans(text: String, lang: Lang): List<Span> {
        val g = grammars[lang] ?: return emptyList()
        val out = ArrayList<Span>()
        for (m in g.regex.findAll(text)) {
            if (m.value.isEmpty()) continue
            var group = 0
            for (i in 1..g.toks.size) if (m.groups[i] != null) { group = i; break }
            if (group == 0) continue
            val tok = g.toks[group - 1] ?: classify(m.value, g) ?: continue
            out += Span(m.range.first, m.range.last + 1, tok)
        }
        return out
    }

    private fun classify(word: String, g: Grammar): Tok? {
        val w = if (g.ignoreCase) word.lowercase() else word
        return when {
            w in g.keywords -> Tok.Keyword
            g.capitalIsType && word[0].isUpperCase() -> Tok.Type
            else -> null
        }
    }
}
