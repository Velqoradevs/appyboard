package app.appy.board

import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import kotlin.math.abs
import kotlin.math.min

/** Everything that changes the app's text. No drawing and no settings, so it can be tested on a PC. */
class TextEditor(
    private val connection: () -> InputConnection?,
    private val engine: WordEngine,
    private val sendKey: (code: Int, meta: Int) -> Unit,
    private val clock: () -> Long,
) {
    var policy = FieldPolicy()
    var suggest = false
    var autocorrect = false
    var doubleSpacePeriod = true

    /** Set right after a correction, so that backspace can bring back what was typed. */
    private var undoTyped: String? = null
    private var undoFixed = ""
    private var lastSpace = 0L

    fun begin() { undoTyped = null; lastSpace = 0 }

    /** The word before the cursor, or "" if the cursor is inside a word or text is selected. */
    fun currentWord(): String {
        val ic = connection() ?: return ""
        val after = ic.getTextAfterCursor(1, 0)
        if (!after.isNullOrEmpty() && WordEngine.wordChar(after[0])) return ""
        if (!ic.getSelectedText(0).isNullOrEmpty()) return ""
        return WordEngine.lastWord(ic.getTextBeforeCursor(48, 0))
    }

    fun type(text: String) {
        val ic = connection() ?: return
        undoTyped = null
        if (text.length == 1 && text in ".,?!:;") endWord(ic, text) else ic.commitText(text, 1)
    }

    /** Text that is not part of a word: emoji and pasted clips. */
    fun insert(text: String) {
        undoTyped = null
        connection()?.commitText(text, 1)
    }

    /** The text before the cursor when no word is being typed, for guessing what comes next. */
    fun beforeCursor(): CharSequence? {
        val ic = connection() ?: return null
        if (!ic.getSelectedText(0).isNullOrEmpty()) return null
        return ic.getTextBeforeCursor(80, 0)
    }

    /** Writes a swiped word, with a space first if the text needs one. Backspace takes the whole word away again. */
    fun swiped(word: String): String {
        val ic = connection() ?: return ""
        val before = ic.getTextBeforeCursor(1, 0)
        val gap = if (before.isNullOrEmpty() || before[0].isWhitespace() || before[0] in "([{\"'/@#-") "" else " "
        ic.commitText(gap + word, 1)
        undoTyped = ""
        undoFixed = gap + word
        lastSpace = 0
        return word
    }

    private var spoken = ""

    /** Shows what is heard so far, and keeps it once [done]. */
    fun dictate(text: String, done: Boolean) {
        val ic = connection() ?: return
        undoTyped = null
        if (spoken.isEmpty()) {
            val before = ic.getTextBeforeCursor(1, 0)
            spoken = if (before.isNullOrEmpty() || before[0].isWhitespace()) "\u200b" else " "
        }
        val shown = spoken.replace("\u200b", "") + text
        if (done) { ic.commitText(shown, 1); spoken = "" } else ic.setComposingText(shown, 1)
    }

    /** Keeps what was heard when dictation is stopped half way. */
    fun endDictation() { if (spoken.isNotEmpty()) { connection()?.finishComposingText(); spoken = "" } }

    fun space() {
        val ic = connection() ?: return
        val now = clock()
        undoTyped = null
        if (policy.correct && suggest && doubleSpacePeriod && now - lastSpace < DOUBLE_SPACE_MS) {
            val before = ic.getTextBeforeCursor(2, 0)
            if (before != null && before.length == 2 && before[1] == ' ' && before[0].isLetterOrDigit()) {
                replace(ic, 1, ". ")
                lastSpace = 0
                return
            }
        }
        endWord(ic, " ")
        lastSpace = now
    }

    fun delete(wholeWord: Boolean) {
        val ic = connection() ?: return
        val typed = undoTyped
        undoTyped = null
        if (typed != null && ic.getTextBeforeCursor(undoFixed.length, 0)?.toString() == undoFixed) {
            replace(ic, undoFixed.length, typed)
            if (policy.mayLearn) engine.learn(typed.dropLast(1), 2)
            return
        }
        if (wholeWord && ic.getSelectedText(0).isNullOrEmpty()) {
            val before = ic.getTextBeforeCursor(64, 0)
            if (!before.isNullOrEmpty()) {
                var end = before.length
                while (end > 0 && before[end - 1].isWhitespace()) end--
                var start = end
                while (start > 0 && WordEngine.wordChar(before[start - 1])) start--
                if (start < before.length) {
                    ic.deleteSurroundingText(before.length - start, 0)
                    return
                }
            }
        }
        // A key event, not a length: the app knows where an emoji made of several parts begins.
        sendKey(KeyEvent.KEYCODE_DEL, 0)
    }

    fun enter(info: EditorInfo) {
        val ic = connection() ?: return
        undoTyped = null
        val noAction = info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0
        when {
            info.actionLabel != null && !noAction -> ic.performEditorAction(info.actionId)
            FieldPolicy.actionLabel(info.imeOptions, null) != null ->
                ic.performEditorAction(info.imeOptions and EditorInfo.IME_MASK_ACTION)
            info.inputType == 0 -> sendKey(KeyEvent.KEYCODE_ENTER, 0)
            else -> ic.commitText("\n", 1)
        }
    }

    fun moveCursor(steps: Int) {
        val ic = connection() ?: return
        undoTyped = null
        // At the edge of the text an arrow key would jump out of the field.
        val beyond = if (steps < 0) ic.getTextBeforeCursor(1, 0) else ic.getTextAfterCursor(1, 0)
        if (beyond != null && beyond.isEmpty()) return
        val code = if (steps < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        repeat(min(12, abs(steps))) { sendKey(code, 0) }
    }

    fun edit(action: EditAction, selecting: Boolean) {
        val ic = connection() ?: return
        undoTyped = null
        val meta = if (selecting) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0
        if (action.menu != 0) ic.performContextMenuAction(action.menu) else sendKey(action.key, meta)
    }

    /** Puts a tapped suggestion in place of [word]. */
    fun accept(word: String, choice: String, first: Boolean) {
        val ic = connection() ?: return
        val emoji = isEmoji(choice)
        when {
            // An emoji joins the word it goes with instead of taking its place.
            emoji -> ic.commitText(if (word.isEmpty()) choice else " $choice ", 1)
            else -> replace(ic, word.length, if (policy.kind == FieldKind.TEXT) "$choice " else choice)
        }
        if (!emoji && policy.mayLearn) engine.learn(choice, if (first) 2 else 1)
        undoTyped = null
        lastSpace = 0
    }

    private fun endWord(ic: InputConnection, end: String) {
        val word = if (suggest) currentWord() else ""
        if (word.isNotEmpty()) {
            val fixed = if (autocorrect) engine.autoCorrection(word) else null
            if (fixed != null) {
                if (policy.mayLearn) learnPair(ic, word, fixed)
                replace(ic, word.length, fixed + end)
                undoTyped = word + end
                undoFixed = fixed + end
                return
            }
            if (policy.mayLearn) { engine.learn(word, 1); learnPair(ic, word, word) }
        }
        ic.commitText(end, 1)
    }

    /** [word] is still in the text; what matters is the one before it. */
    private fun learnPair(ic: InputConnection, word: String, meant: String) {
        val before = ic.getTextBeforeCursor(word.length + 26, 0)?.dropLast(word.length) ?: return
        if (!before.endsWith(' ')) return
        val first = WordEngine.lastWord(before.trimEnd())
        if (first.isNotEmpty()) engine.learnPair(first, meant)
    }

    private fun replace(ic: InputConnection, length: Int, text: String) {
        ic.beginBatchEdit()
        ic.deleteSurroundingText(length, 0)
        ic.commitText(text, 1)
        ic.endBatchEdit()
    }

    private companion object { const val DOUBLE_SPACE_MS = 700 }
}

fun isEmoji(s: String) = s.isNotEmpty() && s.codePointAt(0) > 0x2100

enum class EditAction(val label: String, val menu: Int = 0, val key: Int = 0, val spoken: String = label) {
    SELECT_ALL("Select all", menu = android.R.id.selectAll),
    CUT("Cut", menu = android.R.id.cut),
    COPY("Copy", menu = android.R.id.copy),
    PASTE("Paste", menu = android.R.id.paste),
    START("Start", key = KeyEvent.KEYCODE_MOVE_HOME),
    LEFT("←", key = KeyEvent.KEYCODE_DPAD_LEFT, spoken = "Left"),
    RIGHT("→", key = KeyEvent.KEYCODE_DPAD_RIGHT, spoken = "Right"),
    END("End", key = KeyEvent.KEYCODE_MOVE_END),
    UNDO("Undo", menu = android.R.id.undo),
    UP("↑", key = KeyEvent.KEYCODE_DPAD_UP, spoken = "Up"),
    DOWN("↓", key = KeyEvent.KEYCODE_DPAD_DOWN, spoken = "Down"),
    REDO("Redo", menu = android.R.id.redo),
}
