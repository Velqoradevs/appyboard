package app.appy.board

import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider

/**
 * Tells TalkBack about the keys. The keyboard is one drawn surface, so without this a screen reader
 * would find nothing at all. Each key, suggestion and emoji becomes a "virtual" button.
 */
class KeyNodes(private val view: KeyboardView) : AccessibilityNodeProvider() {
    private val manager = view.context.getSystemService(AccessibilityManager::class.java)
    private var focused = View.NO_ID
    private var hovered = View.NO_ID
    private val place = IntArray(2)

    private class Item(val label: String, val bounds: Rect, val key: Key? = null, val selected: Boolean = false,
                       val hold: String? = null)

    /** The buttons on screen now, by id. */
    private fun items(): Map<Int, Item> {
        val out = LinkedHashMap<Int, Item>()
        val dp = view.density
        fun rect(l: Float, t: Float, r: Float, b: Float) = Rect(l.toInt(), t.toInt(), r.toInt(), b.toInt())
        view.alternates?.let { list ->
            val w = view.alternateWidth(list.size)
            val q = view.alternatesBox
            list.forEachIndexed { i, s ->
                val l = q.left + 4 * dp + i * w
                out[ALTERNATE + i] = Item(name(s), rect(l, q.top, l + w, q.bottom))
            }
            return out
        }
        val bar = view.barBottom()
        when {
            view.page == Page.EMOJI -> {
                val tab = (view.width - 12 * dp) / maxOf(1, view.tabIcon.size)
                val current = view.currentTab()
                view.tabName.forEachIndexed { i, s ->
                    out[TAB + i] = Item("$s emoji", rect(6 * dp + i * tab, 0f, 6 * dp + (i + 1) * tab, bar), selected = i == current)
                }
                val ch = view.cellHeight()
                val cw = view.cell()
                for (r in view.visibleRows()) (view.rows[r] as? List<*>)?.forEachIndexed { i, s ->
                    val top = bar + r * ch - view.scroll
                    out[EMOJI + r * view.columnCount() + i] = Item(name(s as String), rect(i * cw, top, (i + 1) * cw, top + ch))
                }
            }
            view.page < Page.EMOJI -> {
                val n = view.barCount()
                val w = view.barWidth() / maxOf(1, n)
                val s = view.suggestions
                for (i in 0 until n) {
                    val word = if (s.items.isEmpty()) view.bar[i].label else name(s.items[i])
                    val label = when {
                        s.items.isEmpty() || isEmoji(s.items[i]) -> word
                        s.word.isEmpty() -> "$word, next word"
                        s.auto == i -> "$word, correction"
                        i == 0 -> "$word, as typed"
                        else -> "$word, suggestion"
                    }
                    out[BAR + i] = Item(label, rect(i * w, 0f, (i + 1) * w, bar))
                }
                out[TOOLS] = Item("Tools", rect(view.barWidth(), 0f, view.width.toFloat(), bar))
            }
        }
        view.keys.forEachIndexed { i, k ->
            out[KEY + i] = Item(describe(k), rect(k.touchLeft, k.touchTop, k.touchRight, k.touchBottom), k,
                selected = (k.code == KeyCode.SHIFT && view.shift > 0) || (k.code == KeyCode.SELECT && view.isSelecting()) ||
                    (k.code == KeyCode.TOOL && view.isOn(Tool.entries[k.index])) || (k.code == KeyCode.FONT && view.writing.ordinal == k.index),
                hold = when {
                    k.code == KeyCode.EMOJI -> "switch keyboard"
                    k.code == KeyCode.LANGUAGE -> "choose languages"
                    k.code == KeyCode.DELETE -> "delete word"
                    k.code == KeyCode.CHAR && view.alternatesOf(k) != null -> "more characters"
                    else -> null
                })
        }
        return out
    }

