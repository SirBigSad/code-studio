package com.sirbigsad.codestudio.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.Base64
import java.util.concurrent.TimeUnit

// ---------- What GitHub sends back (only the fields we use) ----------

@Serializable data class Perms(val push: Boolean = false, val admin: Boolean = false)

@Serializable data class RepoInfo(
    @SerialName("full_name") val fullName: String,
    @SerialName("default_branch") val defaultBranch: String = "main",
    @SerialName("private") val isPrivate: Boolean = false,
    val permissions: Perms? = null,
)

@Serializable data class Sha(val sha: String)
@Serializable data class RefInfo(@SerialName("object") val obj: Sha)
@Serializable data class CommitInfo(val sha: String, val tree: Sha)

@Serializable data class TreeEntry(
    val path: String,
    val mode: String = "100644",
    val type: String,          // "blob" (file) or "tree" (folder)
    val sha: String,
    val size: Long? = null,
)
@Serializable data class TreeInfo(val sha: String, val tree: List<TreeEntry>, val truncated: Boolean = false)

@Serializable data class Run(
    val id: Long,
    @SerialName("run_number") val number: Int,
    val name: String? = null,
    @SerialName("display_title") val title: String? = null,
    val status: String,                 // queued, in_progress, completed ...
    val conclusion: String? = null,     // success, failure, cancelled ...
    @SerialName("head_sha") val headSha: String = "",
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    val event: String = "",
) {
    val running get() = status != "completed"
}
@Serializable data class Runs(@SerialName("workflow_runs") val runs: List<Run> = emptyList())

@Serializable data class Step(val name: String, val status: String, val conclusion: String? = null, val number: Int = 0)
@Serializable data class Job(
    val id: Long, val name: String, val status: String,
    val conclusion: String? = null, val steps: List<Step> = emptyList(),
)
@Serializable data class Jobs(val jobs: List<Job> = emptyList())

@Serializable data class Workflow(val id: Long, val name: String, val path: String, val state: String = "active")
@Serializable data class Workflows(val workflows: List<Workflow> = emptyList())

@Serializable data class Asset(val id: Long, val name: String, val size: Long = 0)
@Serializable data class Release(
    val id: Long,
    @SerialName("tag_name") val tag: String,
    val name: String? = null,
    @SerialName("html_url") val htmlUrl: String = "",
    val assets: List<Asset> = emptyList(),
)

/** One file to change in a commit. Exactly one of [text], [base64] or [delete] is used. */
data class Change(val path: String, val text: String? = null, val base64: String? = null, val delete: Boolean = false)

class GitHubException(val code: Int, message: String) : Exception(message)

/** Talks to the GitHub REST API with the user's token. Every call runs on the IO thread. */
class GitHub(private val token: String, val owner: String, val repo: String) {

    private val base = "https://api.github.com/repos/$owner/$repo"
    private val jsonType = "application/json".toMediaType()

    // OkHttp drops the Authorization header when GitHub redirects to its file servers,
    // which is exactly what downloads (logs, APKs) need.
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    private fun request(url: String, accept: String = "application/vnd.github+json") =
        Request.Builder()
            .url(if (url.startsWith("https://")) url else base + url)
            .header("Authorization", "Bearer $token")
            .header("Accept", accept)
            .header("X-GitHub-Api-Version", "2022-11-28")

