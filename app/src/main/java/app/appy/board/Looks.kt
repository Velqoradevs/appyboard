package app.appy.board

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

/** Names and defaults of the settings. */
object Prefs {
    const val NAME = "appyboard"
    const val SCENE_PHOTO = 5
    const val SCENE_BLACK = 10
    const val SCENE_CUSTOM = 11
    const val GLASS_DEWDROP = 0
    const val GLASS_IOS = 1
    val GLASSES = listOf("Dewdrop", "iOS 26")

    val SCENES = arrayOf("Mist", "Lagoon", "Orchid", "Ember", "Meadow", "Photo", "Dusk", "Rose", "Citrus", "Slate",
        "Black", "My colours")
    val ORDER = intArrayOf(0, 1, 2, 3, 4, 6, 7, 8, 9, 10, 11, 5)
    val ACCENTS = intArrayOf(0, 0xff3f6fd8.toInt(), 0xff0b8fa8.toInt(), 0xff1f8f63.toInt(), 0xff7b4fd6.toInt(),
        0xffc93f86.toInt(), 0xffd6503f.toInt(), 0xffc77a12.toInt(), 0xff5a6474.toInt())
    val ACCENT_NAMES = arrayOf("Match backdrop", "Blue", "Teal", "Green", "Violet", "Pink", "Red", "Amber", "Grey")
    val FONTS = arrayOf("Standard", "Light", "Medium", "Narrow", "Serif", "Typewriter", "Casual", "Script")
    val FAMILIES = arrayOf("sans-serif", "sans-serif-light", "sans-serif-medium", "sans-serif-condensed", "serif",
        "monospace", "casual", "cursive")

    /** Data the keyboard writes itself; a change to these is not a change of settings. */
    val INTERNAL = setOf("recent", "learned", "pairs")

    fun of(c: Context): SharedPreferences = c.getSharedPreferences(NAME, Context.MODE_PRIVATE)
    fun photo(c: Context) = File(c.filesDir, "backdrop.jpg")
    fun sounds(p: SharedPreferences) = p.getBoolean("sound", false)
    fun vibrates(p: SharedPreferences) = p.getBoolean("haptic", true)
}

