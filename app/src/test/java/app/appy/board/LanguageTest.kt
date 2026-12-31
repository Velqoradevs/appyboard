package app.appy.board

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.Random

class LanguageTest {
    private fun words(l: Language) = File("src/main/assets/" + if (l.code == "en") "words.txt" else "words/${l.code}.txt").readLines().filter { it.isNotEmpty() }
    private fun spec(l: Language, numbers: Boolean = false, hand: Int = 0, many: Boolean = true, galaxy: Boolean = false, kind: FieldKind = FieldKind.TEXT,
                     page: Page = Page.LETTERS, w: Int = 1080, h: Int = 801, dp: Float = 3f) =
        LayoutSpec(page, kind, null, w, h, 0, dp, 46 * dp, 0f, 5.5f, hand, numbers, false, language = l, many = many, galaxy = galaxy)

    @Test fun everyLetterHasOnePlace() {
        assertEquals(Language.ALL.size, Language.ALL.map { it.code }.distinct().size)
        for (l in Language.ALL) {
            val all = l.rows.joinToString("")
            assertEquals("$l", 3, l.rows.size)
            assertEquals("$l has a letter twice", all.length, all.toSet().size)
            assertTrue("$l row", l.rows.all { it.length in 6..12 })
        }
    }

    /** The real check of the layouts: what people write most can be written with shift and long presses. */
    @Test fun commonWordsCanBeTyped() {
        for (l in Language.ALL.filter { it.words }) {
            val list = words(l).take(8000)
            assertTrue("$l", list.size > 7000)
            val missing = HashMap<Char, Int>()
            val bad = list.filter { w -> w.any { c -> c != '\'' && !l.knows(c) && missing.merge(c, 1, Int::plus) != null } }
            println("$l: ${bad.size} of ${list.size} not typable, " + missing.entries.sortedByDescending { it.value }.take(8).joinToString { "%s U+%04x %d".format(it.key, it.key.code, it.value) })
            assertTrue("$l ${bad.take(9)}", bad.size < list.size * .01)
            assertTrue("$l top ${bad.take(9)}", list.take(1000).none { it in bad })
        }
    }

    @Test fun keysFitAndNeverOverlap() {
        for (l in Language.ALL) for (numbers in listOf(false, true)) for (hand in 0..2) for (galaxy in listOf(false, true)) for (kind in FieldKind.entries)
            for (page in listOf(Page.LETTERS, Page.SYMBOLS, Page.MORE_SYMBOLS)) for (many in listOf(false, true)) {
                val s = spec(l, numbers, hand, many, galaxy, kind, page)
                val layout = KeyboardLayout(s)
                for (k in layout.keys) {
                    assertTrue("$s ${k.label}", k.w > 0 && k.h > 0 && k.x >= 0 && k.x + k.w <= s.width + .5f)
                    assertSame("$s ${k.label}", k, layout.keyAt(k.centerX, k.centerY))
                }
                for (i in layout.keys.indices) for (j in i + 1 until layout.keys.size) {
                    val a = layout.keys[i]; val b = layout.keys[j]
                    assertFalse("$s ${a.code} ${a.label} / ${b.code} ${b.label}", minOf(a.touchRight, b.touchRight) - maxOf(a.touchLeft, b.touchLeft) > .5f &&
                        minOf(a.touchBottom, b.touchBottom) - maxOf(a.touchTop, b.touchTop) > .5f)
                }
                val codes = layout.keys.map { it.code }
                assertEquals(many, KeyCode.LANGUAGE in codes)
                assertTrue(KeyCode.DELETE in codes && KeyCode.ENTER in codes && KeyCode.SPACE in codes)
            }
    }

    @Test fun noDeadSpotsInAnyLanguage() {
        for (l in Language.ALL) KeyboardLayout(spec(l)).let { k ->
            for (x in 0 until 1080 step 9) for (y in 140 until 801 step 9) assertNotNull("$l $x,$y", k.keyAt(x.toFloat(), y.toFloat()))
        }
    }

    /** On its side, in two halves: every key there once, none on top of another, in every language. */
    @Test fun landscapeHalves() {
        for (l in Language.ALL) for (split in 0..2) for (numbers in listOf(false, true)) for (galaxy in listOf(false, true)) for (width in listOf(1400, 1920, 2400))
            for (kind in FieldKind.entries) for (page in listOf(Page.LETTERS, Page.SYMBOLS, Page.MORE_SYMBOLS)) {
                val s = LayoutSpec(page, kind, null, width, 560, 0, 2.6f, 38 * 2.6f, 0f, 5.5f, 0, numbers, true, language = l, many = true, galaxy = galaxy, split = split)
                val k = KeyboardLayout(s)
                val upright = KeyboardLayout(s.copy(split = LayoutSpec.WIDE)).keys.map { it.label to it.code }
                val halves = split > 0 && width >= 560 * 2.6f
                assertEquals("$s", upright.size + (if (halves) 1 else 0) + (if (halves && split == 2) 12 else 0), k.keys.size)
                assertTrue("$s", k.keys.map { it.label to it.code }.containsAll(upright))
                for (a in k.keys) {
                    assertTrue("$s ${a.label}", a.w > 0 && a.x >= 0 && a.x + a.w <= width + .5f)
                    assertSame("$s ${a.label}", a, k.keyAt(a.centerX, a.centerY))
                }
                for (i in k.keys.indices) for (j in i + 1 until k.keys.size) { val a = k.keys[i]; val b = k.keys[j]
                    assertFalse("$s ${a.label} / ${b.label}", minOf(a.touchRight, b.touchRight) - maxOf(a.touchLeft, b.touchLeft) > .5f && minOf(a.touchBottom, b.touchBottom) - maxOf(a.touchTop, b.touchTop) > .5f) }
            }
    }

