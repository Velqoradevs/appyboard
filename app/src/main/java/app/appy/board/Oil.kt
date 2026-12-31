package app.appy.board

import android.annotation.TargetApi
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.os.Build
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A drop of oil under the finger: a thin film runs out over the keys, its colours drifting with its thickness, and dries
 * away. From Android 13 the phone's graphics chip works it out for every frame; before that a painted film turns and spreads.
 * No drawing here makes garbage.
 */
class Oil(private val dp: Float) {
    private val x = FloatArray(DROPS); private val y = FloatArray(DROPS)
    private val at = LongArray(DROPS); private val reach = FloatArray(DROPS); private val seed = FloatArray(DROPS)
    private var next = 0
    private var size = 1f
    private var dark = true
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val matrix = Matrix()
    private val film: Any? by lazy { if (Build.VERSION.SDK_INT >= 33) Film() else null }
    private val painted: Bitmap by lazy { paintFilm((72 * dp).roundToInt()) }
    var on = false; private set

    fun set(s: Style) {
        on = s.effect == Effects.OIL
        size = .65f + s.effectSize * .7f
        strength = .55f + s.effectAmount * .45f
        dark = s.dark
        if (!on) at.fill(0)
    }
    private var strength = 1f

    fun drop(px: Float, py: Float, now: Long, few: Boolean = false) {
        if (!on) return
        val i = next
        next = (next + 1) % DROPS
        x[i] = px; y[i] = py; at[i] = now
        reach[i] = (if (few) 46 else 88) * dp * size
        seed[i] = (now % 977) * .137f + i * 3.1f
    }

    fun wet(now: Long): Boolean {
        if (on) for (i in 0 until DROPS) if (at[i] != 0L && now - at[i] < LIFE) return true
        return false
    }

    /** Draws every drop. The caller keeps it on the keys. */
    fun draw(c: Canvas, now: Long) {
        if (!on) return
        for (i in 0 until DROPS) {
            val age = now - at[i]
            if (at[i] == 0L || age < 0 || age >= LIFE) continue
            val t = age / LIFE.toFloat()
            // Runs out fast, then slower and slower; the last third it thins away.
            val spread = 1 - (1 - min(1f, t * 1.9f)).let { it * it * it }
            val alpha = strength * min(1f, age / 60f) * if (t < .55f) 1f else ((1 - t) / .45f).let { it * it * (3 - 2 * it) }
            val r = reach[i]
            if (Build.VERSION.SDK_INT >= 33 && c.isHardwareAccelerated) {
                (film as Film).draw(c, x[i], y[i], r, spread, age / 1000f, seed[i], alpha, dark)
            } else {
                val f = 2 * r * (.25f + .75f * spread) / painted.width
                matrix.setTranslate(-painted.width / 2f, -painted.height / 2f)
                matrix.postScale(f, f * .92f)
                matrix.postRotate(seed[i] * 57 + age * .035f)
                matrix.postTranslate(x[i], y[i])
                paint.alpha = (alpha * 255).toInt()
                c.drawBitmap(painted, matrix, paint)
            }
        }
    }

    @TargetApi(33)
    private class Film {
        private val shader = RuntimeShader(FILM)
        private val paint = Paint()
        fun draw(c: Canvas, x: Float, y: Float, r: Float, spread: Float, time: Float, seed: Float, alpha: Float, dark: Boolean) {
            shader.setFloatUniform("at", x, y)
            shader.setFloatUniform("size", r)
            shader.setFloatUniform("spread", spread)
            shader.setFloatUniform("time", time)
            shader.setFloatUniform("seed", seed)
            shader.setFloatUniform("alpha", alpha)
            shader.setFloatUniform("night", if (dark) 1f else 0f)
            paint.shader = shader
            c.drawRect(x - r, y - r, x + r, y + r, paint)
        }
    }

