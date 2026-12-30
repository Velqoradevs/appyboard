package app.appy.board

import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.animation.ValueAnimator
import android.app.ActivityManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Whether the person lets things move. "Remove animations" in the phone's settings turns all of this off. */
fun motionOn() = Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled()

/** Blurs views in whole steps, with each step's effect made only once. */
class Blurs(context: Context) {
    private val dp = context.resources.displayMetrics.density
    private val on = Build.VERSION.SDK_INT >= 31 && !(context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).isLowRamDevice
    private val steps = arrayOfNulls<Any>(17)

    fun set(v: View, amount: Float) {
        if (!on) return
        val step = amount.roundToInt().coerceIn(0, 16)
        if ((v.getTag(R.id.blur) as? Int ?: 0) == step) return
        v.setTag(R.id.blur, step)
        apply(v, step)
    }

    @TargetApi(31)
    private fun apply(v: View, step: Int) = v.setRenderEffect(if (step == 0) null else
        (steps[step] ?: RenderEffect.createBlurEffect(step * dp, step * dp, Shader.TileMode.DECAL).also { steps[step] = it }) as RenderEffect)
}

/** Runs springs once a frame until all are still. */
class Mover(private val view: View, private vararg val springs: Spring, private val moved: () -> Unit) : Runnable {
    private var last = 0L
    private var running = false

    fun go() {
        if (!motionOn()) { springs.forEach { it.jump(it.target) }; moved(); return }
        if (running) return
        running = true
        last = SystemClock.uptimeMillis() - 16
        view.postOnAnimation(this)
    }

    override fun run() {
        val now = SystemClock.uptimeMillis()
        val dt = ((now - last) / 1000f).coerceIn(.001f, .05f)
        last = now
        for (s in springs) s.step(dt)
        moved()
        if (springs.any { !it.still }) view.postOnAnimation(this) else running = false
    }
}

/** A page that can be pulled down past its top, like a rubber band. [pulled] hears how far; [let] hears when it is let go far enough. */
class PullScroll(context: Context, private val pulled: (Float) -> Unit, private val let: () -> Unit) : ScrollView(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val dp = resources.displayMetrics.density
    private val spring = Spring(0f, .62f, 260f)
    private val mover = Mover(this, spring) { show() }
    private var downX = 0f; private var downY = 0f
    private var pulling = false
    val far = 78 * dp
    /** Off where there is nothing to freshen, such as while writing. */
    var pullable = true

    private fun show() { getChildAt(0)?.translationY = max(-8 * dp, spring.value); pulled(spring.value) }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) { downX = e.x; downY = e.y; pulling = false }
        if (e.actionMasked == MotionEvent.ACTION_MOVE && pullable && scrollY == 0 && e.y - downY > slop && e.y - downY > abs(e.x - downX) * 1.3f) {
            begin(e)
            return true
        }
        return super.onInterceptTouchEvent(e)
    }

    private fun begin(e: MotionEvent) { pulling = true; downY = e.y; parent.requestDisallowInterceptTouchEvent(true) }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y }
            MotionEvent.ACTION_MOVE -> {
                if (!pulling && pullable && scrollY == 0 && e.y - downY > slop) begin(e)
                if (pulling) {
                    val d = max(0f, e.y - downY)
                    // The further it goes, the harder it pulls back.
                    spring.jump(LONGEST * dp * (1 - exp(-d / (LONGEST * dp) * .62f)))
                    show()
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (pulling) {
                pulling = false
                val enough = spring.value >= far && e.actionMasked == MotionEvent.ACTION_UP
                spring.target = 0f
                mover.go()
                if (enough) let()
                return true
            }
        }
        return super.onTouchEvent(e)
    }

    private companion object { const val LONGEST = 210f }
}

