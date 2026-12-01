package com.sirbigsad.codestudio.logic

import org.junit.Assert.assertEquals
import org.junit.Test


private fun toks(text: String, lang: Lang) = Highlighter.spans(text, lang).map { text.substring(it.start, it.end) to it.tok }

class LogicTest {
    private var fails = 0
    private fun check(name: String, cond: Boolean, info: Any? = null) { if (!cond) { fails++; println("FAIL $name ${info ?: ""}") } }

    @Test fun everything() {
    val k = toks("""@Composable fun Hi(name: String) { val x = 42L // hi
/* block
comment */ println("a \"q\" b"); val c = 'x' }""", Lang.Kotlin)
    check("kt annotation", ("@Composable" to Tok.Annotation) in k, k)
    check("kt keyword fun", ("fun" to Tok.Keyword) in k)
    check("kt type", ("String" to Tok.Type) in k)
    check("kt number", ("42L" to Tok.Number) in k)
    check("kt line comment", ("// hi" to Tok.Comment) in k)
    check("kt block comment", ("/* block\ncomment */" to Tok.Comment) in k, k)
    check("kt string escapes", ("\"a \\\"q\\\" b\"" to Tok.Str) in k, k)
    check("kt char", ("'x'" to Tok.Str) in k)
    check("kt plain ident not colored", k.none { it.first == "println" })
    val tq = toks("val s = \"\"\"multi\n\"line\" \"\"\"", Lang.Kotlin)
    check("kt triple string", tq.any { it.second == Tok.Str && it.first.startsWith("\"\"\"") && it.first.endsWith("\"\"\"") }, tq)
    val open = toks("val a = 1 /* never closed\nval b", Lang.Kotlin)
    check("kt unclosed comment to end", open.last().let { it.second == Tok.Comment && it.first.endsWith("val b") }, open)

    val x = toks("""<!-- c --><application android:label="@string/app" />""", Lang.Xml)
    check("xml comment", ("<!-- c -->" to Tok.Comment) in x, x)
    check("xml tag", ("<application" to Tok.Tag) in x)
    check("xml attr", ("android:label" to Tok.Attr) in x)
    check("xml string", ("\"@string/app\"" to Tok.Str) in x)

    val y = toks("name: Build APK # top\non:\n  push: { branches: [main] }\nrun: cp \"x-\${{ github.run_number }}.apk\" y\nurl: https://a.b", Lang.Yaml)
    check("yaml key", ("name" to Tok.Key) in y && ("push" to Tok.Key) in y, y)
    check("yaml comment", ("# top" to Tok.Comment) in y)
    check("yaml url not key", y.none { it.first == "https" && it.second == Tok.Key }, y)
    val t = toks("[versions]\nagp = \"9.0.1\" # x", Lang.Toml)
    check("toml section", ("[versions]" to Tok.Tag) in t, t)
    check("toml key", ("agp" to Tok.Key) in t)
    val p = toks("# c\norg.gradle.jvmargs=-Xmx4g", Lang.Properties)
    check("props", ("# c" to Tok.Comment) in p && ("org.gradle.jvmargs" to Tok.Key) in p, p)
    val m = toks("# Title\nUse `code` and **bold**\n- item", Lang.Markdown)
    check("md", ("# Title" to Tok.Heading) in m && ("`code`" to Tok.Str) in m && ("**bold**" to Tok.Keyword) in m, m)
    val s = toks("SELECT id FROM t -- c\nwhere name = 'o''k'", Lang.Sql)
    check("sql", ("SELECT" to Tok.Keyword) in s && ("where" to Tok.Keyword) in s && ("'o''k'" to Tok.Str) in s, s)
    val j = toks("{\"a\": true, \"b\": \"c\"}", Lang.Json)
    check("json", ("\"a\"" to Tok.Key) in j && ("\"c\"" to Tok.Str) in j && ("true" to Tok.Keyword) in j, j)
    check("lang of", Lang.of("a/b/Main.kt") == Lang.Kotlin && Lang.of(".gitignore") == Lang.Properties && Lang.of(".github/workflows/build.yml") == Lang.Yaml && Lang.of("README") == Lang.Plain)
    val sp = Highlighter.spans(k.joinToString(" ") { it.first }, Lang.Kotlin)
    check("ordered", sp.zipWithNext().all { (a, b) -> a.end <= b.start })

    // Diff
    val d = Diff.lines("a\nb\nc\nd", "a\nB\nc\nd\ne")
    check("diff", d.map { it.kind.name.first() + it.text } == listOf("Sa", "Rb", "AB", "Sc", "Sd", "Ae"), d)
    check("diff counts", Diff.counts(d) == (2 to 1))
    val many = (1..40).joinToString("\n") { "l$it" }
    val h = Diff.hunks(Diff.lines(many, many.replace("l20\n", "x20\n")))
    check("hunks gap", h.first().kind == DiffKind.Gap && h.last().kind == DiffKind.Gap && h.count { it.kind == DiffKind.Same } == 6, h)
    check("diff identical", Diff.hunks(Diff.lines("a", "a")).isEmpty())
    check("diff line nums", d.first { it.text == "e" }.newNo == 5)

    // Log parser
    val log = """2026-12-01T18:04:16.0685290Z > Task :app:compileDebugKotlin FAILED
2026-12-01T18:04:16.0685290Z e: file:///home/runner/work/field-crm/field-crm/app/src/main/java/com/x/Main.kt:12:5 Unresolved reference 'foo'.
2026-12-01T18:04:16.0685290Z e: file:///home/runner/work/field-crm/field-crm/app/src/main/java/com/x/Main.kt:12:5 Unresolved reference 'foo'.
2026-12-01T18:04:16.0685290Z ERROR: /home/runner/work/field-crm/field-crm/app/src/main/AndroidManifest.xml:21:5-67:19: AAPT: error: resource mipmap/ic_launcher (aka x) not found.
2026-12-01T18:04:16.0685290Z * What went wrong:
2026-12-01T18:04:16.0685290Z Execution failed for task ':app:compileDebugKotlin'.
2026-12-01T18:04:16.0685290Z > Compilation error. See log for more details
2026-12-01T18:04:16.0685290Z 
2026-12-01T18:04:16.0685290Z * Try:"""
    val errs = LogParser.parse(log)
    check("log kotlin", errs[0] == BuildError("app/src/main/java/com/x/Main.kt", 12, 5, "Unresolved reference 'foo'."), errs)
    check("log dedupe + aapt", errs.size == 3 && errs[1].path == "app/src/main/AndroidManifest.xml" && errs[1].line == 21, errs)
    check("log what went wrong", errs[2].path == null && errs[2].message.startsWith("Execution failed"), errs)
    check("log fallback", LogParser.parse("x\n2026-01-01T00:00:00Z ##[error]Process completed with exit code 1.") == listOf(BuildError(null, null, null, "Process completed with exit code 1.")))

    // Edit ops
    var e = EditOps.autoIndent(Edit("fun a() {}", 9), Edit("fun a() {\n}", 10))
    check("indent split braces", e == Edit("fun a() {\n    \n}", 14), e)
    e = EditOps.autoIndent(Edit("    val x", 9), Edit("    val x\n", 10))
    check("indent copy", e == Edit("    val x\n    ", 14), e)
    e = EditOps.autoIndent(Edit("abc", 3), Edit("abcd", 4))
    check("indent ignores letters", e == Edit("abcd", 4))
    check("wrap", EditOps.wrap(Edit("ab", 0, 2), "(", ")") == Edit("(ab)", 1, 3) && EditOps.wrap(Edit("", 0), "{", "}") == Edit("{}", 1))
    check("tab lines", EditOps.indent(Edit("a\nb", 0, 3)).text == "    a\n    b")
    check("outdent", EditOps.outdent(Edit("      a", 7)) == Edit("  a", 3), EditOps.outdent(Edit("      a", 7)))
    check("comment", EditOps.toggleComment(Edit("  a\n  b", 0, 6), "//").text == "  // a\n  // b")
    check("uncomment", EditOps.toggleComment(Edit("  // a\n  // b", 0, 12), "//").text == "  a\n  b", EditOps.toggleComment(Edit("  // a\n  // b", 0, 12), "//").text)
    check("lines", EditOps.lineOf("a\nb\nc", 4) == 3 && EditOps.offsetOfLine("a\nb\nc", 3) == 4 && EditOps.offsetOfLine("a", 9) == 1)
    check("find", EditOps.findAll("Foo foo", "foo") == listOf(0..2, 4..6))
    val hist = History<String>(); hist.record("a", 0, false); hist.record("ab", 100, false)
    check("history groups", hist.undo("abc") == "a" && hist.redo("a") == "abc")

    assertEquals("failed checks (see output)", 0, fails)
    }
}
