package app.appy.board

import android.view.KeyEvent
import android.view.inputmethod.InputConnection
import java.lang.reflect.Proxy

/** A text field to type into, without a phone. */
class FakeField(var text: String = "", var cursor: Int = text.length) {
    var actions = ArrayList<Int>()
    var menu = ArrayList<Int>()
    var keys = ArrayList<Int>()
    var selected: String? = null
    private var composing = 0

    val connection: InputConnection = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(InputConnection::class.java)) { _, m, a ->
        when (m.name) {
            "getTextBeforeCursor" -> text.substring(maxOf(0, cursor - (a[0] as Int)), cursor)
            "getTextAfterCursor" -> text.substring(cursor, minOf(text.length, cursor + (a[0] as Int)))
            "getSelectedText" -> selected
            "commitText" -> { val s = a[0].toString(); text = text.removeRange(cursor - composing, cursor); cursor -= composing; composing = 0; text = text.substring(0, cursor) + s + text.substring(cursor); cursor += s.length; true }
            "deleteSurroundingText" -> {
                val n = minOf(cursor, a[0] as Int)
                text = text.removeRange(cursor - n, cursor); cursor -= n; true
            }
            "performEditorAction" -> { actions.add(a[0] as Int); true }
            "performContextMenuAction" -> { menu.add(a[0] as Int); true }
            "setComposingText" -> {
                val s = a[0].toString()
                text = text.removeRange(cursor - composing, cursor); cursor -= composing
                text = text.substring(0, cursor) + s + text.substring(cursor); cursor += s.length; composing = s.length; true
            }
            "finishComposingText" -> { composing = 0; true }
            "beginBatchEdit", "endBatchEdit" -> true
            else -> error("not expected: ${m.name}")
        }
    } as InputConnection

    fun key(code: Int) {
        keys.add(code)
        if (code == KeyEvent.KEYCODE_DEL && cursor > 0) { text = text.removeRange(cursor - 1, cursor); cursor-- }
    }
}
