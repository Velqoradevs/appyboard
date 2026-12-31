package app.appy.board

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * What flies off a pressed key: bubbles, sparkles, spirals or the person's own pictures. Everything lives in arrays made
 * once, so a fast typist makes no garbage; when they are full the oldest piece gives way.
 */
class Effects(private val dp: Float) {
    private val x = FloatArray(MOST); private val y = FloatArray(MOST)
    private val vx = FloatArray(MOST); private val vy = FloatArray(MOST)
    /** Where a spiral turns around, and how far out it has got. */
    private val homeX = FloatArray(MOST); private val homeY = FloatArray(MOST)
    private val size = FloatArray(MOST)
    private val angle = FloatArray(MOST); private val spin = FloatArray(MOST)
    private val age = FloatArray(MOST); private val life = FloatArray(MOST)
    private val look = IntArray(MOST)
    private var next = 0
    private var alive = 0
    private var last = 0L
    private val chance = Random()
    private val matrix = Matrix()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    private var kind = OFF
    private var move = FLOAT
    private var amount = 1f
    private var scale = 1f
    private var sprites: List<Bitmap> = emptyList()
    private var made: Any? = null

    val on get() = kind != OFF && sprites.isNotEmpty()

    fun set(s: Style) {
        kind = s.effect
        move = when (kind) { BUBBLES -> FLOAT; SPARKLES -> BURST; SPIRALS -> TWIRL; CONFETTI -> TUMBLE; else -> s.effectMove }
        amount = .4f + s.effectAmount * 1.2f
        scale = .55f + s.effectSize * .9f
        val key = listOf(kind, s.accentColor, s.dark, s.effectPictures)
        if (key == made) return
        made = key
        clear()
        sprites = when (kind) {
            OFF, OIL -> emptyList()      // oil is a film, not pieces: see [Oil]
            CONFETTI -> PAPER.map { picture(kind, it, s.dark) }
            OWN -> s.effectPictures
            else -> colours(s).map { picture(kind, it, s.dark) }
        }
    }

    fun clear() { age.fill(1f); life.fill(0f); alive = 0 }

    private fun r(from: Float, to: Float) = from + chance.nextFloat() * (to - from)

    /** A handful from a pressed key, or with [few] just a pinch along a swipe. */
    fun burst(px: Float, py: Float, few: Boolean = false) {
        if (!on) return
        val usual = when (move) { FLOAT -> 6; BURST -> 9; TUMBLE -> 10; else -> 6 }
        val n = if (few) 1 else max(2, (usual * amount).roundToInt())
        val turn = r(0f, TURN)
        for (k in 0 until n) {
            val i = next
            next = (next + 1) % MOST
            look[i] = chance.nextInt(sprites.size)
            age[i] = 0f
            homeX[i] = px; homeY[i] = py
            val s = scale * dp
            when (move) {
                FLOAT -> {
                    x[i] = px + r(-15f, 15f) * dp; y[i] = py + r(-8f, 8f) * dp
                    vx[i] = r(-16f, 16f) * dp; vy[i] = r(-125f, -55f) * dp
                    size[i] = r(8f, 21f) * s; life[i] = r(.65f, 1.15f)
                    angle[i] = if (kind == OWN) r(-20f, 20f) else 0f; spin[i] = r(-30f, 30f)
                }
                BURST -> {
                    val a = turn + TURN * (k + r(-.3f, .3f)) / n
                    val v = r(70f, 175f) * dp
                    x[i] = px; y[i] = py
                    vx[i] = cos(a) * v; vy[i] = sin(a) * v - 45 * dp
                    size[i] = r(11f, 25f) * s; life[i] = r(.5f, .9f)
                    angle[i] = r(0f, 90f); spin[i] = r(-240f, 240f)
                }
                TUMBLE -> {
                    x[i] = px + r(-8f, 8f) * dp; y[i] = py
                    vx[i] = r(-105f, 105f) * dp; vy[i] = r(-250f, -110f) * dp
                    size[i] = r(7f, 13f) * s; life[i] = r(.8f, 1.35f)
                    angle[i] = r(0f, 360f); spin[i] = r(-320f, 320f)
                }
                else -> {
                    // The first is one big swirl on the key; the rest wind their way out of it.
                    val big = k == 0 && !few
                    x[i] = px; y[i] = py
                    vx[i] = turn + TURN * k / n; vy[i] = if (big) 0f else r(34f, 58f) * dp
                    size[i] = (if (big) 44f else r(9f, 16f)) * s; life[i] = if (big) .62f else r(.6f, .95f)
                    angle[i] = r(0f, 360f); spin[i] = if (big) -520f else -400f
                }
            }
        }
        alive = min(MOST, alive + n)
    }

