package com.sirbigsad.codestudio.logic

/** Text plus the selection (start..end; equal when it's just a cursor). */
data class Edit(val text: String, val start: Int, val end: Int = start) {
    val min get() = minOf(start, end)
    val max get() = maxOf(start, end)
}

object EditOps {
    const val INDENT = "    "
    private val pairs = mapOf('{' to '}', '(' to ')', '[' to ']')

    /** Replaces the selection with [s] and puts the cursor [caret] characters into it (default: after it). */
    fun insert(e: Edit, s: String, caret: Int = s.length): Edit {
        val t = e.text.substring(0, e.min) + s + e.text.substring(e.max)
        return Edit(t, e.min + caret)
    }

    /** Puts [open] and [close] around the selection, or inserts both with the cursor between. */
    fun wrap(e: Edit, open: String, close: String): Edit {
        if (e.start == e.end) return insert(e, open + close, open.length)
        val inner = e.text.substring(e.min, e.max)
        val t = e.text.substring(0, e.min) + open + inner + close + e.text.substring(e.max)
        return Edit(t, e.min + open.length, e.min + open.length + inner.length)
    }

    fun lineStartOf(text: String, offset: Int): Int = text.lastIndexOf('\n', (offset - 1).coerceAtLeast(-1)) + 1

    /** 1-based line number of [offset]. */
    fun lineOf(text: String, offset: Int): Int {
        var n = 1
        for (i in 0 until offset.coerceIn(0, text.length)) if (text[i] == '\n') n++
        return n
    }

    /** Offset where 1-based [line] begins (clamped to the text). */
    fun offsetOfLine(text: String, line: Int): Int {
        var n = 1
        var i = 0
        while (n < line) {
            val next = text.indexOf('\n', i)
            if (next < 0) return text.length
            i = next + 1
            n++
        }
        return i
    }

    /**
     * Called after every keyboard change. When the change was a single Enter, copies the
     * previous line's indentation, adds one level after { ( [, and splits {} onto two lines.
     */
    fun autoIndent(old: Edit, new: Edit): Edit {
        val at = old.min
        val typedOneNewline = old.start == old.end &&
            new.start == new.end && new.start == at + 1 &&
            new.text.length == old.text.length + 1 &&
            new.text[at] == '\n' &&
            new.text.regionMatches(0, old.text, 0, at) &&
            new.text.regionMatches(at + 1, old.text, at, old.text.length - at)
        if (!typedOneNewline) return new

        val lineStart = lineStartOf(old.text, at)
        val before = old.text.substring(lineStart, at)
        val indent = before.takeWhile { it == ' ' || it == '\t' }
        val last = before.trimEnd().lastOrNull()
        val next = old.text.getOrNull(at)
        val opens = last != null && last in pairs
        val t = old.text
        return when {
            opens && next == pairs[last] -> {
                val inserted = "\n" + indent + INDENT + "\n" + indent
                Edit(t.substring(0, at) + inserted + t.substring(at), at + 1 + indent.length + INDENT.length)
            }
            opens -> insert(old, "\n" + indent + INDENT)
            else -> insert(old, "\n" + indent)
        }
    }

    /** Tab: indents every selected line, or inserts 4 spaces at the cursor. */
    fun indent(e: Edit): Edit {
        if (e.start == e.end) return insert(e, INDENT)
        return mapLines(e) { INDENT + it }
    }

    /** Shift-tab: removes up to 4 leading spaces from the cursor's line or every selected line. */
    fun outdent(e: Edit): Edit = mapLines(e) { line ->
        val n = line.takeWhile { it == ' ' }.length.coerceAtMost(INDENT.length)
        if (n > 0) line.substring(n) else line.removePrefix("\t")
    }

    private fun mapLines(e: Edit, f: (String) -> String): Edit {
        val from = lineStartOf(e.text, e.min)
        val toNl = e.text.indexOf('\n', e.max).let { if (it < 0) e.text.length else it }
        val block = e.text.substring(from, toNl)
        val changed = block.split('\n').joinToString("\n") { f(it) }
        val t = e.text.substring(0, from) + changed + e.text.substring(toNl)
        if (e.start == e.end) {
            val firstLineDelta = f(block.substringBefore('\n')).length - block.substringBefore('\n').length
            val c = (e.start + firstLineDelta).coerceIn(from, from + changed.length)
            return Edit(t, c)
        }
        return Edit(t, from, from + changed.length)
    }

    /** Toggles a line comment ([marker], e.g. "//" or "#") on the selected lines. */
    fun toggleComment(e: Edit, marker: String): Edit {
        val from = lineStartOf(e.text, e.min)
        val toNl = e.text.indexOf('\n', e.max).let { if (it < 0) e.text.length else it }
        val lines = e.text.substring(from, toNl).split('\n')
        val allCommented = lines.filter { it.isNotBlank() }.all { it.trimStart().startsWith(marker) }
        return mapLines(e) { line ->
            if (line.isBlank()) line
            else if (allCommented) {
                val i = line.indexOf(marker)
                line.removeRange(i, i + marker.length).let { if (it.getOrNull(i) == ' ') it.removeRange(i, i + 1) else it }
            } else {
                val ws = line.takeWhile { it == ' ' || it == '\t' }
                ws + marker + " " + line.substring(ws.length)
            }
        }
    }

    /** Every place [query] appears. */
    fun findAll(text: String, query: String, ignoreCase: Boolean = true): List<IntRange> {
        if (query.isEmpty()) return emptyList()
        val out = ArrayList<IntRange>()
        var i = text.indexOf(query, 0, ignoreCase)
        while (i >= 0 && out.size < 5000) {
            out += i until i + query.length
            i = text.indexOf(query, i + query.length, ignoreCase)
        }
        return out
    }

    fun replaceAll(text: String, query: String, with: String, ignoreCase: Boolean = true): String =
        if (query.isEmpty()) text else text.replace(query, with, ignoreCase)

    fun commentMarker(lang: Lang): String? = when (lang) {
        Lang.Kotlin -> "//"
        Lang.Yaml, Lang.Toml, Lang.Properties -> "#"
        Lang.Sql -> "--"
        else -> null
    }
}

/** Undo/redo history. Typing is grouped: a new step starts after a pause or a new line. */
class History<T>(private val limit: Int = 300) {
    private val past = ArrayDeque<T>()
    private val future = ArrayDeque<T>()
    private var lastPush = 0L

    fun record(previous: T, now: Long, forceNewStep: Boolean) {
        if (forceNewStep || past.isEmpty() || now - lastPush > 900) {
            past.addLast(previous)
            if (past.size > limit) past.removeFirst()
            lastPush = now
        }
        future.clear()
    }

    fun undo(current: T): T? = past.removeLastOrNull()?.also { future.addLast(current) }
    fun redo(current: T): T? = future.removeLastOrNull()?.also { past.addLast(current) }
    val canUndo get() = past.isNotEmpty()
    val canRedo get() = future.isNotEmpty()
    fun clear() { past.clear(); future.clear() }
}
