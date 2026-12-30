package app.appy.board

import kotlin.math.max
import kotlin.math.min

enum class Page { LETTERS, SYMBOLS, MORE_SYMBOLS, PAD, EMOJI, TOOLS, CLIPS, EDIT, VOICE }

enum class KeyCode { CHAR, SHIFT, DELETE, ENTER, SPACE, TO_SYMBOLS, TO_LETTERS, EMOJI, SWAP_SYMBOLS,
    HAND_SWAP, HAND_OFF, CLIP, CLIP_CLEAR, SELECT, TOOL, EDIT, MIC }

enum class KeyStyle { GLASS, FUNCTION, ACCENT }

enum class Tool(val label: String) {
    SETTINGS("Settings"), CLIPBOARD("Clipboard"), EDIT_TEXT("Edit text"), VOICE("Voice"),
    ONE_HAND("One hand"), BACKDROP("Backdrop"), LIGHT_DARK("Light / dark"), NUMBERS("Numbers"),
    SOUND("Sound"), VIBRATION("Vibration"), SWITCH("Switch"), HIDE("Hide");

    companion object {
        const val KEY = "tools"
        /** How many stand above the keys; the rest are behind the four squares. */
        const val ON_BAR = 7
        val USUAL = listOf(SETTINGS, CLIPBOARD, VOICE, EDIT_TEXT, ONE_HAND, BACKDROP, LIGHT_DARK, NUMBERS, SOUND, VIBRATION, SWITCH, HIDE)

        /** Reads a saved order. Unknown names are skipped and missing tools join at the end, so none can get lost. */
        fun order(saved: String?): List<Tool> {
            val named = saved.orEmpty().split(',').mapNotNull { n -> entries.firstOrNull { it.name == n } }.distinct()
            return named + USUAL.filter { it !in named }
        }
    }
}

/** One key: where it is drawn (x, y, w, h) and the larger area that answers to a finger (the t values). */
class Key(val code: KeyCode, val label: String, val style: KeyStyle = KeyStyle.GLASS, val index: Int = 0) {
    var x = 0f; var y = 0f; var w = 0f; var h = 0f
    var touchLeft = 0f; var touchTop = 0f; var touchRight = 0f; var touchBottom = 0f
    val centerX get() = x + w / 2
    val centerY get() = y + h / 2
}

/** Everything the positions of the keys depend on. */
data class LayoutSpec(
    val page: Page, val kind: FieldKind, val enterLabel: String?, val width: Int, val height: Int, val inset: Int,
    val dp: Float, val barHeight: Float, val lift: Float, val gap: Float, val hand: Int, val numberRow: Boolean,
    val landscape: Boolean, val clips: List<String> = emptyList(), val tools: List<Tool> = Tool.USUAL,
)

/** Works out the keys of a page. Plain Kotlin, so it can run on any thread and in tests. */
class KeyboardLayout(val spec: LayoutSpec) {
    val keys = ArrayList<Key>(48)
    val rowHeight: Float
    private val dp = spec.dp
    private val gapX = spec.gap * dp
    private val gapY = (if (spec.landscape) 1.5f else 4.5f) * dp + gapX

    init {
        val bottom = spec.height - spec.inset - spec.lift * dp
        val top = spec.barHeight
        val oneHanded = spec.hand > 0 && spec.page < Page.EMOJI
        val width = if (oneHanded) spec.width * .84f else spec.width.toFloat()
        val originX = if (oneHanded && spec.hand == 2) spec.width - width else 0f
        rowHeight = (bottom - top - 5 * dp) / (4f + if (spec.numberRow) NUMBER_ROW else 0f)
        val left = originX + 2.5f * dp
        val unit = (width - 5 * dp) / 10f
        when (spec.page) {
            Page.EMOJI -> bottomBar(left, bottom - 5 * dp - rowHeight, unit, Key(KeyCode.SPACE, "space"))
            Page.TOOLS, Page.CLIPS, Page.EDIT, Page.VOICE -> panel(left, top, bottom, unit)
            Page.PAD -> pad(left, top, (width - 5 * dp) / 4f, (bottom - top - 5 * dp) / 4f)
            else -> typing(left, top, unit, originX, width)
        }
        if (oneHanded) {
            val x = if (spec.hand == 2) 0f else width
            val h = (bottom - top) / 2f
            put(Key(KeyCode.HAND_SWAP, if (spec.hand == 2) "‹" else "›", KeyStyle.FUNCTION), x, top, spec.width - width, h)
            put(Key(KeyCode.HAND_OFF, "⤢", KeyStyle.FUNCTION), x, top + h, spec.width - width, h)
        }
    }