    /** Moves everything on and draws it. True while there is more to come. */
    fun draw(c: Canvas, now: Long): Boolean {
        if (alive == 0) { last = 0; return false }
        val dt = if (last == 0L) .016f else min(.05f, (now - last) / 1000f)
        last = now
        var left = 0
        for (i in 0 until MOST) {
            if (age[i] >= life[i]) continue
            age[i] += dt
            val t = age[i] / life[i]
            if (t >= 1 || sprites.isEmpty()) { age[i] = life[i]; continue }
            left++
            angle[i] += spin[i] * dt
            var s = size[i]
            var alpha = 1f
            when (move) {
                FLOAT -> {
                    x[i] += (vx[i] + sin(age[i] * 7 + i) * 20 * dp) * dt
                    y[i] += vy[i] * dt
                    vy[i] *= 1 - .5f * dt
                    // Grows out of the key, and at the end swells and is gone, as a bubble bursts.
                    s *= min(1f, .35f + t * 3.2f) * if (t > .86f) 1 + (t - .86f) * 3 else 1f
                    alpha = if (t > .86f) (1 - t) / .14f else 1f
                }
                BURST -> {
                    val drag = exp(-3.2f * dt)
                    vx[i] *= drag; vy[i] = vy[i] * drag + 190 * dp * dt
                    x[i] += vx[i] * dt; y[i] += vy[i] * dt
                    s *= min(1f, t * 7) * (1 - t * t) * (.78f + .22f * sin(age[i] * 26 + i * 2))
                    alpha = min(1f, (1 - t) * 2.4f)
                }
                TUMBLE -> {
                    val drag = exp(-1.5f * dt)
                    vx[i] = vx[i] * drag + sin(age[i] * 8 + i) * 90 * dp * dt; vy[i] = vy[i] * exp(-1.1f * dt) + 330 * dp * dt
                    x[i] += vx[i] * dt; y[i] += vy[i] * dt
                    alpha = min(1f, (1 - t) * 3.5f)
                }
                else -> {
                    if (vy[i] > 0) {
                        val out = 1 - (1 - t).pow(2.2f)
                        val a = vx[i] + out * 5.4f
                        x[i] = homeX[i] + cos(a) * vy[i] * out
                        y[i] = homeY[i] + sin(a) * vy[i] * out * .82f
                        s *= min(1f, t * 6) * (1 - t * .55f)
                    } else s *= .3f + .95f * (1 - (1 - t) * (1 - t))
                    alpha = if (t < .45f) 1f else (1 - t) / .55f
                }
            }
            val b = sprites[look[i] % sprites.size]
            val f = s / max(b.width, b.height)
            matrix.setTranslate(-b.width / 2f, -b.height / 2f)
            // Paper turns over as it falls, and is thin when seen from its edge.
            matrix.postScale(if (move == TUMBLE) f * (.12f + .88f * abs(cos(age[i] * 9 + i))) else f, f)
            matrix.postRotate(angle[i])
            matrix.postTranslate(x[i], y[i])
            paint.alpha = (alpha.coerceIn(0f, 1f) * 255).toInt()
            c.drawBitmap(b, matrix, paint)
        }
        alive = left
        if (left == 0) last = 0
        return left > 0
    }

    /** Three neighbours of the return key's colour, light enough for a dark board and deep enough for a light one. */
    private fun colours(s: Style): IntArray {
        val hsv = FloatArray(3)
        Color.colorToHSV(s.accentColor, hsv)
        val hue = hsv[0]
        val rich = max(.35f, hsv[1])
        return IntArray(3) { i ->
            hsv[0] = (hue + floatArrayOf(0f, 38f, -34f)[i] + 360) % 360
            hsv[1] = if (s.dark) rich * .5f else min(1f, rich * 1.05f)
            hsv[2] = if (s.dark) 1f else .86f
            Color.HSVToColor(hsv)
        }
    }

