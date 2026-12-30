package app.appy.board

import android.annotation.TargetApi
import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RecordingCanvas
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.view.View
import android.widget.FrameLayout
import kotlin.math.abs
import kotlin.math.roundToInt

/** The colours of the app's own screens. */
class Ui(val dark: Boolean) {
    val page = if (dark) 0xff000000.toInt() else 0xffffffff.toInt()
    val card = if (dark) 0xff1c1c1e.toInt() else 0xfff2f2f7.toInt()
    val text = if (dark) -1 else 0xff000000.toInt()
    val dim = if (dark) 0x99ebebf5.toInt() else 0x993c3c43.toInt()
    val line = if (dark) 0x33ffffff else 0x1f000000
    val accent = if (dark) 0xffff375f.toInt() else 0xffff2d55.toInt()
    fun tint(alpha: Float) = (alpha * 255).toInt() shl 24 or (text and 0xffffff)
}

/**
 * Holds a page and the glass that floats over it. The page is recorded once and shown three times: as itself, bent and
 * blurred inside each pane, and inside the lens. All of it is done by the graphics chip, and only when something moved.
 */
class GlassRoot(context: Context, private val ui: Ui, private val page: View) : FrameLayout(context) {
    private class Pane(val view: View) { var node: RenderNode? = null; var shader: RuntimeShader? = null; var w = 0; var h = 0 }

    private val dp = resources.displayMetrics.density
    private val panes = ArrayList<Pane>()
    private var dock: Dock? = null
    private val plain = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()
    private val weak = (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).isLowRamDevice
    private val blurs = Build.VERSION.SDK_INT >= 31 && !weak
    private val bends = Build.VERSION.SDK_INT >= 33 && !weak
    private var pageNode: RenderNode? = null
    private var lensNode: RenderNode? = null
    private var lensShader: RuntimeShader? = null
    private var lensW = 0; private var lensH = 0
    private val pad = (14 * dp).roundToInt()
    private val shadowPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    /**
     * A capsule's soft shadow, blurred once at a quarter of the size and then only stretched. Blurring it afresh in every
     * frame was the dearest part of moving the bar.
     */
    private inner class Shade(private val blur: Float, private val down: Float, private val alpha: Int) {
        private var picture: Bitmap? = null
        private var w = 0; private var h = 0
        private val room = blur * 2 + down

        /** Around the middle of the canvas, for a capsule [cw] by [ch]. */
        fun draw(c: Canvas, cw: Int, ch: Int, strength: Float) {
            if (picture == null || w != cw || h != ch) { w = cw; h = ch; picture = paint() }
            shadowPaint.alpha = (255 * strength).toInt()
            box.set(-w / 2f - room, -h / 2f - room, w / 2f + room, h / 2f + room)
            c.drawBitmap(picture!!, null, box, shadowPaint)
        }

        private fun paint(): Bitmap {
            val b = Bitmap.createBitmap(((w + 2 * room) / 4).roundToInt(), ((h + 2 * room) / 4).roundToInt(), Bitmap.Config.ARGB_8888)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.color = alpha shl 24
            p.maskFilter = BlurMaskFilter(blur / 4 / 2, BlurMaskFilter.Blur.NORMAL)
            val e = room / 4; val y = down / 4
            Canvas(b).drawRoundRect(e, e + y, e + w / 4f, e + y + h / 4f, h / 8f, h / 8f, p)
            return b
        }
    }
    private val shades = HashMap<Pane, Shade>()
    private val lensShade = Shade(12 * dp, 4 * dp, 26)

