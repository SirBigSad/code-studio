package com.sirbigsad.codestudio.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sirbigsad.codestudio.Screen
import com.sirbigsad.codestudio.Studio
import com.sirbigsad.codestudio.Tab
import kotlinx.coroutines.launch

private data class Entry(val name: String, val path: String, val folder: Boolean, val changed: Int)

@Composable
fun FilesScreen(s: Studio) {
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var newFile by remember { mutableStateOf(false) }
    var newProject by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Bar(
            title = s.settings.name.ifEmpty { "Code Studio" },
            subtitle = if (s.settings.complete) "${s.settings.branch}${s.head?.let { " · " + it.take(7) } ?: ""}" else null,
        ) {
            IconButton(onClick = { searching = !searching; query = "" }) { Icon(Icons.Filled.Search, "Search files") }
            IconButton(onClick = { s.refresh() }) { Icon(Icons.Filled.Refresh, "Refresh") }
        }
        if (s.loading) LinearProgressIndicator(Modifier.fillMaxWidth())

        when {
            !s.settings.complete -> Empty(
                "Connect a GitHub repo",
                "Open Settings, paste your repo name and a GitHub token. Then your files appear here.",
                "Open Settings",
            ) { s.tab = Tab.Settings }
            s.repoEmpty && s.drafts.isEmpty() -> Empty(
                "This repo is empty",
                "Start with a tiny Android app (one screen that says hello) plus a cloud build. Then write your app from there.",
                "Create starter project",
            ) { newProject = true }
            else -> Box(Modifier.weight(1f)) {
                Column {
                    if (searching) {
                        OutlinedTextField(
                            value = query, onValueChange = { query = it },
                            placeholder = { Text("Find a file by name") }, singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(12.dp, 8.dp),
                            trailingIcon = { IconButton(onClick = { query = ""; searching = false }) { Icon(Icons.Filled.Close, "Close") } },
                        )
                    } else Breadcrumbs(s)
                    FileList(s, query.trim())
                }
                FloatingActionButton(
                    onClick = { newFile = true },
                    modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                ) { Icon(Icons.Filled.Add, "New file") }
            }
        }
    }

    if (newFile) InputDialog(
        title = "New file",
        label = "Path, e.g. ${s.folder.ifEmpty { "app/src/main/java" }}/Name.kt",
        initial = if (s.folder.isEmpty()) "" else s.folder + "/",
        confirm = "Create",
        help = "Use slashes to put it in folders. New folders are made automatically.",
        onDismiss = { newFile = false },
    ) { path ->
        s.newFile(path)?.let { return@InputDialog it }
        s.open(Screen.Editor(path.trim().trim('/')))
        null
    }
    if (newProject) NewProjectDialog(s) { newProject = false }
}

@Composable
private fun Breadcrumbs(s: Studio) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = { s.folder = "" }) { Text(s.settings.name) }
        var acc = ""
        for (part in s.folder.split('/').filter { it.isNotEmpty() }) {
            acc = if (acc.isEmpty()) part else "$acc/$part"
            val target = acc
            Text("/", color = Palette.dim)
            TextButton(onClick = { s.folder = target }) { Text(part) }
        }
    }
    HorizontalDivider(color = Palette.line)
}

@Composable
private fun FileList(s: Studio, query: String) {
    val paths = s.allPaths()
    val entries: List<Entry> = if (query.isNotEmpty()) {
        paths.filter { it.contains(query, ignoreCase = true) }.take(300)
            .map { Entry(it, it, false, if (it in s.drafts) 1 else 0) }
    } else {
        val prefix = if (s.folder.isEmpty()) "" else s.folder + "/"
        val folders = LinkedHashMap<String, Int>()
        val files = ArrayList<Entry>()
        for (p in paths) {
            if (!p.startsWith(prefix)) continue
            val rest = p.removePrefix(prefix)
            val slash = rest.indexOf('/')
            if (slash >= 0) {
                val name = rest.substring(0, slash)
                folders[name] = (folders[name] ?: 0) + if (p in s.drafts) 1 else 0
            } else files += Entry(rest, p, false, if (p in s.drafts) 1 else 0)
        }
        folders.map { (n, c) -> Entry(n, prefix + n, true, c) }.sortedBy { it.name.lowercase() } +
            files.sortedBy { it.name.lowercase() }
    }
    if (entries.isEmpty()) {
        Text(if (query.isEmpty()) "Nothing here yet. Tap + to make a file." else "No file names match.",
            color = Palette.dim, modifier = Modifier.padding(24.dp))
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(entries, key = { it.path + it.folder }) { e -> EntryRow(s, e) }
        item { Spacer(Modifier.height(96.dp)) }
    }
}