/** How the keyboard looks. Never changed after it is made, so drawing threads can share it. */
data class Style(
    val scene: Int = 0, val dark: Boolean = false, val accent: Int = 0, val hue1: Int = 200, val hue2: Int = 280,
    val ripples: Boolean = true, val glint: Boolean = true, val blur: Float = .2f, val dim: Float = .4f,
    val photo: Bitmap? = null, val clear: Float = .5f, val bend: Float = .5f, val radius: Float = 10.8f,
    val gap: Float = 5.5f, val borders: Boolean = true, val scale: Float = 1f, val lift: Float = 0f,
    val label: Float = 1f, val font: Int = 0, val fontFile: String? = null, val hand: Int = 0, val numberRow: Boolean = false,
    val hints: Boolean = true, val capsLabels: Boolean = false, val popup: Boolean = true,
    val holdMs: Int = 340, val landscape: Boolean = false,
    /** How far glass edges split light into colours. */
    val prism: Float = .6f,
    /** Whether a held key rises as a liquid lens. */
    val lens: Boolean = true,
    /** Which optics the keys have, see [Prefs.GLASSES]. */
    val glass: Int = Prefs.GLASS_DEWDROP,
    /** Icons and arrangement as on Galaxy phones. */
    val galaxy: Boolean = false,
    /** See [LayoutSpec.split]. */
    val split: Int = LayoutSpec.WIDE,
    /** What a key does under a finger, see [KeyMotion], and what flies off it, see [Effects]. */
    val press: Int = KeyMotion.SQUISH, val effect: Int = Effects.OFF, val effectMove: Int = Effects.FLOAT,
    val effectAmount: Float = .5f, val effectSize: Float = .5f, val effectPictures: List<Bitmap> = emptyList(),
) {
    /** The part of a style that the glass depends on. */
    fun still() = copy(press = 0, effect = 0, effectMove = 0, effectAmount = 0f, effectSize = 0f, effectPictures = emptyList())

    val accentColor: Int get() = when {
        accent != 0 -> accent
        scene == Prefs.SCENE_CUSTOM -> Glass.hsv(hue1.toFloat(), .72f, .78f)
        else -> Glass.ACCENT[scene]
    }

    companion object {
        private const val GLASS_DEFAULT = Prefs.GLASS_DEWDROP
        private var photo: Bitmap? = null
        private var photoAt = -1L

        fun read(c: Context): Style {
            val p = Prefs.of(c)
            val config = c.resources.configuration
            val scene = p.getInt("scene", 0).coerceIn(0, 11)
            val theme = p.getInt("theme", 0)
            val night = config.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            val landscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE
            fun part(key: String, default: Int) = p.getInt(key, default).coerceIn(0, 100) / 100f
            return Style(
                scene = scene,
                dark = scene == Prefs.SCENE_BLACK || theme == 2 || (theme == 0 && night),
                accent = p.getInt("accent", 0), hue1 = p.getInt("hue1", 200), hue2 = p.getInt("hue2", 280),
                ripples = p.getBoolean("ripples", true), glint = p.getBoolean("glint", true),
                blur = part("blur", 20), dim = part("dim", 40),
                photo = if (scene == Prefs.SCENE_PHOTO) photo(c, p.getLong("photoAt", 0)) else null,
                clear = part("clear", 50), bend = part("bend", 50),
                radius = 2 + part("radius", 40) * 22, gap = 2 + part("gap", 40) * 8.75f,
                borders = p.getBoolean("borders", true),
                scale = .8f + part(if (landscape) "heightWide" else "height", 40) * .5f, lift = part("lift", 0) * 40,
                label = .8f + part("label", 50) * .4f, font = p.getInt("font", 0).coerceIn(0, 7),
                fontFile = p.getString(Fonts.KEY, null),
                hand = if (landscape) 0 else p.getInt("hand", 0).coerceIn(0, 2),
                split = if (landscape) p.getInt("split", LayoutSpec.NUMBERS) else LayoutSpec.WIDE,
                // The pad between the halves already has the numbers.
                numberRow = p.getBoolean("numbers", false) && !(landscape && p.getInt("split", LayoutSpec.NUMBERS) == LayoutSpec.NUMBERS), hints = p.getBoolean("hints", true),
                capsLabels = p.getBoolean("capsLabels", false), popup = p.getBoolean("popup", true),
                holdMs = p.getInt("hold", 35).coerceIn(0, 100) * 4 + 200, landscape = landscape,
                // The rainbow and the rising lens belong to the iOS 26 glass; Dewdrop's has its own quiet bubble.
                glass = p.getInt("glass", GLASS_DEFAULT),
                prism = if (p.getInt("glass", GLASS_DEFAULT) == Prefs.GLASS_IOS) part("prism", 60) else 0f,
                lens = p.getInt("glass", GLASS_DEFAULT) == Prefs.GLASS_IOS && p.getBoolean("lens", true),
                galaxy = p.getInt("icons", 0) == 1,
                press = if (motionOn()) p.getInt(KeyMotion.KEY, KeyMotion.SQUISH) else KeyMotion.OFF,
                effect = if (motionOn()) p.getInt(Effects.KEY, Effects.OFF) else Effects.OFF,
                effectMove = p.getInt("effectMove", Effects.FLOAT),
                effectAmount = part("effectAmount", 50), effectSize = part("effectSize", 50),
                effectPictures = if (p.getInt(Effects.KEY, Effects.OFF) == Effects.OWN) Effects.own(c, p.getLong("effectAt", 0)) else emptyList(),
            )
        }

        private fun photo(c: Context, at: Long): Bitmap? {
            if (at != photoAt || photo == null) {
                photo = BitmapFactory.decodeFile(Prefs.photo(c).path)
                photoAt = at
            }
            return photo
        }
    }
}