    /** The key under a point, or the nearest one within 24 dp, so a tap in a gap still types. */
    fun keyAt(x: Float, y: Float): Key? {
        var best: Key? = null
        var bestDistance = 24 * dp * 24 * dp
        for (k in keys) {
            val dx = max(0f, max(k.touchLeft - x, x - k.touchRight))
            val dy = max(0f, max(k.touchTop - y, y - k.touchBottom))
            if (x >= k.touchLeft && x < k.touchRight && y >= k.touchTop && y < k.touchBottom) return k
            val d = dx * dx + dy * dy
            if (d < bestDistance) { bestDistance = d; best = k }
        }
        return best
    }

    private fun put(k: Key, x: Float, y: Float, w: Float, h: Float) {
        k.touchLeft = x; k.touchTop = y; k.touchRight = x + w; k.touchBottom = y + h
        k.x = x + gapX / 2; k.y = y + gapY / 2; k.w = w - gapX; k.h = h - gapY
        keys += k
    }

    private fun row(chars: String, x: Float, y: Float, w: Float, h: Float) =
        chars.forEachIndexed { i, c -> put(Key(KeyCode.CHAR, c.toString()), x + i * w, y, w, h) }

    private fun bottomBar(left: Float, y: Float, unit: Float, middle: Key) {
        put(Key(KeyCode.TO_LETTERS, "ABC", KeyStyle.FUNCTION), left, y, unit * 1.7f, rowHeight)
        put(middle, left + 1.7f * unit, y, unit * 6.6f, rowHeight)
        put(Key(KeyCode.DELETE, "", KeyStyle.FUNCTION), left + 8.3f * unit, y, unit * 1.7f, rowHeight)
    }

    private fun panel(left: Float, top: Float, bottom: Float, unit: Float) {
        val cell = (spec.width - 5 * dp) / 4f
        val barY = bottom - 5 * dp - rowHeight
        val h = (barY - top) / 3f
        when (spec.page) {
            Page.CLIPS -> spec.clips.take(6).forEachIndexed { i, s ->
                put(Key(KeyCode.CLIP, s, index = i), left + i % 2 * cell * 2, top + i / 2 * h, cell * 2, h)
            }
            Page.VOICE -> {
                val w = min(cell * 1.3f, h * 2.2f)
                put(Key(KeyCode.MIC, "", KeyStyle.ACCENT), (spec.width - w) / 2, top + h * .55f, w, h * 1.5f)
            }
            Page.TOOLS -> spec.tools.forEachIndexed { i, t ->
                put(Key(KeyCode.TOOL, t.label, index = t.ordinal), left + i % 4 * cell, top + i / 4 * h, cell, h)
            }
            else -> EditAction.entries.forEachIndexed { i, a ->
                put(Key(KeyCode.EDIT, a.label, index = i), left + i % 4 * cell, top + i / 4 * h, cell, h)
            }
        }
        bottomBar(left, barY, unit, when (spec.page) {
            Page.CLIPS -> Key(KeyCode.CLIP_CLEAR, "Clear all")
            Page.EDIT -> Key(KeyCode.SELECT, "Select while moving")
            else -> Key(KeyCode.SPACE, "space")
        })
    }

