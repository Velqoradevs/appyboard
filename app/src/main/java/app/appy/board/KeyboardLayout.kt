package app.appy.board

import kotlin.math.max
import kotlin.math.min

enum class Page { LETTERS, SYMBOLS, MORE_SYMBOLS, PAD, EMOJI, TOOLS, CLIPS, EDIT, VOICE, FONTS }

enum class KeyCode { CHAR, SHIFT, DELETE, ENTER, SPACE, TO_SYMBOLS, TO_LETTERS, EMOJI, SWAP_SYMBOLS,
    HAND_SWAP, HAND_OFF, CLIP, CLIP_CLEAR, SELECT, TOOL, EDIT, MIC, LANGUAGE, FONT }

enum class KeyStyle { GLASS, FUNCTION, ACCENT }

/** [art] is the picture's place in [Icons]. */
enum class Tool(val label: String, val art: Int) {
    SETTINGS("Settings", 0), CLIPBOARD("Clipboard", 1), EDIT_TEXT("Edit text", 2), VOICE("Voice", 3),
    ONE_HAND("One hand", 4), BACKDROP("Backdrop", 5), LIGHT_DARK("Light / dark", 6), NUMBERS("Numbers", 7),
    SOUND("Sound", 8), VIBRATION("Vibration", 9), SWITCH("Switch", 10), HIDE("Hide", 11),
    FONTS("Fonts", Icons.FANCY), EFFECTS("Effects", Icons.EFFECTS), LANGUAGE("Language", Icons.LANGUAGES), EMOJI("Emoji", Icons.FACE);

    companion object {
        const val KEY = "tools"
        /** How many stand above the keys; the rest are behind the four squares. */
        const val ON_BAR = 7
        val USUAL = listOf(SETTINGS, FONTS, CLIPBOARD, VOICE, EFFECTS, EDIT_TEXT, BACKDROP, LANGUAGE, LIGHT_DARK, NUMBERS, SOUND,
            VIBRATION, ONE_HAND, EMOJI, SWITCH, HIDE)

        /** Reads a saved order. Unknown names are skipped and missing tools join at the end, so none can get lost. */
        fun order(saved: String?): List<Tool> {
            val named = saved.orEmpty().split(',').mapNotNull { n -> entries.firstOrNull { it.name == n } }.distinct()
            return named + USUAL.filter { it !in named }
        }
    }
}

/** One key: where it is drawn (x, y, w, h) and the larger area that answers to a finger (the t values). */
class Key(val code: KeyCode, val label: String, val style: KeyStyle = KeyStyle.GLASS, val index: Int = 0, val digit: String = "") {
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
    val language: Language = Language.ENGLISH,
    /** Whether there is a key to change the language. */
    val many: Boolean = false,
    /** The arrangement known from Galaxy phones: comma and full stop beside space, a plain return key. */
    val galaxy: Boolean = false,
    /** How the letters stand when the phone is on its side: [WIDE], [SPLIT] or [NUMBERS]. */
    val split: Int = WIDE,
) {
    companion object { const val WIDE = 0; const val SPLIT = 1; const val NUMBERS = 2 }
}

