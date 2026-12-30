package app.appy.board

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class WordEngineTest {
    companion object {
        fun loaded() = WordEngine().apply { load(File("src/main/assets/words.txt").bufferedReader()) }
        private val shared by lazy { loaded() }
    }

    private fun fixed(w: String) = shared.autoCorrection(w)

    @Test fun commonSlipsAreCorrected() {
        assertEquals("the", fixed("teh"))
        assertEquals("don't", fixed("dont"))
        assertEquals("Don't", fixed("Dont"))
        assertEquals("I", fixed("i"))
        assertEquals("receive", fixed("recieve"))
        assertEquals("hello", fixed("helllo"))
        assertEquals("keyboard", fixed("keybaord"))
    }

    @Test fun goodWordsAreLeftAlone() {
        for (w in listOf("hello", "keyboard", "I", "yaar", "accha", "mashallah", "kya", "NASA", "iPhone", "xq", "abc1"))
            assertNull(w, fixed(w))
    }

    @Test fun nothingBeforeTheDictionaryIsReady() {
        val e = WordEngine()
        assertNull(e.autoCorrection("teh"))
        assertTrue(e.suggest("hel", true).items.isEmpty())
    }

    /** Space uses the fast path and the bar the full one; they must always agree. */
    @Test fun barAndSpaceAgree() {
        val words = File("src/main/assets/words.txt").readLines().filterIndexed { i, _ -> i % 97 == 0 }
        val slips = words.flatMap { w -> listOf(w, w.drop(1), w.dropLast(1), w.reversed(), w.replaceFirstChar { it.uppercaseChar() },
            if (w.length > 3) w.substring(0, 2) + "x" + w.substring(3) else w) }.filter { it.isNotEmpty() }
        assertTrue(slips.size > 2000)
        for (w in slips) {
            val s = shared.suggest(w, true)
            assertEquals(w, if (s.auto < 0) null else s.items[s.auto], shared.autoCorrection(w))
        }
    }

    @Test fun suggestionsStartWithWhatWasTyped() {
        val s = shared.suggest("hel", true)
        assertEquals("hel", s.items[0])
        assertEquals(3, s.items.size)
        assertTrue(s.items.drop(1).all { it.startsWith("hel") })
        assertEquals("Hel", shared.suggest("Hel", true).items[0])
        assertTrue(shared.suggest("Hel", true).items.drop(1).all { it.startsWith("Hel") })
        assertTrue(shared.suggest("HEL", true).items.drop(1).all { it.startsWith("HEL") })
        assertTrue("Monday" in shared.suggest("monda", false).items)
    }

    @Test fun autocorrectOffStillSuggests() {
        val s = shared.suggest("dont", false)
        assertEquals(-1, s.auto)
        assertTrue("don't" in s.items)
    }

    @Test fun emojiFollowWords() {
        val e = loaded()
        e.setEmoji(mapOf("pizza" to listOf("🍕")))
        assertTrue("🍕" in e.suggest("pizza", true).items)
        assertTrue(e.suggest("pizza", true).items.size <= 4)
    }

    @Test fun aWordTypedTwiceIsKnown() {
        val e = loaded()
        assertFalse(e.known("velqora"))
        e.learn("Velqora", 1)
        assertFalse(e.known("velqora"))
        e.learn("Velqora", 1)
        assertTrue(e.known("velqora"))
        assertEquals("velqora", e.suggest("velq", true).items[1])
        e.learned.clear()
        assertFalse(e.known("velqora"))
    }

    @Test fun learningHasLimits() {
        val e = loaded()
        e.learn("x", 5); e.learn("the", 5); e.learn("dont", 5); e.learn("a".repeat(25), 5)
        assertTrue(e.learned.isEmpty())
        for (i in 0..1800) e.learn("zq" + i.toString().map { 'a' + (it - '0') }.joinToString("") + "zq", 1)
        assertTrue(e.learned.size <= 1501)
        repeat(200) { e.learn(e.learned.keys.first(), 1) }
        assertTrue(e.learned.values.all { it <= 99 })
    }

    @Test fun lastWordSkipsLinksTagsAndNumbers() {
        assertEquals("world", WordEngine.lastWord("hello world"))
        assertEquals("don't", WordEngine.lastWord("I don't"))
        assertEquals("hi", WordEngine.lastWord("'hi"))
        assertEquals("", WordEngine.lastWord("hello "))
        for (s in listOf("@name", "#tag", "a/b", "example.com", "5kg", "snake_case")) assertEquals(s, "", WordEngine.lastWord(s))
        assertEquals("Next", WordEngine.lastWord("End. Next"))
        assertEquals("", WordEngine.lastWord(null))
    }
}