    private fun pad(left: Float, top: Float, w: Float, h: Float) {
        arrayOf("123", "456", "789", ".0,").forEachIndexed { i, s -> row(s, left, top + i * h, w, h) }
        val x = left + 3 * w
        put(Key(KeyCode.DELETE, "", KeyStyle.FUNCTION), x, top, w, h)
        put(Key(KeyCode.CHAR, "-"), x, top + h, w / 2, h)
        put(Key(KeyCode.CHAR, "+"), x + w / 2, top + h, w / 2, h)
        put(Key(KeyCode.TO_SYMBOLS, "#+=", KeyStyle.FUNCTION), x, top + 2 * h, w, h)
        put(Key(KeyCode.ENTER, spec.enterLabel.orEmpty(), KeyStyle.ACCENT), x, top + 3 * h, w, h)
    }

    private fun typing(left: Float, top: Float, u: Float, originX: Float, width: Float) {
        val h = rowHeight
        var y = top
        if (spec.numberRow) { row("1234567890", left, y, u, h * NUMBER_ROW); y += h * NUMBER_ROW }
        if (spec.page == Page.LETTERS) {
            row("qwertyuiop", left, y, u, h)
            row("asdfghjkl", left + u / 2, y + h, u, h)
            keys[keys.size - 9].touchLeft = originX
            keys[keys.size - 1].touchRight = originX + width
            y += 2 * h
            put(Key(KeyCode.SHIFT, "", KeyStyle.FUNCTION), left, y, u * 1.42f, h)
            row("zxcvbnm", left + 1.5f * u, y, u, h)
        } else {
            val first = spec.page == Page.SYMBOLS
            val top1 = if (!first) (if (spec.numberRow) "°©®™§¶¿¡«»" else "[]{}#%^*+=")
                else if (spec.numberRow) "[]{}#%^*+=" else "1234567890"
            row(top1, left, y, u, h)
            row(if (first) "-/:;()₹&@\"" else "_\\|~<>\$€£•", left, y + h, u, h)
            y += 2 * h
            put(Key(KeyCode.SWAP_SYMBOLS, if (first) "#+=" else "123", KeyStyle.FUNCTION), left, y, u * 1.42f, h)
            row(".,?!'", left + 1.5f * u, y, 7 * u / 5, h)
        }
        put(Key(KeyCode.DELETE, "", KeyStyle.FUNCTION), left + 8.58f * u, y, u * 1.42f, h)
        y += h
        val letters = spec.page == Page.LETTERS
        put(Key(if (letters) KeyCode.TO_SYMBOLS else KeyCode.TO_LETTERS, if (letters) "123" else "ABC",
            KeyStyle.FUNCTION), left, y, u * 1.35f, h)
        put(Key(KeyCode.EMOJI, "", KeyStyle.FUNCTION), left + 1.35f * u, y, u * 1.15f, h)
        var from = left + 2.5f * u
        val enterX = left + 7.8f * u
        var to = enterX
        if (letters && spec.kind != FieldKind.TEXT) {
            put(Key(KeyCode.CHAR, if (spec.kind == FieldKind.EMAIL) "@" else "/"), from, y, u, h)
            put(Key(KeyCode.CHAR, "."), to - u, y, u, h)
            from += u; to -= u
        }
        put(Key(KeyCode.SPACE, "space"), from, y, to - from, h)
        put(Key(KeyCode.ENTER, spec.enterLabel.orEmpty(), KeyStyle.ACCENT), enterX, y, u * 2.2f, h)
    }

    companion object {
        const val NUMBER_ROW = .86f

        /** Extra characters behind a long press. */
        val ALTERNATES: Map<String, String> = listOf("q1", "w2", "e3éèêëē", "r4", "t5", "y6ýÿ", "u7úùûüū", "i8íìîïī",
            "o9óòôöõø", "p0", "aàáâäãåā", "sßś", "dđ", "gğ", "lł", "zžźż", "cçćč", "nñń", "-–—•", "/\\", "\$₹€£¥",
            "₹\$€£¥", "&§", "\"“”„", ".…", "?¿", "!¡", "'‘’`", "%‰", "=≠≈", "0°").associate { it.take(1) to it.drop(1) }

        fun radius(k: Key, r: Float) = min(k.h / 2, r)
    }
}
