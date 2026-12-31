package app.appy.board

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.Process
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.LinkedBlockingQueue
import kotlin.math.max

/** The keyboard's two worker threads. They end by themselves after a few idle seconds. */
object Background {
    val main = Handler(Looper.getMainLooper())
    private fun single(name: String, priority: Int) = ThreadPoolExecutor(1, 1, 5, TimeUnit.SECONDS, LinkedBlockingQueue()) { r ->
        Thread({ Process.setThreadPriority(priority); r.run() }, name)
    }.apply { allowCoreThreadTimeOut(true) }
    /** Glass. */
    val paint = single("appyboard-paint", Process.THREAD_PRIORITY_BACKGROUND + Process.THREAD_PRIORITY_MORE_FAVORABLE)
    /** Suggestions and saving. */
    val words = single("appyboard-words", Process.THREAD_PRIORITY_DEFAULT)
}

/**
 * Makes and keeps the glass picture of each page. The view asks with [get] and draws a plain page until
 * the answer is ready, so a slow phone types at full speed even while glass is being made.
 */
class Painter(private val keep: Int, private val onReady: () -> Unit) {
    private data class Backdrop(val w: Int, val h: Int, val style: Style, val pixels: IntArray)

    private val done = LinkedHashMap<LayoutSpec, Bitmap>(8, .75f, true)
    private val waiting = HashSet<LayoutSpec>()
    @Volatile private var generation = 0
    /** How long the last page took, for tests. */
    @Volatile var tookMs = 0L; private set
    private var style = Style()
    private var stale: Pair<Page, Bitmap>? = null
    /** The backdrop without keys, half size: what shows around a key that is pressed small. */
    @Volatile var bare: Bitmap? = null; private set
    private var backdrop: Backdrop? = null   // only used on the paint thread

    /** Forgets everything after a change of looks, but keeps [page] to show until the new one is ready. */
    fun reset(newStyle: Style, page: LayoutSpec?) {
        generation++
        page?.let { spec -> done[spec]?.let { stale = spec.page to it } }
        done.clear()
        waiting.clear()
        style = newStyle
    }

    fun drop() { generation++; done.clear(); waiting.clear(); stale = null; bare = null }

    /** Keeps [page] to show until the one that takes its place is ready. */
    fun hold(page: LayoutSpec?) { page?.let { spec -> done[spec]?.let { stale = spec.page to it } } }

    fun get(spec: LayoutSpec): Bitmap? {
        done[spec]?.let { return it }
        request(spec)
        return stale?.takeIf { it.first == spec.page && it.second.width == spec.width && it.second.height == spec.height }?.second
    }

    fun request(spec: LayoutSpec) {
        // The pictures do not show the words on clips, only how many there are.
        if (spec in done || !waiting.add(spec) || spec.width <= 0 || spec.height <= 0) return
        val mine = generation
        val s = style
        Background.paint.execute {
            if (mine != generation) return@execute
            val began = System.nanoTime()
            val picture = try { make(spec, s) } catch (e: OutOfMemoryError) { null }
            tookMs = (System.nanoTime() - began) / 1_000_000
            Background.main.post {
                if (mine != generation) return@post
                if (picture == null) return@post      // stays "waiting": the plain page is used instead
                waiting -= spec
                done[spec] = picture
                if (stale?.first == spec.page) stale = null
                while (done.size > keep) done.remove(done.keys.first())
                onReady()
            }
        }
    }

    private fun make(spec: LayoutSpec, s: Style): Bitmap {
        val w = max(2, spec.width / 2)
        val h = max(2, spec.height / 2)
        val b = backdrop?.takeIf { it.w == w && it.h == h && it.style == s }
            ?: Backdrop(w, h, s, Glass.backdrop(w, h, s)).also { backdrop = it; bare = null }
        if (bare == null && keep > 2) bare = Bitmap.createBitmap(b.pixels, w, h, Bitmap.Config.ARGB_8888)
        return Glass.layer(spec.width, spec.height, b.pixels, w, h, KeyboardLayout(spec).keys, s.radius * spec.dp, spec.dp, s)
    }
}
