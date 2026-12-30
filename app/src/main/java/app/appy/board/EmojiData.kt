package app.appy.board

import java.io.BufferedReader

class EmojiData(val groups: List<Group>, val skins: Map<String, List<String>>, val names: Map<String, String>,
                val byWord: Map<String, List<String>>) {
    class Group(val name: String, val items: List<String>)

    companion object {
        /** Lines are "#Group" or "emoji TAB words TAB skin tones". "!" marks words where this emoji goes first. */
        fun load(reader: BufferedReader, canDraw: (String) -> Boolean): EmojiData {
            val groups = ArrayList<Group>()
            val skins = HashMap<String, List<String>>()
            val names = HashMap<String, String>()
            val byWord = HashMap<String, MutableList<String>>()
            var items: MutableList<String>? = null
            reader.forEachLine { line ->
                if (line.startsWith("#") && '\t' !in line) {
                    items = ArrayList<String>().also { groups += Group(line.substring(1), it) }
                    return@forEachLine
                }
                val part = line.split('\t')
                val into = items
                if (part.size < 3 || into == null || !canDraw(part[0])) return@forEachLine
                val emoji = part[0]
                into += emoji
                if (part[2].isNotEmpty()) skins[emoji] = part[2].split(' ')
                val strong = part[1].startsWith("!")
                val words = part[1].removePrefix("!").split(',').filter { it.isNotEmpty() }
                if (words.isNotEmpty()) names[emoji] = words.take(3).joinToString(" ")
                words.forEachIndexed { i, w ->
                    val list = byWord.getOrPut(w) { ArrayList(3) }
                    if (strong && i == 0) list.add(0, emoji) else if (list.size < 3) list += emoji
                }
            }
            return EmojiData(groups, skins, names, byWord)
        }
    }
}
