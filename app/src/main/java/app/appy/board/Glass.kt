package app.appy.board

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Simulated liquid glass. The backdrop is painted at half size, bent behind each key like a lens, and
 * kept as one bitmap per page. Always called from [Painter]'s thread, never while a key is pressed.
 */
object Glass {
    private fun colours(vararg c: Long) = IntArray(c.size) { c[it].toInt() }

    private val LIGHT = arrayOf(
        colours(0xffd9e0ea, 0xffc3ccda, 0xfff4f1fa, 0xffb9cbe4, 0xffe6dce6),
        colours(0xff9fdde6, 0xff5eafd6, 0xffd6f7e6, 0xff4f8fe0, 0xffa8f0e4),
        colours(0xffdcc4f2, 0xffb394e6, 0xffffd3e6, 0xff8e8cf0, 0xfff7b8de),
        colours(0xffffd0a6, 0xfff49a8a, 0xfffff0b8, 0xffe8729a, 0xffffb86e),
        colours(0xffc7e8b0, 0xff7cc69a, 0xfff6f7b4, 0xff4eb3a0, 0xffb6eb9c),
        colours(0xffd9e0ea, 0xffc3ccda, 0xfff4f1fa, 0xffb9cbe4, 0xffe6dce6),
        colours(0xffc9c6f0, 0xffe8a9b8, 0xffffe0cc, 0xff8fa0e6, 0xfff3b7a8),
        colours(0xfff9d3dc, 0xffeba3b6, 0xfffff0ec, 0xffdd86a8, 0xfff8c4c0),
        colours(0xfff3f0a8, 0xffbfdc6e, 0xfffffbd6, 0xff8cc76a, 0xffffd873),
        colours(0xffc6ccd4, 0xffa5aebb, 0xffe2e6eb, 0xff8e9aab, 0xffc9ced6),
        colours(0xff000000, 0xff000000, 0xff000000, 0xff000000, 0xff000000),
    )
    private val DARK = arrayOf(
        colours(0xff23272f, 0xff14171d, 0xff454c5e, 0xff1d2c45, 0xff3b3346),
        colours(0xff0c3547, 0xff071b33, 0xff13767f, 0xff1b3f96, 0xff0e5c6b),
        colours(0xff2e1d4d, 0xff170f30, 0xff7a3277, 0xff35339a, 0xff5b2670),
        colours(0xff4a2026, 0xff240f1c, 0xffa04a2a, 0xff6a1f4c, 0xff80342a),
        colours(0xff14382b, 0xff0a1f1e, 0xff4e7a2c, 0xff0f5e5c, 0xff2d6b3c),
        colours(0xff23272f, 0xff14171d, 0xff454c5e, 0xff1d2c45, 0xff3b3346),
        colours(0xff25244e, 0xff35182f, 0xff4b4aa0, 0xff7a3450, 0xff5e2e58),
        colours(0xff3f1a2a, 0xff220d18, 0xff8c3557, 0xff5b1f46, 0xff74303f),
        colours(0xff2c3412, 0xff161d0a, 0xff6f7a1c, 0xff2f5e25, 0xff7a5a14),
        colours(0xff2b3038, 0xff1b1f25, 0xff434b57, 0xff303844, 0xff3a4049),
        colours(0xff000000, 0xff000000, 0xff10131a, 0xff0b0e14, 0xff0e1016),
    )
    val ACCENT = colours(0xff3f6fd8, 0xff0b7fb5, 0xff7b4fd6, 0xffd6503f, 0xff1f8f63, 0xff3f6fd8, 0xff6a5bd0, 0xffc93f78,
        0xff6b8e1a, 0xff566274, 0xff3a414e, 0xff3f6fd8)
    private val LIGHTS = arrayOf(floatArrayOf(.12f, .1f, .55f), floatArrayOf(.88f, .55f, .6f), floatArrayOf(.38f, 1.02f, .55f))

