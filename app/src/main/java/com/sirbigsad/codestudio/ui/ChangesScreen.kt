package com.sirbigsad.codestudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sirbigsad.codestudio.Screen
import com.sirbigsad.codestudio.Studio
import com.sirbigsad.codestudio.data.DraftMeta
import com.sirbigsad.codestudio.logic.Diff
import com.sirbigsad.codestudio.logic.DiffKind
import com.sirbigsad.codestudio.logic.DiffRow

@Composable
fun ChangesScreen(s: Studio) {
    var message by remember { mutableStateOf("") }
    var conflicts by remember { mutableStateOf<List<String>?>(null) }
    var confirmAll by remember { mutableStateOf(false) }
    val drafts = s.drafts.toSortedMap()

    Column(Modifier.fillMaxSize()) {
        Bar("Changes", if (drafts.isEmpty()) "Nothing waiting" else "${drafts.size} file(s) not on GitHub yet") {
            if (drafts.isNotEmpty()) TextButton(onClick = { confirmAll = true }) { Text("Discard all") }
        }
        if (drafts.isEmpty()) {
            Text(
                "Edit a file and it shows up here. When you're ready, write a short note and tap Commit: " +
                    "your changes go to GitHub and the cloud build starts.",
                color = Palette.dim, modifier = Modifier.padding(24.dp),
            )
            return@Column
        }
        LazyColumn(Modifier.weight(1f)) {
            items(drafts.entries.toList(), key = { it.key }) { (path, meta) -> ChangeRow(s, path, meta) }
        }
        HorizontalDivider(color = Palette.line)
        Surface(color = Palette.panel) {
            Column(Modifier.padding(12.dp)) {
                OutlinedTextField(
                    message, { message = it }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("What did you change?") }, placeholder = { Text("e.g. Add customer list screen") },
                    maxLines = 3,
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { s.commit(message) { conflicts = it } },
                    enabled = s.settings.complete, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text("Commit & build") }
            }
        }
    }

    conflicts?.let { list ->
        ConfirmDialog(
            "Changed on GitHub too",
            "These files were changed on GitHub after you opened them:\n\n" + list.joinToString("\n") +
                "\n\nCommitting will replace those changes with yours.",
            "Use mine", onDismiss = { conflicts = null },
        ) { s.commit(message, force = true) {} }
    }
    if (confirmAll) ConfirmDialog(
        "Discard all changes?", "Every edit, new file and delete waiting here is thrown away. This can't be undone.",
        "Discard all", onDismiss = { confirmAll = false },
    ) { s.discardAll() }
}

@Composable
private fun ChangeRow(s: Studio, path: String, meta: DraftMeta) {
    val counts by produceState<Pair<Int, Int>?>(null, path, s.drafts) {
        value = runCatching {
            val f = s.load(path)
            Diff.counts(Diff.lines(f.original.orEmpty(), if (meta.deleted) "" else f.current))
        }.getOrNull()
    }
    val (label, color) = when {
        meta.deleted -> "Deleted" to Palette.bad
        meta.baseSha == null -> "New" to Palette.good
        else -> "Edited" to Palette.warn
    }
    Row(
        Modifier.fillMaxWidth().clickable { s.open(Screen.DiffView(path)) }.padding(start = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(path.substringAfterLast('/'), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(path.substringBeforeLast('/', "(top folder)"), style = MaterialTheme.typography.bodySmall,
                color = Palette.dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(label, color = color, style = MaterialTheme.typography.labelMedium)
            counts?.let { (a, r) -> Text("+$a −$r", style = MaterialTheme.typography.labelSmall, color = Palette.dim) }
        }
        if (!meta.deleted) IconButton(onClick = { s.open(Screen.Editor(path)) }) { Icon(Icons.Filled.Edit, "Edit") }
        IconButton(onClick = { s.discard(path) }) {
            Icon(if (meta.deleted) Icons.Filled.Restore else Icons.Filled.Delete, if (meta.deleted) "Restore" else "Discard change")
        }
    }
}

@Composable
fun DiffScreen(s: Studio, path: String) {
    val meta = s.drafts[path]
    val rows by produceState<List<DiffRow>?>(null, path, meta) {
        value = runCatching {
            val f = s.load(path)
            Diff.hunks(Diff.lines(f.original.orEmpty(), if (meta?.deleted == true) "" else f.current))
        }.getOrDefault(emptyList())
    }
    Column(Modifier.fillMaxSize()) {
        Bar(path.substringAfterLast('/'), "Your changes", onBack = { s.back() }) {
            if (meta != null && !meta.deleted) TextButton(onClick = { s.back(); s.open(Screen.Editor(path)) }) { Text("Edit") }
        }
        val list = rows
        when {
            list == null -> Text("Comparing…", Modifier.padding(24.dp), color = Palette.dim)
            list.isEmpty() -> Text("No differences.", Modifier.padding(24.dp), color = Palette.dim)
            else -> Box(Modifier.horizontalScroll(rememberScrollState())) {
                LazyColumn(Modifier.widthIn(min = 400.dp)) {
                    items(list) { r -> DiffLine(r) }
                    item { Spacer(Modifier.height(48.dp)) }
                }
            }
        }
    }
}

@Composable
private fun DiffLine(r: DiffRow) {
    if (r.kind == DiffKind.Gap) {
        Text("⋯ ${r.text}", style = codeStyle.copy(color = Palette.dim),
            modifier = Modifier.fillMaxWidth().background(Palette.panel).padding(horizontal = 12.dp, vertical = 4.dp))
        return
    }
    val bg = when (r.kind) { DiffKind.Added -> Palette.added; DiffKind.Removed -> Palette.removed; else -> Palette.bg }
    val sign = when (r.kind) { DiffKind.Added -> "+"; DiffKind.Removed -> "−"; else -> " " }
    Row(Modifier.fillMaxWidth().background(bg)) {
        Text((r.oldNo?.toString() ?: "").padStart(4), style = codeStyle.copy(color = Palette.dim), modifier = Modifier.width(40.dp))
        Text((r.newNo?.toString() ?: "").padStart(4), style = codeStyle.copy(color = Palette.dim), modifier = Modifier.width(40.dp))
        Text("$sign ${r.text}", style = codeStyle, softWrap = false, modifier = Modifier.padding(end = 16.dp))
    }
}
