package com.sirbigsad.codestudio.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.sirbigsad.codestudio.Screen
import com.sirbigsad.codestudio.Studio
import com.sirbigsad.codestudio.data.Run
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
private fun StatusIcon(status: String, conclusion: String?, size: Int = 24) {
    when {
        size <= 18 && status in setOf("queued", "pending", "waiting") ->
            Icon(Icons.Filled.RadioButtonUnchecked, "Not started", tint = Palette.dim, modifier = Modifier.size(size.dp))
        status != "completed" -> CircularProgressIndicator(Modifier.size(size.dp), strokeWidth = 2.5.dp, color = Palette.warn)
        conclusion == "success" -> Icon(Icons.Filled.CheckCircle, "Passed", tint = Palette.good, modifier = Modifier.size(size.dp))
        conclusion == "failure" -> Icon(Icons.Filled.Error, "Failed", tint = Palette.bad, modifier = Modifier.size(size.dp))
        conclusion == "skipped" -> Icon(Icons.Filled.RadioButtonUnchecked, "Skipped", tint = Palette.dim, modifier = Modifier.size(size.dp))
        else -> Icon(Icons.Filled.Cancel, conclusion ?: "Stopped", tint = Palette.dim, modifier = Modifier.size(size.dp))
    }
}

private fun statusText(r: Run) = when {
    r.status == "queued" -> "Waiting for a machine…"
    r.running -> "Building…"
    r.conclusion == "success" -> "Passed"
    r.conclusion == "failure" -> "Failed"
    else -> r.conclusion?.replaceFirstChar { it.uppercase() } ?: r.status
}

@Composable
fun BuildsScreen(s: Studio) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(s.settings) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var first = true
            while (true) {
                s.refreshRuns(quiet = !first)
                first = false
                delay(if (s.runs.any { it.running }) 5_000 else 20_000)
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        Bar("Builds", "Every commit builds an APK in the cloud") {
            IconButton(onClick = { s.startBuild() }) { Icon(Icons.Filled.PlayArrow, "Start a build") }
        }
        if (s.runs.isEmpty()) {
            Text(
                "No builds yet. Commit a change (or tap ▶) and the cloud build appears here within a few seconds.",
                color = Palette.dim, modifier = Modifier.padding(24.dp),
            )
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(s.runs, key = { it.id }) { r ->
                Row(
                    Modifier.fillMaxWidth().clickable { s.open(Screen.RunView(r.id)) }.padding(16.dp, 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusIcon(r.status, r.conclusion)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.title ?: r.name ?: "Build", maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                        Text(
                            "#${r.number} · ${statusText(r)} · ${timeAgo(r.createdAt)}",
                            style = MaterialTheme.typography.bodySmall, color = Palette.dim,
                        )
                    }
                }
                HorizontalDivider(color = Palette.line)
            }
        }
    }
}

@Composable
fun RunScreen(s: Studio, id: Long) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(id) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var first = true
            while (true) {
                s.loadDetail(id, quiet = !first)
                first = false
                if (s.detail?.run?.running == false) break
                delay(5_000)
            }
        }
    }
    val d = s.detail?.takeIf { it.run.id == id }
    var showLog by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize()) {
        Bar(d?.run?.let { "Build #${it.number}" } ?: "Build", d?.run?.let { statusText(it) }, onBack = { s.back() }) {
            IconButton(onClick = { scope.launch { s.clearDetail(); s.loadDetail(id) } }) { Icon(Icons.Filled.Refresh, "Reload") }
        }
        if (d == null) { LinearProgressIndicator(Modifier.fillMaxWidth()); return@Column }
        val r = d.run
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
            item {
                Spacer(Modifier.height(12.dp))
                Text(r.title ?: "", style = MaterialTheme.typography.titleMedium)
                Text(
                    "${r.name ?: ""} · ${r.event} · ${timeAgo(r.createdAt)}" +
                        if (!r.running) " · took ${duration(r.createdAt, r.updatedAt)}" else "",
                    color = Palette.dim, style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(12.dp))
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    if (r.running) OutlinedButton(onClick = { s.cancel(r.id) }) { Text("Cancel") }
                    else OutlinedButton(onClick = { s.rerun(r.id) }) { Text("Run again") }
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = { s.openUrl(r.htmlUrl) }) { Text("Open on GitHub") }
                }
            }

            if (!r.running && r.conclusion == "success") item {
                Spacer(Modifier.height(12.dp))
                Card(colors = CardDefaults.cardColors(containerColor = Palette.raised)) {
                    Column(Modifier.padding(16.dp).fillMaxWidth()) {
                        val apk = d.apk
                        when {
                            apk != null -> {
                                Text("Your app is ready", style = MaterialTheme.typography.titleMedium)
                                Text("${apk.name} · ${"%.1f".format(apk.size / 1_048_576.0)} MB", color = Palette.dim)
                                Spacer(Modifier.height(12.dp))
                                val p = s.download
                                if (p != null) {
                                    LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                                    Text("Downloading ${(p * 100).toInt()}%", color = Palette.dim)
                                } else Button(onClick = { s.install(apk) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                    Text("Install on this phone")
                                }
                            }
                            d.releaseChecked -> Text(
                                "The build passed but there's no APK release named build-${r.number}. " +
                                    "Make sure your workflow publishes one (the New project template does).",
                                color = Palette.dim,
                            )
                            else -> Text("Looking for the APK…", color = Palette.dim)
                        }
                    }
                }
            }

            if (d.errors.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(16.dp))
                    Text("What went wrong", style = MaterialTheme.typography.titleMedium, color = Palette.bad)
                    Text("Tap an error with a file name to jump to that line.", color = Palette.dim, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                }
                items(d.errors) { e ->
                    val canOpen = e.path != null && e.path in s.files
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Palette.raised),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                            .then(if (canOpen) Modifier.clickable { s.open(Screen.Editor(e.path!!, e.line, e.message)) } else Modifier),
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            if (e.path != null) Text(
                                e.path.substringAfterLast('/') + (e.line?.let { ":$it" } ?: ""),
                                color = if (canOpen) Palette.accent else Palette.dim, fontWeight = FontWeight.Medium,
                            )
                            Text(e.message, style = codeStyle)
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(16.dp))
                Text("Steps", style = MaterialTheme.typography.titleMedium)
            }
            for (job in d.jobs) {
                items(job.steps, key = { "${job.id}-${it.number}" }) { st ->
                    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        StatusIcon(st.status, st.conclusion, size = 18)
                        Spacer(Modifier.width(10.dp))
                        Text(st.name, color = if (st.conclusion == "skipped") Palette.dim else Palette.text)
                    }
                }
            }

            d.logTail?.let { tail ->
                item {
                    Spacer(Modifier.height(12.dp))
                    TextButton(onClick = { showLog = !showLog }) { Text(if (showLog) "Hide build log" else "Show end of build log") }
                    if (showLog) {
                        Text(
                            tail, style = codeStyle.copy(color = Palette.dim), softWrap = false,
                            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 24.dp),
                        )
                    }
                }
            }
            item { Spacer(Modifier.height(48.dp)) }
        }
    }
}
