package app.appy.board

import java.io.BufferedReader
import java.util.Arrays
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** What the bar shows for [word]. [auto] is the index that a space would insert, or -1. */
class Suggestions(val word: String = "", val items: List<String> = emptyList(), val auto: Int = -1)

/**
 * Word suggestions, corrections and learned words. Plain Kotlin, no Android.
 *
 * Nothing here takes a lock: the dictionary is published once and never changed, and learned words
 * sit in a concurrent map. A slow background lookup can therefore never hold up a key press.
 */
class WordEngine {
    private class Dictionary(val language: Language, val rank: Map<String, Int>, val sorted: Array<String>) {
        val english = language.code == "en"
        /** Built the first time somebody writes by swiping. */
        val swipe by lazy {
            val short = if (english) SHORTCUTS.values.filter { '\'' in it }.map { it.lowercase(Locale.ROOT) } else emptyList()
            Swipe(rank.keys + short, language.keys, language::slot) { rank[it] ?: 400 }
        }
        /**
         * "facon" to "façon": words with accents by how they look without. Where both are written, as "ou" and "où", nothing
         * is changed; but a bare form that is far rarer than the right one is a slip that the list picked up.
         */
        val bare: Map<String, String> = HashMap<String, String>().also { m ->
            if (!english && language.cased) for (w in rank.keys) {
                val p = language.plain(w)
                if (p != w && (rank[p] ?: Int.MAX_VALUE) > 8 * rank[w]!! + 200) { val old = m[p]; if (old == null || rank[w]!! < rank[old]!!) m[p] = w }
            }
        }
    }

    @Volatile private var dictionary: Dictionary? = null
    @Volatile private var emojiFor: Map<String, List<String>> = emptyMap()

    /** Word to number of times typed. A word counts as known from [KNOWN] onwards. */
    val learned = ConcurrentHashMap<String, Int>()

    /** "first second" to the number of times they were written one after the other. */
    val pairs = ConcurrentHashMap<String, Int>()

    val ready get() = dictionary != null
    /** The language the words are in now. */
    val language get() = dictionary?.language

    /** Takes the words of [language], the most common first. Without a [reader] only learned words are offered. */
    fun load(reader: BufferedReader?, language: Language = Language.ENGLISH) {
        val rank = HashMap<String, Int>(if (reader == null) 16 else 60_000)
        reader?.useLines { lines -> lines.filter { it.isNotEmpty() }.forEach { rank[it] = rank.size } }
        if (language.code == "en") {
            SHORTCUTS.keys.forEach { if (it != "i") rank.remove(it) }
            LOCAL.split(' ').forEach { if (it !in rank) rank[it] = LOCAL_RANK }
        }
        val sorted = rank.keys.toTypedArray()
        Arrays.sort(sorted)
        dictionary = Dictionary(language, rank, sorted)
    }

    private fun lower(w: String) = dictionary?.language?.lower(w) ?: w.lowercase(Locale.ROOT)

    fun setEmoji(byWord: Map<String, List<String>>) { emojiFor = byWord }

    fun known(word: String): Boolean {
        val w = lower(word)
        return dictionary?.rank?.containsKey(w) == true || count(w) >= KNOWN
    }

    fun learn(word: String, times: Int) {
        val w = lower(word)
        if (w.length !in 2..MAX_WORD || (w in SHORTCUTS && dictionary?.english != false) || dictionary?.rank?.containsKey(w) == true) return
        if (learned.size > MAX_LEARNED && !learned.containsKey(w)) return
        learned[w] = min(99, count(w) + times)
    }

    /** Remembers that [next] followed [first]. Only words already known, so nothing odd is kept by accident. */
    fun learnPair(first: String, next: String) {
        val a = lower(first); val b = lower(next)
        if (a.length > MAX_WORD || !known(a) || !known(b)) return
        val key = "$a $b"
        if (pairs.size >= MAX_LEARNED && !pairs.containsKey(key)) return
        pairs[key] = min(99, (pairs[key] ?: 0) + 1)
    }

    fun prepareSwipe() { dictionary?.swipe }

    /** The words a swipe could mean, best first. See [Swipe.read]. */
    fun swipe(line: FloatArray, n: Int, keyX: FloatArray, keyY: FloatArray, unit: Float): List<String> {
        val dict = dictionary ?: return emptyList()
        val found = dict.swipe.read(line, n, keyX, keyY, unit, learned.entries.filter { it.value >= KNOWN }.map { it.key })
        // "helllo" is drawn just as "hello" is, so a slip that was once learned must not take its place.
        val real = found.filter { it in dict.rank }.mapTo(HashSet()) { path(it) }
        return found.filter { it in dict.rank || '\'' in it || path(it) !in real }.map { if (dict.english && (it in PROPER || it in NAMES)) up(it) else it }
    }

