package app.appy.board

import org.junit.Assert.*
import org.junit.Test

class KeyboardLayoutTest {
    private fun spec(page: Page, w: Int = 1080, h: Int = 801, dp: Float = 3f, hand: Int = 0, numbers: Boolean = false,
                     kind: FieldKind = FieldKind.TEXT, landscape: Boolean = false, clips: Int = 0) =
        LayoutSpec(page, kind, null, w, h, 0, dp, 46 * dp, 0f, 5.5f, hand, numbers, landscape, List(clips) { "clip $it" })

    private fun everything() = sequence {
        for (page in Page.entries) for (hand in 0..2) for (numbers in listOf(false, true)) for (kind in FieldKind.entries) {
            yield(spec(page, hand = hand, numbers = numbers, kind = kind, clips = 6))
            yield(spec(page, 480, 400, 1.5f, hand, numbers, kind, clips = 5))        // small, Android 6 era
            yield(spec(page, 2400, 640, 3f, hand, numbers, kind, true, 3))           // landscape
        }
    }

    @Test fun keysHaveSizeAndStayOnScreen() {
        for (s in everything()) for (k in KeyboardLayout(s).keys) {
            assertTrue("$s ${k.label}", k.w > 0 && k.h > 0)
            assertTrue("$s ${k.label}", k.x >= 0 && k.x + k.w <= s.width + .5f && k.y >= 0 && k.y + k.h <= s.height + .5f)
        }
    }

    @Test fun keysNeverOverlap() {
        for (s in everything()) {
            val keys = KeyboardLayout(s).keys
            for (i in keys.indices) for (j in i + 1 until keys.size) {
                val a = keys[i]; val b = keys[j]
                val w = minOf(a.touchRight, b.touchRight) - maxOf(a.touchLeft, b.touchLeft)
                val h = minOf(a.touchBottom, b.touchBottom) - maxOf(a.touchTop, b.touchTop)
                assertFalse("$s ${a.code} ${a.label} / ${b.code} ${b.label}", w > .5f && h > .5f)
            }
        }
    }

    @Test fun middleOfAKeyIsThatKey() {
        for (s in everything()) KeyboardLayout(s).let { l -> for (k in l.keys) assertSame(k, l.keyAt(k.centerX, k.centerY)) }
    }

    /** No dead spots: anywhere on the typing pages below the bar must hit some key. */
    @Test fun noDeadSpots() {
        for (page in listOf(Page.LETTERS, Page.SYMBOLS, Page.MORE_SYMBOLS, Page.PAD)) for (hand in 0..2) {
            val s = spec(page, hand = hand)
            val l = KeyboardLayout(s)
            for (x in 0 until s.width step 7) for (y in s.barHeight.toInt() until s.height step 7)
                assertNotNull("$page $x,$y", l.keyAt(x.toFloat(), y.toFloat()))
        }
    }

    @Test fun edgesOfTheMiddleRowBelongToAAndL() {
        val l = KeyboardLayout(spec(Page.LETTERS))
        val a = l.keys.first { it.label == "a" }
        assertSame(a, l.keyAt(1f, a.centerY))
        assertEquals("l", l.keyAt(1078f, a.centerY)?.label)
    }

    @Test fun everyLetterAndDigitIsThere() {
        fun labels(s: LayoutSpec) = KeyboardLayout(s).keys.filter { it.code == KeyCode.CHAR }.map { it.label }
        assertEquals(('a'..'z').map { it.toString() }, labels(spec(Page.LETTERS)).sorted())
        for (p in listOf(Page.SYMBOLS, Page.PAD)) assertTrue(labels(spec(p)).containsAll(('0'..'9').map { it.toString() }))
        assertTrue(labels(spec(Page.LETTERS, numbers = true)).containsAll(('0'..'9').map { it.toString() }))
        assertTrue("@" in labels(spec(Page.LETTERS, kind = FieldKind.EMAIL)))
        assertTrue("/" in labels(spec(Page.LETTERS, kind = FieldKind.URI)))
        assertTrue(labels(spec(Page.MORE_SYMBOLS)).containsAll(listOf("$", "~", "[")))
    }

    @Test fun everyPageHasAWayOutAndDelete() {
        for (page in Page.entries) {
            val codes = KeyboardLayout(spec(page)).keys.map { it.code }
            assertTrue("$page", KeyCode.DELETE in codes)
            assertTrue("$page", codes.any { it in listOf(KeyCode.TO_LETTERS, KeyCode.TO_SYMBOLS) })
        }
    }

    @Test fun toolsKeepTheirOrderAndNoneIsLost() {
        val o = Tool.order("HIDE,NONSENSE,VOICE,HIDE")
        assertEquals(listOf(Tool.HIDE, Tool.VOICE), o.take(2))
        assertEquals(Tool.entries.toSet(), o.toSet()); assertEquals(Tool.entries.size, o.size)
        assertEquals(Tool.USUAL, Tool.order(null))
    }

    @Test fun oneHandedLeavesTheOtherSideFree() {
        val left = KeyboardLayout(spec(Page.LETTERS, hand = 1)).keys.first { it.label == "p" }
        val right = KeyboardLayout(spec(Page.LETTERS, hand = 2)).keys.first { it.label == "q" }
        assertTrue(left.x + left.w < 1080 * .85f)
        assertTrue(right.x > 1080 * .15f)
    }
}
