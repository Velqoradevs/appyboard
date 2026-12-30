package app.appy.board

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * The iOS 26 glass of the keys, bent as the lens of the glass bar bends (see [MeasuredGlass.LENS]). Rays are followed through
 * each key's rim, one for every step of the spectrum. Near the edge they look far into the key, a little further in they look
 * out past it, and there they meet the lit edges and the shadows between the keys. Each colour bends by its own amount, so
 * that light comes apart into a spectrum. None of the colours are painted.
 *
 * [picture] holds the backdrop with the keys' shadows. Runs on [Painter]'s thread.
 */
class Optics(private val picture: Bitmap, private val keys: List<Key>, private val radius: Float, private val dp: Float, private val s: Style) {
    private val w = picture.width
    private val h = picture.height
    private val from = IntArray(w * h).also { picture.getPixels(it, 0, w, 0, 0, w, h) }
    private val to = from.copyOf()
    private val lit = FloatArray(w * h)      // light that lies on the keys' edges, before it is bent
    private val glow = IntArray(w * h)       // and after

    // How far out of the edge a point is, and the way out.
    private var out = 0f
    private var nx = 0f
    private var ny = 0f

    private fun shape(dx: Float, dy: Float, half: Float, tall: Float, r: Float) {
        val qx = abs(dx) - (half - r); val qy = abs(dy) - (tall - r)
        if (qx > 0 && qy > 0) {
            val d = max(1e-4f, hypot(qx, qy))
            nx = qx / d; ny = qy / d; out = d - r
        } else if (qx > qy) { nx = 1f; ny = 0f; out = qx - r
        } else { nx = 0f; ny = 1f; out = qy - r }
        if (dx < 0) nx = -nx
        if (dy < 0) ny = -ny
    }

    /** How squarely an edge faces the light, which comes from the upper left and leaves at the lower right. */
    private fun facing() = abs(nx * .5f + ny * .866f)

    private inline fun around(k: Key, margin: Float, each: (Int, Float, Float) -> Unit) {
        val cx = k.x + k.w / 2; val cy = k.y + k.h / 2
        for (y in max(0, (k.y - margin).toInt())..min(h - 1, (k.y + k.h + margin).toInt()))
            for (x in max(0, (k.x - margin).toInt())..min(w - 1, (k.x + k.w + margin).toInt())) each(y * w + x, x + .5f - cx, y + .5f - cy)
    }

    fun bend(): Optics {
        val reach = 2.6f * dp
        for (k in keys) {
            val r = min(KeyboardLayout.radius(k, radius), min(k.w, k.h) / 2)
            around(k, reach) { at, dx, dy ->
                shape(dx, dy, k.w / 2, k.h / 2, r)
                if (abs(out) < reach) {
                    val d = (out / dp + .1f) / .95f
                    val f = facing()
                    lit[at] = max(lit[at], exp(-d * d) * (.05f + .95f * f * f * f))
                }
            }
        }
        for (k in keys) through(k)
        picture.setPixels(to, 0, w, 0, 0, w, h)
        return this
    }

