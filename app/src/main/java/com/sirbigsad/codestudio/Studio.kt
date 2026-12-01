package com.sirbigsad.codestudio

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sirbigsad.codestudio.data.Asset
import com.sirbigsad.codestudio.data.Change
import com.sirbigsad.codestudio.data.DraftMeta
import com.sirbigsad.codestudio.data.GitHub
import com.sirbigsad.codestudio.data.GitHubException
import com.sirbigsad.codestudio.data.Installer
import com.sirbigsad.codestudio.data.Job
import com.sirbigsad.codestudio.data.Run
import com.sirbigsad.codestudio.data.Settings
import com.sirbigsad.codestudio.data.Starter
import com.sirbigsad.codestudio.data.Store
import com.sirbigsad.codestudio.data.TreeEntry
import com.sirbigsad.codestudio.logic.BuildError
import com.sirbigsad.codestudio.logic.LogParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

enum class Tab { Files, Changes, Builds, Settings }

/** Screens that open on top of the tabs. */
sealed interface Screen {
    data class Editor(val path: String, val line: Int? = null, val note: String? = null) : Screen
    data class DiffView(val path: String) : Screen
    data class RunView(val id: Long) : Screen
}

/** A file's text as GitHub has it ([original], null for new files) and as you've edited it ([current]). */
data class LoadedFile(val original: String?, val current: String, val binary: Boolean = false, val tooBig: Boolean = false)

data class RunDetail(
    val run: Run,
    val jobs: List<Job>,
    val errors: List<BuildError> = emptyList(),
    val logTail: String? = null,
    val apk: Asset? = null,
    val releaseChecked: Boolean = false,
)

class Studio(app: Application) : AndroidViewModel(app) {
    private val store = Store(app)

    var settings by mutableStateOf(store.settings()); private set
    private var client: GitHub? = null
    private fun gh(): GitHub = client ?: GitHub(settings.token, settings.owner, settings.name).also { client = it }

    // Navigation
    var tab by mutableStateOf(if (settings.complete) Tab.Files else Tab.Settings)
    val stack = mutableStateListOf<Screen>()
    var folder by mutableStateOf("")

    // Repo state
    var head by mutableStateOf<String?>(null); private set
    var files by mutableStateOf<Map<String, TreeEntry>>(emptyMap()); private set
    var repoEmpty by mutableStateOf(false); private set
    var loading by mutableStateOf(false); private set
    var drafts by mutableStateOf<Map<String, DraftMeta>>(emptyMap()); private set

    // Builds
    var runs by mutableStateOf<List<Run>>(emptyList()); private set
    var detail by mutableStateOf<RunDetail?>(null); private set
    var download by mutableStateOf<Float?>(null); private set

    // Feedback
    var message by mutableStateOf<String?>(null)
    var busy by mutableStateOf<String?>(null); private set

    init {
        reloadLocal()
        if (settings.complete) refresh()
    }

    private fun reloadLocal() {
        drafts = store.drafts(settings)
        files = store.cachedTree(settings)?.tree.orEmpty().filter { it.type == "blob" }.associateBy { it.path }
    }

    private fun explain(e: Throwable): String = when (e) {
        is GitHubException -> e.message ?: "GitHub error"
        is IOException -> "Couldn't reach GitHub. Check your internet connection."
        else -> e.message ?: e.javaClass.simpleName
    }

    fun open(screen: Screen) { stack.add(screen) }
    fun back(): Boolean {
        if (stack.isNotEmpty()) { stack.removeAt(stack.lastIndex); return true }
        if (tab == Tab.Files && folder.isNotEmpty()) { folder = folder.substringBeforeLast('/', ""); return true }
        return false
    }

    // ---------- Settings ----------

    fun saveSettings(s: Settings) {
        store.save(s)
        settings = store.settings()
        client = null
        head = null
        folder = ""
        runs = emptyList()
        reloadLocal()
        if (settings.complete) { refresh(); tab = Tab.Files }
    }

    /** Checks a token/repo without saving. Returns a sentence describing what works. */
    suspend fun test(s: Settings): String = try {
        val info = GitHub(s.token.trim(), s.owner, s.name).repoInfo()
        val push = info.permissions?.push == true
        "Connected to ${info.fullName} (default branch: ${info.defaultBranch}). " +
            if (push) "The token can save changes." else "Warning: this token can only read. Give it Contents: Read and write."
    } catch (e: Throwable) {
        explain(e)
    }

    // ---------- Files ----------