    fun palette(s: Style): IntArray {
        if (s.scene != Prefs.SCENE_CUSTOM) return (if (s.dark) DARK else LIGHT)[s.scene]
        val a = s.hue1.toFloat()
        val b = s.hue2.toFloat()
        return if (s.dark) intArrayOf(hsv(a, .7f, .28f), hsv(b, .7f, .16f), hsv(a + 15, .7f, .5f), hsv(b, .7f, .48f),
            hsv((a + b) / 2, .6f, .4f))
        else intArrayOf(hsv(a, .32f, .94f), hsv(b, .42f, .86f), hsv(a + 20, .14f, 1f), hsv(b, .5f, .85f), hsv(a - 10, .28f, .98f))
    }

    /** Colour under the navigation bar, and behind a page whose glass is still being made. */
    fun baseColour(s: Style) = mix(palette(s)[0], palette(s)[1], .8f)

    fun hsv(hue: Float, s: Float, v: Float): Int {
        val h = ((hue % 360 + 360) % 360) / 60
        val i = h.toInt()
        val f = h - i
        val p = v * (1 - s); val q = v * (1 - s * f); val t = v * (1 - s * (1 - f))
        val (r, g, b) = when (i) {
            0 -> Triple(v, t, p); 1 -> Triple(q, v, p); 2 -> Triple(p, v, t)
            3 -> Triple(p, q, v); 4 -> Triple(t, p, v); else -> Triple(v, p, q)
        }
        return 0xff shl 24 or ((r * 255).toInt() shl 16) or ((g * 255).toInt() shl 8) or (b * 255).toInt()
    }

    fun mix(a: Int, b: Int, t: Float): Int {
        if (t <= 0) return a
        if (t >= 1) return b
        val m = (256 * t).toInt()
        val n = 256 - m
        return 0xff shl 24 or
            (((a shr 16 and 255) * n + (b shr 16 and 255) * m shr 8) shl 16) or
            (((a shr 8 and 255) * n + (b shr 8 and 255) * m shr 8) shl 8) or
            ((a and 255) * n + (b and 255) * m shr 8)
    }

    /** The backdrop, [w] by [h] pixels. */
    fun backdrop(w: Int, h: Int, s: Style): IntArray =
        if (s.scene == Prefs.SCENE_PHOTO && s.photo != null) photo(s.photo, w, h, s) else scene(w, h, s)

    private fun scene(w: Int, h: Int, s: Style): IntArray {
        val c = palette(s)
        val out = IntArray(w * h)
        val aspect = h.toFloat() / w
        val ripples = s.ripples && s.scene != Prefs.SCENE_BLACK
        val strength = if (s.dark) .1f else .34f
        for (y in 0 until h) {
            val v = y.toFloat() / h
            val base = mix(c[0], c[1], v)
            for (x in 0 until w) {
                val u = x.toFloat() / w
                var p = base
                for (i in 0..2) {
                    val l = LIGHTS[i]
                    val dx = u - l[0]
                    val dy = (v - l[1]) * aspect * 1.2f
                    val g = 1 - (dx * dx + dy * dy) / (l[2] * l[2])
                    if (g > 0) p = mix(p, c[i + 2], g * g * .95f)
                }
                if (ripples) {
                    val n = sin(sin(7 * v + u * 3) * 1.3f + 9 * u + 5 * v)
                    p = mix(p, -1, strength * n * n * n * n)
                }
                out[y * w + x] = p
            }
        }
        return out
    }

    private fun photo(b: Bitmap, w: Int, h: Int, s: Style): IntArray {
        val small = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val k = max(w.toFloat() / b.width, h.toFloat() / b.height)
        val bw = b.width * k; val bh = b.height * k
        Canvas(small).drawBitmap(b, null, RectF((w - bw) / 2, (h - bh) / 2, (w + bw) / 2, (h + bh) / 2),
            Paint(Paint.FILTER_BITMAP_FLAG))
        var px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        small.recycle()
        val r = (w * s.blur * .045f).roundToInt()
        if (r > 0) repeat(2) { px = blur(blur(px, w, h, r), h, w, r) }
        val veil = if (s.dark) 0xff0a0c12.toInt() else 0xfff2f4f8.toInt()
        for (i in px.indices) px[i] = mix(px[i], veil, s.dim * .9f)
        return px
    }

