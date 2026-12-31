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
    private var picture: android.net.Uri? = null

    override fun onCreate(state: Bundle?) { super.onCreate(state); build(intent) }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); build(i) }

    private fun build(i: Intent) {
        lastAction = 0
        KeyboardView.slow = i.getIntExtra("slow", 1).toLong()
        // Settings for a test: --es prefs "language=hi;press=2;numbers=true"
        i.getStringExtra("prefs")?.let { all ->
            val e = Prefs.of(this).edit()
            for (one in all.split(';')) {
                val k = one.substringBefore('='); val v = one.substringAfter('=', "")
                when { v.isEmpty() -> e.remove(k); v == "true" || v == "false" -> e.putBoolean(k, v == "true"); v.toIntOrNull() != null -> e.putInt(k, v.toInt()); else -> e.putString(k, v) }
            }
            e.apply()
        }
        val seen = android.widget.ImageView(this)
        picture = null
        field = (if (i.getBooleanExtra("pictures", false)) PictureField(this) { picture = it; seen.setImageURI(it) } else EditText(this)).apply {
            setPadding(40, 200, 40, 40)
            inputType = i.getIntExtra("type", EditorInfo.TYPE_CLASS_TEXT)
            imeOptions = i.getIntExtra("options", 0)
            setText(i.getStringExtra("text").orEmpty())
            setSelection(text.length)
            setOnEditorActionListener { _, action, _ -> lastAction = action; true }
        }
        setContentView(FrameLayout(this).apply { addView(field); addView(seen, FrameLayout.LayoutParams(-2, 500).apply { topMargin = 420; leftMargin = 40 }) })
        field.requestFocus()
        field.postDelayed({ (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(field, 0) }, 300)
    }

    override fun dump(prefix: String, fd: FileDescriptor?, out: PrintWriter, args: Array<out String>?) {
        out.println("FIELD=[${field.text}] cursor=${field.selectionStart}..${field.selectionEnd} action=$lastAction picture=${picture != null}")
    }
}

/** A field that takes pictures from a keyboard, as chat apps do, and shows the last one below itself. */
class PictureField(context: android.content.Context, private val shows: (android.net.Uri) -> Unit) : EditText(context) {
    override fun onCreateInputConnection(info: EditorInfo): android.view.inputmethod.InputConnection? {
        val ic = super.onCreateInputConnection(info) ?: return null
        if (android.os.Build.VERSION.SDK_INT < 25) return ic
        info.contentMimeTypes = arrayOf("image/*")
        return object : android.view.inputmethod.InputConnectionWrapper(ic, false) {
            override fun commitContent(c: android.view.inputmethod.InputContentInfo, flags: Int, o: Bundle?): Boolean {
                if (flags and INPUT_CONTENT_GRANT_READ_URI_PERMISSION != 0) c.requestPermission()
                shows(c.contentUri)
                return true
            }
        }
    }
}