@Composable
private fun EntryRow(s: Studio, e: Entry) {
    val draft = s.drafts[e.path]
    val deleted = draft?.deleted == true
    var menu by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp)
            .clickable {
                if (e.folder) s.folder = e.path
                else if (!deleted) s.open(Screen.Editor(e.path))
            }
            .padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (e.folder) Icons.Filled.Folder else Icons.Outlined.Description, null,
            tint = if (e.folder) Palette.accent else Palette.dim, modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(14.dp))
        Text(
            e.name, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            textDecoration = if (deleted) TextDecoration.LineThrough else null,
            color = if (deleted) Palette.dim else Palette.text,
        )
        if (e.changed > 0) {
            Box(Modifier.size(8.dp).background(if (draft?.baseSha == null && !e.folder) Palette.good else Palette.warn, CircleShape))
            if (e.folder) Text(" ${e.changed}", color = Palette.warn, style = MaterialTheme.typography.labelSmall)
        }
        if (!e.folder) {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "File options", tint = Palette.dim) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    if (deleted) {
                        DropdownMenuItem(text = { Text("Restore") }, onClick = { menu = false; s.discard(e.path) })
                    } else {
                        DropdownMenuItem(text = { Text("Rename / move") }, onClick = { menu = false; rename = true })
                        DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; confirmDelete = true })
                        if (draft != null) DropdownMenuItem(text = { Text("See changes") }, onClick = { menu = false; s.open(Screen.DiffView(e.path)) })
                    }
                }
            }
        } else Spacer(Modifier.width(48.dp))
    }

    if (rename) InputDialog(
        title = "Rename or move", label = "New path", initial = e.path, confirm = "Rename",
        onDismiss = { rename = false },
    ) { to ->
        if (to.trim().trim('/') == e.path) return@InputDialog null
        scope.launch { s.rename(e.path, to)?.let { s.message = it } }
        null
    }
    if (confirmDelete) ConfirmDialog(
        "Delete ${e.name}?",
        "It will be removed from GitHub when you commit. Until then you can restore it.",
        "Delete", onDismiss = { confirmDelete = false },
    ) { s.delete(e.path) }
}

@Composable
private fun Empty(title: String, text: String, button: String, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(12.dp))
        Text(text, color = Palette.dim)
        Spacer(Modifier.height(24.dp))
        Button(onClick = onClick) { Text(button) }
    }
}

@Composable
fun NewProjectDialog(s: Studio, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("My App") }
    var pkg by remember { mutableStateOf("com.${s.settings.owner.lowercase().filter { it.isLetterOrDigit() }.ifEmpty { "me" }}.myapp") }
    var error by remember { mutableStateOf<String?>(null) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New project") },
        text = {
            Column {
                Text(
                    "Adds a minimal Android app (Kotlin + Jetpack Compose) and a cloud build to ${s.settings.repo}. " +
                        "Files with the same names are replaced.",
                    color = Palette.dim,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(name, { name = it; error = null }, label = { Text("App name") }, singleLine = true)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    pkg, { pkg = it.lowercase().trim(); error = null }, label = { Text("Package (unique id)") },
                    singleLine = true, isError = error != null, supportingText = { Text(error ?: "Like com.yourname.appname") },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                error = when {
                    name.isBlank() -> "Give the app a name."
                    !com.sirbigsad.codestudio.data.Starter.packageRule.matches(pkg) -> "Lowercase words separated by dots, at least two."
                    else -> null
                }
                if (error == null) { s.createProject(name, pkg); onDismiss() }
            }) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
