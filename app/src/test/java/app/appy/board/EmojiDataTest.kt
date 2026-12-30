package app.appy.board

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class EmojiDataTest {
    private fun load(can: (String) -> Boolean = { true }) = EmojiData.load(File("src/main/assets/emoji.txt").bufferedReader(), can)

    @Test fun realFileLoads() {
        val d = load()
        assertTrue(d.groups.size >= 6)
        assertTrue(d.groups.sumOf { it.items.size } > 1500)
        assertTrue(d.groups.all { it.name.isNotBlank() && it.items.isNotEmpty() })
        assertTrue(d.skins["👍"]!!.size >= 5)
        assertTrue(d.byWord["pizza"]!!.contains("🍕"))
        assertTrue(d.byWord.values.all { it.isNotEmpty() })
    }

    @Test fun emojiThePhoneCannotDrawAreLeftOut() {
        val d = load { it != "🍕" }
        assertTrue(d.groups.none { "🍕" in it.items })
        assertFalse(d.byWord["pizza"].orEmpty().contains("🍕"))
        assertTrue(load { false }.groups.all { it.items.isEmpty() })
    }
}