    private companion object {
        const val DROPS = 7
        const val LIFE = 1500L

        /** The same film as below, painted once for older phones. */
        fun paintFilm(n: Int): Bitmap {
            fun frac(v: Float) = v - floor(v)
            fun hash(x: Float, y: Float): Float { val a = frac(x * .1031f) + 33.33f * frac(y * .1099f); return frac(frac(a * 13.37f + x * .7131f) * (y * .3719f + 17.17f)) }
            fun noise(x: Float, y: Float): Float {
                val ix = floor(x); val iy = floor(y); val fx = x - ix; val fy = y - iy
                val u = fx * fx * (3 - 2 * fx); val v = fy * fy * (3 - 2 * fy)
                val a = hash(ix, iy) + (hash(ix + 1, iy) - hash(ix, iy)) * u
                val b = hash(ix, iy + 1) + (hash(ix + 1, iy + 1) - hash(ix, iy + 1)) * u
                return a + (b - a) * v
            }
            val out = IntArray(n * n)
            for (j in 0 until n) for (i in 0 until n) {
                val px = i * 2f / n - 1; val py = j * 2f / n - 1
                val d = hypot(px, py)
                val wx = noise(px * 2.2f + 7, py * 2.2f + 3); val wy = noise(px * 2.2f + 12, py * 2.2f + 9)
                val f = noise(px * 2.8f + wx * 2.4f + 4, py * 2.8f + wy * 2.4f + 1)
                val edge = .98f - .32f * noise(px * 1.6f + 20, py * 1.6f + 20)
                val mask = ((edge - d) / .3f).coerceIn(0f, 1f)
                val thick = f * 1.9f + wx * .9f + d * .8f
                fun band(k: Float, o: Float, mid: Float, far: Float) = ((mid + far * cos(2 * PI.toFloat() * (thick * k + o))) * 255).toInt().coerceIn(0, 255)
                out[j * n + i] = Color.argb((mask * mask * (3 - 2 * mask) * 175).toInt(), band(.92f, 0f, .56f, .42f), band(1f, .17f, .47f, .33f), band(1.1f, .42f, .6f, .38f))
            }
            return Bitmap.createBitmap(out, n, n, Bitmap.Config.ARGB_8888)
        }

        const val FILM = """
uniform float2 at;
uniform float size;
uniform float spread;
uniform float time;
uniform float seed;
uniform float alpha;
uniform float night;

float hash(float2 p) {
    float3 q = fract(float3(p.xyx) * 0.1031);
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}
float noise(float2 p) {
    float2 i = floor(p); float2 f = p - i;
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + float2(1.0, 0.0)), f.x), mix(hash(i + float2(0.0, 1.0)), hash(i + float2(1.0, 1.0)), f.x), f.y);
}
half4 main(float2 xy) {
    float2 p = (xy - at) / size;
    float d = length(p);
    float2 way = p / max(d, 0.001);
    // The rim of a puddle: never a circle, and always creeping.
    float rim = spread * (0.62 + 0.38 * noise(way * 1.35 + seed + time * 0.45));
    float mask = smoothstep(rim, rim - 0.26 * (0.4 + 0.6 * spread), d);
    if (mask <= 0.0) return half4(0.0);
    // The film flows in itself, so its thickness is stirred twice.
    float2 q = p * 2.1 + seed;
    float2 w = float2(noise(q + time * 0.55), noise(q + 5.2 - time * 0.48));
    float f = noise(q * 1.35 + w * 2.6 - time * 0.3);
    float thick = f * 1.9 + w.x * 0.9 + d * 0.8 - time * 0.32;
    // Red, green and blue fade in and out at nearly the same thickness: gold, rose, violet, teal, and never plain green.
    float3 bands = float3(0.56, 0.47, 0.60) + float3(0.42, 0.33, 0.38) * cos(6.2831853 * (thick * float3(0.92, 1.0, 1.1) + float3(0.0, 0.17, 0.42)));
    bands = mix(float3(dot(bands, float3(0.3, 0.5, 0.2))), bands, 0.92);
    // Dark where it is thinnest, with a soft light lying on the folds.
    float fold = smoothstep(0.62, 0.92, noise(q * 1.9 + w * 3.1 + time * 0.4));
    float3 col = mix(bands, bands * bands * 1.1, 0.6 * night) + fold * (night > 0.5 ? 0.22 : 0.34);
    float thin = 0.62 + 0.38 * smoothstep(0.15, 0.6, f);
    float a = mask * thin * alpha * (night > 0.5 ? 0.80 : 0.68);
    return half4(half3(clamp(col, 0.0, 1.0) * a), a);
}
"""
    }
}
