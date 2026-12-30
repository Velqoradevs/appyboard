package app.appy.board

import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import org.junit.Assert.*
import org.junit.Test

class TextEditorTest {
    private var now = 10_000L
    private val engine = WordEngineTest.loaded()
    private var field = FakeField()
    private val editor = TextEditor({ field.connection }, engine, { code, _ -> field.key(code) }, { now }).apply {
        policy = FieldPolicy.of(InputType.TYPE_CLASS_TEXT, 0)
        suggest = true
        autocorrect = true
    }

    private fun type(s: String) = s.forEach { now += 100; if (it == ' ') editor.space() else editor.type(it.toString()) }

    @Test fun spaceCorrectsTheWord() { type("teh cat "); assertEquals("the cat ", field.text) }
    @Test fun punctuationCorrectsToo() { type("teh,"); assertEquals("the,", field.text) }

    @Test fun backspaceBringsBackWhatWasTypedAndLearnsIt() {
        type("helllo ")
        assertEquals("hello ", field.text)
        editor.delete(false)
        assertEquals("helllo ", field.text)
        type("helllo ")
        assertEquals("helllo helllo ", field.text)
    }

    @Test fun undoOnlyRightAfterTheCorrection() {
        type("teh x")
        editor.delete(false)
        assertEquals("the ", field.text)
        editor.delete(false)
        assertEquals("the", field.text)
    }

    @Test fun doubleSpaceMakesAFullStop() {
        type("hello  ")
        assertEquals("hello. ", field.text)
        type(" ")
        assertEquals("hello.  ", field.text)
    }

    @Test fun slowDoubleSpaceStaysSpaces() {
        type("hello "); now += 2000; editor.space()
        assertEquals("hello  ", field.text)
    }

    @Test fun noCorrectionInsideAWordOrWithoutPermission() {
        field = FakeField("tehx", 3); editor.space()
        assertEquals("teh x", field.text)
        field = FakeField(); editor.autocorrect = false; type("teh ")
        assertEquals("teh ", field.text)
        field = FakeField(); editor.autocorrect = true; editor.suggest = false; type("teh  ")
        assertEquals("teh  ", field.text)
    }

    @Test fun privateFieldsTeachNothing() {
        editor.policy = FieldPolicy.of(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
        type("velqora velqora helllo ")
        editor.delete(false)
        editor.accept("velq", "velqora", true)
        assertTrue(engine.learned.isEmpty())
    }

    @Test fun deleteWord() {
        field = FakeField("one two  "); editor.delete(true)
        assertEquals("one ", field.text)
        field = FakeField("one!!"); editor.delete(true)
        assertEquals("one!", field.text)
        field = FakeField("one"); field.selected = "one"; editor.delete(true)
        assertEquals(listOf(KeyEvent.KEYCODE_DEL), field.keys)
    }

    @Test fun suggestionReplacesTheWord() {
        type("hel"); editor.accept("hel", "hello", false)
        assertEquals("hello ", field.text)
        type("piz"); editor.accept("piz", "🍕", false)
        assertEquals("hello piz 🍕 ", field.text)
    }

    @Test fun enterDoesWhatTheFieldAsks() {
        fun info(type: Int, options: Int) = EditorInfo().apply { inputType = type; imeOptions = options }
        editor.enter(info(1, EditorInfo.IME_ACTION_SEARCH))
        assertEquals(listOf(EditorInfo.IME_ACTION_SEARCH), field.actions)
        editor.enter(info(1, EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_ENTER_ACTION))
        assertEquals("\n", field.text)
        editor.enter(info(0, 0))
        assertEquals(listOf(KeyEvent.KEYCODE_ENTER), field.keys)
        editor.enter(info(1, EditorInfo.IME_ACTION_NONE).apply { actionLabel = "Post"; actionId = 42 })
        assertEquals(42, field.actions.last())
    }

    @Test fun cursorStopsAtTheEdges() {
        field = FakeField("abc", 0); editor.moveCursor(-3)
        assertTrue(field.keys.isEmpty())
        editor.moveCursor(2)
        assertEquals(List(2) { KeyEvent.KEYCODE_DPAD_RIGHT }, field.keys)
        editor.moveCursor(50)
        assertEquals(14, field.keys.size)
    }

    @Test fun swipedWordsSpaceThemselvesAndComeOffWhole() {
        editor.swiped("Hello"); editor.swiped("world")
        assertEquals("Hello world", field.text)
        editor.delete(false)
        assertEquals("Hello", field.text)
        editor.accept("Hello", "Help", false)
        assertEquals("Help ", field.text)
        editor.swiped("me")
        assertEquals("Help me", field.text)
    }

    @Test fun dictationReplacesItsOwnGuesses() {
        field = FakeField("So")
        editor.dictate("hello", false); editor.dictate("hello wor", false); editor.dictate("hello world", true)
        assertEquals("So hello world", field.text)
        editor.dictate("and", false); editor.endDictation()
        assertEquals("So hello world and", field.text)
    }

    @Test fun whatFollowsIsLearnedButNotInPrivate() {
        repeat(2) { type("purple keyboard ") }
        assertEquals(2, engine.pairs["purple keyboard"])
        assertEquals("keyboard", engine.after("purple ").items[0])
        editor.policy = FieldPolicy.of(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
        type("secret garden ")
        assertNull(engine.pairs["secret garden"])
    }

    @Test fun nothingHappensWithoutAField() {
        val e = TextEditor({ null }, engine, { _, _ -> fail() }, { now })
        e.type("a"); e.space(); e.delete(true); e.moveCursor(1); e.edit(EditAction.CUT, false); e.insert("x"); e.enter(EditorInfo())
        assertEquals("", e.currentWord())
    }
}