    fun refresh() {
        if (!settings.complete) return
        viewModelScope.launch {
            loading = true
            try {
                val h = gh().headCommit(settings.branch)
                if (h == null) {
                    repoEmpty = true
                    head = null
                    files = emptyMap()
                } else {
                    val t = gh().tree(h)
                    repoEmpty = false
                    head = h
                    files = t.tree.filter { it.type == "blob" }.associateBy { it.path }
                    withContext(Dispatchers.IO) { store.cacheTree(settings, t) }
                    if (t.truncated) message = "This repo is very large; some files may be missing from the list."
                }
            } catch (e: Throwable) {
                message = explain(e)
            } finally {
                loading = false
            }
        }
    }

    /** Every path to show: files on GitHub plus new files you've created (deleted ones stay, struck out). */
    fun allPaths(): List<String> =
        (files.keys + drafts.filter { it.value.baseSha == null && !it.value.deleted }.keys).sorted()

    suspend fun load(path: String): LoadedFile = withContext(Dispatchers.IO) {
        val entry = files[path]
        val draft = drafts[path]
        var original: String? = null
        if (entry != null) {
            if ((entry.size ?: 0) > 1_500_000) return@withContext LoadedFile(null, "", tooBig = true)
            val bytes = store.cachedBlob(entry.sha) ?: gh().blob(entry.sha).also { store.cacheBlob(entry.sha, it) }
            val head = bytes.copyOf(minOf(bytes.size, 8000))
            if (head.any { it == 0.toByte() }) return@withContext LoadedFile(null, "", binary = true)
            original = String(bytes)
        }
        val current = if (draft != null && !draft.deleted) store.draftText(settings, path) ?: original.orEmpty() else original.orEmpty()
        LoadedFile(original, current)
    }

    /** Keeps your edit on the phone until you commit. Editing a file back to how it was removes the draft. */
    fun saveDraft(path: String, text: String, original: String?) {
        val entry = files[path]
        val existing = drafts[path]
        if (entry != null && text == original) {
            if (existing != null) { store.discard(settings, path); drafts = store.drafts(settings) }
            return
        }
        if (existing != null && !existing.deleted && store.draftText(settings, path) == text) return
        store.saveDraft(settings, path, existing?.baseSha ?: entry?.sha, text)
        drafts = store.drafts(settings)
    }

    fun newFile(path: String, text: String = ""): String? {
        val p = path.trim().trim('/')
        when {
            p.isEmpty() -> return "Type a file name."
            p.split('/').any { it.isEmpty() || it == "." || it == ".." } -> return "That path isn't valid."
            p in files || drafts[p]?.deleted == false -> return "A file with that name already exists."
        }
        store.saveDraft(settings, p, files[p]?.sha, text)
        drafts = store.drafts(settings)
        return null
    }

    fun delete(path: String) {
        store.markDeleted(settings, path, files[path]?.sha)
        drafts = store.drafts(settings)
    }

    fun discard(path: String) {
        store.discard(settings, path)
        drafts = store.drafts(settings)
    }

    fun discardAll() {
        store.discardAll(settings)
        drafts = emptyMap()
        refresh()
    }

    suspend fun rename(from: String, to: String): String? {
        val text = try { load(from).current } catch (e: Throwable) { return explain(e) }
        newFile(to, text)?.let { return it }
        delete(from)
        return null
    }

    // ---------- Commit ----------

    /**
     * Sends every draft to GitHub as one commit. If files changed on GitHub since you
     * opened them, returns their paths instead (call again with force = true to overwrite).
     */
    fun commit(text: String, force: Boolean = false, onConflict: (List<String>) -> Unit) {
        if (drafts.isEmpty()) return
        viewModelScope.launch {
            busy = "Saving to GitHub…"
            try {
                var branch = settings.branch
                var parent = gh().headCommit(branch)
                if (parent == null) {
                    val (b, sha) = gh().createFirstCommit()
                    if (b != branch) { saveSettings(settings.copy(branch = b)); branch = b }
                    parent = sha
                }
                val latest = gh().tree(parent).tree.filter { it.type == "blob" }.associate { it.path to it.sha }
                val conflicts = drafts.filter { (p, d) -> latest[p] != d.baseSha && !(d.baseSha == null && latest[p] == null) }.keys.toList()
                if (conflicts.isNotEmpty() && !force) { onConflict(conflicts); return@launch }

                val changes = drafts.mapNotNull { (p, d) ->
                    if (d.deleted) { if (p in latest) Change(p, delete = true) else null }
                    else Change(p, text = store.draftText(settings, p) ?: return@mapNotNull null)
                }
                if (changes.isEmpty()) { discardAll(); return@launch }
                gh().commit(branch, parent, changes, text.ifBlank { "Update ${changes.size} file(s)" })
                store.discardAll(settings)
                drafts = emptyMap()
                refresh()
                tab = Tab.Builds
                message = "Saved. The cloud build is starting."
                refreshRuns()
            } catch (e: Throwable) {
                message = if (e is GitHubException && e.code == 422 && e.message.orEmpty().contains("fast forward"))
                    "Something else was pushed at the same moment. Tap Commit again." else explain(e)
            } finally {
                busy = null
            }
        }
    }