/** The drop that forms while a page is pulled: it hangs, stretches, and turns into a tick when the page is fresh. */
@SuppressLint("ViewConstructor")
class Drop(context: Context, private val ui: Ui) : View(context) {
    private val dp = resources.displayMetrics.density
    private val icons = Icons(dp * .8f)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG)
    private var pull = 0f
    private var ready = false
    private var done = false

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO; alpha = 0f }

    fun show(pull: Float, far: Float) {
        val p = (pull / far).coerceIn(0f, 1.6f)
        if (p < .02f) done = false
        ready = p >= 1
        this.pull = p
        alpha = ((p - .12f) * 2.2f).coerceIn(0f, 1f)
        translationY = pull * .5f
        invalidate()
    }

    fun tick() { done = true; invalidate() }

    override fun onDraw(c: Canvas) {
        val x = width / 2f; val y = height / 2f
        val r = 17 * dp * min(1f, .45f + pull * .55f)
        val tall = 1 + .22f * (pull - 1).coerceIn(-1f, .6f)
        c.save()
        c.scale(1 / tall, tall, x, y - r)
        fill.color = if (ready || done) ui.accent else Glass.mix(ui.card, 0xff000000.toInt() or ui.text, .12f)
        c.drawCircle(x, y, r, fill)
        fill.color = 0x38ffffff
        c.drawOval(x - r * .62f, y - r * .86f, x + r * .62f, y - r * .15f, fill)
        c.restore()
        val ink = if (ready || done) -1 else ui.text
        if (done) icons.draw(c, line, Icon.TOOL, x, y, ink, tool = Icons.TICK)
        else {
            c.save()
            c.rotate(pull * 270, x, y)
            line.color = ink
            line.style = Paint.Style.STROKE
            line.strokeCap = Paint.Cap.ROUND
            line.strokeWidth = 1.9f * dp
            val q = r * .46f
            c.drawArc(x - q, y - q, x + q, y + q, 0f, 40 + 250 * min(1f, pull), false, line)
            c.restore()
        }
    }
}

/**
 * The app with a drawer behind it. Opening pushes the app aside: it shrinks, rounds its corners and floats, and the drawer
 * comes forward. It follows the finger and lands on a spring.
 */
@SuppressLint("ViewConstructor")
class PushDrawer(context: Context, private val drawer: View, private val app: View, private val mayOpen: (Float, Float) -> Boolean,
                 private val moved: (Float) -> Unit) : FrameLayout(context) {
    private val dp = resources.displayMetrics.density
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val open = Spring(0f, .8f, 300f)
    private val mover = Mover(this, open) { place() }
    private var downX = 0f; private var downY = 0f; private var from = 0f
    private var dragging = false
    private var speed: VelocityTracker? = null
    private var corner = 0f

    val isOpen get() = open.target > .5f

    init {
        addView(drawer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(app, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        app.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) = o.setRoundRect(0, 0, v.width, v.height, corner)
        }
        drawer.visibility = INVISIBLE
        drawer.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    /** How far the app moves aside. */
    fun room() = min(width * .74f, 330 * dp)

    fun set(on: Boolean) {
        open.target = if (on) 1f else 0f
        drawer.importantForAccessibility = if (on) IMPORTANT_FOR_ACCESSIBILITY_YES else IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        app.importantForAccessibility = if (on) IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else IMPORTANT_FOR_ACCESSIBILITY_AUTO
        mover.go()
    }

    private fun place() {
        val p = open.value
        val q = p.coerceIn(0f, 1f)
        val shut = q < .001f && !dragging
        drawer.visibility = if (shut) INVISIBLE else VISIBLE
        app.clipToOutline = !shut
        val s = 1 - .16f * p
        app.scaleX = s; app.scaleY = s
        // Scaling is around the middle, so half of what it loses is given back here.
        app.translationX = p * room() - app.width * (1 - s) / 2 * min(1f, q)
        app.translationZ = 26 * dp * q
        val c = 34 * dp * q
        if (abs(c - corner) > .5f || shut) { corner = if (shut) 0f else c; app.invalidateOutline() }
        val d = .9f + .1f * p
        drawer.scaleX = d; drawer.scaleY = d
        drawer.alpha = (q * 1.5f).coerceIn(0f, 1f)
        drawer.translationX = -34 * dp * (1 - p)
        moved(q)
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; dragging = false
                // While it is open, the app beside the drawer is one big "close" button.
                return isOpen && e.x > app.x + app.width * (1 - app.scaleX) / 2
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.x - downX
                val side = abs(dx) > slop * 1.4f && abs(dx) > 1.8f * abs(e.y - downY)
                if (side && if (isOpen) dx < 0 else dx > 0 && mayOpen(downX, downY)) { begin(e); return true }
            }
        }
        return false
    }

    private fun begin(e: MotionEvent) {
        dragging = true
        downX = e.x
        from = open.value
        speed = VelocityTracker.obtain()
    }

    @SuppressLint("ClickableViewAccessibility") // the drawer has its own close button for TalkBack
    override fun onTouchEvent(e: MotionEvent): Boolean {
        speed?.addMovement(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && isOpen && abs(e.x - downX) > slop) begin(e)
                if (dragging) {
                    var p = from + (e.x - downX) / room()
                    if (p > 1) p = 1 + (p - 1) * .25f
                    open.jump(max(0f, p))
                    place()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    speed?.computeCurrentVelocity(1000)
                    val v = (speed?.xVelocity ?: 0f) / room()
                    dragging = false
                    val on = if (abs(v) > 1.1f) v > 0 else open.value > .5f
                    open.push(v)
                    set(on)
                } else if (isOpen) set(false)
                speed?.recycle(); speed = null
            }
        }
        return dragging || isOpen
    }
}

