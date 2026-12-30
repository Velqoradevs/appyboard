package app.appy.board

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class SoundPackTest {
    private val root = File("src/main/assets/sounds")

    @Test fun everyPackCanSoundEveryKey() {
        for (p in SoundPack.ALL) {
            val files = File(root, p.folder ?: continue).list().orEmpty().map { it.substringBefore('.') }.toSet()
            assertEquals(p.name, setOf("key1", "delete", "space", "enter"), files)
        }
    }

    @Test fun nothingIsLeftOver() = assertEquals(root.list()!!.sorted(), SoundPack.ALL.mapNotNull { it.folder }.sorted())

    @Test fun savedChoicesKeepTheirMeaning() {
        assertEquals("iPhone Style", SoundPack.ALL[0].name)
        assertEquals("My Sounds", SoundPack.ALL[SoundPack.OWN].name)
        assertEquals(1, SoundPack.ALL.count { it.folder == null })
    }
}