    /** A word with its doubled letters written once: the keys that a finger passes. */
    private fun path(word: String) = word.filterIndexed { i, c -> i == 0 || c != word[i - 1] }

    /** What to offer when a word is finished: words that may follow, and emoji for what was just said. */
    fun after(before: CharSequence?): Suggestions {
        val dict = dictionary
        if (before.isNullOrBlank() || dict == null) return Suggestions()
        val words = before.split(NOT_WORD).filter { it.isNotEmpty() }.map { dict.language.lower(it) }
        val last = words.lastOrNull() ?: return Suggestions()
        val items = ArrayList<String>(4)
        val ended = before.trimEnd().last()
        if (wordChar(ended) || ended == ',' || ended == '،') {
            pairs.entries.filter { it.key.startsWith("$last ") && it.value >= KNOWN }.sortedByDescending { it.value }.take(2)
                .forEach { items += it.key.substringAfter(' ') }
            if (dict.english) for (w in NextWords.after(last)) if (items.size < 3 && w !in items) items += w
            if (dict.english) for (i in items.indices) if (items[i] == "i" || items[i] in NAMES) items[i] = up(items[i])
        }
        val emoji = LinkedHashSet<String>()
        // The emoji are listed by English words; in Spanish "pie" is a foot.
        if (dict.english) for (w in words.takeLast(4).asReversed()) if (w.length > 2 && w !in DULL) (emojiFor[w] ?: emojiFor[stem(w)])?.let { emoji += it }
        val room = 4 - min(items.size, if (emoji.isEmpty()) 4 else 2)
        while (emoji.isNotEmpty() && items.size > 2) items.removeAt(items.size - 1)
        items += emoji.take(room)
        return Suggestions("", items)
    }

    private fun stem(w: String) = when {
        w.length > 5 && w.endsWith("ing") -> w.dropLast(3)
        w.length > 4 && w.endsWith("ed") -> w.dropLast(2)
        w.length > 3 && w.endsWith("s") -> w.dropLast(1)
        else -> w
    }

    /** The word a space or full stop should replace [word] with, or null. Cheap enough for a key press. */
    fun autoCorrection(word: String): String? {
        val dict = dictionary ?: return null
        if (word.isEmpty() || word.length > MAX_WORD) return null
        val lower = dict.language.lower(word)
        val fixed = replacement(dict, word, lower)?.takeIf { it != word } ?: return null
        return fixed.takeIf { sure(dict, lower, it) }
    }

    /**
     * Whether a correction may happen by itself. The other languages bend their words into many forms that no list
     * holds, so there only missing accents and slips in quite common words are put right without asking.
     */
    private fun sure(dict: Dictionary, lower: String, fixed: String): Boolean {
        if (dict.english) return lower in SHORTCUTS || lower.length >= 4
        val f = dict.language.lower(fixed)
        if (dict.bare[lower] == f) return true
        return dict.language.cased && lower.length >= 5 && (dict.rank[f] ?: Int.MAX_VALUE) < SURE_RANK
    }

    fun suggest(word: String, autocorrect: Boolean): Suggestions {
        val dict = dictionary ?: return Suggestions(word)
        if (word.isEmpty() || word.length > MAX_WORD) return Suggestions(word)
        val lower = dict.language.lower(word)
        val items = ArrayList<String>(4)
        var auto = -1
        items += word
        val fixed = replacement(dict, word, lower)
        if (fixed != null && fixed != word) {
            items += fixed
            if (autocorrect && sure(dict, lower, fixed)) auto = 1
        }
        val emoji = if (!dict.english || lower in DULL) null else emojiFor[lower] ?: emojiFor[stem(lower)]
        val limit = if (emoji == null) 3 else 2
        for (w in completions(dict, lower)) {
            if (items.size >= limit) break
            val shown = cased(dict, word, w)
            if (shown !in items) items += shown
        }
        emoji?.forEach { if (items.size < 4) items += it }
        return Suggestions(word, items, auto)
    }

    private fun replacement(dict: Dictionary, word: String, lower: String): String? {
        if (dict.english) SHORTCUTS[lower]?.let { return if (word[0].isUpperCase()) up(it) else it }
        val plain = if (dict.english) lower.all { it in 'a'..'z' } else lower.all { dict.language.knows(it) }
        val oddCase = word.length > 1 && word.substring(1) != lower.substring(1)
        if (plain && !oddCase && count(lower) < KNOWN) dict.bare[lower]?.let { return cased(dict, word, it) }
        if (!plain || oddCase || lower.length < 3 || known(lower)) return null
        if (lower.length == 3 && hasPrefix(dict, lower)) return null
        if (dict.rank.isEmpty()) return null
        return correction(dict, lower)?.let { cased(dict, word, it) }
    }