    private fun picture(kind: Int, colour: Int, dark: Boolean): Bitmap {
        val n = (30 * dp).roundToInt()
        val b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val m = n / 2f
        fun of(a: Int, colour: Int) = colour and 0xffffff or (a shl 24)
        when (kind) {
            BUBBLES -> {
                val r = m * .94f
                p.shader = RadialGradient(m, m, r, intArrayOf(of(26, colour), of(46, colour), of(150, colour), of(235, colour), of(0, colour)),
                    floatArrayOf(0f, .55f, .82f, .95f, 1f), Shader.TileMode.CLAMP)
                c.drawCircle(m, m, r, p)
                p.shader = RadialGradient(m * .68f, m * .58f, r * .36f, of(245, -1), of(0, -1), Shader.TileMode.CLAMP)
                c.drawCircle(m * .68f, m * .58f, r * .36f, p)
                p.shader = RadialGradient(m * 1.34f, m * 1.42f, r * .24f, of(130, -1), of(0, -1), Shader.TileMode.CLAMP)
                c.drawCircle(m * 1.34f, m * 1.42f, r * .24f, p)
            }
            SPARKLES -> {
                p.shader = RadialGradient(m, m, m, of(if (dark) 120 else 90, colour), of(0, colour), Shader.TileMode.CLAMP)
                c.drawCircle(m, m, m, p)
                p.shader = null
                fun star(r: Float) = Path().apply {
                    moveTo(m, m - r)
                    for (i in 1..4) {
                        val a = i * PI / 2 - PI / 2
                        val w = a - PI / 4
                        quadTo(m + cos(w).toFloat() * r * .13f, m + sin(w).toFloat() * r * .13f, m + cos(a).toFloat() * r, m + sin(a).toFloat() * r)
                    }
                    close()
                }
                p.color = colour
                c.drawPath(star(m * .97f), p)
                p.color = of(if (dark) 255 else 215, -1)
                c.drawPath(star(m * .56f), p)
            }
            CONFETTI -> {
                p.color = colour
                c.drawRoundRect(m * .42f, 0f, m * 1.58f, n.toFloat(), m * .22f, m * .22f, p)
                p.color = of(70, -1)
                c.drawRoundRect(m * .42f, 0f, m * 1.58f, m * .9f, m * .22f, m * .22f, p)
            }
            else -> {
                // A swirl that thins towards its middle, laid down as a row of dots.
                p.color = colour
                val steps = 150
                for (i in 0..steps) {
                    val t = i / steps.toFloat()
                    val a = t * TURN * 2.1f
                    val r = m * (.06f + .76f * t)
                    val thick = m * (.035f + .08f * sin(PI.toFloat() * min(1f, t * 1.08f)))
                    c.drawCircle(m + cos(a) * r, m + sin(a) * r, thick, p)
                }
            }
        }
        return b
    }

