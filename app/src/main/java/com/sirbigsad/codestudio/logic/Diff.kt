package com.sirbigsad.codestudio.logic

enum class DiffKind { Same, Added, Removed, Gap }

/** One row of a diff. Line numbers are 1-based; null where the line doesn't exist on that side. */
data class DiffRow(val kind: DiffKind, val text: String, val oldNo: Int?, val newNo: Int?)

object Diff {
    /** Every line of [old] and [new], marked same / added / removed (longest common subsequence). */
    fun lines(old: String, new: String): List<DiffRow> {
        val a = old.split('\n')
        val b = new.split('\n')
        // Skip the identical start and end first: edits are usually small and local.
        var pre = 0
        while (pre < a.size && pre < b.size && a[pre] == b[pre]) pre++
        var suf = 0
        while (suf < a.size - pre && suf < b.size - pre && a[a.size - 1 - suf] == b[b.size - 1 - suf]) suf++
        val am = a.subList(pre, a.size - suf)
        val bm = b.subList(pre, b.size - suf)

        val out = ArrayList<DiffRow>(a.size + b.size)
        for (i in 0 until pre) out += DiffRow(DiffKind.Same, a[i], i + 1, i + 1)

        if (am.size.toLong() * bm.size > 4_000_000L) {
            // Too big to compare line by line on a phone: show it as replaced.
            am.forEachIndexed { i, s -> out += DiffRow(DiffKind.Removed, s, pre + i + 1, null) }
            bm.forEachIndexed { j, s -> out += DiffRow(DiffKind.Added, s, null, pre + j + 1) }
        } else {
            val n = am.size
            val m = bm.size
            // lcs[i][j] = longest common subsequence of am[i..] and bm[j..], flattened.
            val lcs = IntArray((n + 1) * (m + 1))
            for (i in n - 1 downTo 0) for (j in m - 1 downTo 0) {
                lcs[i * (m + 1) + j] =
                    if (am[i] == bm[j]) lcs[(i + 1) * (m + 1) + j + 1] + 1
                    else maxOf(lcs[(i + 1) * (m + 1) + j], lcs[i * (m + 1) + j + 1])
            }
            var i = 0
            var j = 0
            while (i < n || j < m) {
                when {
                    i < n && j < m && am[i] == bm[j] -> {
                        out += DiffRow(DiffKind.Same, am[i], pre + i + 1, pre + j + 1); i++; j++
                    }
                    j < m && (i == n || lcs[i * (m + 1) + j + 1] > lcs[(i + 1) * (m + 1) + j]) -> {
                        out += DiffRow(DiffKind.Added, bm[j], null, pre + j + 1); j++
                    }
                    else -> { out += DiffRow(DiffKind.Removed, am[i], pre + i + 1, null); i++ }
                }
            }
        }
        val oldBase = a.size - suf
        val newBase = b.size - suf
        for (k in 0 until suf) out += DiffRow(DiffKind.Same, a[oldBase + k], oldBase + k + 1, newBase + k + 1)
        return out
    }

    /** Only the changed lines plus [context] lines around them; skipped stretches become one Gap row. */
    fun hunks(rows: List<DiffRow>, context: Int = 3): List<DiffRow> {
        val keep = BooleanArray(rows.size)
        rows.forEachIndexed { i, r ->
            if (r.kind != DiffKind.Same) for (k in maxOf(0, i - context)..minOf(rows.size - 1, i + context)) keep[k] = true
        }
        val out = ArrayList<DiffRow>()
        var skipped = 0
        rows.forEachIndexed { i, r ->
            if (keep[i]) {
                if (skipped > 0) { out += DiffRow(DiffKind.Gap, "$skipped unchanged lines", null, null); skipped = 0 }
                out += r
            } else skipped++
        }
        if (skipped > 0 && out.isNotEmpty()) out += DiffRow(DiffKind.Gap, "$skipped unchanged lines", null, null)
        return out
    }

    fun counts(rows: List<DiffRow>): Pair<Int, Int> =
        rows.count { it.kind == DiffKind.Added } to rows.count { it.kind == DiffKind.Removed }
}