    private fun cased(dict: Dictionary, typed: String, word: String) =
        if (dict.english) matchCase(typed, word) else matchCase(typed, word, dict.language)

    /** The best few words starting with [prefix], without building a map of every match. */
    private fun completions(dict: Dictionary, prefix: String): List<String> {
        val words = arrayOfNulls<String>(KEEP)
        val scores = IntArray(KEEP) { Int.MAX_VALUE }
        fun offer(w: String) {
            val s = score(dict, w)
            if (s == Int.MAX_VALUE || w in words) return
            var i = KEEP - 1
            if (s > scores[i] || (s == scores[i] && w >= (words[i] ?: return))) return
            while (i > 0 && (s < scores[i - 1] || (s == scores[i - 1] && w < words[i - 1]!!))) {
                scores[i] = scores[i - 1]; words[i] = words[i - 1]; i--
            }
            scores[i] = s; words[i] = w
        }
        var i = firstAtOrAfter(dict, prefix)
        while (i < dict.sorted.size && dict.sorted[i].startsWith(prefix)) {
            if (dict.sorted[i] != prefix) offer(dict.sorted[i])
            i++
        }
        for ((w, n) in learned) if (n >= KNOWN && w != prefix && w.startsWith(prefix)) offer(w)
        return words.filterNotNull()
    }

    private fun correction(dict: Dictionary, word: String): String? {
        var best: String? = null
        var bestScore = Int.MAX_VALUE
        fun consider(w: String, cost: Int) {
            val s = score(dict, w)
            if (s == Int.MAX_VALUE) return
            val total = s + cost
            if (total < bestScore || (total == bestScore && w < best!!)) { best = w; bestScore = total }
        }
        val n = word.length
        val language = dict.language
        val letters = if (dict.english) A_TO_Z else language.alphabet
        for (i in 0 until n) {
            val before = word.substring(0, i)
            val after = word.substring(i + 1)
            val c = word[i]
            consider(before + after, if (i > 0 && word[i - 1] == c) 0 else if (i == 0) 12000 else 3000)
            if (i + 1 < n) consider(before + word[i + 1] + c + word.substring(i + 2), 0)
            for (r in letters) if (r != c) {
                val near = if (dict.english) near(c, r) else language.near(c, r)
                consider(before + r + after, if (language.cased && !dict.english && language.sameKey(c, r)) 0
                    else (if (near) 2000 else 7000) + if (i == 0) 3000 else 0)
            }
        }
        if (n >= 4) for (i in 1..n) for (c in letters) {
            val doubled = word[i - 1] == c || (i < n && word[i] == c)
            consider(word.substring(0, i) + c + word.substring(i), if (doubled) 0 else 2500)
        }
        return best.takeIf { bestScore < 15000 }
    }

    private fun count(w: String) = learned[w] ?: 0

    private fun score(dict: Dictionary, w: String): Int {
        val n = count(w)
        return if (n >= KNOWN) max(5, 800 - n * 40) else dict.rank[w] ?: Int.MAX_VALUE
    }

    private fun firstAtOrAfter(dict: Dictionary, w: String): Int {
        val i = Arrays.binarySearch(dict.sorted, w)
        return if (i >= 0) i else -i - 1
    }

    private fun hasPrefix(dict: Dictionary, w: String): Boolean {
        val i = firstAtOrAfter(dict, w)
        return i < dict.sorted.size && dict.sorted[i].startsWith(w)
    }

