package app.appy.board

import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.accessibility.AccessibilityNodeProvider
import android.widget.OverScroller
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Draws the keyboard and turns touches into [Listener] calls. It never touches the app's text itself. */
@SuppressLint("ViewConstructor")
class KeyboardView(context: Context, private val dp: Float) : View(context) {

    interface Listener {
        fun onText(text: String)
        fun onEmoji(emoji: String)
        fun onSpace()
        fun onEnter()
        fun onDelete(wholeWord: Boolean)
        fun onCursor(steps: Int)
        fun onSuggestion(shown: Suggestions, index: Int)
        fun onShiftUsed()
        fun onEdit(action: EditAction, selecting: Boolean)
        fun onTool(tool: Tool)
        fun onHand(swap: Boolean)
        fun onClip(index: Int)
        fun onClipClear()
        fun onPicker()
        /** A line drawn over the letters: x, y, x, y… of which [n] numbers count. */
        fun onSwipe(line: FloatArray, n: Int, keyX: FloatArray, keyY: FloatArray, unit: Float)
        fun onMic()
        fun onVoiceLeft()
        fun onFeedback(feel: Feel)
    }

    companion object {
        const val SHIFT_OFF = 0
        const val SHIFT_ON = 1
        const val SHIFT_LOCK = 2
        private const val DOUBLE_TAP_MS = 320
        private const val REPEAT_START_MS = 380L
        private const val TOOLS_BUTTON = 99
        private const val TRAIL = 1600
        private const val LATE_MS = 40L
        private const val JELLY_MS = 320f
    }

    var listener: Listener? = null
    var emoji: EmojiData? = null
        set(v) { field = v; if (page == Page.EMOJI) { buildEmoji(); invalidate() } }
    var recent: List<String> = emptyList()
    var clips: List<String> = emptyList()
        set(v) { field = v; if (page == Page.CLIPS) relayout() }
    /** The tools in the listener's own order. The first few stand in the bar while there is nothing to suggest. */
    var tools: List<Tool> = Tool.USUAL
        set(v) { if (field != v) { field = v; relayout(); nodes.changed() } }
    /** Whether a line across the letters writes a word. */
    var swipeWriting = false
    var voice = VoiceState()
        set(v) { field = v; if (page == Page.VOICE) { invalidate(); nodes.changed() } }
    private val levels = FloatArray(24)
    /** How loud the voice is now, 0 to 1. */
    fun hear(level: Float) {
        System.arraycopy(levels, 1, levels, 0, levels.size - 1)
        levels[levels.size - 1] = level
        if (page == Page.VOICE) invalidate()
    }

    var soundOn = false
    var vibrationOn = false
    var suggestions = Suggestions()
        set(v) { field = v; invalidate() }
    var shift = SHIFT_OFF
        set(v) { if (field != v) { field = v; invalidate(); nodes.changed() } }

    var page = Page.LETTERS; private set
    private var kind = FieldKind.TEXT
    private var enterLabel: String? = null
    private var style = Style()
    internal var inset = 0; private set

    // Layout, worked out again only when something it depends on changes.
    private var layout: KeyboardLayout? = null
    private var pictureSpec: LayoutSpec? = null
    private val shapes = Path()
    private var barHeight = 46 * dp
    internal val keys: List<Key> get() = ensureLayout()?.keys ?: emptyList()

    private val lowMemory = (context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager).isLowRamDevice
    private val painter = Painter(if (lowMemory) 2 else 5) { invalidate() }
    val glassMs get() = painter.tookMs

    // Paints and shaders are made once. onDraw must not allocate.
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
    private val emojiPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val picturePaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val glowPaint = Paint()
    private val glintPaint = Paint()
    private val matrix = Matrix()
    private val box = RectF()
    private val popBox = RectF()
    private val bubblePath = Path()
    private val medium: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private var regular: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    private val icons = Icons(dp)

    // The finger that is typing.
    private val timer = Handler(Looper.getMainLooper())
    private var pointer = -1
    private var downX = 0f; private var downY = 0f; private var lastX = 0f; private var lastY = 0f
    private var down: Key? = null
    private var downAt = 0L
    private var pressedAt = 0L
    private var touching = false
    private var glowUp = 0L
    private var ghost: Key? = null
    private var ghostAt = 0L
    private var longDone = false
    private var movingCursor = false
    private var cursorX = 0f
    private var cursorMoved = false
    private var repeats = 0
    private var swiped = 0
    private var lastShiftTap = 0L
    private var barDown = -1
    private val trail = FloatArray(TRAIL)
    private var trailSize = 0
    private var swiping = false
    private val keyX = FloatArray(26)
    private val keyY = FloatArray(26)
    private var openedAt = 0L
    private var selecting = false

    // The row of extra characters above a held key.
    internal var alternates: List<String>? = null; private set
    internal val alternatesBox = RectF()
    private var alternate = 0
    private var alternatesAreEmoji = false

    // Emoji page. A row is either a title (String) or a line of emoji (List).
    internal val rows = ArrayList<Any>()
    internal val tabRow = ArrayList<Int>()
    internal val tabIcon = ArrayList<String>()
    internal val tabName = ArrayList<String>()
    private var columns = 8
    internal var scroll = 0f; private set
    private var scrolling = false
    private var tabDown = -1
    private var emojiDown: String? = null
    private var emojiX = 0f; private var emojiY = 0f
    private val fling = OverScroller(context)
    private var velocity: VelocityTracker? = null

    private val nodes = KeyNodes(this)

    init { applyStyleToPaints() }

    // ---- What the service sets ----

    fun open(page: Page, kind: FieldKind, enterLabel: String?) {
        this.kind = kind
        this.enterLabel = enterLabel
        suggestions = Suggestions()
        cancelTouch()
        openedAt = SystemClock.uptimeMillis()
        show(page)
    }

    fun show(p: Page) {
        if (page == Page.VOICE && p != Page.VOICE) listener?.onVoiceLeft()
        page = p
        selecting = false
        if (p == Page.EMOJI) { buildEmoji(); scroll = 0f; fling.abortAnimation() }
        relayout()
        nodes.changed()
    }

    fun setStyle(s: Style) {
        if (s == style && layout != null) return
        painter.reset(s, pictureSpec)
        style = s
        regular = Fonts.face(context, s.fontFile, s.font)
        applyStyleToPaints()
        layout = null
        requestLayout()
        invalidate()
    }