    init {
        setBackgroundColor(ui.page)
        clipChildren = false
        addView(page, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    /** Gives [v], already a child, a pane of glass behind it. */
    fun glassBehind(v: View) { panes += Pane(v); if (v is Dock) dock = v }

    override fun dispatchDraw(c: Canvas) {
        if (blurs && c.isHardwareAccelerated) drawGlass(c) else drawTinted(c)
    }

    /** Phones without the effects get a nearly solid pill, which costs nothing. */
    private fun drawTinted(c: Canvas) {
        drawChild(c, page, drawingTime)
        for (p in panes) if (p.view.visibility == View.VISIBLE) {
            val v = p.view
            box.set(v.x, v.y, v.x + v.width, v.y + v.height)
            plain.style = Paint.Style.FILL
            plain.color = 0xf2000000.toInt() or (ui.card and 0xffffff)
            c.drawRoundRect(box, v.height / 2f, v.height / 2f, plain)
            hairline(c)
            drawChild(c, v, drawingTime)
        }
    }

    private fun hairline(c: Canvas) {
        plain.style = Paint.Style.STROKE
        plain.strokeWidth = .7f * dp
        plain.color = ui.line
        c.drawRoundRect(box, box.height() / 2, box.height() / 2, plain)
    }

    @TargetApi(31)
    private fun drawGlass(c: Canvas) {
        val whole = pageNode ?: RenderNode("page").also { pageNode = it }
        whole.setPosition(0, 0, width, height)
        whole.beginRecording().let { it.drawColor(ui.page); drawChild(it, page, drawingTime) }
        whole.endRecording()
        c.drawRenderNode(whole)
        for (p in panes) if (p.view.visibility == View.VISIBLE && p.view.width > 0) {
            val d = p.view as? Dock
            if (d != null && bends && (abs(d.bend) > dp || abs(d.stretch) > dp)) drawBent(c, d) { drawPane(it, p, whole); drawLifted(it, whole, d) }
            else { drawPane(c, p, whole); if (d != null) drawLifted(c, whole, d) }
        }
    }

    private fun drawLifted(c: Canvas, whole: RenderNode, d: Dock) { if (bends && d.lift > .004f) drawLens(c, whole, d) }

    private var bentNode: RenderNode? = null
    private var bentShader: RuntimeShader? = null

    /**
     * The whole bar, glass, tabs and lens together, on a sheet of rubber: it sags where the finger presses, gets thinner as it
     * is drawn out, and wobbles when let go. Only made while the bar is out of shape.
     */
    @TargetApi(33)
    private inline fun drawBent(c: Canvas, d: Dock, draw: (Canvas) -> Unit) {
        val m = (46 * dp).roundToInt()
        val l = d.left - m; val t = d.top - m
        val w = d.width + 2 * m; val h = d.height + 2 * m
        val n = bentNode ?: RenderNode("bent").also { bentNode = it }
        val s = bentShader ?: RuntimeShader(RUBBER).also { bentShader = it }
        n.setPosition(l, t, l + w, t + h)
        s.setFloatUniform("size", w.toFloat(), h.toFloat())
        s.setFloatUniform("at", d.bendAt + m)
        s.setFloatUniform("bend", d.bend)
        s.setFloatUniform("stretch", d.stretch)
        s.setFloatUniform("edge", m.toFloat(), (w - m).toFloat())
        n.setRenderEffect(RenderEffect.createRuntimeShaderEffect(s, "content"))
        val r = n.beginRecording()
        r.translate(-l.toFloat(), -t.toFloat())
        draw(r)
        n.endRecording()
        c.drawRenderNode(n)
    }

    @TargetApi(31)
    private fun drawPane(c: Canvas, p: Pane, whole: RenderNode) {
        val v = p.view
        val s = if (v is Dock) v.swell else v.scaleX
        val lean = if (v is Dock) v.lean else 0f
        // The soft shadow the pane throws on the page.
        c.save()
        c.translate(v.x + lean + v.width / 2f, v.y + v.height / 2f)
        c.scale(s, s)
        shades.getOrPut(p) { Shade(14 * dp, 14 * dp / 6, 31) }.draw(c, v.width, v.height, 1f)
        c.restore()

        val l = v.left; val t = v.top
        val n = p.node ?: RenderNode("pane").also { p.node = it }
        if (p.w != v.width || p.h != v.height) { p.w = v.width; p.h = v.height; dress(p, n) }
        // Recorded a little larger than it shows, so the blur has something to take in at the edges.
        n.setPosition(l - pad, t - pad, l + v.width + pad, t + v.height + pad)
        n.translationX = lean
        n.scaleX = s; n.scaleY = s
        record(n, l - pad + lean, (t - pad).toFloat(), s, s) { (it as RecordingCanvas).drawRenderNode(whole) }
        c.drawRenderNode(n)
        if (!bends) {
            box.set(l + lean, t.toFloat(), l + lean + v.width, t.toFloat() + v.height)
            plain.style = Paint.Style.FILL
            plain.color = if (ui.dark) 0xd1141416.toInt() else 0xe6fafafa.toInt()
            c.drawRoundRect(box, v.height / 2f, v.height / 2f, plain)
            hairline(c)
        }
        drawChild(c, v, drawingTime)
    }

    /** Records what lies on the screen under [n], which is drawn swollen by [sx], [sy]: things stay where they are. */
    @TargetApi(31)
    private inline fun record(n: RenderNode, l: Float, t: Float, sx: Float, sy: Float, draw: (Canvas) -> Unit) {
        val r = n.beginRecording()
        r.scale(1 / sx, 1 / sy, n.width / 2f, n.height / 2f)
        r.translate(-l, -t)
        draw(r)
        n.endRecording()
    }

    @TargetApi(31)
    private fun dress(p: Pane, n: RenderNode) {
        n.setOutline(Outline().apply { setRoundRect(pad, pad, pad + p.w, pad + p.h, p.h / 2f) })
        n.clipToOutline = true
        val blur = RenderEffect.createBlurEffect(BLUR * dp, BLUR * dp, Shader.TileMode.CLAMP)
        if (Build.VERSION.SDK_INT < 33) { n.setRenderEffect(blur); return }
        val s = RuntimeShader(MeasuredGlass.BAR)
        s.setFloatUniform("size", p.w.toFloat(), p.h.toFloat())
        s.setFloatUniform("offset", -pad.toFloat(), -pad.toFloat())
        s.setFloatUniform("dpr", dp)
        s.setFloatUniform("warp", 8f, -32f, 1f)
        s.setFloatUniform("light", if (ui.dark) 0f else 1f)
        s.setFloatUniform("open", 1f)
        s.setFloatUniform("chroma", 1f)
        s.setFloatUniform("rim", 1f)
        s.setFloatUniform("sun", .70710678f, .70710678f)
        s.setFloatUniform("corner", 0f)
        n.setRenderEffect(RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(s, "content"), blur))
    }

    /**
     * The lifted bubble. It looks at the page, the pill, and the tabs once more in the accent colour and a little larger,
     * and it swells and stretches as it moves.
     */
    @TargetApi(33)
    private fun drawLens(c: Canvas, whole: RenderNode, d: Dock) {
        d.bubble(box)
        val w = box.width().roundToInt(); val h = box.height().roundToInt()
        val l = d.x + box.left + d.lean; val t = d.y + box.top
        val n = lensNode ?: RenderNode("lens").also { lensNode = it; it.clipToOutline = true }
        val s = lensShader ?: RuntimeShader(MeasuredGlass.LENS).also { lensShader = it }
        if (w != lensW || h != lensH) {
            lensW = w; lensH = h
            n.setOutline(Outline().apply { setRoundRect(0, 0, w, h, h / 2f) })
            s.setFloatUniform("size", w.toFloat(), h.toFloat())
            s.setFloatUniform("offset", 0f, 0f)
            s.setFloatUniform("dpr", dp)
            s.setFloatUniform("strength", 1f)
        }
        val x = l.roundToInt(); val y = t.roundToInt()
        val sx = d.stretchX; val sy = d.stretchY

        c.save()
        c.translate(l + w / 2f, t + h / 2f)
        c.scale(sx, sy)
        lensShade.draw(c, w, h, d.lift)
        box.set(-w / 2f, -h / 2f, w / 2f, h / 2f)
        c.restore()

        s.setFloatUniform("lift", d.lift)
        n.setRenderEffect(RenderEffect.createRuntimeShaderEffect(s, "content"))
        n.setPosition(x, y, x + w, y + h)
        n.scaleX = sx; n.scaleY = sy
        record(n, x.toFloat(), y.toFloat(), sx, sy) { r ->
            (r as RecordingCanvas).drawRenderNode(whole)
            panes.first { it.view === d }.node?.let(r::drawRenderNode)
            r.translate(d.x + d.lean, d.y)
            d.drawTabs(r, 1 + .16f * d.lift, true)
        }
        c.drawRenderNode(n)

        // The dark inside its rim, and the breath of shade over it.
        c.save()
        c.translate(l + w / 2f, t + h / 2f)
        c.scale(sx, sy)
        plain.style = Paint.Style.FILL
        plain.color = ui.tint(.10f * (1 - d.lift))   // the flat bubble it rises from and sinks back into
        c.drawRoundRect(box, h / 2f, h / 2f, plain)
        plain.color = (8 * d.lift).toInt() shl 24
        c.drawRoundRect(box, h / 2f, h / 2f, plain)
        plain.style = Paint.Style.STROKE
        for (i in 0 until 8) {
            plain.strokeWidth = dp * 1.05f
            plain.color = (4.5f * (8 - i) * d.lift * .55f).toInt() shl 24
            val q = (i + .5f) * dp
            c.drawRoundRect(-w / 2f + q, -h / 2f + q, w / 2f - q, h / 2f - q, h / 2f - q, h / 2f - q, plain)
        }
        c.restore()
    }

    private companion object {
        const val BLUR = 4.9f
        const val RUBBER = """
uniform shader content;
uniform float2 size;
uniform float at;
uniform float bend;
uniform float stretch;
uniform float2 edge;

half4 main(float2 xy) {
    float mid = size.y * 0.5;
    float span = edge.y - edge.x;
    // Drawn out to one side, the other end stays where it is.
    float from = stretch >= 0.0 ? edge.x : edge.y;
    float longer = 1.0 + abs(stretch) / span;
    float x = from + (xy.x - from) / longer;
    float away = (x - at) / (span * 0.34);
    float sag = exp(-away * away);
    // The ends lift a little when the middle goes down, as a held ruler's do.
    float y = xy.y - bend * (sag - 0.16);
    float thin = 1.0 + 0.55 * abs(stretch) / size.y + 0.35 * abs(bend) / size.y * sag;
    return content.eval(float2(x, mid + (y - mid) * thin));
}
"""
    }
}