    /** Writes the starter template (a tiny app + cloud build) into the repo as one commit. */
    fun createProject(appName: String, pkg: String) {
        viewModelScope.launch {
            busy = "Creating project…"
            try {
                var branch = settings.branch
                var parent = gh().headCommit(branch)
                if (parent == null) {
                    val (b, sha) = gh().createFirstCommit()
                    if (b != branch) { saveSettings(settings.copy(branch = b)); branch = b }
                    parent = sha
                }
                val changes = withContext(Dispatchers.IO) { Starter.changes(getApplication(), appName.trim(), pkg.trim()) }
                gh().commit(branch, parent, changes, "New project: ${appName.trim()}")
                refresh()
                tab = Tab.Builds
                message = "Project created. Its first cloud build is starting."
                refreshRuns()
            } catch (e: Throwable) {
                message = explain(e)
            } finally {
                busy = null
            }
        }
    }

    // ---------- Builds ----------

    suspend fun refreshRuns(quiet: Boolean = false) {
        if (!settings.complete) return
        try {
            runs = gh().runs()
        } catch (e: Throwable) {
            if (!quiet) message = explain(e)
        }
    }

    suspend fun loadDetail(id: Long, quiet: Boolean = false) {
        try {
            val run = gh().run(id)
            val jobs = gh().jobs(id)
            val old = detail?.takeIf { it.run.id == id }
            var d = RunDetail(run, jobs, old?.errors.orEmpty(), old?.logTail, old?.apk, old?.releaseChecked == true)
            if (!run.running && run.conclusion == "failure" && old?.logTail == null) {
                val job = jobs.firstOrNull { it.conclusion == "failure" } ?: jobs.firstOrNull()
                if (job != null) {
                    val log = gh().jobLog(job.id)
                    val tail = log.lineSequence().toList().takeLast(150)
                        .joinToString("\n") { it.replace(Regex("""^\d{4}-\d\d-\d\dT[\d:.]+Z ?"""), "") }
                    d = d.copy(errors = LogParser.parse(log), logTail = tail)
                }
            }
            if (!run.running && run.conclusion == "success" && !d.releaseChecked) {
                val rel = gh().releaseByTag("build-${run.number}")
                d = d.copy(apk = rel?.assets?.firstOrNull { it.name.endsWith(".apk") }, releaseChecked = true)
            }
            detail = d
        } catch (e: Throwable) {
            if (!quiet) message = explain(e)
        }
    }

    fun clearDetail() { detail = null }

    fun rerun(id: Long) = viewModelScope.launch {
        try { gh().rerun(id); message = "Build restarted."; detail = null; loadDetail(id) } catch (e: Throwable) { message = explain(e) }
    }

    fun cancel(id: Long) = viewModelScope.launch {
        try { gh().cancel(id); message = "Cancelling…" } catch (e: Throwable) { message = explain(e) }
    }

    /** Starts the repo's build workflow by hand (it needs `workflow_dispatch:` in its `on:` section). */
    fun startBuild() = viewModelScope.launch {
        try {
            val flows = gh().workflows().filter { it.state == "active" }
            val flow = flows.firstOrNull { it.path.endsWith("/build.yml") } ?: flows.firstOrNull()
            if (flow == null) { message = "This repo has no workflow yet. Create .github/workflows/build.yml (New project adds one)."; return@launch }
            gh().dispatch(flow.id, settings.branch)
            message = "Build requested."
            kotlinx.coroutines.delay(2500)
            refreshRuns()
        } catch (e: Throwable) {
            message = explain(e)
        }
    }

    /** Downloads a build's APK and opens Android's installer. */
    fun install(asset: Asset) {
        val ctx = getApplication<Application>()
        if (!Installer.allowed(ctx)) {
            message = "Allow Code Studio to install apps (one switch), then tap Install again."
            Installer.openPermissionScreen(ctx)
            return
        }
        viewModelScope.launch {
            download = 0f
            try {
                val file = Installer.apkFile(ctx, asset.name)
                gh().download(asset, file) { done, total -> if (total > 0) download = done.toFloat() / total }
                Installer.install(ctx, file)
            } catch (e: Throwable) {
                message = explain(e)
            } finally {
                download = null
            }
        }
    }

    fun openUrl(url: String) = Installer.openUrl(getApplication(), url)
}