    private fun through(k: Key) {
        val half = k.w / 2; val tall = k.h / 2
        val r = min(KeyboardLayout.radius(k, radius), min(half, tall))
        val rim = min(11f, min(half, tall) / dp - 1)
        val power = (.35f + .8f * s.bend) * dp
        val strength = if (s.dark) .62f else .9f
        around(k, 1f) { at, dx, dy ->
            shape(dx, dy, half, tall, r)
            val cover = (.5f - out).coerceIn(0f, 1f)
            if (cover > 0) {
                val t = -out / dp
                var red = 0f; var green = 0f; var blue = 0f
                var lr = 0f; var lg = 0f; var lb = 0f
                val facing = facing()
                if (t < rim) {
                    // Bent a little toward the ellipse inside the key, so the corners flow instead of folding.
                    val ox = dx / half; val oy = dy / tall
                    val o = max(1e-4f, hypot(ox, oy))
                    var ax = nx * .75f + ox / o * .25f; var ay = ny * .75f + oy / o * .25f
                    val a = max(1e-4f, hypot(ax, ay)); ax /= a; ay /= a
                    val risen = ease((t / 2.4f).coerceIn(0f, 1f).pow(1.2f))
                    val far = (-10f + 13.6f * risen) * (1 - ease(((t - 3) / (rim - 3)).coerceIn(0f, 1f))) * power
                    // Where the view swings from inward to outward it crosses the edge too fast to show more than specks.
                    val meets = if (far > 0) ((risen - .92f) / .08f).coerceIn(0f, 1f) else 0f
                    val x = dx + k.x + half - .5f; val y = dy + k.y + tall - .5f
                    val spread = .8f * s.prism
                    val steps = if (abs(far) * spread < .4f) 1 else STEPS
                    for (i in 0 until steps) {
                        val bent = if (steps == 1) far else far * (1 + (i / (STEPS - 1f) - .5f) * spread)
                        val px = x + ax * bent; val py = y + ay * bent
                        val wr = if (steps == 1) 1f else RED[i]; val wg = if (steps == 1) 1f else GREEN[i]; val wb = if (steps == 1) 1f else BLUE[i]
                        val c = from[(py + .5f).toInt().coerceIn(0, h - 1) * w + (px + .5f).toInt().coerceIn(0, w - 1)]
                        red += (c shr 16 and 255) * wr; green += (c shr 8 and 255) * wg; blue += (c and 255) * wb
                        if (meets > 0) {
                            val l = light(px, py) * meets
                            lr += l * wr; lg += l * wg; lb += l * wb
                        }
                    }
                } else {
                    val c = from[at]
                    red = (c shr 16 and 255).toFloat(); green = (c shr 8 and 255).toFloat(); blue = (c and 255).toFloat()
                }
                // Glass deepens the colours behind it.
                val luma = .2126f * red + .7152f * green + .0722f * blue
                fun tone(v: Float) = (luma + (v - luma) * 1.35f).toInt().coerceIn(0, 255)
                to[at] = Glass.mix(from[at], 0xff shl 24 or (tone(red) shl 16) or (tone(green) shl 8) or tone(blue), cover)
                // The edge itself catches a hairline of light.
                val line = (1 - abs(t - .5f) / .6f).coerceIn(0f, 1f) * (.14f + .66f * facing * facing * facing)
                fun level(v: Float) = ((1 - (1 - (v * strength).coerceIn(0f, 1f)) * (1 - line)) * cover * 255).toInt()
                if (line > 0 || lr + lg + lb > .004f)
                    glow[at] = 0xff shl 24 or (level(lr) shl 16) or (level(lg) shl 8) or level(lb)
            }
        }
    }

    /** Lays the bent light over the finished keys. */
    fun shine(c: Canvas) {
        val p = Paint()
        if (!s.dark) {
            // On pale glass white light hardly shows, but what each colour lacks does.
            val lack = IntArray(glow.size)
            for (i in glow.indices) {
                val g = glow[i]
                val r = g shr 16 and 255; val e = g shr 8 and 255; val b = g and 255
                val most = max(r, max(e, b))
                fun left(v: Int) = 255 - (most - v) * 2 / 5
                lack[i] = 0xff shl 24 or (left(r) shl 16) or (left(e) shl 8) or left(b)
            }
            p.xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
            draw(c, lack, p)
        }
        p.xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        draw(c, glow, p)
    }

    private fun draw(c: Canvas, pixels: IntArray, p: Paint) {
        val b = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        c.drawBitmap(b, 0f, 0f, p)
        b.recycle()
    }

    private fun light(x: Float, y: Float): Float {
        if (x < 0 || y < 0 || x >= w - 1 || y >= h - 1) return 0f
        val i = x.toInt(); val j = y.toInt()
        val f = x - i; val g = y - j
        val n = j * w + i
        return (lit[n] * (1 - f) + lit[n + 1] * f) * (1 - g) + (lit[n + w] * (1 - f) + lit[n + w + 1] * f) * g
    }

    private companion object {
        const val STEPS = 7
        fun ease(t: Float) = t * t * (3 - 2 * t)
        /** How much of each colour every step of the spectrum carries, violet first. Each adds up to 1. */
        fun share(at: (Float) -> Float) = FloatArray(STEPS) { max(0f, at(it / (STEPS - 1f))) }.also { a -> val sum = a.sum(); for (i in a.indices) a[i] /= sum }
        val RED = share { 1 - abs(it - .88f) * 2.6f }
        val GREEN = share { 1 - abs(it - .5f) * 3f }
        val BLUE = share { 1 - abs(it - .16f) * 3.2f }
    }
}