    companion object {
        const val KNOWN = 2
        const val MAX_WORD = 24
        private const val MAX_LEARNED = 1500
        private const val LOCAL_RANK = 9000
        private const val KEEP = 6
        private const val SURE_RANK = 4000
        private val A_TO_Z = CharArray(26) { 'a' + it }
        private val ROWS = arrayOf("qwertyuiop", "asdfghjkl", "zxcvbnm")

        /** Letters, and the signs that Hindi, Urdu and others write on or between them. */
        fun wordChar(c: Char): Boolean {
            if (c.isLetter() || c == '\'') return true
            if (c < '\u0590') return false
            if (c == '\u200c' || c == '\u200d') return true
            val t = Character.getType(c)
            return t == Character.NON_SPACING_MARK.toInt() || t == Character.COMBINING_SPACING_MARK.toInt()
        }

        /** The word being typed at the end of [before], or "" inside links, tags, addresses and numbers. */
        fun lastWord(before: CharSequence?): String {
            if (before == null) return ""
            var i = before.length
            while (i > 0 && wordChar(before[i - 1])) i--
            while (i < before.length && before[i] == '\'') i++
            if (i > 0) {
                val c = before[i - 1]
                if (c.isDigit() || c in "@#/_\\") return ""
                if (c == '.' && i > 1 && !before[i - 2].isWhitespace()) return ""
            }
            return before.subSequence(i, before.length).toString()
        }

        fun matchCase(typed: String, word: String, language: Language): String = when {
            !language.cased -> word
            typed.length > 1 && typed == language.upper(typed) && typed != language.lower(typed) -> language.upper(word)
            typed.isNotEmpty() && typed[0].isUpperCase() -> language.capital(word)
            else -> word
        }

        fun matchCase(typed: String, word: String): String {
            val w = if (word in NAMES) up(word) else word
            return when {
                typed.length > 1 && typed == typed.uppercase(Locale.ROOT) -> w.uppercase(Locale.ROOT)
                typed.isNotEmpty() && typed[0].isUpperCase() -> up(w)
                else -> w
            }
        }

        private fun up(w: String) = w[0].uppercaseChar() + w.substring(1)

        /** True if the two letters touch on the keyboard. */
        private fun near(a: Char, b: Char): Boolean {
            for (r in ROWS.indices) {
                val x = ROWS[r].indexOf(a)
                if (x < 0) continue
                for (s in max(0, r - 1)..min(2, r + 1)) {
                    val y = ROWS[s].indexOf(b)
                    if (y >= 0 && abs(x + r * .5f - (y + s * .5f)) <= 1.05f) return true
                }
            }
            return false
        }

        private val NOT_WORD = Regex("[^\\p{L}\\p{M}\u200c\u200d']+")
        private val PROPER = setOf("i'm", "i've", "i'll", "i'd")
        /** Words whose emoji would only be in the way. */
        private val DULL = ("the and for you are was not but all can had her his one our out has how its who did get let may new now " +
            "see two way any use with that this from have they will what when your said there been then them these some would make " +
            "like into time than only come over such take also back after work first well even want because").split(' ').toSet()

        private val NAMES = ("monday tuesday wednesday thursday friday saturday sunday january february april june " +
            "july august september october november december india english hindi america american indian london")
            .split(' ').toSet()

        private val SHORTCUTS: Map<String, String> = ("im:I'm ive:I've dont:don't cant:can't wont:won't didnt:didn't " +
            "doesnt:doesn't isnt:isn't wasnt:wasn't arent:aren't werent:weren't couldnt:couldn't wouldnt:wouldn't " +
            "shouldnt:shouldn't havent:haven't hasnt:hasn't hadnt:hadn't youre:you're theyre:they're thats:that's " +
            "whats:what's youve:you've weve:we've youll:you'll theyll:they'll i:I teh:the recieve:receive " +
            "recieved:received definately:definitely tommorow:tomorrow tommorrow:tomorrow tomorow:tomorrow " +
            "seperate:separate occured:occurred wierd:weird untill:until goverment:government beleive:believe " +
            "freind:friend thier:their adress:address wich:which becuase:because").split(' ')
            .associate { it.substringBefore(':') to it.substringAfter(':') } + ("alot" to "a lot")

        /** Hindi and Urdu as people type them in English letters. */
        private const val LOCAL = "hai hain nahi nahin haan kya kyu kyun kaise kaisa kaisi kahan kab kaun kitna kitne " +
            "kuch kuchh bahut bohot accha acha achha achi theek thik yaar bhai behen didi beta bhaiya aap tum tumhe " +
            "tumhara tera teri mera meri mere hum hamara hamare unka uska uski iska iski mujhe tujhe usko isko sabko " +
            "abhi kal aaj parso subah shaam raat din baat baad pehle phir fir bhi lekin magar agar toh warna matlab " +
            "sahi galat jaldi dheere chalo chal jao jaao aao aaja karo karna karta karte karti kar kiya raha rahe rahi " +
            "hoga hogi honge tha thi hua hui dekho dekha dekh suno sun bolo bola batao bata pata samajh samjha gaya " +
            "gayi gaye jana jaana jata jaate khana khaana paani pani ghar dost pyaar pyar zindagi dil duniya paisa " +
            "paise kaam waqt log ladka ladki shukriya dhanyavaad namaste namaskar salaam salam assalamu alaikum " +
            "walaikum inshallah insha mashallah alhamdulillah subhanallah jazakallah khair bismillah astaghfirullah " +
            "allahu akbar dua namaz roza eid ramadan ramzan mubarak ammi abbu mummy papa ji arre are waah wah bas"
    }
}
