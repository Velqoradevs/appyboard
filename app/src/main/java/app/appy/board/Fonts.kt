package app.appy.board

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import java.io.File
import java.io.IOException
import java.io.InputStream

/** Letter styles: the phone's own families, and font files the person added. The files live inside the app only. */
object Fonts {
    /** The setting that holds the file name of an added font, or nothing for one of [Prefs.FAMILIES]. */
    const val KEY = "fontFile"
    private const val LARGEST = 20_000_000
    private val loaded = HashMap<String, Typeface>()

    fun folder(c: Context) = File(c.filesDir, "fonts")
    fun own(c: Context): List<String> = folder(c).list().orEmpty().filter { !it.endsWith(".part") }.sorted()

    fun face(c: Context, file: String?, family: Int): Typeface {
        if (file != null) {
            loaded[file]?.let { return it }
            open(File(folder(c), file))?.let { loaded[file] = it; return it }
        }
        return Typeface.create(Prefs.FAMILIES[family.coerceIn(0, Prefs.FAMILIES.size - 1)], Typeface.NORMAL)
    }

    /** Android gives back its default face for a file it cannot read, so that has to be told apart. */
    private fun open(f: File): Typeface? {
        if (!f.exists()) return null
        val face = try { Typeface.createFromFile(f) } catch (e: RuntimeException) { return null }
        return face.takeIf { it != Typeface.DEFAULT }
    }

    /** Copies a font in and returns its name. Throws if it is not one that can draw letters. */
    fun add(c: Context, from: InputStream, name: String): String {
        val clean = name.substringAfterLast('/').replace(Regex("[^\\p{L}\\p{N} ._-]"), "").take(60).ifBlank { "Font" }
        folder(c).mkdirs()
        val part = File(folder(c), "$clean.part")
        try {
            part.outputStream().use { to ->
                val buffer = ByteArray(64 * 1024)
                var total = 0
                while (true) {
                    val n = from.read(buffer)
                    if (n < 0) break
                    total += n
                    if (total > LARGEST) throw IOException("too large")
                    to.write(buffer, 0, n)
                }
            }
            val head = part.inputStream().use { s -> ByteArray(4).also { s.read(it) } }
            val kind = String(head, Charsets.ISO_8859_1)
            if (kind != "\u0000\u0001\u0000\u0000" && kind != "OTTO" && kind != "true" && kind != "ttcf") throw IOException("not a font")
            val face = open(part) ?: throw IOException("not a font")
            if (!Paint().apply { typeface = face }.hasGlyph("a")) throw IOException("no letters")
            if (!part.renameTo(File(folder(c), clean))) throw IOException("could not save")
            loaded.remove(clean)
            return clean
        } finally { part.delete() }
    }

    fun remove(c: Context, name: String) { File(folder(c), name).delete(); loaded.remove(name) }
}