    private fun describe(k: Key) = when (k.code) {
        KeyCode.CHAR -> name(view.shown(k))
        KeyCode.SHIFT -> when (view.shift) {
            KeyboardView.SHIFT_OFF -> "Shift"; KeyboardView.SHIFT_ON -> "Shift, on"; else -> "Caps lock, on" }
        KeyCode.DELETE -> "Delete"
        KeyCode.ENTER -> k.label.ifEmpty { "Enter" }
        KeyCode.SPACE -> "Space"
        KeyCode.TO_SYMBOLS -> "Symbols"
        KeyCode.TO_LETTERS -> "Letters"
        KeyCode.EMOJI -> "Emoji"
        KeyCode.LANGUAGE -> "Next language, now ${view.language.english}"
        KeyCode.FONT -> k.label + " letters"
        KeyCode.SWAP_SYMBOLS -> if (view.page == Page.SYMBOLS) "More symbols" else "Symbols and numbers"
        KeyCode.HAND_SWAP -> "Move keyboard to the other side"
        KeyCode.HAND_OFF -> "Full width keyboard"
        KeyCode.CLIP -> "Paste " + k.label.take(80)
        KeyCode.CLIP_CLEAR -> "Clear clipboard history"
        KeyCode.SELECT, KeyCode.TOOL -> k.label
        KeyCode.MIC -> if (view.voice.listening) "Stop listening" else "Speak"
        KeyCode.EDIT -> EditAction.entries[k.index].spoken
    }

    private fun name(s: String): String = when {
        s.length == 1 && s[0].isUpperCase() -> "Capital $s"
        s.length == 1 -> SYMBOLS[s[0]] ?: if (s[0].isLetterOrDigit() || Character.getType(s[0]) == Character.UNASSIGNED.toInt()) s
            else Character.getName(s[0].code)?.lowercase(java.util.Locale.ROOT) ?: s
        isEmoji(s) -> Character.getName(s.codePointAt(0))?.lowercase(java.util.Locale.ROOT) ?: view.emoji?.names?.get(s) ?: s
        else -> s
    }