/** A list whose rows are put in order by dragging. Rows spring apart to make room. [done] hears the new order of the first indices. */
@SuppressLint("ViewConstructor")
class SortList(context: Context, private val done: (List<Int>) -> Unit) : LinearLayout(context) {
    private val dp = resources.displayMetrics.density
    private val order = ArrayList<Int>()
    private var held: View? = null
    private var start = 0; private var now = 0
    private var grabY = 0f
    private var handleWidth = 64 * dp

    init { orientation = VERTICAL; clipChildren = false }

    fun add(v: View, name: String) {
        order += childCount
        addView(v)
        v.contentDescription = name
        v.accessibilityDelegate = object : AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                val i = indexOfChild(host)
                if (i > 0) info.addAction(AccessibilityNodeInfo.AccessibilityAction(R.id.move_up, "Move up"))
                if (i < childCount - 1) info.addAction(AccessibilityNodeInfo.AccessibilityAction(R.id.move_down, "Move down"))
            }
            override fun performAccessibilityAction(host: View, action: Int, args: Bundle?): Boolean {
                val i = indexOfChild(host)
                val to = when (action) { R.id.move_up -> i - 1; R.id.move_down -> i + 1; else -> return super.performAccessibilityAction(host, action, args) }
                if (to !in 0 until childCount) return false
                shift(i, to)
                return true
            }
        }
    }

    private fun shift(a: Int, b: Int) {
        val v = getChildAt(a)
        removeViewAt(a); addView(v, b)
        order.add(b, order.removeAt(a))
        done(order.toList())
    }

    private fun rowAt(y: Float) = (0 until childCount).firstOrNull { y >= getChildAt(it).top && y < getChildAt(it).bottom }

    override fun onInterceptTouchEvent(e: MotionEvent) = e.actionMasked == MotionEvent.ACTION_DOWN && e.x > width - handleWidth && rowAt(e.y) != null

    @SuppressLint("ClickableViewAccessibility") // TalkBack moves rows with the actions above
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (e.x <= width - handleWidth) return false
                start = rowAt(e.y) ?: return false
                now = start
                grabY = e.y
                held = getChildAt(start).also {
                    it.animate().cancel()
                    it.translationZ = 12 * dp
                    it.animate().scaleX(1.04f).scaleY(1.04f).setDuration(140).start()
                    it.isPressed = true
                }
                performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                parent.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> held?.let { v ->
                v.translationY = (e.y - grabY).coerceIn(-v.top.toFloat(), (height - v.bottom).toFloat())
                val middle = v.top + v.translationY + v.height / 2
                val to = rowAt(middle) ?: now
                if (to != now) { now = to; part(v.height); performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK) }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> held?.let { v ->
                held = null
                v.isPressed = false
                val y = v.top + v.translationY
                val a = start; val b = if (e.actionMasked == MotionEvent.ACTION_UP) now else start
                for (i in 0 until childCount) getChildAt(i).let { it.animate().cancel(); if (it !== v) it.translationY = 0f }
                if (a != b) shift(a, b)
                val to = getChildAt(b)
                // After the new layout, the row glides from where the finger left it into its place.
                post {
                    v.translationY = y - to.top
                    v.animate().translationY(0f).scaleX(1f).scaleY(1f).setInterpolator(Dock.SPRING).setDuration(300)
                        .withEndAction { v.translationZ = 0f }.start()
                }
            }
        }
        return held != null
    }

    private fun part(space: Int) {
        for (i in 0 until childCount) {
            if (i == start) continue
            val by = if (i in (start + 1)..now) -space else if (i in now until start) space else 0
            getChildAt(i).animate().translationY(by.toFloat()).setInterpolator(Dock.SPRING).setDuration(260).start()
        }
    }
}

