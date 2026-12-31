package app.appy.board

import java.util.Locale

/**
 * A language of the keyboard: its letters by row, what lies behind shift and a long press, and how it is written.
 * Plain Kotlin. The words are in assets/words/[code].txt, for those that have [words].
 */
class Language(
    val code: String,
    /** In its own writing, for the space key and the list. */
    val name: String,
    val english: String,
    rows: String,
    /** The second layer, row for row, for writing that has no capitals. A dot leaves a key empty. */
    layer: String = "",
    /** Extra letters behind a long press, "eéè" for é and è behind e. */
    more: String = "",
    val rtl: Boolean = false,
    /** False for writing without capitals. */
    val cased: Boolean = true,
    val stop: Char = '.', val comma: Char = ',', val question: Char = '?',
    val digits: String = "",
    val words: Boolean = true,
    /** For the phone's speech service. */
    val speech: String = code,
) {
    val rows: List<String> = rows.split(' ')
    private val layers: Map<Char, Char> = layer.split(' ').let { l ->
        val out = HashMap<Char, Char>()
        if (layer.isNotEmpty()) this.rows.forEachIndexed { r, row -> row.forEachIndexed { i, c ->
            l.getOrNull(r)?.getOrNull(i)?.let { if (it != '.') out[c] = it } } }
        out
    }
    private val behind: Map<Char, String> = more.split(' ').filter { it.length > 1 }.associate { it[0] to it.drop(1) }

    val hasShift get() = cased || layers.isNotEmpty()
    val locale: Locale = Locale.forLanguageTag(code)
    /** Turkish has its own capitals for i. Everything else follows the rules all languages share. */
    private val casing = if (code == "tr") locale else Locale.ROOT

    fun upper(s: String): String = if (!cased) s else if (s == "ß") s else s.uppercase(casing)
    fun lower(s: String): String = if (!cased) s else s.lowercase(casing)
    fun capital(w: String): String = if (w.isEmpty() || !cased) w else upper(w.substring(0, 1)) + w.substring(1)

    /** What a key writes while shift is on. */
    fun shifted(s: String): String = if (cased) upper(s) else if (s.length == 1) layers[s[0]]?.toString() ?: s else s

    /** The letters behind a long press of [label], without the digit. */
    fun behind(label: String): String {
        val c = label.singleOrNull() ?: return ""
        val second = layers[c]?.toString().orEmpty()
        return second + behind[c].orEmpty() + (digits.getOrNull(c - '0')?.toString().orEmpty())
    }

    // ---- For words: every letter belongs to the key it is typed with ----

    private val slots: Map<Char, Int> = HashMap<Char, Int>().also { m ->
        var n = 0
        for (row in this.rows) for (c in row) m[c] = n++
        for ((c, d) in layers) m.getOrPut(d) { m[c]!! }
        for ((c, list) in behind) for (d in list) m[c]?.let { k -> m.getOrPut(d) { k } }
    }
    /** How many letter keys there are. */
    val keys = this.rows.sumOf { it.length }
    /** Which letter key writes [c], or -1. */
    fun slot(c: Char) = slots[c] ?: -1
    fun knows(c: Char) = c in slots
    val alphabet: CharArray = slots.keys.toCharArray().also { it.sort() }

    /** Where each letter key stands, in key widths, good enough to tell which keys touch. */
    private val spots: List<Pair<Float, Int>> = this.rows.flatMapIndexed { r, row -> row.indices.map { i -> i - row.length / 2f to r } }
    fun near(a: Char, b: Char): Boolean {
        val p = spots.getOrNull(slot(a)) ?: return false
        val q = spots.getOrNull(slot(b)) ?: return false
        return kotlin.math.abs(p.second - q.second) <= 1 && kotlin.math.abs(p.first - q.first) <= 1.05f
    }

    /** True if both letters share a key: e and é. Such a slip costs next to nothing to put right. */
    fun sameKey(a: Char, b: Char) = slot(a) >= 0 && slot(a) == slot(b)

    /** A word by the first letter of each key, so that "facon" and "façon" come out alike. */
    fun plain(w: String): String = buildString(w.length) { for (c in w) append(slots[c]?.let { first[it] } ?: c) }
    private val first = CharArray(keys).also { f -> var n = 0; for (row in this.rows) for (c in row) f[n++] = c }

    override fun toString() = code

    companion object {
        /** The settings: the languages in use, in order, and the one on the keys now. */
        const val KEY = "languages"
        const val NOW = "language"

        private const val QWERTY = "qwertyuiop asdfghjkl zxcvbnm"
        // Each vowel sign has its vowel behind shift, each hard letter its breathed one, as on Indian standard keyboards.
        private const val DEVANAGARI = "ौैाीूबहगदजड ोे्िुपरकतचट ंमनवलसय़ॉ"
        private const val DEVANAGARI_2 = "औऐआईऊभङघधझढ ओएअइउफृखथछठ ँणञऋळशषःऑ"
        private const val DEVANAGARI_3 = "ेॅऍ ोॐ ्ऽ रऱ"

        val ENGLISH = Language("en", "English", "English", QWERTY,
            more = "eéèêëē yýÿ uúùûüū iíìîïī oóòôöõø aàáâäãåā sßś dđ gğ lł zžźż cçćč nñń", speech = "en-IN")

        val ALL: List<Language> = listOf(
            ENGLISH,
            Language("hi", "हिन्दी", "Hindi", DEVANAGARI, DEVANAGARI_2, DEVANAGARI_3, cased = false, stop = '।', digits = "०१२३४५६७८९", speech = "hi-IN"),
            Language("ur", "اردو", "Urdu", "قوعرتےءیہپ اسدفگحجکل زشچطبنم", "\u0652ؤ\u0670ڑٹ\u064eئ\u0650ۃ\u064f آصڈ.غھضخ. ذژثظ.ں.",
                more = "اأ\u064b و\u0651 ہۂه ےۓ یيى کك", rtl = true, cased = false, stop = '۔', comma = '،', question = '؟', digits = "۰۱۲۳۴۵۶۷۸۹", speech = "ur-IN"),
            Language("ar", "العربية", "Arabic", "ضصثقفغعهخحجد شسيبلاتنمكط ئءؤرىةوزظذ",
                more = "اأإآ\u064b فڤ جچ كگ بپ", rtl = true, cased = false, comma = '،', question = '؟', digits = "٠١٢٣٤٥٦٧٨٩", speech = "ar-SA"),
            Language("fa", "فارسی", "Persian", "ضصثقفغعهخحجچ شسیبلاتنمکگ ظطزرذدپو\u200c",
                more = "اآأإء یئي وؤ هةۀ زژ کك", rtl = true, cased = false, comma = '،', question = '؟', digits = "۰۱۲۳۴۵۶۷۸۹", speech = "fa-IR"),
            Language("bn", "বাংলা", "Bengali", "ৌৈাীূবহগদজড োে্িুপরকতচট ংমনযলসশ়ৎ",
                "ঔঐআঈঊভঙঘধঝঢ ওএঅইউফৃখথছঠ ঁণঞঃ.ষ.ঋ.", cased = false, stop = '।', digits = "০১২৩৪৫৬৭৮৯", speech = "bn-IN"),
            Language("mr", "मराठी", "Marathi", DEVANAGARI, DEVANAGARI_2, DEVANAGARI_3, cased = false, digits = "०१२३४५६७८९", words = false, speech = "mr-IN"),
            Language("gu", "ગુજરાતી", "Gujarati", "ૌૈાીૂબહગદજડ ોે્િુપરકતચટ ંમનવલસયૉૅ",
                "ઔઐઆઈઊભઙઘધઝઢ ઓએઅઇઉફૃખથછઠ ઁણઞઋળશષઑઃ", more = "ેઍ", cased = false, digits = "૦૧૨૩૪૫૬૭૮૯", words = false, speech = "gu-IN"),
            Language("ta", "தமிழ்", "Tamil", "ௌைாீூபயகதச ோே்ிுமரநடற ொெனணலவளழ",
                "ஔஐஆஈஊஹஃஙஜஞ ஓஏஅஇஉஷஸ... ஒஎ......", cased = false, speech = "ta-IN"),
            Language("es", "Español", "Spanish", "qwertyuiop asdfghjklñ zxcvbnm", more = "eéèêë uúüùû iíìîï oóòôöõº aáàâäãª cç", speech = "es-ES"),
            Language("fr", "Français", "French", "azertyuiop qsdfghjklm wxcvbn", more = "eéèêëē yÿ uùûüú iîïíì oôœöóòõ aàâæáäã cç nñ", speech = "fr-FR"),
            Language("de", "Deutsch", "German", "qwertzuiopü asdfghjklöä yxcvbnm", more = "sß aäàáâ oöóòô uüúùû eéèêë", speech = "de-DE"),
            Language("pt", "Português", "Portuguese", QWERTY, more = "eéêèë uúüùû iíìîï oóõôòö aáãâàä cç nñ", speech = "pt-BR"),
            Language("it", "Italiano", "Italian", QWERTY, more = "eèéêë uùúûü iìíîï oòóôö aàáâä cç nñ", speech = "it-IT"),
            Language("nl", "Nederlands", "Dutch", QWERTY, more = "eéëèê uüúùû iïíìî oóöòô aáäàâ cç nñ", speech = "nl-NL"),
            Language("pl", "Polski", "Polish", QWERTY, more = "eęéèë uúü oóö aąáäà sśšß lł zżźž cćčç nńñ", speech = "pl-PL"),
            Language("tr", "Türkçe", "Turkish", "qwertyuıopğü asdfghjklşi zxcvbnmöç", more = "aâ iî uû eé", speech = "tr-TR"),
            Language("id", "Bahasa Indonesia", "Indonesian", QWERTY, more = "eéèê", speech = "id-ID"),
            Language("ms", "Bahasa Melayu", "Malay", QWERTY, more = "eéèê", speech = "ms-MY"),
            Language("fil", "Filipino", "Filipino", "qwertyuiop asdfghjklñ zxcvbnm", more = "eéèê uúùû iíìî oóòô aáàâ", speech = "fil-PH"),
            Language("ru", "Русский", "Russian", "йцукенгшщзх фывапролджэ ячсмитьбю", more = "её ьъ", speech = "ru-RU"),
            Language("uk", "Українська", "Ukrainian", "йцукенгшщзхї фівапролджє ячсмитьбю", more = "гґ", speech = "uk-UA"),
            Language("el", "Ελληνικά", "Greek", "ςερτυθιοπ ασδφγηξκλ ζχψωβνμ", more = "εέ υύϋΰ ιίϊΐ οό αά ηή ωώ", speech = "el-GR"),
            Language("he", "עברית", "Hebrew", "קראטוןםפ שדגכעיחלךף זסבהנמצתץ", rtl = true, cased = false, speech = "he-IL"),
            Language("sv", "Svenska", "Swedish", "qwertyuiopå asdfghjklöä zxcvbnm", more = "eéèë uü aàá oø", speech = "sv-SE"),
            Language("nb", "Norsk", "Norwegian", "qwertyuiopå asdfghjkløæ zxcvbnm", more = "eéèê oòóôö aàä uü", speech = "nb-NO"),
            Language("da", "Dansk", "Danish", "qwertyuiopå asdfghjklæø zxcvbnm", more = "eéè aäá oóö uü", speech = "da-DK"),
            Language("fi", "Suomi", "Finnish", "qwertyuiopå asdfghjklöä zxcvbnm", more = "sš zž eé uü", speech = "fi-FI"),
            Language("cs", "Čeština", "Czech", "qwertzuiop asdfghjkl yxcvbnm", more = "eěé rř tť yý uůúü iíï oóöô aáä sš dď zž cč nň", speech = "cs-CZ"),
            Language("ro", "Română", "Romanian", QWERTY, more = "aăâáä iîí sșş tțţ eéè oóö uúü", speech = "ro-RO"),
            Language("hu", "Magyar", "Hungarian", "qwertzuiop asdfghjkl yxcvbnm", more = "eé uúüű ií oóöő aáä", speech = "hu-HU"),
            Language("hr", "Hrvatski", "Croatian", "qwertzuiop asdfghjkl yxcvbnm", more = "sš dđ zž cčć", speech = "hr-HR"),
        )

        fun of(code: String?): Language? = ALL.firstOrNull { it.code == code }

        /** Reads the saved list. It is never empty. */
        fun chosen(saved: String?): List<Language> =
            saved.orEmpty().split(',').mapNotNull { of(it) }.distinct().ifEmpty { listOf(ENGLISH) }

        fun now(list: List<Language>, saved: String?): Language = list.firstOrNull { it.code == saved } ?: list[0]
        fun next(list: List<Language>, now: Language, by: Int): Language =
            list[(list.indexOf(now) + by).mod(list.size)]
    }
}