    @Test fun shiftAndLongPress() {
        val hindi = Language.of("hi")!!
        assertEquals("ख", hindi.shifted("क")); assertEquals("आ", hindi.shifted("ा"))
        assertEquals("İ", Language.of("tr")!!.upper("i")); assertEquals("I", Language.of("tr")!!.upper("ı"))
        assertEquals("I", Language.ENGLISH.upper("i")); assertEquals("ß", Language.of("de")!!.upper("ß"))
        val l = KeyboardLayout(spec(Language.ENGLISH))
        assertEquals("3éèêëē", l.behind(l.keys.first { it.label == "e" }))
        val n = KeyboardLayout(spec(Language.ENGLISH, numbers = true))
        assertEquals("éèêëē", n.behind(n.keys.first { it.label == "e" }))
        assertTrue("१" in KeyboardLayout(spec(hindi, page = Page.SYMBOLS)).let { k -> k.behind(k.keys.first { it.label == "1" }) })
    }

    @Test fun savedListsAreReadSafely() {
        assertEquals(listOf(Language.ENGLISH), Language.chosen(null)); assertEquals(listOf(Language.ENGLISH), Language.chosen("xx,,"))
        val two = Language.chosen("fr,en,fr")
        assertEquals("fr,en", two.joinToString(","))
        assertEquals("en", Language.next(two, two[0], 1).code); assertEquals("en", Language.next(two, two[0], -1).code)
        assertEquals("fr", Language.now(two, "de").code)
    }

    private fun engine(code: String) = Language.of(code)!!.let { l -> WordEngine().apply { load(if (l.words) words(l).joinToString("\n").reader().buffered() else null, l) } }

    @Test fun accentsAreMendedAndGoodWordsLeftAlone() {
        val fr = engine("fr")
        assertEquals("français", fr.autoCorrection("francais")); assertEquals("Très", fr.autoCorrection("Tres"))
        for (w in listOf("bonjour", "maison", "où", "ou", "la", "l'homme")) assertNull(w, fr.autoCorrection(w))
        // Letters with a key of their own are letters, not missing accents: a Swedish father is not a sheep.
        assertNull(engine("sv").autoCorrection("far")); assertNull(engine("de").autoCorrection("straße"))
        assertEquals("también", engine("es").autoCorrection("tambien"))
        assertNull(engine("mr").autoCorrection("नमस्कार"))
        // An English slip is no slip in another language, and English shortcuts stay English.
        assertNull(engine("es").autoCorrection("im"))
    }

    @Test fun suggestionsInOtherScripts() {
        for ((code, start) in listOf("hi" to "नम", "ru" to "прив", "ar" to "مرح", "el" to "καλ", "bn" to "আম", "ta" to "நன்", "ur" to "پاک", "he" to "שלו")) {
            val s = engine(code).suggest(start, true)
            assertTrue("$code ${s.items}", s.items.size > 1 && s.items.drop(1).any { it.startsWith(start) } && s.auto < 0)
        }
    }

    @Test fun wordsWithSignsAreWholeWords() {
        assertEquals("हिन्दी", WordEngine.lastWord("मेरी हिन्दी")); assertEquals("বাংলা", WordEngine.lastWord("আমার বাংলা"))
        assertEquals("می\u200cخواهم", WordEngine.lastWord("من می\u200cخواهم"))
    }

    /** Draws common words over every language's keys and reads them back. */
    @Test fun swipingWorksInEveryLanguage() = swiping(Language.ALL.filter { it.words }) { spec(it) }

    @Test fun swipingWorksAcrossTheHalves() = swiping(listOf("en", "hi", "ru", "de").map { Language.of(it)!! }) {
        LayoutSpec(Page.LETTERS, FieldKind.TEXT, null, 2400, 669, 126, 2.625f, 38 * 2.625f, 0f, 5.5f, 0, false, true, language = it, split = LayoutSpec.NUMBERS) }

    private fun swiping(languages: List<Language>, spec: (Language) -> LayoutSpec) {
        for (l in languages) {
            val e = engine(l.code)
            val layout = KeyboardLayout(spec(l))
            val x = FloatArray(l.keys); val y = FloatArray(l.keys)
            for (k in layout.keys) if (k.code == KeyCode.CHAR && l.slot(k.label[0]) >= 0) { x[l.slot(k.label[0])] = k.centerX; y[l.slot(k.label[0])] = k.centerY }
            val r = Random(5)
            val some = words(l).take(400).filter { w -> w.length >= 3 && w.all { l.knows(it) } && w.map { l.slot(it) }.toSet().size > 2 }
            var any = 0
            for (w in some) {
                val line = ArrayList<Float>()
                val at = w.map { floatArrayOf(x[l.slot(it)] + (r.nextGaussian() * .12 * layout.letterWidth).toFloat(), y[l.slot(it)] + (r.nextGaussian() * .12 * layout.letterWidth).toFloat()) }
                for (i in 0 until at.size - 1) for (k in 0 until 10) { line += at[i][0] + (at[i + 1][0] - at[i][0]) * k / 10; line += at[i][1] + (at[i + 1][1] - at[i][1]) * k / 10 }
                line += at.last()[0]; line += at.last()[1]
                if (w in e.swipe(line.toFloatArray(), line.size, x, y, layout.letterWidth)) any++
            }
            println("swipe $l: ${100 * any / some.size}% of ${some.size}")
            assertTrue("$l $any of ${some.size}", any > some.size * .85)
        }
    }
}