    override fun createAccessibilityNodeInfo(id: Int): AccessibilityNodeInfo? {
        val items = items()
        view.getLocationOnScreen(place)
        if (id == HOST_VIEW_ID) {
            @Suppress("DEPRECATION") val info = AccessibilityNodeInfo.obtain(view)
            view.onInitializeAccessibilityNodeInfo(info)
            info.className = "android.inputmethodservice.Keyboard"
            info.contentDescription = "AppyBoard"
            if (view.page == Page.EMOJI) {
                info.isScrollable = true
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
            }
            items.keys.forEach { info.addChild(view, it) }
            return info
        }
        val item = items[id] ?: return null
        @Suppress("DEPRECATION") val info = AccessibilityNodeInfo.obtain(view, id)
        info.setParent(view)
        info.packageName = view.context.packageName
        info.className = "android.widget.Button"
        info.contentDescription = item.label
        @Suppress("DEPRECATION") info.setBoundsInParent(item.bounds)
        info.setBoundsInScreen(Rect(item.bounds).apply { offset(place[0], place[1]) })
        info.isEnabled = true
        info.isVisibleToUser = view.isShown
        info.isSelected = item.selected
        info.isClickable = true
        info.isFocusable = true
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
        // Lets TalkBack use its own "lift to type" setting on our keys.
        if (Build.VERSION.SDK_INT >= 29) info.isTextEntryKey = item.key != null
        item.hold?.let {
            info.isLongClickable = true
            info.addAction(AccessibilityNodeInfo.AccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK, it))
        }
        if (item.key?.code == KeyCode.SPACE) {
            info.addAction(AccessibilityNodeInfo.AccessibilityAction(MOVE_LEFT, "move cursor left"))
            info.addAction(AccessibilityNodeInfo.AccessibilityAction(MOVE_RIGHT, "move cursor right"))
        }
        info.isAccessibilityFocused = focused == id
        info.addAction(if (focused == id) AccessibilityNodeInfo.AccessibilityAction.ACTION_CLEAR_ACCESSIBILITY_FOCUS
            else AccessibilityNodeInfo.AccessibilityAction.ACTION_ACCESSIBILITY_FOCUS)
        return info
    }

    override fun performAction(id: Int, action: Int, args: Bundle?): Boolean {
        if (id == HOST_VIEW_ID) return when (action) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> view.scrollBy(1)
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> view.scrollBy(-1)
            else -> view.performAccessibilityAction(action, args)
        }
        val item = items()[id] ?: return false
        when (action) {
            AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS -> {
                if (focused == id) return false
                focused = id
                send(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED, item.label)
            }
            AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS -> {
                if (focused != id) return false
                focused = View.NO_ID
                send(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED, item.label)
            }
            AccessibilityNodeInfo.ACTION_CLICK -> {
                click(id, item)
                send(id, AccessibilityEvent.TYPE_VIEW_CLICKED, item.label)
            }
            AccessibilityNodeInfo.ACTION_LONG_CLICK -> return item.key?.let { view.holdKey(it) } ?: false
            MOVE_LEFT -> view.moveBySpace(-1)
            MOVE_RIGHT -> view.moveBySpace(1)
            else -> return false
        }
        view.invalidate()
        return true
    }

    private fun click(id: Int, item: Item) {
        when {
            item.key != null -> view.tapKey(item.key)
            id >= EMOJI -> {
                val n = view.columnCount()
                ((view.rows.getOrNull((id - EMOJI) / n) as? List<*>)?.getOrNull((id - EMOJI) % n) as? String)?.let(view::tapEmoji)
            }
            id >= ALTERNATE -> view.tapAlternate(id - ALTERNATE)
            id >= TAB -> view.goToTab(id - TAB)
            id == TOOLS -> view.show(Page.TOOLS)
            else -> view.tapBarItem(id - BAR)
        }
    }

    /** With TalkBack on, a finger on the screen arrives here as a hover. */
    fun onHover(e: MotionEvent): Boolean {
        if (!manager.isTouchExplorationEnabled) return false
        val id = if (e.action == MotionEvent.ACTION_HOVER_EXIT) View.NO_ID else at(e.x, e.y)
        if (id != hovered) {
            val old = hovered
            hovered = id
            if (id != View.NO_ID) send(id, AccessibilityEvent.TYPE_VIEW_HOVER_ENTER, null)
            if (old != View.NO_ID) send(old, AccessibilityEvent.TYPE_VIEW_HOVER_EXIT, null)
        }
        return true
    }

    private fun at(x: Float, y: Float): Int {
        val all = items()
        all.entries.firstOrNull { it.value.bounds.contains(x.toInt(), y.toInt()) }?.let { return it.key }
        return View.NO_ID
    }

    fun changed() {
        if (!manager.isEnabled) return
        focused = View.NO_ID
        view.parent ?: return
        @Suppress("DEPRECATION") val e = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
        e.contentChangeTypes = AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE
        e.packageName = view.context.packageName
        e.setSource(view)
        view.parent.requestSendAccessibilityEvent(view, e)
    }

    private fun send(id: Int, type: Int, label: String?) {
        if (!manager.isEnabled || view.parent == null) return
        @Suppress("DEPRECATION") val e = AccessibilityEvent.obtain(type)
        e.packageName = view.context.packageName
        e.className = "android.widget.Button"
        e.contentDescription = label ?: items()[id]?.label
        e.setSource(view, id)
        view.parent.requestSendAccessibilityEvent(view, e)
    }

    private companion object {
        const val KEY = 0
        const val BAR = 1000
        const val TOOLS = 1999
        const val TAB = 2000
        const val ALTERNATE = 3000
        const val EMOJI = 10_000
        const val MOVE_LEFT = 0x01000001
        const val MOVE_RIGHT = 0x01000002

        val SYMBOLS = mapOf('.' to "Full stop", ',' to "Comma", '?' to "Question mark", '!' to "Exclamation mark",
            '\'' to "Apostrophe", '"' to "Quote", '-' to "Hyphen", '/' to "Slash", ':' to "Colon", ';' to "Semicolon",
            '(' to "Open bracket", ')' to "Close bracket", '₹' to "Rupee", '$' to "Dollar", '€' to "Euro", '£' to "Pound",
            '¥' to "Yen", '&' to "And", '@' to "At", '[' to "Open square bracket", ']' to "Close square bracket",
            '{' to "Open brace", '}' to "Close brace", '#' to "Hash", '%' to "Per cent", '^' to "Caret", '*' to "Star",
            '+' to "Plus", '=' to "Equals", '_' to "Underscore", '\\' to "Backslash", '|' to "Vertical bar", '~' to "Tilde",
            '<' to "Less than", '>' to "Greater than", '•' to "Bullet", '°' to "Degrees", '–' to "En dash", '—' to "Em dash",
            '…' to "Ellipsis", '§' to "Section", '©' to "Copyright", '®' to "Registered", '™' to "Trade mark",
            '¶' to "Paragraph", '¿' to "Inverted question mark", '¡' to "Inverted exclamation mark",
            '«' to "Open guillemet", '»' to "Close guillemet", '≠' to "Not equal", '≈' to "About equal", '‰' to "Per mille",
            '`' to "Backtick", '‘' to "Open single quote", '’' to "Close single quote", '“' to "Open double quote",
            '”' to "Close double quote", '„' to "Low quote")
    }
}
