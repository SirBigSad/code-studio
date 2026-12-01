package com.sirbigsad.codestudio.logic

/** One problem found in a build log. [path] is relative to the repo root when known. */
data class BuildError(val path: String?, val line: Int?, val col: Int?, val message: String)

/** Reads a GitHub Actions job log and pulls out the errors a beginner needs to see. */
object LogParser {
    private val timestamp = Regex("""^\d{4}-\d\d-\d\dT[\d:.]+Z ?""")
    private val runnerPrefix = Regex("""^/home/runner/work/[^/]+/[^/]+/""")

    // e: file:///home/runner/work/r/r/app/src/.../Main.kt:12:5 Unresolved reference 'foo'.
    private val kotlinNew = Regex("""^e: (?:file://)?(\S+?):(\d+):(\d+) (.+)$""")
    // e: /home/runner/work/r/r/app/src/.../Main.kt: (12, 5): Unresolved reference: foo
    private val kotlinOld = Regex("""^e: (?:file://)?(\S+?): \((\d+), (\d+)\): (.+)$""")
    // ERROR: /home/.../AndroidManifest.xml:21:5-67:19: AAPT: error: resource mipmap/x not found.
    private val aapt = Regex("""^\s*ERROR:\s*(\S+?):(\d+):(\d+)\S*\s+AAPT: error: (.+)$""")
    // /home/.../Thing.java:12: error: cannot find symbol
    private val javac = Regex("""^(\S+\.java):(\d+): error: (.+)$""")

    fun parse(log: String): List<BuildError> {
        val lines = log.lineSequence().map { it.replace(timestamp, "") }.toList()
        val found = LinkedHashSet<BuildError>()

        for (raw in lines) {
            val line = raw.trimEnd()
            val m = kotlinNew.find(line) ?: kotlinOld.find(line) ?: aapt.find(line)
            if (m != null) {
                val g = m.groupValues
                found += BuildError(rel(g[1]), g[2].toInt(), g[3].toInt(), g[4])
                continue
            }
            val j = javac.find(line) ?: continue
            found += BuildError(rel(j.groupValues[1]), j.groupValues[2].toInt(), null, j.groupValues[3])
        }

        // Gradle's summary: "* What went wrong:" followed by the explanation.
        var i = 0
        while (i < lines.size) {
            if (lines[i].trim() == "* What went wrong:") {
                val msg = StringBuilder()
                var k = i + 1
                while (k < lines.size) {
                    val t = lines[k].trim()
                    if (t.isEmpty() || t.startsWith("* Try:") || t.startsWith("* Exception is:")) break
                    if (msg.isNotEmpty()) msg.append('\n')
                    msg.append(t)
                    k++
                }
                if (msg.isNotEmpty()) found += BuildError(null, null, null, msg.toString().take(1500))
                i = k
            } else i++
        }

        // Nothing recognised: fall back to the lines GitHub itself marks as errors.
        if (found.isEmpty()) {
            for (l in lines) if (l.contains("##[error]")) {
                found += BuildError(null, null, null, l.substringAfter("##[error]").trim())
            }
        }
        return found.take(200)
    }

    private fun rel(path: String): String = path.replace(runnerPrefix, "")
}
