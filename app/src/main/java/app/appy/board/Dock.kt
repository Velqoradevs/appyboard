package app.appy.board

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.Button
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sqrt

/**
 * The floating pill, moving as Appy Music's does (its springs come from AndroidLiquidGlass by Kyant, Apache-2.0). A tap
 * slides the flat bubble to a tab; it rises into a lens only when a finger slides along the bar. [GlassRoot] draws the glass.
 */
@SuppressLint("ViewConstructor")
class Dock(context: Context, private val ui: Ui, private val tabs: List<Tab>, private val redraw: () -> Unit,
           private val pick: (Int) -> Unit) : FrameLayout(context) {
    class Tab(val name: String, val icon: Int)

    private val dp = resources.displayMetrics.density
    private val icons = Icons(dp)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 10.5f * resources.displayMetrics.scaledDensity().coerceAtMost(dp * 1.2f)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val box = RectF()

    var selected = 0; private set

    // The springs of Appy Music's bar.
    private val at = Spring(0f)
    private val rise = Spring(0f, 1f, 668f)
    private val wide = Spring(1f, .82f, 280f)
    private val tall = Spring(1f, .85f, 280f)
    private val speed = Spring(0f, .5f, 300f)
    private val pull = Spring(0f, 1f, 300f)
    private val dip = Spring(0f, .62f, 380f)
    private val reach = Spring(0f, .70f, 340f)
    private val springs = listOf(at, rise, wide, tall, speed, pull, dip, reach)

    /** How far the bar sags at [bendAt], in pixels; it swings back past straight when let go. */
    val bend get() = dip.value
    var bendAt = 0f; private set
    /** How far it is drawn out past its end, in pixels: right is positive. */
    val stretch get() = reach.value
    private var downY = 0f

    /** 0 flat on the bar, 1 a lifted lens. */
    val lift get() = rise.value.coerceIn(0f, 1f)
    /** How much the whole pill grows while the bubble is up. */
    val swell get() = 1 + 14 * dp / max(1, width) * lift
    /** How far the pill leans after the finger. */
    val lean: Float get() {
        val f = (pull.value / max(1, width)).coerceIn(-1f, 1f)
        return 4 * dp * sign(f) * (1 - (1 - abs(f)) * (1 - abs(f)))
    }
    val stretchX get() = wide.value / (1 - (speed.value / 10 * .35f).coerceIn(-.09f, .09f))
    val stretchY get() = tall.value * (1 - (speed.value / 10 * .12f).coerceIn(-.09f, .09f))

    private var downX = 0f
    private var sliding = false
    private var settling = false
    private var lastAt = 0f
    private var last = 0L
    private var ticking = false
    private val slide = 14 * dp

    private val tick = object : Runnable {
        override fun run() {
            val now = SystemClock.uptimeMillis()
            val dt = ((now - last) / 1000f).coerceIn(.001f, .05f)
            last = now
            at.step(dt)
            // The bubble stretches with its own speed, measured over the whole bar.
            if (sliding) speed.target = (at.value - lastAt) / dt / max(1, tabs.size - 1)
            lastAt = at.value
            for (i in 1 until springs.size) springs[i].step(dt)
            // Let go, it first arrives and only then sinks back into the bar.
            if (settling && abs(at.value - at.target) < (tabs.size - 1) * .025f) { settling = false; drop() }
            changed()
            if (sliding || settling || springs.any { !it.still }) postOnAnimation(this) else ticking = false
        }
    }

    private fun run() {
        if (ticking) return
        ticking = true
        last = SystemClock.uptimeMillis() - 16
        postOnAnimation(tick)
    }

    private fun raise() { rise.target = 1f; wide.target = SWELL; tall.target = SWELL }
    private fun drop() { rise.target = 0f; wide.target = 1f; tall.target = 1f }

    init {
        setWillNotDraw(false)
        // Invisible buttons over the drawn tabs, so TalkBack, a keyboard and a switch can use the bar.
        tabs.forEachIndexed { i, t ->
            addView(object : View(context) {
                override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
                    super.onInitializeAccessibilityNodeInfo(info)
                    info.className = Button::class.java.name
                    info.isSelected = i == selected
                }
                override fun performAccessibilityAction(action: Int, args: Bundle?): Boolean {
                    if (action != AccessibilityNodeInfo.ACTION_CLICK) return super.performAccessibilityAction(action, args)
                    choose(i); return true
                }
            }.apply {
                contentDescription = t.name
                isFocusable = true
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
                setOnKeyListener { _, code, e ->
                    val enter = code == android.view.KeyEvent.KEYCODE_ENTER || code == android.view.KeyEvent.KEYCODE_DPAD_CENTER
                    if (enter && e.action == android.view.KeyEvent.ACTION_UP) choose(i)
                    enter
                }
            })
        }
    }

    private fun cell() = (width - 8 * dp) / tabs.size

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = cell()
        for (i in 0 until childCount) getChildAt(i).layout((4 * dp + i * w).roundToInt(), 0, (4 * dp + (i + 1) * w).roundToInt(), height)
    }

    fun bubble(into: RectF) {
        val x = 4 * dp + at.value * cell()
        into.set(x, 4 * dp, x + cell(), height - 4 * dp)
    }

    override fun onDraw(c: Canvas) {
        c.save()
        c.translate(lean, 0f)
        c.scale(swell, swell, width / 2f, height / 2f)
        if (lift < .004f || Build.VERSION.SDK_INT < 33) {
            bubble(box)
            fill.color = ui.tint(.10f)
            c.drawRoundRect(box, box.height() / 2, box.height() / 2, fill)
        }
        drawTabs(c, 1f, false)
        c.restore()
    }

    fun drawTabs(c: Canvas, scale: Float, lit: Boolean) {
        for (i in tabs.indices) {
            val x = 4 * dp + (i + .5f) * cell()
            val colour = if (lit || i == selected) ui.accent else ui.text
            c.save()
            c.scale(scale, scale, x, height / 2f)
            icons.draw(c, line, Icon.TOOL, x, height / 2f - 7.5f * dp, colour, filled = true, tool = tabs[i].icon)
            label.color = colour
            c.drawText(tabs[i].name, x, height / 2f + 18 * dp, label)
            c.restore()
        }
    }

    /** Follows [d] at first and then ever less, never past [most]. */
    private fun soft(d: Float, most: Float) = sign(d) * most * (1 - exp(-abs(d) / (most * 2.2f)))

    private fun changed() { invalidate(); redraw() }

    fun choose(i: Int) {
        selected = i
        at.set(i.toFloat(), .96f, 335f)
        run()
        pick(i)
    }

    /** Shows [i] as chosen without a slide, when the screen is first built. */
    fun start(i: Int) { selected = i; at.jump(i.toFloat()); changed() }

    override fun onInterceptTouchEvent(e: MotionEvent) = true

    @SuppressLint("ClickableViewAccessibility") // the tabs themselves are clickable for TalkBack, see init
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val under = ((e.x - 4 * dp) / cell() - .5f).coerceIn(0f, tabs.size - 1f)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; sliding = false
                // Even a tap makes the bar give a little where it is touched.
                bendAt = e.x
                dip.target = 1f * dp
                if (motionOn()) dip.push(45 * dp)
                run()
            }
            MotionEvent.ACTION_MOVE -> {
                // A tap, however long, only slides the flat bubble. Nothing but sliding along the bar lifts the glass.
                if (!sliding && abs(e.x - downX) > slide) {
                    sliding = true
                    settling = false
                    lastAt = at.value
                    raise()
                    parent.requestDisallowInterceptTouchEvent(true)
                }
                if (motionOn()) {
                    bendAt += (e.x - bendAt) * .45f
                    dip.target = soft(e.y - downY, 11 * dp) + if (e.y >= downY) 1f * dp else 0f
                    val past = if (e.x < 0) e.x else if (e.x > width) e.x - width else 0f
                    reach.target = soft(past, 13 * dp)
                    run()
                }
                if (sliding) { at.set(under, .85f, 3948f); pull.jump(e.x - downX); run() }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dip.target = 0f; reach.target = 0f
                val to = if (e.actionMasked == MotionEvent.ACTION_UP) under.roundToInt() else selected
                if (sliding) { sliding = false; settling = true; speed.target = 0f; pull.target = 0f }
                choose(to)
            }
        }
        return true
    }

    companion object {
        val SPRING = PathInterpolator(.22f, 1.18f, .36f, 1f)
        /** The bubble is 54 high at rest and 16.4 more when lifted. */
        const val SWELL = (54f + 2 * 8.2f) / 54f
    }
}

/** A damped spring, stepped once a frame. [ratio] below 1 swings past its target. */
class Spring(var value: Float, private var ratio: Float = 1f, private var stiffness: Float = 300f) {
    var target = value
    private var velocity = 0f
    val still get() = abs(value - target) < .002f && abs(velocity) < .03f

    fun set(to: Float, ratio: Float, stiffness: Float) { target = to; this.ratio = ratio; this.stiffness = stiffness }
    /** Gives it a shove, in units a second. */
    fun push(by: Float) { velocity += by }
    fun jump(to: Float) { value = to; target = to; velocity = 0f }

    fun step(dt: Float) {
        if (still) { value = target; velocity = 0f; return }
        // Small steps keep even the stiffest spring steady when a frame is late.
        val n = ceil(dt / .002f).toInt()
        val h = dt / n
        repeat(n) {
            velocity += (stiffness * (target - value) - 2 * ratio * sqrt(stiffness) * velocity) * h
            value += velocity * h
        }
    }
}

@Suppress("DEPRECATION")
fun android.util.DisplayMetrics.scaledDensity() = scaledDensity
