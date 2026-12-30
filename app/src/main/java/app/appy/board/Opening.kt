package app.appy.board

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import java.nio.ByteBuffer

/**
 * The opening: a drop of oil spreads over the keyboard and settles into the logo, the name rises beneath it, and both
 * sweep past into the app. A tap goes straight in. Takes itself away when [done].
 *
 * The oil is a short film made with "Apple Music, Made by Code" by Travis Fischer
 * (https://github.com/transitive-bullshit/apple-music-effect, MIT), see tools/make_logo.sh. It is kept as pictures
 * and not as a video, because Android's player can take a second to show its first one.
 */
class Opening(context: Context, private val done: (Opening) -> Unit) : View(context) {
    private val dp = resources.displayMetrics.density
    private val film = Film(context)
    private val art = Paint(Paint.FILTER_BITMAP_FLAG)
    private val place = RectF()
    private val word = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 34 * dp
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val name = resources.getString(R.string.app_name)
    private val rise = Spring(0f, .72f, 210f)
    private var frames = 0
    private var last = 0L
    private var at = 0f
    private var leaving = LEAVE
    private var over = false

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN && at < leaving) leaving = at
        return true
    }

    override fun onDetachedFromWindow() { film.stop(); super.onDetachedFromWindow() }

    override fun onDraw(c: Canvas) {
        val now = System.nanoTime()
        // Nothing moves until the first frames are really on screen; a cold start drops several.
        if (++frames > 3) {
            val dt = ((now - last) / 1e9f).coerceIn(0f, .05f)
            at += dt
            rise.target = if (at > .52f) 1f else 0f
            rise.step(dt)
        }
        last = now

        val out = ((at - leaving) / .38f).coerceIn(0f, 1f)
        val away = out * out * (3 - out) / 2          // slow to leave, then gone
        val shown = 1 - away
        c.drawColor((shown * 255).toInt() shl 24)

        val grow = 1 + away * 1.6f
        c.save()
        c.scale(grow, grow, width / 2f, height / 2f)
        val half = SIDE / 2 * dp
        place.set(width / 2f - half, height / 2f - 34 * dp - half, width / 2f + half, height / 2f - 34 * dp + half)
        // The film's black corners would hide the app behind them, so it goes a little sooner than the rest.
        art.alpha = ((1 - out * 1.6f).coerceIn(0f, 1f) * 255).toInt()
        film.show((at * RATE).toInt()) { c.drawBitmap(it, null, place, art) }
        word.alpha = (rise.value.coerceIn(0f, 1f) * shown * 255).toInt()
        c.drawText(name, width / 2f, height / 2f + 100 * dp + (1 - rise.value) * 40 * dp, word)
        c.restore()

        if (out < 1f) postInvalidateOnAnimation() else if (!over) { over = true; post { done(this) } }
    }

    /** The pictures of the film, opened a few ahead of the one on screen. A slow phone skips pictures, not time. */
    private class Film(context: Context) {
        private val file = context.resources.openRawResource(R.raw.opening).use { it.readBytes() }
        private val starts: IntArray
        private val lock = Object()
        private val ready = arrayOfNulls<Bitmap>(AHEAD)
        private val holds = IntArray(AHEAD) { -1 }
        private var wanted = 0
        private var going = true

        init {
            val b = ByteBuffer.wrap(file)
            starts = IntArray(b.getInt() + 1)
            starts[0] = 4 * starts.size
            for (i in 1 until starts.size) starts[i] = starts[i - 1] + b.getInt()
            Thread({ work() }, "opening").start()
        }

        private fun work() {
            var next = 0
            while (next < starts.size - 1) {
                val slot = next % AHEAD
                synchronized(lock) {
                    while (going && next >= wanted + AHEAD - 1) lock.wait()
                    if (!going) return
                    holds[slot] = -1
                }
                val how = BitmapFactory.Options().apply { inMutable = true; inSampleSize = 1; inBitmap = ready[slot] }
                val picture = BitmapFactory.decodeByteArray(file, starts[next], starts[next + 1] - starts[next], how) ?: return
                synchronized(lock) {
                    ready[slot] = picture; holds[slot] = next
                    next = maxOf(next + 1, minOf(wanted, starts.size - 2))
                    if (holds[slot] == starts.size - 2) return
                }
            }
        }

        /** Draws picture [n], or the newest one before it. The lock keeps it from being painted over meanwhile. */
        fun show(n: Int, draw: (Bitmap) -> Unit) = synchronized(lock) {
            wanted = n.coerceIn(0, starts.size - 2)
            var best = -1
            for (i in holds.indices) if (holds[i] in 0..wanted && (best < 0 || holds[i] > holds[best])) best = i
            if (best >= 0) draw(ready[best]!!)
            lock.notifyAll()
        }

        fun stop() = synchronized(lock) { going = false; lock.notifyAll() }
    }

    private companion object {
        const val LEAVE = 1.42f
        const val SIDE = 300f                   // dp; the drop in it is about half as wide
        const val RATE = 60
        const val AHEAD = 5
    }
}
