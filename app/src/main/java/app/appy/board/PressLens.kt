/*
 * The optics are converted from liquid_glass_widgets, shaders/lens_content_warp.frag and lightweight_glass.frag, with the
 * values of IndicatorLensOptics (https://github.com/sdegenaar/liquid_glass_widgets), which were measured on Apple's own
 * lens. MIT License, Copyright (c) 2024-2026 Sebastian Degenaar. Rewritten from Flutter's GLSL to AGSL, with both layers
 * in one pass.
 */
package app.appy.board

import android.annotation.TargetApi
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader

/**
 * The bubble over a held key as a drop of liquid glass: it bends what is in it at the rim and splits it into colours.
 * Needs Android 13 and a hardware canvas. Everywhere else the view draws a simpler bubble.
 */
@TargetApi(33)
class PressLens(private val dp: Float) {
    private val shader = RuntimeShader(LENS)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var under: Bitmap? = null
    private var letter: Bitmap? = null
    private var shows: Any? = null

    /**
     * Draws the lens in [q]. [paintUnder] and [paintLetter] fill its two pictures, what lies behind the glass and what
     * lies on it, and are only called when [key] changes.
     */
    fun draw(c: Canvas, q: RectF, w: Int, h: Int, corner: Float, lift: Float, colour: Float, alpha: Float, key: Any,
             paintUnder: (Canvas, Float, Float) -> Unit, paintLetter: (Canvas, Float, Float) -> Unit) {
        if (key != shows || under?.width != w || under?.height != h) {
            val fits = under?.width == w && under?.height == h
            val a = under?.takeIf { fits } ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val b = letter?.takeIf { fits }?.also { it.eraseColor(0) } ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            under = a
            letter = b
            paintUnder(Canvas(a), w.toFloat(), h.toFloat())
            paintLetter(Canvas(b), w.toFloat(), h.toFloat())
            shader.setInputShader("under", BitmapShader(a, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
            shader.setInputShader("letter", BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
            shader.setFloatUniform("size", w.toFloat(), h.toFloat())
            shader.setFloatUniform("dpr", dp)
            shader.setFloatUniform("corner", corner / dp)
            shows = key
        }
        shader.setFloatUniform("lift", lift.coerceIn(0f, 1f))
        shader.setFloatUniform("colour", colour)
        paint.shader = shader
        paint.alpha = (alpha * 255).toInt()
        c.save()
        c.translate(q.left, q.top)
        c.scale(q.width() / w, q.height() / h)
        c.drawRoundRect(0f, 0f, w.toFloat(), h.toFloat(), corner, corner, paint)
        c.restore()
    }

    private companion object {
        const val LENS = """
uniform shader under;
uniform shader letter;
uniform float2 size;     // px
uniform float dpr;
uniform float corner;    // dp
uniform float lift;      // 0 flat, 1 a lens
uniform float colour;    // how far the light splits, 1 as Apple does it

// Measured on Apple's lens, in points: the content is pushed 17.5 inward over a band of 11.2, the page behind it 9
// outward over 36, and red and blue part by 1.7 over a band of 8.8 on a lens this high.
const float2 CONTENT = float2(-17.5, 11.2);
const float2 BEHIND = float2(9.0, 36.0);
const float2 SPLIT = float2(1.7, 8.8);

// A dome with its infinite slope at the rim eased.
float dome(float d, float band) {
    float t = clamp(1.0 - d / band, 0.0, 1.0);
    return (1.0198039 - sqrt(1.04 - t * t)) / 0.8198039;
}

half4 main(float2 xy) {
    float2 halves = size / dpr * 0.5;
    float2 p = xy / dpr - halves;
    float2 a = abs(p) - (halves - corner);
    float2 past = max(a, float2(0.0));
    float reach = length(past);
    float d = max(0.0, corner - reach - min(max(a.x, a.y), 0.0));
    float2 side = float2(p.x >= 0.0 ? 1.0 : -1.0, p.y >= 0.0 ? 1.0 : -1.0);
    float2 rim = (a.x > 0.0 && a.y > 0.0) ? past / max(reach, 1e-4) * side
               : (a.x > a.y ? float2(side.x, 0.0) : float2(0.0, side.y));
    float2 oval = normalize(p / (halves * halves) + 1e-6);
    float2 n = normalize(mix(rim, oval, 0.5) + 1e-6);

    float2 atLetter = p + n * (CONTENT.x * dome(d, CONTENT.y) * lift);
    float2 atUnder = p + n * (BEHIND.x * dome(d, BEHIND.y) * lift);

    // Five overlapping steps through the spectrum, along the position's own (y, x).
    float2 way = normalize(float2(p.y / halves.y, p.x / halves.x) + 1e-5);
    float2 spread = way * colour * lift * (SPLIT.x * clamp(1.0 - d / SPLIT.y, 0.0, 1.0) + 0.42) * 0.85;
    float3 seen = float3(0.0);
    for (int i = 0; i < 5; i++) {
        float t = float(i) * 0.5 - 1.0;
        float3 w = max(float3(0.0), float3(1.0) - abs(float3(t) - float3(1.0, 0.0, -1.0)) / 1.2);
        half4 on = letter.eval(clamp((atLetter + spread * t + halves) * dpr, float2(0.5), size - 0.5));
        half4 back = under.eval(clamp((atUnder + spread * t * 2.0 + halves) * dpr, float2(0.5), size - 0.5));
        seen += (float3(on.rgb) + float3(back.rgb) * (1.0 - float(on.a))) * w;
    }
    seen *= float3(0.57142857, 0.4, 0.57142857);

    // Clear glass lifts what is behind it a little, and is lit from above: a soft lobe at the top, a weaker one below.
    float luma = dot(seen, float3(0.2126, 0.7152, 0.0722));
    seen += (0.126 - 0.043 * luma) * 0.6 * lift;
    float up = max(-rim.y, 0.0);
    float down = max(rim.y, 0.0);
    float lobe = up * up * up + 0.85 * down * down * down;
    float inset = max(d - 0.75, 0.0);
    seen += lift * lobe * (0.26 * exp(-inset / 1.5) + 0.09 * exp(-inset / 5.5));
    // The hairline, its colours a little apart.
    float3 at = float3(d) - float3(0.36, 0.36 + 0.36 * colour, 0.36 + 0.72 * colour);
    seen = mix(seen, float3(1.0), lift * (0.34 + 0.42 * lobe) * exp(-(at / 0.40) * (at / 0.40)));
    return half4(half3(clamp(seen, 0.0, 1.0)), 1.0);
}
"""
    }
}
