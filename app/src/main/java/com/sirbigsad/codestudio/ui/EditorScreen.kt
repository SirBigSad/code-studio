package com.sirbigsad.codestudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Scaffold
import com.sirbigsad.codestudio.LoadedFile
import com.sirbigsad.codestudio.Studio
import com.sirbigsad.codestudio.logic.Edit
import com.sirbigsad.codestudio.logic.EditOps
import com.sirbigsad.codestudio.logic.History
import com.sirbigsad.codestudio.logic.Lang
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun TextFieldValue.toEdit() = Edit(text, selection.start, selection.end)
private fun Edit.toValue() = TextFieldValue(text, TextRange(start, end))

@Composable
fun EditorScreen(s: Studio, path: String, jumpLine: Int?, note: String?) {
    val lang = remember(path) { Lang.of(path) }
    var file by remember(path) { mutableStateOf<LoadedFile?>(null) }
    var loadError by remember(path) { mutableStateOf<String?>(null) }
    var value by remember(path) { mutableStateOf(TextFieldValue("")) }
    val history = remember(path) { History<TextFieldValue>() }
    var markLine by remember(path) { mutableStateOf(jumpLine) }
    var showNote by remember(path) { mutableStateOf(note != null) }

    var finding by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }
    var replacing by remember { mutableStateOf(false) }
    var current by remember { mutableIntStateOf(-1) }
    var menu by remember { mutableStateOf(false) }
    var goTo by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }

    val vScroll = rememberScrollState()
    val hScroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val linePx = with(density) { codeStyle.lineHeight.toPx() }

    suspend fun scrollToLine(line: Int) {
        val target = ((line - 1) * linePx - vScroll.viewportSize / 3f).toInt().coerceAtLeast(0)
        hScroll.scrollTo(0)
        vScroll.animateScrollTo(target.coerceAtMost(vScroll.maxValue))
    }

    // Load the file (your draft if you have one, otherwise GitHub's version).
    LaunchedEffect(path) {
        try {
            val f = s.load(path)
            val start = jumpLine?.let { EditOps.offsetOfLine(f.current, it) } ?: 0
            value = TextFieldValue(f.current, TextRange(start))
            file = f
            if (jumpLine != null) { delay(150); scrollToLine(jumpLine) }
        } catch (e: Throwable) {
            loadError = e.message ?: "Couldn't open the file."
        }
    }

    // Autosave a draft shortly after you stop typing, and when you leave the screen.
    LaunchedEffect(value.text) {
        val f = file ?: return@LaunchedEffect
        delay(500)
        s.saveDraft(path, value.text, f.original)
    }
    val latestText by rememberUpdatedState(value.text)
    val latestFile by rememberUpdatedState(file)
    DisposableEffect(path) {
        onDispose { latestFile?.let { if (!it.binary && !it.tooBig) s.saveDraft(path, latestText, it.original) } }
    }

    val matches = remember(value.text, query, finding) { if (finding) EditOps.findAll(value.text, query) else emptyList() }
    val markRange = remember(value.text, markLine) {
        markLine?.let { l ->
            val a = EditOps.offsetOfLine(value.text, l)
            val z = value.text.indexOf('\n', a).let { if (it < 0) value.text.length else it }
            a until z
        }
    }
    val colors = remember(lang, matches, current, markRange) { CodeColors(lang, matches, current, markRange) }
    val lineCount = remember(value.text) { value.text.count { it == '\n' } + 1 }
    val numbers = remember(lineCount) { (1..lineCount).joinToString("\n") }

    fun change(new: TextFieldValue) {
        val old = value
        if (new.text == old.text) { value = new; return }
        val newEdit = new.toEdit()
        val fixed = EditOps.autoIndent(old.toEdit(), newEdit)
        history.record(old, System.currentTimeMillis(), forceNewStep = kotlin.math.abs(new.text.length - old.text.length) > 1)
        value = if (fixed === newEdit) new else fixed.toValue()
        markLine = null
    }

    fun edit(op: (Edit) -> Edit) {
        val e = op(value.toEdit())
        if (e.text != value.text) history.record(value, System.currentTimeMillis(), forceNewStep = true)
        value = e.toValue()
    }

    fun select(i: Int) {
        if (matches.isEmpty()) return
        current = ((i % matches.size) + matches.size) % matches.size
        val r = matches[current]
        value = value.copy(selection = TextRange(r.first, r.last + 1))
        scope.launch { scrollToLine(EditOps.lineOf(value.text, r.first)) }
    }

    fun nextMatch(forward: Boolean) {
        if (matches.isEmpty()) return
        val cursor = value.selection.min
        val i = if (forward) matches.indexOfFirst { it.first > cursor }.let { if (it < 0) 0 else it }
        else matches.indexOfLast { it.first < cursor }.let { if (it < 0) matches.lastIndex else it }
        select(i)
    }

    val name = path.substringAfterLast('/')
    val folder = path.substringBeforeLast('/', "")
    val dirty = path in s.drafts

    Scaffold(
        topBar = {
            Bar(title = (if (dirty) "● " else "") + name, subtitle = folder.ifEmpty { null }, onBack = { s.back() }) {
                IconButton(onClick = { history.undo(value)?.let { value = it } }) { Icon(Icons.AutoMirrored.Filled.Undo, "Undo") }
                IconButton(onClick = { history.redo(value)?.let { value = it } }) { Icon(Icons.AutoMirrored.Filled.Redo, "Redo") }
                IconButton(onClick = { finding = !finding; current = -1 }) { Icon(Icons.Filled.Search, "Find") }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Go to line…") }, onClick = { menu = false; goTo = true })
                        EditOps.commentMarker(lang)?.let { m ->
                            DropdownMenuItem(text = { Text("Comment / uncomment lines") }, onClick = { menu = false; edit { EditOps.toggleComment(it, m) } })
                        }
                        DropdownMenuItem(text = { Text("Indent less (⇤)") }, onClick = { menu = false; edit(EditOps::outdent) })
                        if (dirty) {
                            DropdownMenuItem(text = { Text("See changes") }, onClick = { menu = false; s.open(com.sirbigsad.codestudio.Screen.DiffView(path)) })
                            DropdownMenuItem(text = { Text("Discard my changes") }, onClick = { menu = false; confirmDiscard = true })
                        }
                    }
                }
            }
        },
        containerColor = Palette.bg,
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).imePadding()) {
            if (showNote && note != null) {
                Surface(color = Palette.errorLine, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            (jumpLine?.let { "Line $it: " } ?: "") + note,
                            Modifier.weight(1f).padding(vertical = 8.dp), style = MaterialTheme.typography.bodySmall,
                        )
                        IconButton(onClick = { showNote = false }) { Icon(Icons.Filled.Close, "Hide") }
                    }
                }
            }
            if (finding) FindBar(
                query = query, onQuery = { query = it; current = -1 },
                count = if (matches.isEmpty()) "0" else "${if (current >= 0) current + 1 else "–"}/${matches.size}",
                replacing = replacing, onToggleReplace = { replacing = !replacing },
                replacement = replacement, onReplacement = { replacement = it },
                onPrev = { nextMatch(false) }, onNext = { nextMatch(true) },
                onReplace = {
                    if (current in matches.indices) {
                        val r = matches[current]
                        edit { Edit(it.text, r.first, r.last + 1).let { e -> EditOps.insert(e, replacement) } }
                    } else nextMatch(true)
                },
                onReplaceAll = { edit { Edit(EditOps.replaceAll(it.text, query, replacement), 0) }; current = -1 },
                onClose = { finding = false; current = -1 },
            )

            Box(Modifier.weight(1f).fillMaxWidth()) {
                val f = file
                when {
                    loadError != null -> Text(loadError!!, Modifier.padding(24.dp), color = Palette.bad)
                    f == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                    f.binary -> Text("This file isn't text (an image, keystore, etc.), so it can't be edited here.",
                        Modifier.padding(24.dp), color = Palette.dim)
                    f.tooBig -> Text("This file is too large to edit on a phone.", Modifier.padding(24.dp), color = Palette.dim)
                    else -> BoxWithConstraints(Modifier.fillMaxSize()) {
                        val viewW = maxWidth
                        val viewH = maxHeight
                        Row(Modifier.fillMaxSize().verticalScroll(vScroll)) {
                            Text(
                                numbers, style = codeStyle.copy(color = Palette.dim, textAlign = TextAlign.End),
                                modifier = Modifier.background(Palette.panel).padding(start = 6.dp, end = 8.dp, top = 8.dp, bottom = 120.dp),
                            )
                            Box(Modifier.weight(1f).horizontalScroll(hScroll)) {
                                BasicTextField(
                                    value = value,
                                    onValueChange = ::change,
                                    textStyle = codeStyle,
                                    cursorBrush = SolidColor(Palette.accent),
                                    visualTransformation = colors,
                                    keyboardOptions = KeyboardOptions(
                                        capitalization = KeyboardCapitalization.None,
                                        autoCorrectEnabled = false,
                                    ),
                                    modifier = Modifier
                                        .widthIn(min = viewW - 40.dp)
                                        .heightIn(min = viewH)
                                        .padding(start = 8.dp, end = 32.dp, top = 8.dp, bottom = 120.dp),
                                )
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = Palette.line)
            KeyBar(
                onInsert = { t -> edit { EditOps.insert(it, t) } },
                onPair = { o, c -> edit { EditOps.wrap(it, o, c) } },
                onTab = { edit(EditOps::indent) },
                onMove = { d ->
                    val p = (value.selection.end + d).coerceIn(0, value.text.length)
                    value = value.copy(selection = TextRange(p))
                },
            )
        }
    }

    if (goTo) InputDialog(
        title = "Go to line", label = "Line (1–$lineCount)", number = true, confirm = "Go",
        onDismiss = { goTo = false },
    ) { t ->
        val n = t.trim().toIntOrNull() ?: return@InputDialog "Type a number."
        val line = n.coerceIn(1, lineCount)
        value = value.copy(selection = TextRange(EditOps.offsetOfLine(value.text, line)))
        markLine = line
        scope.launch { scrollToLine(line) }
        null
    }
    if (confirmDiscard) ConfirmDialog(
        "Discard changes to $name?", "Your edits to this file will be thrown away. This can't be undone.", "Discard",
        onDismiss = { confirmDiscard = false },
    ) {
        s.discard(path)
        val orig = file?.original
        if (orig == null) s.back() else { value = TextFieldValue(orig); history.clear(); file = file?.copy(current = orig) }
    }
}

@Composable
private fun FindBar(
    query: String, onQuery: (String) -> Unit, count: String,
    replacing: Boolean, onToggleReplace: () -> Unit,
    replacement: String, onReplacement: (String) -> Unit,
    onPrev: () -> Unit, onNext: () -> Unit, onReplace: () -> Unit, onReplaceAll: () -> Unit, onClose: () -> Unit,
) {
    Surface(color = Palette.panel) {
        Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    query, onQuery, placeholder = { Text("Find") }, singleLine = true,
                    modifier = Modifier.weight(1f), textStyle = MaterialTheme.typography.bodyMedium,
                )
                Text(count, color = Palette.dim, modifier = Modifier.padding(horizontal = 6.dp))
                IconButton(onClick = onPrev) { Icon(Icons.Filled.KeyboardArrowUp, "Previous") }
                IconButton(onClick = onNext) { Icon(Icons.Filled.KeyboardArrowDown, "Next") }
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close find") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onToggleReplace) { Text(if (replacing) "Hide replace" else "Replace…") }
                if (replacing) {
                    OutlinedTextField(
                        replacement, onReplacement, placeholder = { Text("Replace with") }, singleLine = true,
                        modifier = Modifier.weight(1f), textStyle = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(onClick = onReplace) { Text("One") }
                    TextButton(onClick = onReplaceAll) { Text("All") }
                }
            }
        }
    }
}

/** The row above the keyboard with the symbols phone keyboards hide. */
@Composable
private fun KeyBar(
    onInsert: (String) -> Unit,
    onPair: (String, String) -> Unit,
    onTab: () -> Unit,
    onMove: (Int) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().background(Palette.panel).navigationBarsPadding()
            .horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Key("⇥") { onTab() }
        Key("◀") { onMove(-1) }
        Key("▶") { onMove(1) }
        Key("{ }") { onPair("{", "}") }
        Key("( )") { onPair("(", ")") }
        Key("[ ]") { onPair("[", "]") }
        Key("\" \"") { onPair("\"", "\"") }
        for (k in listOf("=", ":", ".", ",", ";", "<", ">", "/", "_", "$", "!", "?", "&", "|", "+", "-", "*", "@", "#", "'", "`", "\\")) {
            Key(k) { onInsert(k) }
        }
    }
}

@Composable
private fun Key(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 44.dp)) {
        Text(label, style = codeStyle.copy(color = Palette.text))
    }
}