/** Works out the keys of a page. Plain Kotlin, so it can run on any thread and in tests. */
class KeyboardLayout(val spec: LayoutSpec) {
    val keys = ArrayList<Key>(48)
    val rowHeight: Float
    /** How far one letter is from the next. */
    var letterWidth = 0f; private set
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
            Page.TOOLS, Page.CLIPS, Page.EDIT, Page.VOICE, Page.FONTS -> panel(left, top, bottom, unit)
            Page.PAD -> pad(left, top, (width - 5 * dp) / 4f, (bottom - top - 5 * dp) / 4f)
            else -> if (spec.landscape && spec.split != LayoutSpec.WIDE && spec.width >= NARROWEST * dp) halves(left, top)
                else typing(left, top, unit, originX, width)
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
                put(Key(KeyCode.TOOL, t.label, index = t.ordinal), left + i % 6 * cell / 1.5f, top + i / 6 * h, cell / 1.5f, h)
            }
            Page.FONTS -> LetterStyle.entries.forEachIndexed { i, s ->
                put(Key(KeyCode.FONT, s.label, index = i), left + i % 6 * cell / 1.5f, top + i / 6 * h, cell / 1.5f, h)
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

    /** For two thumbs: the same keys in two halves at the edges, and between them nothing or a number pad. */
    private fun halves(left: Float, top: Float) {
        val all = spec.width - 5 * dp
        val numbers = spec.split == LayoutSpec.NUMBERS
        // The left half reaches half a key past the middle, as g and v do.
        val u = min(62 * dp, all / if (numbers) 14f else 12f)
        val apart = all - 10 * u
        typing(left, top, u, 0f, 10 * u + 5 * dp)
        val middle = left + 5 * u + 1
        for (k in keys.toList()) {
            if (k.code == KeyCode.SPACE) {
                // One space key for each thumb.
                val from = k.touchLeft; val to = k.touchRight; val y = k.touchTop; val h = k.touchBottom - y
                keys -= k
                put(Key(KeyCode.SPACE, k.label), from, y, left + 5.5f * u - from, h)
                put(Key(KeyCode.SPACE, k.label), left + 5 * u + apart, y, to - left - 5 * u, h)
            } else if (k.centerX > middle) { k.x += apart; k.touchLeft += apart; k.touchRight += apart }
        }
        if (!numbers) return
        val w = min(u, (apart - 1.1f * u) / 3)
        val x = left + 5.5f * u + (apart - .5f * u - 3 * w) / 2
        val y = top + if (spec.numberRow) rowHeight * NUMBER_ROW else 0f
        arrayOf("123", "456", "789", ".0,").forEachIndexed { i, s -> row(s, x, y + i * rowHeight, w, rowHeight) }
    }

    private fun typing(left: Float, top: Float, u: Float, originX: Float, width: Float) {
        val h = rowHeight
        var y = top
        if (spec.numberRow) { row("1234567890", left, y, u, h * NUMBER_ROW); y += h * NUMBER_ROW }
        if (spec.page == Page.LETTERS) {
            val (a, b, last) = spec.language.rows
            // Languages with more letters than English get narrower keys, never fewer.
            val w = min(u, 10 * u / max(a.length, b.length))
            letterWidth = w
            for ((i, r) in listOf(a, b).withIndex()) {
                val from = keys.size
                r.forEachIndexed { k, c -> put(Key(KeyCode.CHAR, c.toString(), digit = if (i == 0 && k < 10) DIGITS[k] else ""),
                    left + (10 * u - r.length * w) / 2 + k * w, y, w, h) }
                keys[from].touchLeft = originX
                keys[keys.size - 1].touchRight = originX + width
                y += h
            }
            val shift = spec.language.hasShift
            val side = ((10 * u - last.length * w) / 2).coerceIn(1.2f * u, 1.5f * u)
            val room = 10 * u - side - if (shift) side else 0f
            val lw = min(w, room / last.length)
            if (shift) put(Key(KeyCode.SHIFT, "", KeyStyle.FUNCTION), left, y, side - .08f * u, h)
            val from = keys.size
            row(last, left + (if (shift) side else 0f) + (room - last.length * lw) / 2, y, lw, h)
            if (!shift) keys[from].touchLeft = originX
            put(Key(KeyCode.DELETE, "", KeyStyle.FUNCTION), left + 10 * u - side + .08f * u, y, side - .08f * u, h)
        } else {
            val first = spec.page == Page.SYMBOLS
            val top1 = if (!first) (if (spec.numberRow) "°©®™§¶¿¡«»" else "[]{}#%^*+=")
                else if (spec.numberRow) "[]{}#%^*+=" else "1234567890"
            row(top1, left, y, u, h)
            row(if (first) "-/:;()₹&@\"" else "_\\|~<>\$€£•", left, y + h, u, h)
            y += 2 * h
            put(Key(KeyCode.SWAP_SYMBOLS, if (spec.galaxy) (if (first) "1/2" else "2/2") else if (first) "#+=" else "123", KeyStyle.FUNCTION),
                left, y, u * 1.42f, h)
            row("${spec.language.stop}${spec.language.comma}${spec.language.question}!'", left + 1.5f * u, y, 7 * u / 5, h)
            put(Key(KeyCode.DELETE, "", KeyStyle.FUNCTION), left + 8.58f * u, y, u * 1.42f, h)
        }
        y += h
        val letters = spec.page == Page.LETTERS
        put(Key(if (letters) KeyCode.TO_SYMBOLS else KeyCode.TO_LETTERS, if (!letters) "ABC" else if (spec.galaxy) "!#1" else "123",
            KeyStyle.FUNCTION), left, y, u * 1.35f, h)
        var from = left + 1.35f * u
        val enterX = left + (if (spec.galaxy) 8.5f else 7.8f) * u
        var to = enterX
        if (spec.galaxy) {
            if (spec.many) { put(Key(KeyCode.LANGUAGE, "", KeyStyle.FUNCTION), from, y, u, h); from += u }
            // Comma and full stop stand beside the space key; emoji live in the bar above.
            put(Key(KeyCode.CHAR, when (spec.kind) { FieldKind.EMAIL -> "@"; FieldKind.URI -> "/"; else -> spec.language.comma.toString() }), from, y, u, h)
            put(Key(KeyCode.CHAR, if (spec.kind == FieldKind.TEXT) spec.language.stop.toString() else "."), to - u, y, u, h)
            from += u; to -= u
        } else {
            put(Key(KeyCode.EMOJI, "", KeyStyle.FUNCTION), from, y, u * 1.15f, h)
            from += 1.15f * u
            if (spec.many) { put(Key(KeyCode.LANGUAGE, "", KeyStyle.FUNCTION), from, y, u, h); from += u }
            if (letters && spec.kind != FieldKind.TEXT) {
                put(Key(KeyCode.CHAR, if (spec.kind == FieldKind.EMAIL) "@" else "/"), from, y, u, h)
                put(Key(KeyCode.CHAR, "."), to - u, y, u, h)
                from += u; to -= u
            }
        }
        put(Key(KeyCode.SPACE, "space"), from, y, to - from, h)
        put(Key(KeyCode.ENTER, spec.enterLabel.orEmpty(), if (spec.galaxy) KeyStyle.FUNCTION else KeyStyle.ACCENT), enterX, y, left + 10 * u - enterX, h)
    }

    /** What a long press on [k] offers. */
    fun behind(k: Key): String {
        val own = if (spec.page == Page.LETTERS) spec.language.behind(k.label) else ALTERNATES[k.label].orEmpty() + spec.language.behind(k.label)
        return (if (spec.numberRow) "" else k.digit) + own.ifEmpty { ALTERNATES[k.label].orEmpty() }
    }

    companion object {
        const val NUMBER_ROW = .86f
        /** Below this width, in dp, two halves would leave the keys too small. */
        private const val NARROWEST = 560
        private val DIGITS = Array(10) { "${(it + 1) % 10}" }

        /** Extra characters behind a long press on a sign or digit; letters have theirs in [Language]. */
        val ALTERNATES: Map<String, String> = listOf("-–—•", "/\\", "\$₹€£¥",
            "₹\$€£¥", "&§", "\"“”„", ".…।", "।.॥", "۔.…", "،,;", ",;", "؟?", "?¿", "!¡", "'‘’`", "%‰", "=≠≈", "0°").associate { it.take(1) to it.drop(1) }

        fun radius(k: Key, r: Float) = min(k.h / 2, r)
    }
}
