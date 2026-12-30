package app.appy.board

import android.text.InputType.*
import android.view.inputmethod.EditorInfo.*
import org.junit.Assert.*
import org.junit.Test

class FieldPolicyTest {
    private val text = TYPE_CLASS_TEXT

    @Test fun plainTextLearnsAndSuggests() {
        val p = FieldPolicy.of(text or TYPE_TEXT_FLAG_CAP_SENTENCES, 0)
        assertTrue(p.suggest && p.mayLearn && p.mayRemember)
        assertEquals(Page.LETTERS, p.page)
    }

    @Test fun everyPasswordKindIsPrivate() {
        for (type in listOf(text or TYPE_TEXT_VARIATION_PASSWORD, text or TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            text or TYPE_TEXT_VARIATION_WEB_PASSWORD, TYPE_CLASS_NUMBER or TYPE_NUMBER_VARIATION_PASSWORD)) {
            val p = FieldPolicy.of(type, 0)
            assertTrue("$type", p.isPrivate)
            assertFalse("$type", p.suggest || p.mayLearn || p.mayRemember)
        }
    }

    @Test fun privateBrowsingSuggestsButRemembersNothing() {
        val p = FieldPolicy.of(text, IME_FLAG_NO_PERSONALIZED_LEARNING)
        assertTrue(p.suggest)
        assertFalse(p.mayLearn || p.mayRemember)
    }

    @Test fun addressesGetTheirKeysAndNoCorrection() {
        val mail = FieldPolicy.of(text or TYPE_TEXT_VARIATION_EMAIL_ADDRESS, 0)
        assertEquals(FieldKind.EMAIL, mail.kind); assertTrue(mail.suggest); assertFalse(mail.correct || mail.mayLearn)
        assertEquals(FieldKind.EMAIL, FieldPolicy.of(text or TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS, 0).kind)
        val link = FieldPolicy.of(text or TYPE_TEXT_VARIATION_URI, 0)
        assertEquals(FieldKind.URI, link.kind); assertTrue(link.suggest); assertFalse(link.correct)
        val quiet = FieldPolicy.of(text or TYPE_TEXT_FLAG_NO_SUGGESTIONS, 0)
        assertTrue(quiet.suggest); assertFalse(quiet.correct || quiet.mayLearn)
    }

    @Test fun numbersOpenThePad() {
        for (type in listOf(TYPE_CLASS_NUMBER, TYPE_CLASS_PHONE, TYPE_CLASS_DATETIME)) assertEquals(Page.PAD, FieldPolicy.of(type, 0).page)
    }

    @Test fun beforeAnyFieldNothingIsRemembered() = assertFalse(FieldPolicy().mayRemember)

    @Test fun enterLabels() {
        assertEquals("Search", FieldPolicy.actionLabel(IME_ACTION_SEARCH, null))
        assertEquals("Post", FieldPolicy.actionLabel(IME_ACTION_SEND, "Post"))
        assertNull(FieldPolicy.actionLabel(IME_ACTION_SEND or IME_FLAG_NO_ENTER_ACTION, null))
        assertNull(FieldPolicy.actionLabel(IME_ACTION_NONE, null))
    }

    @Test fun clipboardObeysThePolicy() {
        val open = FieldPolicy.of(text, 0)
        val secret = FieldPolicy.of(text or TYPE_TEXT_VARIATION_PASSWORD, 0)
        val h = ClipboardHistory()
        assertFalse(h.offer("hunter2", false, secret))
        assertFalse(h.offer("code", true, open))
        assertFalse(h.offer("  ", false, open)); assertFalse(h.offer(null, false, open)); assertFalse(h.offer("a".repeat(20_001), false, open))
        assertTrue(h.items.isEmpty())
        for (i in 1..8) assertTrue(h.offer("t$i", false, open))
        assertEquals(listOf("t8", "t7", "t6", "t5", "t4", "t3"), h.items)
        h.offer("t5", false, open)
        assertEquals("t5", h.items[0]); assertEquals(6, h.items.size)
        h.clear(); assertTrue(h.items.isEmpty())
    }
}
