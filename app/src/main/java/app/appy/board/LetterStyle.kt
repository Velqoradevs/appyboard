package app.appy.board

/**
 * Letters that look different in every app. They are characters of their own in Unicode, not a font, so whoever reads the
 * message sees them without having AppyBoard. Only English letters and digits have such twins; everything else stays as it is.
 */
enum class LetterStyle(val label: String, private val upper: Int = 0, private val lower: Int = 0, private val digit: Int = 0,
                       private val mark: Char = '\u0000') {
    PLAIN("Plain"),
    BOLD("Bold", 0x1D5D4, 0x1D5EE, 0x1D7EC),
    ITALIC("Italic", 0x1D608, 0x1D622),
    SERIF("Serif", 0x1D400, 0x1D41A, 0x1D7CE),
    SLANTED("Slanted", 0x1D468, 0x1D482, 0x1D7CE),
    SCRIPT("Script", 0x1D4D0, 0x1D4EA),
    GOTHIC("Gothic", 0x1D56C, 0x1D586),
    OUTLINE("Outline", 0x1D538, 0x1D552, 0x1D7D8),
    TYPEWRITER("Typewriter", 0x1D670, 0x1D68A, 0x1D7F6),
    SMALL_CAPS("Small caps"),
    BUBBLES("Bubbles", 0x24B6, 0x24D0),
    DARK_BUBBLES("Dark bubbles", 0x1F150, 0x1F150),
    SQUARES("Squares", 0x1F130, 0x1F130),
    DARK_SQUARES("Dark squares", 0x1F170, 0x1F170),
    WIDE("Wide", 0xFF21, 0xFF41, 0xFF10),
    UNDERLINE("Underline", mark = '\u0332'),
    STRIKE("Strike", mark = '\u0336'),
    /** Not letters at all: the text goes out as a picture, in the person's own font. */
    PICTURE("As picture");

    fun write(text: String): String {
        if (this == PLAIN || this == PICTURE) return text
        val out = StringBuilder(text.length * 2)
        for (c in text) {
            if (mark != '\u0000') { out.append(c); if (c != '\n' && !c.isSurrogate()) out.append(mark); continue }
            val at = when {
                this == SMALL_CAPS && c in 'a'..'z' -> SMALL[c - 'a'].code
                this == OUTLINE && c in HOLES -> HOLES[c]!!
                this == BUBBLES && c in '0'..'9' -> if (c == '0') 0x24EA else 0x2460 + (c - '1')
                this == DARK_BUBBLES && c in '0'..'9' -> if (c == '0') 0x24FF else 0x2776 + (c - '1')
                c in 'A'..'Z' && upper != 0 -> upper + (c - 'A')
                c in 'a'..'z' && lower != 0 -> lower + (c - 'a')
                c in '0'..'9' && digit != 0 -> digit + (c - '0')
                else -> c.code
            }
            out.appendCodePoint(at)
        }
        return out.toString()
    }

    /** "Abc" written in this style, for its key. */
    val sample: String by lazy { if (this == PICTURE) "Abc" else write("Abc") }

    companion object {
        private const val SMALL = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ"
        /** The outline capitals that Unicode had already put elsewhere. */
        private val HOLES = mapOf('C' to 0x2102, 'H' to 0x210D, 'N' to 0x2115, 'P' to 0x2119, 'Q' to 0x211A, 'R' to 0x211D, 'Z' to 0x2124)
        const val UNDER = '\u0332'
        const val THROUGH = '\u0336'

        /** Every styled letter back to its plain one. Letters of the styles without small ones come back small. */
        private val plain: Map<Int, Char> by lazy {
            HashMap<Int, Char>().also { m ->
                for (s in entries) if (s.mark == '\u0000') for (c in ('A'..'Z') + ('a'..'z') + ('0'..'9')) {
                    val p = s.write(c.toString()).codePointAt(0)
                    if (p != c.code) m[p] = c
                }
            }
        }

        /** Whether a character was written in one of these styles. */
        fun isStyled(c: Int) = c == UNDER.code || c == THROUGH.code || c in plain

        fun plain(text: String): String {
            val out = StringBuilder(text.length)
            var i = 0
            while (i < text.length) {
                val p = text.codePointAt(i)
                i += Character.charCount(p)
                if (p == UNDER.code || p == THROUGH.code) continue
                val c = plain[p]
                if (c != null) out.append(c) else out.appendCodePoint(p)
            }
            return out.toString()
        }
    }
}
