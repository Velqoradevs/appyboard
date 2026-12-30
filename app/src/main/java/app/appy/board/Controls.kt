package app.appy.board

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.CompoundButton
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import kotlin.math.roundToInt

/** One of the line icons, on its own. */
@SuppressLint("ViewConstructor")
class IconView(context: Context, private val icon: Int, private val colour: Int, private val scale: Float = 1f) : View(context) {
    private val icons = Icons(resources.displayMetrics.density * scale)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onDraw(c: Canvas) = icons.draw(c, paint, Icon.TOOL, width / 2f, height / 2f, colour, tool = icon)
}

/** A switch with a clear glass thumb. */
@SuppressLint("ViewConstructor")
class GlassSwitch(context: Context, private val ui: Ui) : CompoundButton(context) {
    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp }
    private val box = RectF()
    private var at = 0f
    private var move: ValueAnimator? = null

    init {
        buttonDrawable = null
        background = null
        rim.shader = LinearGradient(0f, 0f, 34 * dp, 24 * dp, intArrayOf(-1, 0x20ffffff, 0x20ffffff, 0xb0ffffff.toInt()),
            floatArrayOf(0f, .38f, .66f, 1f), Shader.TileMode.CLAMP)
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension((62 * dp).roundToInt(), (30 * dp).roundToInt())

    override fun setChecked(on: Boolean) {
        if (on == isChecked) return
        super.setChecked(on)
        move?.cancel()
        if (!isAttachedToWindow) { at = if (on) 1f else 0f; return }
        move = ValueAnimator.ofFloat(at, if (on) 1f else 0f).apply {
            duration = 320
            interpolator = Dock.SPRING
            addUpdateListener { at = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDraw(c: Canvas) {
        val h = height.toFloat()
        paint.color = Glass.mix(Glass.mix(ui.card, 0xff000000.toInt() or ui.text, .2f), ui.accent, at)
        c.drawRoundRect(0f, 0f, width.toFloat(), h, h / 2, h / 2, paint)
        val x = 3 * dp + 22 * dp * at
        box.set(x, 3 * dp, x + 34 * dp, h - 3 * dp)
        paint.color = 0x66ffffff
        c.drawRoundRect(box, 12 * dp, 12 * dp, paint)
        paint.color = 0x33ffffff
        c.drawRoundRect(x + 2 * dp, 4 * dp, x + 32 * dp, 14 * dp, 6 * dp, 6 * dp, paint)
        c.save()
        c.translate(x, 3 * dp)
        box.set(dp / 2, dp / 2, 33.5f * dp, 23.5f * dp)
        c.drawRoundRect(box, 11.5f * dp, 11.5f * dp, rim)
        c.restore()
    }

    override fun getAccessibilityClassName(): CharSequence = Switch::class.java.name
}

/** Tells an ordinary SeekBar how to look; its behaviour and its TalkBack support stay Android's own. */
@SuppressLint("ViewConstructor")
class GlassSlider(context: Context, private val ui: Ui) : SeekBar(context) {
    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG)
    private var held = 0f
    private var grow: ValueAnimator? = null

    init {
        thumb = Blank((32 * dp).roundToInt(), (21 * dp).roundToInt())
        progressDrawable = Blank(0, 0)
        background = null
        splitTrack = false
        setPadding((16 * dp).roundToInt(), 0, (16 * dp).roundToInt(), 0)
        minimumHeight = (44 * dp).roundToInt()
    }

    override fun onDraw(c: Canvas) {
        val y = height / 2f
        val l = 0f; val r = width.toFloat()
        val x = 16 * dp + (width - 32 * dp) * progress / max.coerceAtLeast(1)
        paint.color = ui.tint(.14f)
        c.drawRoundRect(l, y - 2.5f * dp, r, y + 2.5f * dp, 2.5f * dp, 2.5f * dp, paint)
        paint.color = ui.accent
        c.drawRoundRect(l, y - 2.5f * dp, x, y + 2.5f * dp, 2.5f * dp, 2.5f * dp, paint)
        val w = 16 * dp * (1 + .22f * held); val h = 10.5f * dp * (1 + .22f * held)
        for (i in 4 downTo 1) {
            shade.color = 0x09000000
            c.drawRoundRect(x - w - i * dp * .6f, y - h - i * dp * .6f + dp, x + w + i * dp * .6f, y + h + i * dp * .6f + dp, h + i * dp, h + i * dp, shade)
        }
        paint.color = ((1 - .55f * held) * 255).toInt() shl 24 or 0xffffff
        c.drawRoundRect(x - w, y - h, x + w, y + h, h, h, paint)
        if (held > 0) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = dp
            paint.color = (held * 230).toInt() shl 24 or 0xffffff
            c.drawRoundRect(x - w + dp / 2, y - h + dp / 2, x + w - dp / 2, y + h - dp / 2, h, h, paint)
            paint.style = Paint.Style.FILL
        }
    }

    override fun setPressed(pressed: Boolean) {
        if (pressed != isPressed) {
            grow?.cancel()
            grow = ValueAnimator.ofFloat(held, if (pressed) 1f else 0f).apply { duration = 160; addUpdateListener { held = it.animatedValue as Float; invalidate() }; start() }
        }
        super.setPressed(pressed)
    }

    /** Gives the SeekBar its sizes and draws nothing. */
    private class Blank(private val w: Int, private val h: Int) : Drawable() {
        override fun getIntrinsicWidth() = w
        override fun getIntrinsicHeight() = h
        override fun draw(c: Canvas) {}
        override fun setAlpha(a: Int) {}
        override fun setColorFilter(f: ColorFilter?) {}
        @Deprecated("Android still requires it") override fun getOpacity() = PixelFormat.TRANSPARENT
    }
}

/** A segmented control: names in a capsule, with a thumb that slides to the chosen one. */
@SuppressLint("ViewConstructor")
class Segments(context: Context, private val ui: Ui, names: List<String>, chosen: Int, private val pick: (Int) -> Unit) : LinearLayout(context) {
    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var at = chosen.toFloat()
    private var now = chosen

    init {
        setWillNotDraw(false)
        names.forEachIndexed { i, n ->
            addView(object : TextView(context) {
                override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
                    super.onInitializeAccessibilityNodeInfo(info)
                    info.className = RadioButton::class.java.name
                    info.isCheckable = true
                    @Suppress("DEPRECATION") run { info.isChecked = i == now }
                }
            }.apply {
                text = n
                textSize = 14f
                maxLines = 1
                gravity = Gravity.CENTER
                setTextColor(if (i == chosen) ui.text else ui.dim)
                setOnClickListener { choose(i) }
            }, LayoutParams(0, (44 * dp).roundToInt(), 1f))
        }
    }

    private fun choose(i: Int) {
        if (i == now) return
        now = i
        for (k in 0 until childCount) (getChildAt(k) as TextView).setTextColor(if (k == i) ui.text else ui.dim)
        ValueAnimator.ofFloat(at, i.toFloat()).apply {
            duration = 340
            interpolator = Dock.SPRING
            addUpdateListener { at = it.animatedValue as Float; invalidate() }
            start()
        }
        pick(i)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat() / childCount
        val t = 4 * dp; val b = height - 4 * dp; val r = (b - t) / 2
        paint.color = ui.tint(.08f)
        c.drawRoundRect(0f, t, width.toFloat(), b, r, r, paint)
        paint.color = ui.tint(if (ui.dark) .17f else .11f)
        c.drawRoundRect(at * w + 3 * dp, t + 3 * dp, (at + 1) * w - 3 * dp, b - 3 * dp, r, r, paint)
    }
}
