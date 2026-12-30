package app.appy.board

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import java.io.FileDescriptor
import java.io.PrintWriter

/**
 * Debug builds only. One field of any kind, for tests from a PC:
 * `am start -n app.appy.board/.FieldsActivity --ei type 129 --ei options 0 --es text hello`, then
 * `dumpsys activity app.appy.board/.FieldsActivity` prints what is in it.
 */
class FieldsActivity : Activity() {
    private lateinit var field: EditText
    private var lastAction = 0

    override fun onCreate(state: Bundle?) { super.onCreate(state); build(intent) }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); build(i) }

    private fun build(i: Intent) {
        lastAction = 0
        field = EditText(this).apply {
            setPadding(40, 200, 40, 40)
            inputType = i.getIntExtra("type", EditorInfo.TYPE_CLASS_TEXT)
            imeOptions = i.getIntExtra("options", 0)
            setText(i.getStringExtra("text").orEmpty())
            setSelection(text.length)
            setOnEditorActionListener { _, action, _ -> lastAction = action; true }
        }
        setContentView(FrameLayout(this).apply { addView(field) })
        field.requestFocus()
        field.postDelayed({ (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(field, 0) }, 300)
    }

    override fun dump(prefix: String, fd: FileDescriptor?, out: PrintWriter, args: Array<out String>?) {
        out.println("FIELD=[${field.text}] cursor=${field.selectionStart}..${field.selectionEnd} action=$lastAction")
    }
}