    private suspend fun send(r: Request): String = withContext(Dispatchers.IO) {
        http.newCall(r).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw GitHubException(resp.code, explain(resp.code, body))
            body
        }
    }

    private suspend fun get(url: String) = send(request(url).get().build())
    private suspend fun post(url: String, body: JsonElement) =
        send(request(url).post(body.toString().toRequestBody(jsonType)).build())
    private suspend fun patch(url: String, body: JsonElement) =
        send(request(url).patch(body.toString().toRequestBody(jsonType)).build())
    private suspend fun put(url: String, body: JsonElement) =
        send(request(url).put(body.toString().toRequestBody(jsonType)).build())

    // ---------- Repo and files ----------

    suspend fun repoInfo(): RepoInfo = JSON.decodeFromString(get("https://api.github.com/repos/$owner/$repo"))

    /** The newest commit on [branch], or null when the repo has no commits yet. */
    suspend fun headCommit(branch: String): String? = try {
        JSON.decodeFromString<RefInfo>(get("/git/ref/heads/$branch")).obj.sha
    } catch (e: GitHubException) {
        if (e.code == 404 || e.code == 409) null else throw e
    }

    /** Every file and folder in the repo at [commitSha]. */
    suspend fun tree(commitSha: String): TreeInfo {
        val commit = JSON.decodeFromString<CommitInfo>(get("/git/commits/$commitSha"))
        return JSON.decodeFromString(get("/git/trees/${commit.tree.sha}?recursive=1"))
    }

    /** A file's exact bytes. Blobs never change for a given sha, so callers can cache them. */
    suspend fun blob(sha: String): ByteArray = withContext(Dispatchers.IO) {
        http.newCall(request("/git/blobs/$sha", "application/vnd.github.raw+json").get().build()).execute().use { r ->
            if (!r.isSuccessful) throw GitHubException(r.code, explain(r.code, r.body?.string().orEmpty()))
            r.body?.bytes() ?: ByteArray(0)
        }
    }

    /** An empty repo can't take tree commits, so make the first commit with a README. Returns (branch, sha). */
    suspend fun createFirstCommit(): Pair<String, String> {
        val readme = Base64.getEncoder().encodeToString("# $repo\n".toByteArray())
        put("/contents/README.md", buildJsonObject {
            put("message", "First commit")
            put("content", readme)
        })
        val info = repoInfo()
        val sha = headCommit(info.defaultBranch) ?: throw GitHubException(0, "GitHub didn't create the first commit.")
        return info.defaultBranch to sha
    }

    /**
     * Saves several file changes as ONE commit on [branch], on top of [parent].
     * Returns the new commit's sha. Fails with 422 if someone else pushed in between.
     */
    suspend fun commit(branch: String, parent: String, changes: List<Change>, message: String): String {
        val parentInfo = JSON.decodeFromString<CommitInfo>(get("/git/commits/$parent"))
        val entries = changes.map { c ->
            buildJsonObject {
                put("path", c.path)
                put("mode", if (c.path.endsWith(".sh") || c.path == "gradlew") "100755" else "100644")
                put("type", "blob")
                when {
                    c.delete -> put("sha", JsonNull)
                    c.base64 != null -> {
                        val blob = post("/git/blobs", buildJsonObject {
                            put("content", c.base64)
                            put("encoding", "base64")
                        })
                        put("sha", JSON.parseToJsonElement(blob).jsonObject["sha"]!!.jsonPrimitive.content)
                    }
                    else -> put("content", c.text ?: "")
                }
            }
        }
        val tree = post("/git/trees", buildJsonObject {
            put("base_tree", parentInfo.tree.sha)
            putJsonArray("tree") { entries.forEach { add(it) } }
        })
        val treeSha = JSON.parseToJsonElement(tree).jsonObject["sha"]!!.jsonPrimitive.content
        val commit = post("/git/commits", buildJsonObject {
            put("message", message)
            put("tree", treeSha)
            putJsonArray("parents") { add(JsonPrimitive(parent)) }
        })
        val sha = JSON.parseToJsonElement(commit).jsonObject["sha"]!!.jsonPrimitive.content
        patch("/git/refs/heads/$branch", buildJsonObject {
            put("sha", sha)
            put("force", false)
        })
        return sha
    }

    // ---------- Builds ----------

    suspend fun runs(): List<Run> = JSON.decodeFromString<Runs>(get("/actions/runs?per_page=25")).runs
    suspend fun run(id: Long): Run = JSON.decodeFromString(get("/actions/runs/$id"))
    suspend fun jobs(runId: Long): List<Job> = JSON.decodeFromString<Jobs>(get("/actions/runs/$runId/jobs")).jobs
    suspend fun jobLog(jobId: Long): String = get("/actions/jobs/$jobId/logs")
    suspend fun rerun(runId: Long) { post("/actions/runs/$runId/rerun", JsonObject(emptyMap())) }
    suspend fun cancel(runId: Long) { post("/actions/runs/$runId/cancel", JsonObject(emptyMap())) }
    suspend fun workflows(): List<Workflow> = JSON.decodeFromString<Workflows>(get("/actions/workflows")).workflows
    suspend fun dispatch(workflowId: Long, branch: String) {
        post("/actions/workflows/$workflowId/dispatches", buildJsonObject { put("ref", branch) })
    }

    // ---------- Releases (where the built APKs live) ----------

    suspend fun releaseByTag(tag: String): Release? = try {
        JSON.decodeFromString(get("/releases/tags/$tag"))
    } catch (e: GitHubException) {
        if (e.code == 404) null else throw e
    }

    suspend fun releases(): List<Release> = JSON.decodeFromString(get("/releases?per_page=10"))

    /** Downloads a release file into [dest], reporting (bytesSoFar, totalBytes). */
    suspend fun download(asset: Asset, dest: File, progress: (Long, Long) -> Unit) = withContext(Dispatchers.IO) {
        val r = request("/releases/assets/${asset.id}", "application/octet-stream").get().build()
        http.newCall(r).execute().use { resp ->
            if (!resp.isSuccessful) throw GitHubException(resp.code, explain(resp.code, resp.body?.string().orEmpty()))
            val body = resp.body ?: throw GitHubException(0, "Empty download")
            val total = body.contentLength().takeIf { it > 0 } ?: asset.size
            dest.parentFile?.mkdirs()
            body.byteStream().use { input ->
                dest.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        progress(done, total)
                    }
                }
            }
        }
    }

    companion object {
        val JSON = Json { ignoreUnknownKeys = true; explicitNulls = false }

        /** Turns GitHub's error replies into sentences a person can act on. */
        fun explain(code: Int, body: String): String {
            val detail = runCatching { JSON.parseToJsonElement(body).jsonObject["message"]?.jsonPrimitive?.content }.getOrNull()
            return when (code) {
                401 -> "GitHub rejected the token. Check it in Settings (it may have expired)."
                403 -> "The token isn't allowed to do that. It needs Contents, Actions and Workflows set to Read and write." +
                    (detail?.let { " ($it)" } ?: "")
                404 -> "Not found. Check the repo name, and that the token was given access to this repo."
                409 -> "Conflict: ${detail ?: "the repo changed while you were working"}"
                422 -> "GitHub refused it: ${detail ?: "invalid request"}"
                else -> "GitHub error $code${detail?.let { ": $it" } ?: ""}"
            }
        }
    }
}

