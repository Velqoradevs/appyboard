package app.appy.board

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.Random

class SwipeTest {
    private val engine = WordEngineTest.loaded()
    private val keys = KeyboardLayout(LayoutSpec(Page.LETTERS, FieldKind.TEXT, null, 1080, 827, 126, 2.625f, 120.75f, 0f, 5.5f, 0, false, false)).keys
    private val x = FloatArray(26) { i -> keys.first { it.code == KeyCode.CHAR && Language.ENGLISH.slot(it.label[0]) == i }.centerX }
    private val y = FloatArray(26) { i -> keys.first { it.code == KeyCode.CHAR && Language.ENGLISH.slot(it.label[0]) == i }.centerY }
    private val unit = at('w', x) - at('q', x)

    private fun at(c: Char, of: FloatArray) = of[Language.ENGLISH.slot(c)]

    /** A finger's way through a word: it misses the middles of keys, cuts corners and trembles. */
    private fun draw(word: String, sloppy: Float, r: Random): FloatArray {
        val at = word.filter { it != '\'' }.map { c ->
            floatArrayOf(at(c, x) + (r.nextGaussian() * sloppy * unit).toFloat(), at(c, y) + (r.nextGaussian() * sloppy * unit).toFloat()) }
        val p = ArrayList<FloatArray>()
        for (i in 0 until at.size - 1) for (k in 0 until 12) {
            val t = k / 12f
            p += floatArrayOf(at[i][0] + (at[i + 1][0] - at[i][0]) * t, at[i][1] + (at[i + 1][1] - at[i][1]) * t)
        }
        p += at.last()
        val out = FloatArray(p.size * 2)
        for (i in p.indices) {
            val a = p[maxOf(0, i - 2)]; val b = p[minOf(p.size - 1, i + 2)]
            val edge = i == 0 || i == p.size - 1
            for (d in 0..1) out[2 * i + d] = if (edge) p[i][d] else (a[d] + p[i][d] + b[d]) / 3 + (r.nextGaussian() * .03 * unit).toFloat()
        }
        return out
    }

    private fun read(line: FloatArray) = engine.swipe(line, line.size, x, y, unit)

    @Test fun commonWordsAreRead() {
        val words = File("src/main/assets/words.txt").readLines().take(700).filter { it.length >= 3 && it.toSet().size > 2 && engine.known(it) }
        val r = Random(7)
        var first = 0; var any = 0
        for (w in words) {
            val got = read(draw(w, .18f, r)).map { it.lowercase() }
            if (got.firstOrNull() == w) first++
            if (w in got) any++
        }
        println("swipe: ${words.size} words, first ${100 * first / words.size}%, in the bar ${100 * any / words.size}%")
        assertTrue("first $first of ${words.size}", first >= words.size * .8)
        assertTrue("any $any of ${words.size}", any >= words.size * .93)
    }

    @Test fun neatSwipes() {
        val r = Random(1)
        for (w in listOf("hello", "help", "keyboard", "thanks", "morning", "tomorrow", "people")) assertEquals(w, read(draw(w, .05f, r)).first())
        assertTrue("don't" in read(draw("dont", .05f, r)))
    }

    @Test fun nonsenseIsNoWord() {
        assertTrue(read(floatArrayOf(10f, 10f, 12f, 11f)).isEmpty())
        assertTrue(read(floatArrayOf(1f)).isEmpty())
        assertTrue(WordEngine().swipe(draw("hello", 0f, Random(1)), 20, x, y, unit).isEmpty())
    }

    @Test fun emojiAndWordsAfterText() {
        engine.setEmoji(mapOf("birthday" to listOf("🎂", "🎉"), "pizza" to listOf("🍕"), "the" to listOf("😀")))
        val s = engine.after("Happy birthday ")
        assertEquals("", s.word); assertEquals(-1, s.auto)
        assertTrue("🎂" in s.items)
        assertTrue("🍕" in engine.after("I love pizzas!").items)
        assertTrue(engine.after("I love pizzas!").items.all(::isEmoji))
        assertEquals("you", engine.after("thank ").items[0])
        assertTrue(engine.after("the ").items.none(::isEmoji))
        assertTrue(engine.after("").items.isEmpty()); assertTrue(engine.after(null).items.isEmpty()); assertTrue(engine.after("123 ").items.isEmpty())
        assertTrue(engine.after("happy birthday thank ").items.size <= 4)
    }

    @Test fun aLearnedSlipDoesNotReplaceTheRealWord() {
        val e = WordEngineTest.loaded()
        e.learn("helllo", 9)
        e.learn("velqora", 9)
        for (word in listOf("hello", "velqora")) {
            val line = draw(word, 0f, Random(1))
            assertEquals(word, e.swipe(line, line.size, x, y, unit).first())
        }
    }
}