/** Ties how things look to how far a page is scrolled: they shrink, fade, drift and blur as they leave, and the other way as they come. */
class ScrollLink(context: Context) {
    private val dp = context.resources.displayMetrics.density
    private val blurs = Blurs(context)

    /** The picture at the top, [y] scrolled of [room]. */
    fun leave(v: View, y: Int, room: Float) {
        val p = if (motionOn()) (y / room).coerceIn(0f, 1f) else 0f
        v.pivotX = v.width / 2f; v.pivotY = 0f
        v.scaleX = 1 - .30f * p; v.scaleY = 1 - .30f * p
        v.alpha = 1 - p * p
        v.translationY = -y * .55f
        v.visibility = if (v.visibility == View.GONE) View.GONE else if (p >= 1) View.INVISIBLE else View.VISIBLE
        blurs.set(v, 13 * p)
    }

    /**
     * The cards of [column] between [top] and [bottom], both in the column's own measure. At rest, [y] 0, none is
     * leaving, and with nothing [left] to scroll none is still arriving. */
    fun cards(column: ViewGroup, y: Int, left: Int, top: Float, bottom: Float) {
        val on = motionOn()
        val ending = (left / (110 * dp)).coerceIn(0f, 1f)
        val begun = (y / (40 * dp)).coerceIn(0f, 1f)
        for (i in 0 until column.childCount) {
            val v = column.getChildAt(i)
            if (v.height == 0) continue
            val out = if (on) begun * (1 - (v.bottom - top) / (96 * dp)).coerceIn(0f, 1f) else 0f
            val come = if (on) ending * (1 - (bottom - v.top) / (150 * dp)).coerceIn(0f, 1f) else 0f
            val p = max(out, come)
            if (p == 0f && v.scaleX == 1f && v.alpha == 1f) continue
            v.pivotX = v.width / 2f
            v.pivotY = if (out > 0) v.height.toFloat() else 0f
            val s = 1 - (if (out > 0) .10f else .07f) * p
            v.scaleX = s; v.scaleY = s
            v.alpha = 1 - (if (out > 0) .9f else .55f) * p
            v.translationY = if (out > 0) -6 * dp * out else 22 * dp * come
            blurs.set(v, (if (out > 0) 9f else 6f) * p)
        }
    }
}
