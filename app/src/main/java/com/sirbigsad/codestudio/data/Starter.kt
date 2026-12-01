package com.sirbigsad.codestudio.data

import android.content.Context
import java.util.Base64

/**
 * The "New project" template: a tiny Compose app that says hello, plus a cloud build
 * workflow. It lives in assets/starter. Android leaves out asset names starting with
 * "." or "_", so ".github" is stored as "dot.github" and the package folder as "PKGPATH".
 */
object Starter {
    val packageRule = Regex("""^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$""")

    fun changes(context: Context, appName: String, pkg: String): List<Change> {
        val idName = appName.filter { it.isLetterOrDigit() }.ifEmpty { "App" }
        val subs = listOf(
            "__APP_NAME__" to appName,
            "__APP_ID_NAME__" to idName,
            "__PKG_PATH__" to pkg.replace('.', '/'),
            "__PKG__" to pkg,
        )
        val out = ArrayList<Change>()
        fun walk(assetPath: String, repoPath: String) {
            val children = context.assets.list(assetPath).orEmpty()
            if (children.isEmpty()) {
                val bytes = context.assets.open(assetPath).use { it.readBytes() }
                out += if (repoPath.endsWith(".keystore")) {
                    Change(repoPath, base64 = Base64.getEncoder().encodeToString(bytes))
                } else {
                    var text = String(bytes)
                    subs.forEach { (k, v) -> text = text.replace(k, v) }
                    Change(repoPath, text = text)
                }
                return
            }
            for (child in children) {
                val name = when {
                    child == "PKGPATH" -> pkg.replace('.', '/')
                    child.startsWith("dot.") -> child.removePrefix("dot")
                    else -> child
                }
                walk("$assetPath/$child", if (repoPath.isEmpty()) name else "$repoPath/$name")
            }
        }
        walk("starter", "")
        return out
    }
}
