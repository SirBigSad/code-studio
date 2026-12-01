package com.sirbigsad.codestudio.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Which repo to edit. [repo] is "owner/name". */
data class Settings(val repo: String = "", val branch: String = "main", val token: String = "") {
    val owner get() = repo.substringBefore('/', "").trim()
    val name get() = repo.substringAfter('/', "").trim()
    val complete get() = owner.isNotEmpty() && name.isNotEmpty() && token.isNotBlank() && branch.isNotBlank()
}

/** A file you've changed but not committed yet. [baseSha] is the version you started from (null = new file). */
@Serializable data class DraftMeta(val baseSha: String? = null, val deleted: Boolean = false)

/**
 * Everything kept on the phone: settings, the token (encrypted with a key that never
 * leaves the Android Keystore), your unsaved drafts, and a cache of downloaded files.
 */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val root = context.filesDir

    // ---------- Settings ----------

    fun settings() = Settings(
        repo = prefs.getString("repo", "") ?: "",
        branch = prefs.getString("branch", "main") ?: "main",
        token = prefs.getString("token", null)?.let { Vault.decrypt(it) } ?: "",
    )

    fun save(s: Settings) {
        prefs.edit()
            .putString("repo", s.repo.trim())
            .putString("branch", s.branch.trim().ifEmpty { "main" })
            .putString("token", Vault.encrypt(s.token.trim()))
            .apply()
    }

    // ---------- Drafts (per repo + branch) ----------

    private fun workDir(s: Settings) = File(root, "work/" + safe("${s.repo}@${s.branch}")).apply { mkdirs() }
    private fun indexFile(s: Settings) = File(workDir(s), "drafts.json")
    private fun draftFile(s: Settings, path: String) = File(workDir(s), "d_" + hash(path))

    fun drafts(s: Settings): Map<String, DraftMeta> = runCatching {
        GitHub.JSON.decodeFromString<Map<String, DraftMeta>>(indexFile(s).readText())
    }.getOrDefault(emptyMap())

    private fun writeIndex(s: Settings, map: Map<String, DraftMeta>) {
        val f = indexFile(s)
        val tmp = File(f.path + ".tmp")
        tmp.writeText(GitHub.JSON.encodeToString(map))
        tmp.renameTo(f)
    }

    fun draftText(s: Settings, path: String): String? = draftFile(s, path).takeIf { it.exists() }?.readText()

    fun saveDraft(s: Settings, path: String, baseSha: String?, text: String) {
        draftFile(s, path).writeText(text)
        writeIndex(s, drafts(s) + (path to DraftMeta(baseSha, deleted = false)))
    }

    fun markDeleted(s: Settings, path: String, baseSha: String?) {
        draftFile(s, path).delete()
        val map = drafts(s).toMutableMap()
        if (baseSha == null) map.remove(path) else map[path] = DraftMeta(baseSha, deleted = true)
        writeIndex(s, map)
    }

    fun discard(s: Settings, path: String) {
        draftFile(s, path).delete()
        writeIndex(s, drafts(s) - path)
    }

    fun discardAll(s: Settings) {
        workDir(s).listFiles()?.forEach { it.delete() }
    }

    // ---------- Cache of file contents, keyed by git sha (contents never change for a sha) ----------

    private val blobs = File(root, "blobs").apply { mkdirs() }
    fun cachedBlob(sha: String): ByteArray? = File(blobs, sha).takeIf { it.exists() }?.readBytes()
    fun cacheBlob(sha: String, bytes: ByteArray) {
        if (bytes.size < 2_000_000) File(blobs, sha).writeBytes(bytes)
    }

    fun cachedTree(s: Settings): TreeInfo? = runCatching {
        GitHub.JSON.decodeFromString<TreeInfo>(File(workDir(s), "tree.json").readText())
    }.getOrNull()
    fun cacheTree(s: Settings, t: TreeInfo) = File(workDir(s), "tree.json").writeText(GitHub.JSON.encodeToString(t))

    private fun hash(text: String): String =
        MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
    private fun safe(text: String) = text.replace(Regex("[^A-Za-z0-9._@-]"), "_")
}

/** Encrypts the GitHub token with an AES key held by the Android Keystore. */
private object Vault {
    private const val ALIAS = "code_studio_token"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return gen.generateKey()
    }

    fun encrypt(plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        val b64 = Base64.getEncoder()
        return b64.encodeToString(c.iv) + ":" + b64.encodeToString(c.doFinal(plain.toByteArray()))
    }

    fun decrypt(stored: String): String? = runCatching {
        val (iv, data) = stored.split(":").map { Base64.getDecoder().decode(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        String(c.doFinal(data))
    }.getOrNull()
}