    companion object {
        const val OFF = 0; const val BUBBLES = 1; const val SPARKLES = 2; const val SPIRALS = 3; const val OWN = 4
        const val OIL = 5; const val CONFETTI = 6
        const val FLOAT = 0; const val BURST = 1; const val TWIRL = 2; private const val TUMBLE = 3
        val NAMES = listOf("Off", "Bubbles", "Sparkles", "Spirals", "My Pictures", "Oil", "Confetti")
        /** How they are offered; the numbers above are what is saved. */
        val ORDER = listOf(OFF, OIL, BUBBLES, SPARKLES, SPIRALS, CONFETTI, OWN)
        private val PAPER = intArrayOf(0xffff5a7a.toInt(), 0xffffc83d.toInt(), 0xff39c6a4.toInt(), 0xff4c8dff.toInt(), 0xffa66bff.toInt())
        val MOVES = listOf("Float", "Burst", "Spiral")
        const val KEY = "effect"
        /** How many pictures of their own a person can load. */
        const val PICTURES = 6
        private const val MOST = 150
        private const val TURN = (2 * PI).toFloat()

        fun folder(c: Context) = File(c.filesDir, "effects")
        private fun files(c: Context) = folder(c).listFiles().orEmpty().filter { it.name.endsWith(".png") }.sortedBy { it.name }
        fun hasOwn(c: Context) = files(c).isNotEmpty()

        private var loaded: List<Bitmap> = emptyList()
        private var loadedAt = -1L
        /** The person's pictures, read again only after [at] has changed. */
        fun own(c: Context, at: Long): List<Bitmap> {
            if (at != loadedAt) { loaded = files(c).mapNotNull { BitmapFactory.decodeFile(it.path) }; loadedAt = at }
            return loaded
        }

        /** Keeps a small copy of a picture, see-through parts and all. Throws if it is none, or there are [PICTURES] already. */
        fun add(c: Context, open: () -> InputStream?) {
            if (files(c).size >= PICTURES) throw IOException("full")
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            open()?.use { BitmapFactory.decodeStream(it, null, o) }
            val big = max(o.outWidth, o.outHeight)
            if (big <= 0) throw IOException("not a picture")
            val read = BitmapFactory.Options()
            read.inSampleSize = 1
            while (big / (read.inSampleSize * 2) >= SIDE) read.inSampleSize *= 2
            val b = open()?.use { BitmapFactory.decodeStream(it, null, read) } ?: throw IOException("not a picture")
            val f = SIDE.toFloat() / max(b.width, b.height)
            val small = if (f >= 1) b else Bitmap.createScaledBitmap(b, max(1, (b.width * f).roundToInt()), max(1, (b.height * f).roundToInt()), true)
            folder(c).mkdirs()
            val part = File(folder(c), "new.part")
            try {
                part.outputStream().use { small.compress(Bitmap.CompressFormat.PNG, 100, it) }
                if (!part.renameTo(File(folder(c), "${System.currentTimeMillis()}.png"))) throw IOException("could not save")
            } finally { part.delete() }
        }
        private const val SIDE = 128
    }
}

/** How keys give under a finger. Remembers the last few, so that a key can still swing while the next one is typed. */
class KeyMotion {
    private val keys = arrayOfNulls<Key>(SLOTS)
    private val downAt = LongArray(SLOTS)
    private val upAt = LongArray(SLOTS)
    private var next = 0

    fun press(k: Key, now: Long) {
        var i = keys.indexOfFirst { it === k }
        if (i < 0) { i = next; next = (next + 1) % SLOTS }
        keys[i] = k; downAt[i] = now; upAt[i] = 0
    }

    fun release(now: Long) { for (i in 0 until SLOTS) if (keys[i] != null && upAt[i] == 0L) upAt[i] = max(now, downAt[i] + IN_MS) }

    fun clear() = keys.fill(null)

    /** How far a key is pushed in: 1 fully, below 0 while it swings past its resting place. NaN if it stands still. */
    fun of(k: Key, now: Long, jelly: Boolean = false): Float {
        for (i in 0 until SLOTS) if (keys[i] === k) {
            val out = if (upAt[i] == 0L) 0 else now - upAt[i]
            if (out > if (jelly) JELLY_MS else OUT_MS) { keys[i] = null; return Float.NaN }
            if (out > 0 && jelly) return exp(-out / 210f) * cos(out / 36f)
            if (out > 0) return exp(-out / 105f) * cos(out / 44f)
            val t = min(1f, (now - downAt[i]) / IN_MS.toFloat()).coerceAtLeast(0f)
            return 1 - (1 - t) * (1 - t)
        }
        return Float.NaN
    }

    /** How high [k] is lifted by the waves that run out from the last pressed keys, or NaN if none reaches it. */
    fun wave(k: Key, now: Long, unit: Float): Float {
        var high = 0f
        for (i in 0 until SLOTS) {
            val from = keys[i] ?: continue
            val age = now - downAt[i]
            if (age > WAVE_MS) { keys[i] = null; continue }
            val far = hypot(k.centerX - from.centerX, k.centerY - from.centerY) / unit
            if (far > 4.6f) continue
            val t = (age - far * 62) / 250f
            if (t > 0 && t < 1) high += sin(t * PI.toFloat()) * exp(-far * .34f)
        }
        return if (high == 0f) Float.NaN else min(1f, high)
    }

    companion object {
        const val OFF = 0; const val SQUISH = 1; const val BOUNCE = 2; const val JELLY = 3; const val WAVE = 4
        const val KEY = "press"
        val NAMES = listOf("Off", "Squish", "Bounce", "Jelly", "Wave")
        private const val SLOTS = 10
        private const val IN_MS = 60L
        private const val OUT_MS = 460L
        private const val JELLY_MS = 900L
        private const val WAVE_MS = 560L
    }
}
