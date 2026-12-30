package app.appy.board

import java.io.PrintWriter

/** How long the last key presses took inside the keyboard. Debug builds only; holds durations, never text. */
class Latency {
    private val times = LongArray(2000)
    private var n = 0
    @Volatile var wordsReady = -1L

    fun add(nanos: Long) { times[n++ % times.size] = nanos }

    fun print(out: PrintWriter) {
        out.println("AppyBoard word list loaded in $wordsReady ms")
        val s = times.copyOf(minOf(n, times.size)).also { it.sort() }
        if (s.isEmpty()) { out.println("AppyBoard key handling: no presses yet"); return }
        fun ms(q: Double) = "%.2f".format(java.util.Locale.ROOT, s[((s.size - 1) * q).toInt()] / 1e6)
        out.println("AppyBoard key handling, ms: n=${s.size} p50=${ms(.5)} p95=${ms(.95)} p99=${ms(.99)} max=${ms(1.0)}")
    }
}
