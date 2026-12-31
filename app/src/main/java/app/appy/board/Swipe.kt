package app.appy.board

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max

/**
 * Turns a line drawn over the letters into words. The line and every likely word are laid out as the same number of points,
 * and the word whose path lies closest wins; common words get a head start. Distances are in key widths, so the size of the
 * keyboard does not matter. Plain Kotlin.
 */
class Swipe(words: Collection<String>, private val keys: Int = 26, private val slot: (Char) -> Int = { if (it in 'a'..'z') it - 'a' else -1 },
            private val rank: (String) -> Int) {
    private class Word(val text: String, val letters: IntArray)

    /** Words by first and last letter, so that one line is compared with hundreds of words and not with all of them. */
    private val buckets = Array(keys * keys) { ArrayList<Word>(0) }

    init { words.forEach(::add) }

    private fun letters(w: String): IntArray? {
        val out = IntArray(w.length)
        var n = 0
        for (c in w) {
            if (c == '\'') continue
            val k = slot(c)
            if (k < 0) return null
            if (n == 0 || out[n - 1] != k) out[n++] = k
        }
        return if (n >= 2) out.copyOf(n) else null
    }

    private fun add(w: String) { letters(w)?.let { buckets[it[0] * keys + it[it.size - 1]].add(Word(w, it)) } }

    /**
     * [line] holds x, y, x, y… and [n] numbers count. [keyX] and [keyY] are the middles of the letter keys, and [unit] is
     * the width of a key. [extra] are learned words. The best word comes first.
     */
    fun read(line: FloatArray, n: Int, keyX: FloatArray, keyY: FloatArray, unit: Float, extra: Collection<String> = emptyList()): List<String> {
        if (n < 4) return emptyList()
        if (keyX.size < keys || keyY.size < keys) return emptyList()   // the language changed in between
        val kx = FloatArray(keys) { keyX[it] / unit }
        val ky = FloatArray(keys) { keyY[it] / unit }
        val raw = FloatArray(n) { line[it] / unit }
        val mine = FloatArray(POINTS * 2)
        val length = resample(raw, n, mine)
        if (length < .8f) return emptyList()
        val best = arrayOfNulls<String>(KEEP)
        val scores = FloatArray(KEEP) { Float.MAX_VALUE }
        val path = FloatArray(64)
        val theirs = FloatArray(POINTS * 2)

        fun weigh(w: Word) {
            val m = w.letters.size
            if (m * 2 > path.size) return
            var ideal = 0f
            for (i in 0 until m) {
                path[2 * i] = kx[w.letters[i]]; path[2 * i + 1] = ky[w.letters[i]]
                if (i > 0) ideal += hypot(path[2 * i] - path[2 * i - 2], path[2 * i + 1] - path[2 * i - 1])
            }
            if (abs(ideal - length) > max(1.6f, length * .38f)) return
            val head = COMMON * ln(rank(w.text) + 30f)
            val limit = scores[KEEP - 1]
            if (head >= limit) return
            resample(path, m * 2, theirs)
            var sum = 0f
            var ends = 0f
            for (i in 0 until POINTS) {
                val d = hypot(mine[2 * i] - theirs[2 * i], mine[2 * i + 1] - theirs[2 * i + 1])
                sum += d
                // The ends are where a finger aims best, so a miss there says more than one on the way.
                if (i == 0 || i == POINTS - 1) ends += d * d
            }
            val mean = sum / POINTS
            val score = head + (mean / SPREAD) * (mean / SPREAD) + ends * ENDS
            if (score >= limit || w.text in best) return
            var i = KEEP - 1
            while (i > 0 && score < scores[i - 1]) { scores[i] = scores[i - 1]; best[i] = best[i - 1]; i-- }
            scores[i] = score; best[i] = w.text
        }

        val first = near(mine[0], mine[1], kx, ky)
        val last = near(mine[POINTS * 2 - 2], mine[POINTS * 2 - 1], kx, ky)
        for (a in first) for (b in last) buckets[a * keys + b].forEach(::weigh)
        for (w in extra) letters(w)?.let { if (it[0] in first && it[it.size - 1] in last) weigh(Word(w, it)) }
        return best.filterNotNull()
    }

    private fun near(x: Float, y: Float, kx: FloatArray, ky: FloatArray): List<Int> =
        (0 until keys).filter { hypot(kx[it] - x, ky[it] - y) < REACH }

    /** Spreads [POINTS] points evenly along a line of [n] numbers. Returns how long the line is. */
    private fun resample(a: FloatArray, n: Int, out: FloatArray): Float {
        var total = 0f
        for (i in 2 until n step 2) total += hypot(a[i] - a[i - 2], a[i + 1] - a[i - 1])
        out[0] = a[0]; out[1] = a[1]
        val step = total / (POINTS - 1)
        var k = 1
        var walked = 0f
        var i = 2
        while (i < n && k < POINTS) {
            val d = hypot(a[i] - a[i - 2], a[i + 1] - a[i - 1])
            while (k < POINTS && d > 0 && walked + d >= step * k - 1e-4f) {
                val t = ((step * k - walked) / d).coerceIn(0f, 1f)
                out[2 * k] = a[i - 2] + (a[i] - a[i - 2]) * t
                out[2 * k + 1] = a[i - 1] + (a[i + 1] - a[i - 1]) * t
                k++
            }
            walked += d
            i += 2
        }
        while (k < POINTS) { out[2 * k] = a[n - 2]; out[2 * k + 1] = a[n - 1]; k++ }
        return total
    }

    private companion object {
        const val POINTS = 28
        const val KEEP = 4
        const val REACH = 1.25f
        const val SPREAD = .27f
        const val COMMON = .55f
        const val ENDS = 2.6f
    }
}