    fun setInset(px: Int) {
        if (inset == px) return
        inset = px
        layout = null
        requestLayout()
        // Insets arrive in the middle of a layout. Some phones (Samsung) then keep the window at its old height and cut the
        // last row off, so it is asked for again once that layout is over.
        post { requestLayout() }
    }

    fun baseColour() = Glass.baseColour(style)

    fun freeMemory() = painter.drop()

    private fun applyStyleToPaints() {
        fun white(a: Int) = a shl 24 or 0xffffff
        val dark = style.dark
        glowPaint.shader = RadialGradient(0f, 0f, 92 * dp,
            intArrayOf(white(if (dark) 120 else 200), white(if (dark) 40 else 70), white(0)),
            floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP)
        glintPaint.shader = LinearGradient(0f, 0f, 120 * dp, 50 * dp,
            intArrayOf(white(0), white(if (dark) 0x50 else 0xa0), white(0)), null, Shader.TileMode.CLAMP)
    }

    // ---- Layout ----

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val row = (if (style.landscape) 41 else 54) * dp * style.scale
        barHeight = (if (style.landscape) 38 else 46) * dp
        val rowCount = 4f + if (style.numberRow) KeyboardLayout.NUMBER_ROW else 0f
        val h = (rowCount * row + barHeight + (5 + style.lift) * dp).roundToInt()
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), h + inset)
    }

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) = relayout()

    private fun relayout() { layout = null; invalidate() }

    private fun spec(p: Page) = LayoutSpec(p, kind, enterLabel, width, height, inset, dp, barHeight, style.lift, style.gap,
        style.hand, style.numberRow, style.landscape, if (p == Page.CLIPS) clips else emptyList(),
        if (p == Page.TOOLS) tools else Tool.USUAL)

    /** The parts of a spec that change the picture; the words on the keys are drawn on top of it. */
    private fun LayoutSpec.forPicture() = copy(enterLabel = null, tools = Tool.USUAL, clips = List(min(6, clips.size)) { "" },
        kind = if (page == Page.LETTERS && kind != FieldKind.TEXT) FieldKind.EMAIL else FieldKind.TEXT)

    private fun ensureLayout(): KeyboardLayout? {
        layout?.let { return it }
        if (width == 0 || height == 0) return null
        val l = KeyboardLayout(spec(page))
        layout = l
        pictureSpec = l.spec.forPicture()
        shapes.rewind()
        for (k in l.keys) if (hasGlass(k)) {
            val r = radius(k)
            box.set(k.x, k.y, k.x + k.w, k.y + k.h)
            shapes.addRoundRect(box, r, r, Path.Direction.CW)
        }
        return l
    }

    private fun hasGlass(k: Key) = style.borders || k.style != KeyStyle.GLASS || k.code != KeyCode.CHAR
    private fun radius(k: Key) = KeyboardLayout.radius(k, style.radius * dp)

    // ---- Drawing ----

    private val ink get() = if (style.dark) -1 else 0xff10141c.toInt()
    private val soft get() = if (style.dark) 0xb8ffffff.toInt() else 0xa010141c.toInt()

    override fun onDraw(c: Canvas) {
        val l = ensureLayout() ?: return
        val now = SystemClock.uptimeMillis()
        var again = false
        val picture = pictureSpec?.let { painter.get(it) }
        if (picture != null) {
            c.drawBitmap(picture, 0f, 0f, null)
            prepareSymbols()
        } else drawPlain(c, l)

        val glow = if (touching) min(1f, (now - downAt) / 90f + .3f) else 1 - (now - glowUp) / 260f
        if (glow > 0 && (touching || glowUp > 0)) {
            c.save()
            c.clipPath(shapes)
            matrix.setTranslate(lastX, lastY)
            glowPaint.shader.setLocalMatrix(matrix)
            glowPaint.alpha = (glow * 255).toInt()
            val r = 92 * dp
            c.drawRect(lastX - r, lastY - r, lastX + r, lastY + r, glowPaint)
            c.restore()
            if (!touching || glow < 1) again = true
        }
        val sweep = (now - openedAt) / 750f
        if (style.glint && sweep >= 0 && sweep < 1) {
            c.save()
            c.clipPath(shapes)
            matrix.setTranslate(-width * .4f + sweep * sweep * (3 - 2 * sweep) * width * 1.8f - 60 * dp, 0f)
            glintPaint.shader.setLocalMatrix(matrix)
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), glintPaint)
            c.restore()
            again = true
        }
        val list = l.keys
        for (i in list.indices) drawKey(c, list[i])
        when (page) {
            Page.EMOJI -> again = drawEmoji(c) or again
            Page.TOOLS -> title(c, "Tools")
            Page.VOICE -> { title(c, voice.message); drawVoice(c) }
            Page.EDIT -> title(c, "Edit text")
            Page.CLIPS -> title(c, if (clips.isEmpty()) "Clipboard is empty. Copy something first." else "Tap to paste")
            else -> drawBar(c)
        }
        val held = down
        val fading = ghost
        if (alternates != null) drawAlternates(c, picture)
        else if (swiping) drawTrail(c)
        else if (held != null && held.code == KeyCode.CHAR && !movingCursor && style.popup) {
            again = drawPop(c, held, min(1f, (now - downAt) / 90f), 1f, picture) or again
        } else if (fading != null && style.popup) {
            val left = 1 - (now - ghostAt) / 110f
            if (left > 0) { drawPop(c, fading, 1f, left, picture); again = true } else ghost = null
        }
        if (again) postInvalidateOnAnimation()
    }

    /** Has the symbols pages ready before they are asked for. */
    private fun prepareSymbols() {
        if (lowMemory || page != Page.LETTERS) return
        val s = pictureSpec ?: return
        if (s === preparedFor) return
        preparedFor = s
        painter.request(spec(Page.SYMBOLS).forPicture())
        painter.request(spec(Page.EMOJI).forPicture())
    }
    private var preparedFor: LayoutSpec? = null

    /** The page without glass, for the moment before its picture is ready. */
    private fun drawPlain(c: Canvas, l: KeyboardLayout) {
        c.drawColor(baseColour())
        for (k in l.keys) if (hasGlass(k)) {
            val alpha = when (k.style) { KeyStyle.GLASS -> if (style.dark) 0x30 else 0x90; else -> if (style.dark) 0x18 else 0x50 }
            fill.color = if (k.style == KeyStyle.ACCENT) style.accentColor else alpha shl 24 or 0xffffff
            roundKey(c, k)
        }
    }

    private fun roundKey(c: Canvas, k: Key) {
        val r = radius(k)
        c.drawRoundRect(k.x, k.y, k.x + k.w, k.y + k.h, r, r, fill)
    }

    private fun chip(c: Canvas, l: Float, t: Float, r: Float, b: Float, radius: Float) {
        fill.color = if (style.dark) 0x30ffffff else 0xa0ffffff.toInt()
        c.drawRoundRect(l, t, r, b, radius, radius, fill)
        line.style = Paint.Style.STROKE
        line.strokeWidth = dp
        line.color = if (style.dark) 0x50ffffff else 0xd0ffffff.toInt()
        c.drawRoundRect(l, t, r, b, radius, radius, line)
        line.style = Paint.Style.FILL
    }

    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, colour: Int, face: Typeface, maxWidth: Float) {
        textPaint.typeface = face
        textPaint.textSize = size
        textPaint.color = colour
        textPaint.textAlign = Paint.Align.CENTER
        val w = textPaint.measureText(s)
        if (w > maxWidth && maxWidth > 0) textPaint.textSize = size * maxWidth / w
        c.drawText(s, x, y - (textPaint.ascent() + textPaint.descent()) / 2, textPaint)
    }

    private fun emoji(c: Canvas, s: String, x: Float, y: Float, size: Float, alpha: Int = 255) {
        emojiPaint.textSize = size
        emojiPaint.textAlign = Paint.Align.CENTER
        emojiPaint.color = 0xff000000.toInt()
        emojiPaint.alpha = alpha
        c.drawText(s, x, y - (emojiPaint.ascent() + emojiPaint.descent()) / 2, emojiPaint)
    }

    private fun title(c: Canvas, s: String) =
        text(c, s, width / 2f, barHeight / 2 + 2 * dp, 14.5f * dp, soft, medium, width - 20 * dp)

    internal fun shown(k: Key) =
        if (page == Page.LETTERS && shift > SHIFT_OFF && k.code == KeyCode.CHAR) upper(k.label) else k.label

    private val capitals = HashMap<String, String>()
    private fun upper(s: String) = capitals.getOrPut(s) { s.uppercase(Locale.ROOT) }

    internal fun isOn(t: Tool) = when (t) {
        Tool.SOUND -> soundOn
        Tool.VIBRATION -> vibrationOn
        Tool.NUMBERS -> style.numberRow
        Tool.ONE_HAND -> style.hand > 0
        else -> false
    }

    private fun drawKey(c: Canvas, k: Key) {
        if (movingCursor && k.code == KeyCode.CHAR) return
        val x = k.centerX
        val y = k.centerY
        var colour = if (k.style == KeyStyle.ACCENT) -1 else ink
        if ((k === down && k.code != KeyCode.CHAR) || (k.code == KeyCode.SHIFT && shift > SHIFT_OFF)) {
            fill.color = if (k.style == KeyStyle.ACCENT) 0x40ffffff else if (style.dark) 0x4cffffff else 0xb0ffffff.toInt()
            roundKey(c, k)
        }
        when (k.code) {
            KeyCode.CHAR -> {
                val label = if (style.capsLabels && page == Page.LETTERS) upper(k.label) else shown(k)
                text(c, label, x, y, (if (style.landscape) .86f else 1f) * 23.5f * dp * style.label, colour, regular, k.w)
                if (style.hints && page == Page.LETTERS && !style.numberRow) {
                    val i = "qwertyuiop".indexOf(k.label)
                    if (i >= 0) text(c, DIGITS[i], k.x + k.w - 7 * dp, k.y + 8.5f * dp, 9 * dp, soft, medium, k.w)
                }
            }
            KeyCode.SHIFT -> icons.draw(c, line, Icon.SHIFT, x, y, colour, filled = shift > SHIFT_OFF, underline = shift == SHIFT_LOCK)
            KeyCode.DELETE -> icons.draw(c, line, Icon.DELETE, x, y, colour, filled = k === down,
                cross = if (style.dark) 0xff20242c.toInt() else -1)
            KeyCode.EMOJI -> icons.draw(c, line, Icon.SMILE, x, y, colour)
            KeyCode.ENTER -> if (k.label.isEmpty()) icons.draw(c, line, Icon.ENTER, x, y, colour)
                else text(c, k.label, x, y, 16 * dp, colour, medium, k.w - 8 * dp)
            KeyCode.SPACE -> text(c, if (movingCursor) "‹   ›" else k.label, x, y, (if (movingCursor) 20 else 15) * dp, soft, regular, k.w)
            KeyCode.HAND_OFF -> icons.draw(c, line, Icon.WHOLE, x, y, colour)
            KeyCode.HAND_SWAP -> icons.draw(c, line, if (style.hand == 2) Icon.LEFT else Icon.RIGHT, x, y, colour)
            KeyCode.TOOL -> {
                if (isOn(Tool.entries[k.index])) { fill.color = style.accentColor; roundKey(c, k); colour = -1 }
                icons.draw(c, line, Icon.TOOL, x, y - 8 * dp, colour, tool = k.index)
                text(c, k.label, x, k.y + k.h - 11 * dp, 11.5f * dp, colour, medium, k.w - 6 * dp)
            }
            KeyCode.MIC -> {
                if (voice.listening) { fill.color = 0x30ffffff; roundKey(c, k) }
                c.save()
                c.scale(1.7f, 1.7f, x, y)
                icons.draw(c, line, Icon.TOOL, x, y, -1, tool = Tool.VOICE.ordinal)
                c.restore()
            }
            KeyCode.EDIT -> text(c, k.label, x, y, (if (k.label.length == 1) 22 else 14) * dp, colour, medium, k.w - 8 * dp)
            KeyCode.SELECT -> {
                if (selecting) { fill.color = style.accentColor; roundKey(c, k) }
                text(c, k.label, x, y, 15 * dp, if (selecting) -1 else soft, medium, k.w - 8 * dp)
            }
            KeyCode.CLIP -> drawClip(c, k, colour)
            else -> text(c, k.label, x, y, 15.5f * dp, colour, medium, k.w - 6 * dp)
        }
    }

    private fun drawClip(c: Canvas, k: Key, colour: Int) {
        val s = k.label.take(200).replace('\n', ' ').trim()
        val fit = max(6, (k.w / (7.4f * dp)).toInt())
        val first = s.take(fit)
        val rest = s.drop(fit)
        if (rest.isEmpty() || k.h < 40 * dp) {
            text(c, first, k.centerX, k.centerY, 13.5f * dp, colour, medium, k.w - 16 * dp)
        } else {
            text(c, first, k.centerX, k.centerY - 9 * dp, 13 * dp, colour, medium, k.w - 16 * dp)
            text(c, if (rest.length > fit) rest.take(fit - 1) + "…" else rest, k.centerX, k.centerY + 9 * dp, 13 * dp, colour,
                medium, k.w - 16 * dp)
        }
    }

    /** The voice as bars on both sides of the microphone, the newest next to it. */
    private fun drawVoice(c: Canvas) {
        val mic = layout?.keys?.firstOrNull { it.code == KeyCode.MIC } ?: return
        val step = 7 * dp
        val n = min(levels.size, ((mic.x - 20 * dp) / step).toInt())
        for (i in 0 until n) {
            val h = (3 * dp + levels[levels.size - 1 - i] * mic.h * .42f) * (1 - i / (n * 1.3f))
            fill.color = Glass.mix(style.accentColor, ink, .25f) and 0xffffff or ((255 * (1 - i / (n * 1.15f))).toInt() shl 24)
            for (side in -1..1 step 2) {
                val x = mic.centerX + side * (mic.w / 2 + 14 * dp + i * step)
                c.drawRoundRect(x - 1.7f * dp, mic.centerY - h, x + 1.7f * dp, mic.centerY + h, 1.7f * dp, 1.7f * dp, fill)
            }
        }
    }

    /** The line being written, thin where it is old. */
    private fun drawTrail(c: Canvas) {
        line.style = Paint.Style.STROKE
        line.strokeCap = Paint.Cap.ROUND
        line.shader = null
        val colour = Glass.mix(style.accentColor, if (style.dark) -1 else 0xff000000.toInt(), if (style.dark) .5f else .1f) and 0xffffff
        val from = max(2, trailSize - 2 * 46)
        for (pass in 0..1) {
            var i = from
            while (i < trailSize) {
                val t = (i - from + 2).toFloat() / (trailSize - from + 2)
                line.color = if (pass == 0) colour or ((70 * t).toInt() shl 24) else colour or ((235 * t).toInt() shl 24)
                line.strokeWidth = dp * if (pass == 0) 4 + 9 * t else 1.5f + 4.5f * t
                c.drawLine(trail[i - 2], trail[i - 1], trail[i], trail[i + 1], line)
                i += 2
            }
        }
        line.style = Paint.Style.FILL
    }

    internal fun barCount() = if (suggestions.items.isEmpty()) min(Tool.ON_BAR, tools.size) else suggestions.items.size
    internal fun barWidth() = width - 46 * dp
    internal fun barBottom() = barHeight

    private fun drawBar(c: Canvas) {
        val y = barHeight / 2 + 2 * dp
        fill.color = soft
        for (i in -1..1 step 2) for (j in -1..1 step 2) {
            val gx = width - 23 * dp + i * 4.4f * dp
            val gy = y + j * 4.4f * dp
            c.drawRoundRect(gx - 3.2f * dp, gy - 3.2f * dp, gx + 3.2f * dp, gy + 3.2f * dp, 2 * dp, 2 * dp, fill)
        }
        val n = barCount()
        if (n == 0) return
        val cell = barWidth() / n
        if (suggestions.items.isEmpty()) {
            for (i in 0 until n) {
                val x = (i + .5f) * cell
                if (barDown == i) chip(c, x - 20 * dp, y - 17 * dp, x + 20 * dp, y + 17 * dp, 17 * dp)
                icons.draw(c, line, Icon.TOOL, x, y, if (isOn(tools[i])) style.accentColor else ink, tool = tools[i].ordinal)
            }
            return
        }
        for (i in 0 until n) {
            val s = suggestions.items[i]
            val l = i * cell + 5 * dp
            val r = (i + 1) * cell - 3 * dp
            if (barDown == i || suggestions.auto == i) chip(c, l, y - 16 * dp, r, y + 16 * dp, 16 * dp)
            if (isEmoji(s)) emoji(c, s, (l + r) / 2, y, 22 * dp)
            else text(c, if (i == 0 && suggestions.auto >= 0) "“$s”" else s, (l + r) / 2, y, 16.5f * dp, ink, regular, r - l - 12 * dp)
            if (i > 0 && suggestions.auto != i && suggestions.auto != i - 1) {
                fill.color = if (style.dark) 0x30ffffff else 0x2810141c
                c.drawRect(i * cell, y - 9 * dp, i * cell + dp, y + 9 * dp, fill)
            }
        }
    }

    private fun bubble(c: Canvas, q: RectF, r: Float, alpha: Float, picture: Bitmap?) {
        for (i in 3 downTo 0) {
            val s = i * 1.6f * dp
            fill.color = ((if (style.dark) 48 else 22) * alpha).toInt() shl 24
            c.drawRoundRect(q.left - s, q.top - s + 3 * dp, q.right + s, q.bottom + s + 3 * dp, r + s, r + s, fill)
        }
        if (picture != null) {
            bubblePath.rewind()
            bubblePath.addRoundRect(q, r, r, Path.Direction.CW)
            c.save()
            c.clipPath(bubblePath)
            val l = q.left - (q.left + q.width() * .18f) * 1.5625f
            val t = q.top - (q.top + q.height() * .18f) * 1.5625f
            box.set(l, t, l + width * 1.5625f, t + height * 1.5625f)
            picturePaint.alpha = (255 * alpha).toInt()
            c.drawBitmap(picture, null, box, picturePaint)
            c.restore()
        }
        val solid = if (picture == null) 240 else if (style.dark) 168 else 180
        fill.color = (solid * alpha).toInt() shl 24 or if (style.dark) 0x3a404e else 0xffffff
        c.drawRoundRect(q, r, r, fill)
    }

    private fun drawPop(c: Canvas, k: Key, open: Float, alpha: Float, picture: Bitmap?): Boolean {
        val ease = 1 - (1 - open) * (1 - open)
        val swell = if (open >= 1) 1f else 1 + .1f * sin(open * Math.PI).toFloat()
        val w = max(k.w * 1.45f, 44 * dp) * swell
        val h = min(56 * dp, k.h * 1.25f) * swell * (.6f + .4f * ease)
        val x = max(w / 2 + 2 * dp, min(width - w / 2 - 2 * dp, k.centerX))
        val y = max(2 * dp, k.y - 3 * dp + (1 - ease) * k.h * .7f - h)
        popBox.set(x - w / 2, y, x + w / 2, y + h)
        if (style.lens && picture != null && Build.VERSION.SDK_INT >= 33 && c.isHardwareAccelerated) {
            // A drop of liquid does not stop dead: it swings a little wide, then a little tall, and settles.
            val t = (SystemClock.uptimeMillis() - downAt).toFloat()
            if (alpha >= 1 && t < JELLY_MS) {
                val swing = .085f * exp(-t / 85f) * sin(t / 26f)
                val cx = popBox.centerX(); val bottom = popBox.bottom
                val jw = popBox.width() * (1 + swing) / 2; val jh = popBox.height() * (1 - swing)
                popBox.set(cx - jw, bottom - jh, cx + jw, bottom)
            }
            drawLens(c, k, x, ease, alpha, picture)
            return open < 1 || (alpha >= 1 && t < JELLY_MS)
        }
        bubble(c, popBox, 17 * dp, alpha, picture)
        if (style.prism > 0) {
            // The colours of the lens, for phones that cannot draw one.
            val a = (110 * alpha * style.prism).toInt() shl 24
            val size = 31 * dp * (.75f + .25f * ease)
            text(c, shown(k), x - dp, popBox.centerY(), size, a or 0xff2d20, regular, w)
            text(c, shown(k), x + dp, popBox.centerY(), size, a or 0x2060ff, regular, w)
        }
        text(c, shown(k), x, popBox.centerY(), 31 * dp * (.75f + .25f * ease), (255 * alpha).toInt() shl 24 or (ink and 0xffffff), regular, w)
        return open < 1
    }

    private var pressLens: PressLens? = null
    private var lensShows = 0

    /** The held key as a drop of liquid glass: what lies under the key, and its letter, seen through a lens. */
    @TargetApi(33)
    private fun drawLens(c: Canvas, k: Key, x: Float, ease: Float, alpha: Float, picture: Bitmap) {
        for (i in 11 downTo 0) {
            val s = i * .75f * dp
            fill.color = ((if (style.dark) 13 else 6) * alpha).toInt() shl 24
            c.drawRoundRect(popBox.left - s, popBox.top - s + 3 * dp, popBox.right + s, popBox.bottom + s + 3 * dp, 20 * dp + s, 20 * dp + s, fill)
        }
        val w = max(k.w * 1.45f, 44 * dp).roundToInt()
        val h = min(56 * dp, k.h * 1.25f).roundToInt()
        val letter = shown(k)
        lensShows = picture.generationId * 31 + letter.hashCode() * 7 + k.x.toInt() * 131 + k.y.toInt()
        val lens = pressLens ?: PressLens(dp).also { pressLens = it }
        lens.draw(c, popBox, w, h, 20 * dp, ease, style.prism * 1.7f, alpha, lensShows, { inside, iw, ih ->
            val zoom = 1.25f
            box.set(iw / 2 - k.centerX * zoom, ih / 2 - k.centerY * zoom, iw / 2 + (width - k.centerX) * zoom, ih / 2 + (height - k.centerY) * zoom)
            inside.drawBitmap(picture, null, box, picturePaint.apply { this.alpha = 255 })
            fill.color = if (style.dark) 0x503a404e else 0x40ffffff
            inside.drawRect(0f, 0f, iw, ih, fill)
        }, { inside, iw, ih -> text(inside, letter, iw / 2, ih / 2, 32 * dp, ink, regular, iw) })
    }

    internal fun alternateWidth(n: Int) = (alternatesBox.width() - 8 * dp) / n

    private fun drawAlternates(c: Canvas, picture: Bitmap?) {
        val list = alternates ?: return
        bubble(c, alternatesBox, 17 * dp, 1f, picture)
        val w = alternateWidth(list.size)
        for (i in list.indices) {
            val x = alternatesBox.left + 4 * dp + (i + .5f) * w
            if (i == alternate) {
                fill.color = style.accentColor
                c.drawRoundRect(x - w / 2, alternatesBox.top + 4 * dp, x + w / 2, alternatesBox.bottom - 4 * dp, 13 * dp, 13 * dp, fill)
            }
            if (isEmoji(list[i])) emoji(c, list[i], x, alternatesBox.centerY(), 27 * dp)
            else text(c, list[i], x, alternatesBox.centerY(), 24 * dp, if (i == alternate) -1 else ink, regular, w)
        }
    }

    // ---- Emoji page ----

    internal fun cell() = width.toFloat() / columns
    internal fun cellHeight() = cell() * .94f
    internal fun listBottom(): Float {
        val l = ensureLayout() ?: return height.toFloat()
        return height - inset - (5 + style.lift) * dp - l.rowHeight
    }
    private fun maxScroll() = max(0f, rows.size * cellHeight() - (listBottom() - barHeight))
    internal fun currentTab(): Int {
        val at = (scroll / cellHeight() + .5f).toInt()
        return max(0, tabRow.indexOfLast { it <= at })
    }
    internal fun columnCount() = columns

    private fun buildEmoji() {
        rows.clear(); tabRow.clear(); tabIcon.clear(); tabName.clear()
        val data = emoji ?: return
        columns = if (style.landscape) 14 else 8
        fun section(name: String, items: List<String>, icon: String) {
            tabRow += rows.size; tabIcon += icon; tabName += name
            rows.add(name)
            for (i in items.indices step columns) rows.add(ArrayList(items.subList(i, min(items.size, i + columns))))
        }
        if (recent.isNotEmpty()) section("Recent", recent, "🕒")
        for (g in data.groups) if (g.items.isNotEmpty()) section(g.name, g.items, g.items[0])
    }

    private fun drawEmoji(c: Canvas): Boolean {
        val moving = fling.computeScrollOffset()
        if (moving) scroll = fling.currY.toFloat().coerceIn(0f, maxScroll())
        val y = barHeight / 2 + dp
        val n = tabIcon.size
        if (n == 0) {
            text(c, "Loading emoji…", width / 2f, height / 2f, 15 * dp, soft, regular, width.toFloat())
            return false
        }
        val current = currentTab()
        val tab = (width - 12 * dp) / n
        for (i in 0 until n) {
            val x = 6 * dp + (i + .5f) * tab
            if (i == current) chip(c, x - 17 * dp, y - 16 * dp, x + 17 * dp, y + 16 * dp, 16 * dp)
            emoji(c, tabIcon[i], x, y, 19 * dp, if (i == current) 255 else 165)
        }
        val ch = cellHeight()
        val cw = cell()
        val bottom = listBottom()
        c.save()
        c.clipRect(0f, barHeight, width.toFloat(), bottom)
        var r = max(0, (scroll / ch).toInt())
        while (r < rows.size) {
            val top = barHeight + r * ch - scroll
            if (top >= bottom) break
            val row = rows[r]
            if (row is String) {
                textPaint.textAlign = Paint.Align.LEFT
                textPaint.typeface = medium
                textPaint.textSize = 13 * dp
                textPaint.color = soft
                c.drawText(row, 14 * dp, top + ch - 9 * dp, textPaint)
            } else {
                val items = row as List<*>
                for (i in items.indices) {
                    val s = items[i] as String
                    val x = cw * (i + .5f)
                    val cy = top + ch / 2
                    val pressed = emojiDown == s && abs(x - emojiX) < 1 && abs(cy - emojiY) < 1
                    if (pressed) chip(c, x - .46f * cw, cy - .46f * ch, x + .46f * cw, cy + .46f * ch, 12 * dp)
                    emoji(c, s, x, cy, min(.68f * cw, 31 * dp) * if (pressed) 1.12f else 1f)
                }
            }
            r++
        }
        c.restore()
        return moving
    }

    private fun emojiAt(x: Float, y: Float): String? {
        val r = ((y - barHeight + scroll) / cellHeight()).toInt()
        val row = rows.getOrNull(r) as? List<*> ?: return null
        val i = (x / cell()).toInt()
        val s = row.getOrNull(i) as? String ?: return null
        emojiX = cell() * (i + .5f)
        emojiY = barHeight + r * cellHeight() - scroll + cellHeight() / 2
        return s
    }

    internal fun scrollBy(pages: Int): Boolean {
        val before = scroll
        scroll = (scroll + pages * (listBottom() - barHeight) * .8f).coerceIn(0f, maxScroll())
        invalidate()
        nodes.changed()
        return scroll != before
    }

    internal fun goToTab(i: Int) {
        scroll = min(maxScroll(), tabRow[i] * cellHeight())
        invalidate()
        nodes.changed()
    }

    // ---- Touch ----

    @SuppressLint("ClickableViewAccessibility") // clicks for TalkBack go through KeyNodes
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (listener == null || ensureLayout() == null) return true
        val i = e.actionIndex
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> start(e.getPointerId(i), e.getX(i), e.getY(i), e)
            MotionEvent.ACTION_POINTER_DOWN -> if (alternates == null && !movingCursor && !scrolling && !swiping) {
                // The next finger lands before the last one lifts: type the first key now, in order.
                finish(e.eventTime)
                start(e.getPointerId(i), e.getX(i), e.getY(i), e)
            }
            MotionEvent.ACTION_MOVE -> {
                val p = if (pointer < 0) -1 else e.findPointerIndex(pointer)
                if (p >= 0) {
                    velocity?.addMovement(e)
                    if (down?.code == KeyCode.CHAR && swipeWriting && page == Page.LETTERS)
                        for (h in 0 until e.historySize) mark(e.getHistoricalX(p, h), e.getHistoricalY(p, h))
                    move(e.getX(p), e.getY(p))
                }
            }
            MotionEvent.ACTION_POINTER_UP -> if (e.getPointerId(i) == pointer) finish(e.eventTime)
            MotionEvent.ACTION_UP -> { if (e.getPointerId(i) == pointer) finish(e.eventTime); cancelTouch() }
            MotionEvent.ACTION_CANCEL -> cancelTouch()
        }
        invalidate()
        return true
    }

    private fun start(id: Int, x: Float, y: Float, e: MotionEvent) {
        reset()
        pointer = id
        downX = x; downY = y; lastX = x; lastY = y
        longDone = false
        swiped = 0
        repeats = 0
        ghost = null
        downAt = SystemClock.uptimeMillis()
        pressedAt = e.eventTime
        cursorMoved = false
        trailSize = 0
        mark(x, y)
        touching = false
        if (page == Page.EMOJI && y < listBottom()) {
            val still = fling.isFinished
            fling.abortAnimation()
            if (y < barHeight) {
                if (tabIcon.isNotEmpty()) tabDown = ((x - 6 * dp) / ((width - 12 * dp) / tabIcon.size)).toInt().coerceIn(0, tabIcon.size - 1)
                return
            }
            velocity = VelocityTracker.obtain().also { it.addMovement(e) }
            if (still) {
                emojiDown = emojiAt(x, y)
                longPress.start(REPEAT_START_MS)
            }
            return
        }
        if (y < barHeight) {
            if (page > Page.EMOJI) return
            if (x > barWidth()) barDown = TOOLS_BUTTON
            else if (barCount() > 0) barDown = (x / (barWidth() / barCount())).toInt().coerceIn(0, barCount() - 1)
            return
        }
        val k = layout!!.keyAt(x, y) ?: return
        down = k
        touching = true
        listener?.onFeedback(feel(k))
        when (k.code) {
            KeyCode.DELETE -> { listener?.onDelete(false); repeat.start(REPEAT_START_MS) }
            KeyCode.SHIFT -> tapShift(e.eventTime)
            else -> longPress.start(style.holdMs.toLong())
        }
    }

    private fun feel(k: Key) = when (k.code) {
        KeyCode.CHAR -> Feel.KEY
        KeyCode.SPACE -> Feel.SPACE
        KeyCode.ENTER -> Feel.ENTER
        KeyCode.DELETE -> Feel.DELETE
        else -> Feel.MODIFIER
    }

    /** [now] is when the finger landed, not when a busy phone got round to it. */
    private fun tapShift(now: Long) {
        shift = when {
            shift == SHIFT_LOCK -> SHIFT_OFF
            now - lastShiftTap < DOUBLE_TAP_MS -> SHIFT_LOCK
            shift == SHIFT_ON -> SHIFT_OFF
            else -> SHIFT_ON
        }
        lastShiftTap = now
    }

    private fun move(x: Float, y: Float) {
        val dy = y - lastY
        lastX = x; lastY = y
        if (alternates != null) {
            val before = alternate
            pick(x)
            if (alternate != before) listener?.onFeedback(Feel.TICK)
            return
        }
        val k = down
        if (page == Page.EMOJI && k == null) {
            if (tabDown >= 0) return
            if (!scrolling && abs(y - downY) > 9 * dp) { scrolling = true; emojiDown = null; longPress.stop() }
            if (scrolling) scroll = (scroll - dy).coerceIn(0f, maxScroll())
            return
        }
        if (k == null) return
        if (movingCursor) {
            val steps = ((x - cursorX) / (9 * dp)).toInt()
            if (steps != 0) { cursorX += steps * 9 * dp; cursorMoved = true; listener?.onCursor(steps); listener?.onFeedback(Feel.TICK) }
            return
        }
        if (k.code == KeyCode.DELETE && downX - x > 30 * dp * (swiped + 1)) {
            repeat.stop()
            swiped++
            listener?.onDelete(true)
            listener?.onFeedback(Feel.TICK)
            return
        }
        if (k.code == KeyCode.CHAR && swipeWriting && page == Page.LETTERS) {
            mark(x, y)
            // Less than about a key's width is an unsteady tap; more is writing.
            if (!swiping && k.label[0] in 'a'..'z' && hypot(x - downX, y - downY) > .95f * (k.touchRight - k.touchLeft)) {
                swiping = true
                longPress.stop()
                ghost = null
            }
            if (swiping) return
        }
        if (k.code == KeyCode.CHAR && hypot(x - downX, y - downY) > 14 * dp) {
            val next = layout?.keyAt(x, y) ?: return
            if (next === k || next.code != KeyCode.CHAR) return
            down = next
            downAt = SystemClock.uptimeMillis() - 90
            longPress.stop()
            longPress.start(style.holdMs.toLong())
        }
    }

    private fun finish(at: Long) {
        longPress.stop()
        repeat.stop()
        val k = down
        // The release can reach us late. If the finger itself was quick, it was a tap, whatever the timer thought.
        if (k != null && at - pressedAt < style.holdMs && !cursorMoved) {
            if (alternates != null && k.code == KeyCode.CHAR) closeAlternates()
            movingCursor = false
        }
        val list = alternates
        when {
            list != null -> choose(list[alternate])
            swiping -> writeSwipe()
            tabDown >= 0 -> { goToTab(tabDown); listener?.onFeedback(Feel.TICK) }
            barDown == TOOLS_BUTTON -> show(Page.TOOLS)
            barDown >= 0 -> { tapBar(barDown); listener?.onFeedback(Feel.TICK) }
            scrolling -> velocity?.let {
                it.computeCurrentVelocity(1000)
                fling.fling(0, scroll.toInt(), 0, -it.yVelocity.toInt(), 0, 0, 0, maxScroll().toInt())
            }
            emojiDown != null -> { listener?.onFeedback(Feel.KEY); listener?.onEmoji(emojiDown!!) }
            k != null && !longDone && !movingCursor -> {
                if (k.code == KeyCode.CHAR) { ghost = k; ghostAt = SystemClock.uptimeMillis() }
                activate(k)
            }
        }
        if (touching) { glowUp = SystemClock.uptimeMillis(); touching = false }
        reset()
    }

    /** What a key does when it is let go, or tapped through TalkBack. Shift and delete act on the way down. */
    private fun activate(k: Key) {
        val l = listener ?: return
        when (k.code) {
            KeyCode.CHAR -> { l.onText(shown(k)); after(k) }
            KeyCode.SPACE -> {
                l.onSpace()
                if (page == Page.SYMBOLS || page == Page.MORE_SYMBOLS || page == Page.TOOLS || page == Page.VOICE) show(Page.LETTERS)
            }
            KeyCode.ENTER -> l.onEnter()
            KeyCode.TO_SYMBOLS -> show(Page.SYMBOLS)
            KeyCode.SWAP_SYMBOLS -> show(if (page == Page.SYMBOLS) Page.MORE_SYMBOLS else Page.SYMBOLS)
            KeyCode.TO_LETTERS -> show(Page.LETTERS)
            KeyCode.EMOJI -> show(Page.EMOJI)
            KeyCode.HAND_SWAP -> l.onHand(true)
            KeyCode.HAND_OFF -> l.onHand(false)
            KeyCode.CLIP -> l.onClip(k.index)
            KeyCode.CLIP_CLEAR -> { l.onClipClear(); show(Page.CLIPS) }
            KeyCode.SELECT -> { selecting = !selecting; invalidate(); nodes.changed() }
            KeyCode.EDIT -> l.onEdit(EditAction.entries[k.index], selecting)
            KeyCode.TOOL -> use(Tool.entries[k.index])
            KeyCode.MIC -> l.onMic()
            KeyCode.SHIFT, KeyCode.DELETE -> {}
        }
    }

    private fun use(t: Tool) = when (t) {
        Tool.CLIPBOARD -> show(Page.CLIPS)
        Tool.EDIT_TEXT -> show(Page.EDIT)
        else -> { listener?.onTool(t); Unit }
    }

    internal fun isSelecting() = selecting

    private fun after(k: Key) {
        if (k.code != KeyCode.CHAR) return
        if (page == Page.LETTERS && shift == SHIFT_ON) { shift = SHIFT_OFF; listener?.onShiftUsed() }
        if (page == Page.SYMBOLS && k.label == "'") show(Page.LETTERS)
    }

    private fun choose(s: String) {
        val fromEmoji = alternatesAreEmoji
        val k = down
        closeAlternates()
        if (fromEmoji) listener?.onEmoji(s) else { listener?.onText(s); k?.let { after(it) } }
    }

    private fun tapBar(i: Int) {
        if (suggestions.items.isEmpty()) tools.getOrNull(i)?.let(::use)
        else if (i < suggestions.items.size) listener?.onSuggestion(suggestions, i)
    }

    /**
     * A timer that waits its turn. If the phone stalls, the timer comes due while the finger's release is still in
     * the queue, and a quick tap would count as a long press. So a late timer first lets the waiting touches through.
     */
    private inner class HoldTimer(private val action: () -> Unit) : Runnable {
        private var due = 0L
        fun start(delay: Long) {
            timer.removeCallbacks(this)
            due = SystemClock.uptimeMillis() + delay
            timer.postAtTime(this, due)
        }
        fun stop() = timer.removeCallbacks(this)
        override fun run() { if (SystemClock.uptimeMillis() - due > LATE_MS) start(LATE_MS) else action() }
    }

    private val longPress = HoldTimer { onLong() }

    private val repeat: HoldTimer = HoldTimer { repeatDelete() }

    private fun repeatDelete() {
        if (down?.code != KeyCode.DELETE) return
        val words = ++repeats > 22
        listener?.onDelete(words)
        if (repeats % 2 == 0) listener?.onFeedback(Feel.DELETE)
        repeat.start(if (words) 130 else 48)
    }

    private fun onLong() {
        val e = emojiDown
        if (e != null) {
            val skins = emoji?.skins?.get(e) ?: return
            openAlternates(listOf(e) + skins, emojiX, emojiY - cellHeight() / 2, 46 * dp, true)
            return
        }
        val k = down ?: return
        when (k.code) {
            KeyCode.SPACE -> { movingCursor = true; cursorX = lastX; listener?.onFeedback(Feel.TICK); invalidate() }
            KeyCode.EMOJI -> { longDone = true; listener?.onPicker() }
            KeyCode.CHAR -> alternatesOf(k)?.let { openAlternates(it, k.centerX, k.y, 38 * dp, false) }
            else -> {}
        }
    }

    internal fun alternatesOf(k: Key): List<String>? {
        val s = KeyboardLayout.ALTERNATES[k.label] ?: return null
        if (style.numberRow && s.length == 1 && s[0].isDigit()) return null
        val capital = page == Page.LETTERS && shift > SHIFT_OFF
        return s.map { if (capital && it != 'ß') upper(it.toString()) else it.toString() }
    }

    private fun openAlternates(list: List<String>, x: Float, y: Float, cell: Float, fromEmoji: Boolean) {
        val w = min(cell, (width - 16 * dp) / list.size) * list.size + 8 * dp
        val l = max(4 * dp, min(width - w - 4 * dp, x - w / list.size / 2 - 4 * dp))
        val t = max(2 * dp, y - 56 * dp)
        alternatesBox.set(l, t, l + w, t + 52 * dp)
        alternates = list
        alternatesAreEmoji = fromEmoji
        listener?.onFeedback(Feel.TICK)
        pick(lastX)
        invalidate()
        nodes.changed()
    }

    private fun mark(x: Float, y: Float) {
        if (trailSize + 2 > trail.size) return
        if (trailSize >= 2 && hypot(x - trail[trailSize - 2], y - trail[trailSize - 1]) < 2 * dp) return
        trail[trailSize++] = x; trail[trailSize++] = y
    }

    private fun writeSwipe() {
        val l = layout ?: return
        var unit = 0f
        for (k in l.keys) if (k.code == KeyCode.CHAR && k.label[0] in 'a'..'z') {
            val i = k.label[0] - 'a'
            keyX[i] = k.centerX; keyY[i] = k.centerY
            if (k.label == "g") unit = k.touchRight - k.touchLeft
        }
        listener?.onSwipe(trail, trailSize, keyX, keyY, unit)
        listener?.onFeedback(Feel.TICK)
    }

    private fun closeAlternates() { if (alternates != null) { alternates = null; nodes.changed() } }

    private fun pick(x: Float) {
        val n = alternates?.size ?: return
        alternate = ((x - alternatesBox.left - 4 * dp) / alternateWidth(n)).toInt().coerceIn(0, n - 1)
    }

    private fun cancelTouch() {
        longPress.stop()
        repeat.stop()
        if (touching) { glowUp = SystemClock.uptimeMillis(); touching = false }
        reset()
    }

    private fun reset() {
        down = null; pointer = -1; emojiDown = null; tabDown = -1; barDown = -1
        scrolling = false; movingCursor = false; swiping = false; trailSize = 0
        closeAlternates()
        velocity?.recycle()
        velocity = null
    }

    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); cancelTouch() }

    // ---- TalkBack ----

    override fun getAccessibilityNodeProvider(): AccessibilityNodeProvider = nodes
    override fun dispatchHoverEvent(e: MotionEvent) = nodes.onHover(e) || super.dispatchHoverEvent(e)

    /** A double tap in TalkBack. */
    internal fun tapKey(k: Key) {
        listener?.onFeedback(feel(k))
        when (k.code) {
            KeyCode.SHIFT -> shift = (shift + 1) % 3   // off, one capital, caps lock
            KeyCode.DELETE -> listener?.onDelete(false)
            else -> activate(k)
        }
    }

    internal fun holdKey(k: Key): Boolean = when {
        k.code == KeyCode.EMOJI -> { listener?.onPicker(); true }
        k.code == KeyCode.DELETE -> { listener?.onDelete(true); true }
        k.code == KeyCode.CHAR -> alternatesOf(k)?.let {
            down = k; lastX = k.centerX; openAlternates(it, k.centerX, k.y, 38 * dp, false); true } ?: false
        else -> false
    }

    internal fun tapAlternate(i: Int) { alternates?.getOrNull(i)?.let { choose(it); reset() } }
    internal fun tapBarItem(i: Int) = tapBar(i)
    internal fun tapEmoji(s: String) { listener?.onFeedback(Feel.KEY); listener?.onEmoji(s) }
    internal fun moveBySpace(steps: Int) { listener?.onCursor(steps) }
    internal fun visibleRows(): IntRange {
        val ch = cellHeight()
        val first = ceil(scroll / ch - .3f).toInt().coerceAtLeast(0)
        val last = ((scroll + listBottom() - barHeight) / ch - .7f).toInt()
        return first..min(rows.size - 1, last)
    }
    internal val density get() = dp
}

private val DIGITS = Array(10) { "1234567890"[it].toString() }