    /** One box blur along the rows, turned on its side so that a second pass does the columns. */
    private fun blur(a: IntArray, w: Int, h: Int, r: Int): IntArray {
        val out = IntArray(a.size)
        val n = r * 2 + 1
        for (y in 0 until h) {
            val row = y * w
            var cr = 0; var cg = 0; var cb = 0
            for (i in -r..r) {
                val p = a[row + i.coerceIn(0, w - 1)]
                cr += p shr 16 and 255; cg += p shr 8 and 255; cb += p and 255
            }
            for (x in 0 until w) {
                out[x * h + y] = 0xff shl 24 or (cr / n shl 16) or (cg / n shl 8) or cb / n
                val p = a[row + min(w - 1, x + r + 1)]
                val q = a[row + max(0, x - r)]
                cr += (p shr 16 and 255) - (q shr 16 and 255)
                cg += (p shr 8 and 255) - (q shr 8 and 255)
                cb += (p and 255) - (q and 255)
            }
        }
        return out
    }

    /** The finished picture of a page: backdrop, shadows, bent glass and the light on its edges. */
    fun layer(w: Int, h: Int, back: IntArray, bw: Int, bh: Int, keys: List<Key>, r: Float, dp: Float, s: Style): Bitmap {
        val glass = keys.filter { s.borders || it.style != KeyStyle.GLASS || it.code != KeyCode.CHAR }
        val k = bw.toFloat() / w
        val bent = back.copyOf()
        val dew = s.glass == Prefs.GLASS_DEWDROP
        if (dew) for (key in glass) dewdrop(back, bent, bw, bh, key.x * k, key.y * k, (key.x + key.w) * k,
            (key.y + key.h) * k, KeyboardLayout.radius(key, r) * k, 12 * dp * k, (4 + 44 * s.bend) * dp * k)
        val bentBitmap = Bitmap.createBitmap(bent, bw, bh, Bitmap.Config.ARGB_8888)
        val backBitmap = Bitmap.createBitmap(back, bw, bh, Bitmap.Config.ARGB_8888)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
        val all = RectF(0f, 0f, w.toFloat(), h.toFloat())
        c.drawBitmap(backBitmap, null, all, smooth)

        val shapes = Path()
        for (key in glass) KeyboardLayout.radius(key, r).let { shapes.addRoundRect(rect(key), it, it, Path.Direction.CW) }
        val outside = Path().apply {
            fillType = Path.FillType.EVEN_ODD
            addRect(all, Path.Direction.CW)
            addPath(shapes)
        }
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG)
        shadow.color = if (s.dark) 34 shl 24 else 18 shl 24 or 0x14203a
        c.save()
        c.clipPath(outside)
        for (key in glass) for (i in 0..3) {
            val spread = i * .8f * dp
            val q = rect(key)
            q.set(q.left - spread, q.top - spread + 1.6f * dp, q.right + spread, q.bottom + spread + 1.4f * dp)
            val rad = KeyboardLayout.radius(key, r) + spread
            c.drawRoundRect(q, rad, rad, shadow)
        }
        c.restore()
        if (dew) {
            c.save()
            c.clipPath(shapes)
            c.drawBitmap(bentBitmap, null, all, smooth)
            c.restore()
        }
        val light = if (dew) null else Optics(out, glass, r, dp, s).bend()
        for (key in glass) tint(c, rect(key), KeyboardLayout.radius(key, r), dp, s, key.style)
        light?.shine(c)
        bentBitmap.recycle()
        backBitmap.recycle()
        return out
    }

    private fun rect(k: Key) = RectF(k.x, k.y, k.x + k.w, k.y + k.h)

    /** The Dewdrop glass: a round bevel, straight out from the rim, with the slightest edge of colour. */
    private fun dewdrop(from: IntArray, to: IntArray, w: Int, h: Int, l: Float, t: Float, r: Float, b: Float,
                        radius: Float, edge: Float, bend: Float) {
        val cx = (l + r) / 2; val cy = (t + b) / 2
        val hx = (r - l) / 2 - radius; val hy = (b - t) / 2 - radius
        var y = max(0, t.toInt())
        while (y < min(h.toFloat(), b)) {
            var x = max(0, l.toInt())
            while (x < min(w.toFloat(), r)) {
                val dx = x + .5f - cx; val dy = y + .5f - cy
                val qx = abs(dx) - hx; val qy = abs(dy) - hy
                var nx: Float; var ny: Float; val inside: Float
                if (qx > 0 && qy > 0) {
                    val d = hypot(qx, qy)
                    nx = qx / d; ny = qy / d; inside = radius - d
                } else if (qx > qy) { nx = 1f; ny = 0f; inside = radius - qx
                } else { nx = 0f; ny = 1f; inside = radius - qy }
                if (inside >= 0) {
                    if (dx < 0) nx = -nx
                    if (dy < 0) ny = -ny
                    val e = if (inside < edge) 1 - inside / edge else 0f
                    val m = (1 - sqrt(1 - e * e)) * bend
                    val px = x - dx * .1f - nx * m; val py = y - dy * .1f - ny * m
                    val sx = nx * m * .16f; val sy = ny * m * .16f
                    // Red and blue bend a little differently, which gives the coloured edge of real glass.
                    to[y * w + x] = 0xff shl 24 or (at(from, w, h, px - sx, py - sy) and 0xff0000) or
                        (at(from, w, h, px, py) and 0xff00) or (at(from, w, h, px + sx, py + sy) and 0xff)
                }
                x++
            }
            y++
        }
    }

    private fun at(a: IntArray, w: Int, h: Int, x: Float, y: Float): Int {
        var i = abs(x.toInt()); var j = abs(y.toInt())
        if (i >= w) i = max(0, 2 * w - 2 - i)
        if (j >= h) j = max(0, 2 * h - 2 - j)
        return a[min(h - 1, j) * w + min(w - 1, i)]
    }

    private fun fade(c: Int, k: Float) = ((c ushr 24) * k).toInt() shl 24 or (c and 0xffffff)

    private fun tint(c: Canvas, q: RectF, r: Float, dp: Float, s: Style, style: KeyStyle) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val function = style == KeyStyle.FUNCTION
        var top: Int; var bottom: Int
        if (style == KeyStyle.ACCENT) {
            top = s.accentColor and 0xffffff or (0xd8 shl 24)
            bottom = s.accentColor and 0xffffff or (0xb8 shl 24)
        } else {
            if (s.dark) { top = if (function) 0x1cffffff else 0x38ffffff; bottom = if (function) 0x0effffff else 0x24ffffff }
            else { top = if (function) 0x5cffffff else 0xc4ffffff.toInt(); bottom = if (function) 0x38ffffff else 0x96ffffff.toInt() }
            if (s.clear < .5f) {
                val a = ((if (function) 205 else 235) * (1 - s.clear * 2)).toInt() shl 24
                p.color = a or if (s.dark) (if (function) 0x2b303a else 0x4a505d) else if (function) 0xcbd2dd else 0xffffff
                c.drawRoundRect(q, r, r, p)
            } else {
                val k = 1 - (s.clear - .5f) * 1.5f
                top = fade(top, k); bottom = fade(bottom, k)
            }
        }
        p.shader = LinearGradient(0f, q.top, 0f, q.bottom, top, bottom, Shader.TileMode.CLAMP)
        c.drawRoundRect(q, r, r, p)
        if (s.glass != Prefs.GLASS_DEWDROP) return      // its light is traced, see [Optics]
        val line = 1.1f * dp
        val edge = RectF(q.left + line / 2, q.top + line / 2, q.right - line / 2, q.bottom - line / 2)
        p.style = Paint.Style.STROKE
        p.strokeWidth = line
        val bright = if (s.dark) 0x9affffff.toInt() else -1
        val faint = if (s.dark) 0x10ffffff else 0x30ffffff
        val end = if (s.dark) 0x58ffffff else 0xd0ffffff.toInt()
        p.shader = LinearGradient(q.left, q.top, q.left + min(q.width(), q.height()) * .8f, q.bottom,
            intArrayOf(bright, faint, faint, end), floatArrayOf(0f, .42f, .6f, 1f), Shader.TileMode.CLAMP)
        c.drawRoundRect(edge, r - line / 2, r - line / 2, p)
    }
}
