package app.appy.board

import android.annotation.SuppressLint
import android.text.InputType
import android.view.inputmethod.EditorInfo

enum class FieldKind { TEXT, EMAIL, URI }

/**
 * The one place that decides what the keyboard may do in a text field.
 * Learning, recent emoji and clipboard history all ask here, so they cannot disagree.
 */
data class FieldPolicy(
    val page: Page = Page.LETTERS,
    val kind: FieldKind = FieldKind.TEXT,
    /** Words may be offered here: everywhere people write, except in passwords. */
    val suggest: Boolean = false,
    /** Words may also be changed by themselves. Not in addresses, links, or where the app asked for no help. */
    val correct: Boolean = false,
    /** Password, or the app asked for no personalised learning: remember nothing at all. */
    val isPrivate: Boolean = true,
) {
    val mayLearn get() = correct && !isPrivate
    val mayRemember get() = !isPrivate

    companion object {
        @SuppressLint("InlinedApi") // the flag is only a number, safe to test for on any version
        fun of(inputType: Int, imeOptions: Int): FieldPolicy {
            val type = inputType and InputType.TYPE_MASK_CLASS
            val variation = inputType and InputType.TYPE_MASK_VARIATION
            val text = type == InputType.TYPE_CLASS_TEXT
            val number = type == InputType.TYPE_CLASS_NUMBER
            val password = (text && (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) ||
                (number && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
            val email = text && (variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS)
            val uri = text && variation == InputType.TYPE_TEXT_VARIATION_URI
            val noSuggestions = inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS != 0
            val noLearning = imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0
            return FieldPolicy(
                page = if (number || type == InputType.TYPE_CLASS_PHONE || type == InputType.TYPE_CLASS_DATETIME)
                    Page.PAD else Page.LETTERS,
                kind = if (email) FieldKind.EMAIL else if (uri) FieldKind.URI else FieldKind.TEXT,
                suggest = text && !password,
                correct = text && !password && !email && !uri && !noSuggestions,
                isPrivate = password || noLearning,
            )
        }

        /** The label for the enter key, or null when enter means a new line. */
        fun actionLabel(imeOptions: Int, custom: CharSequence?): String? {
            if (imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return null
            if (custom != null) return custom.toString()
            return when (imeOptions and EditorInfo.IME_MASK_ACTION) {
                EditorInfo.IME_ACTION_GO -> "Go"
                EditorInfo.IME_ACTION_SEARCH -> "Search"
                EditorInfo.IME_ACTION_SEND -> "Send"
                EditorInfo.IME_ACTION_NEXT -> "Next"
                EditorInfo.IME_ACTION_DONE -> "Done"
                else -> null
            }
        }
    }
}
