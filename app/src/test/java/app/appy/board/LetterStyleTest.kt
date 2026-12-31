package app.appy.board

import android.text.InputType
import org.junit.Assert.*
import org.junit.Test

class LetterStyleTest {
    private val text = "Hello World 2026"

    @Test fun everyStyleReadsBack() {
        for (s in LetterStyle.entries) {
            val back = LetterStyle.plain(s.write(text))
            if (s == LetterStyle.SMALL_CAPS || s == LetterStyle.DARK_BUBBLES || s == LetterStyle.SQUARES || s == LetterStyle.DARK_SQUARES)
                assertEquals("$s", text.lowercase(), back.lowercase())
            else assertEquals("$s", text, back)
        }
    }

    /** No style may write a character Unicode never gave out. */
    @Test fun onlyRealCharacters() {
        for (s in LetterStyle.entries) s.write(('A'..'Z').joinToString("") + ('a'..'z').joinToString("") + "0123456789").codePoints()
            .forEach { assertTrue("$s U+%x".format(it), Character.isDefined(it)) }
        assertEquals("\u210dℂ", LetterStyle.OUTLINE.write("HC")); assertEquals("नमस्ते", LetterStyle.SCRIPT.write("नमस्ते"))
    }

    private var field = FakeField()
    private val engine = WordEngineTest.loaded()
    private val editor = TextEditor({ field.connection }, engine, { code, _ -> field.key(code) }, { 0L }).apply {
        policy = FieldPolicy.of(InputType.TYPE_CLASS_TEXT, 0)
        writing = LetterStyle.BOLD
    }

    @Test fun typingInAStyle() {
        for (c in "teh") editor.type(c.toString())
        editor.space()
        assertEquals(LetterStyle.BOLD.write("teh") + " ", field.text)
        assertTrue(engine.learned.isEmpty())
        editor.delete(true)
        assertEquals("", field.text)
    }

    @Test fun oneBackspaceTakesALetterAndItsLine() {
        editor.writing = LetterStyle.STRIKE
        editor.type("a"); editor.type("b")
        editor.delete(false)
        assertEquals("a\u0336", field.text)
    }

    @Test fun selectedTextChangesItsStyle() {
        assertFalse(editor.restyle(LetterStyle.SCRIPT))
        field.selected = LetterStyle.BOLD.write("Hi")
        assertTrue(editor.restyle(LetterStyle.SCRIPT))
        assertEquals(LetterStyle.SCRIPT.write("Hi"), field.text)
    }
}
