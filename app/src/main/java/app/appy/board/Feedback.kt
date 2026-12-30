package app.appy.board

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.HapticFeedbackConstants
import android.view.View
import java.io.File

enum class Feel { KEY, DELETE, MODIFIER, SPACE, ENTER, TICK }

/** A set of key sounds. [folder] is its place under assets/sounds; the listener's own files have none. */
class SoundPack(val name: String, val folder: String?) {
    companion object {
        /** The setting stores the position in [ALL], so new ones go at the end. */
        const val KEY = "keySound"
        const val OWN = 6
        val ALL = listOf(SoundPack("iPhone Style", "phone_tap"), SoundPack("Android", "android_modern"),
            SoundPack("Android Soft", "android_soft"), SoundPack("Android Light", "android_light"),
            SoundPack("Android Bright", "android_bright"), SoundPack("Android Classic", "android_classic"), SoundPack("My Sounds", null))

        /** The listener's own files, by the names [Feedback] looks for. Letters are the only one that must be there. */
        val OWN_KEYS = listOf("key1" to "Letters", "delete" to "Delete", "space" to "Space", "enter" to "Return")
        fun own(c: Context) = File(c.filesDir, "sounds")
        fun hasOwn(c: Context) = File(own(c), "key1").exists()
    }
}

/** Key sounds and vibration. */
class Feedback(private val context: Context) {
    /** 0 off, 1 quiet, 2 medium, 3 loud. */
    var volume = 0; private set
    /** 0 off, 1 as the phone does it, 2 light, 3 medium, 4 strong. */
    var vibration = 0; private set
    private var pack = 0
    private var pool: SoundPool? = null
    private var loaded = -1
    private var ownAt = 0L
    /** The letters' sounds, taken in turn so that fast typing does not sound like a machine, and the special keys'. */
    private var letters = IntArray(0)
    private val special = HashMap<Feel, Int>()
    private var turn = 0
    private val vibrator by lazy { @Suppress("DEPRECATION") context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator }

    fun read() {
        val p = Prefs.of(context)
        vibration = if (Prefs.vibrates(p)) p.getInt("vibe", 1) else 0
        volume = if (Prefs.sounds(p)) p.getInt("volume", 2) else 0
        pack = p.getInt(SoundPack.KEY, 0).coerceIn(0, SoundPack.ALL.size - 1)
        if (pack == SoundPack.OWN && !SoundPack.hasOwn(context)) pack = 0
        val at = p.getLong("ownAt", 0)
        if (at != ownAt) { ownAt = at; if (loaded == SoundPack.OWN) release() }
        if (volume > 0) load(false) else release()
    }

    fun give(feel: Feel, view: View?) {
        vibrate(view, feel)
        if (feel != Feel.TICK) sound(feel)
    }

    fun vibrate(view: View?, feel: Feel = Feel.KEY) {
        when {
            vibration == 1 -> view?.performHapticFeedback(
                if (feel == Feel.TICK) HapticFeedbackConstants.CLOCK_TICK else HapticFeedbackConstants.KEYBOARD_TAP)
            vibration > 1 -> buzz(if (feel == Feel.TICK) vibration - 1 else vibration)
        }
    }

    /** Plays the chosen sound once, as soon as it has loaded. For the settings screen. */
    fun preview() {
        read()
        if (volume > 0) load(true)
    }

    fun release() { pool?.release(); pool = null; loaded = -1; letters = IntArray(0); special.clear() }

    private fun sound(feel: Feel) {
        if (volume == 0 || letters.isEmpty()) return
        val v = floatArrayOf(.2f, .5f, 1f)[volume - 1]
        pool?.play(special[feel] ?: letters[turn++ % letters.size], v, v, 1, 0, 1f)
    }

    private fun load(play: Boolean) {
        if (loaded == pack) { if (play) sound(Feel.KEY); return }
        release()
        val own = pack == SoundPack.OWN
        val folder = "sounds/" + SoundPack.ALL[pack].folder
        val pool = SoundPool.Builder().setMaxStreams(6).setAudioAttributes(AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
        this.pool = pool
        var first = 0
        if (play) pool.setOnLoadCompleteListener { _, id, _ -> if (id == first) sound(Feel.KEY) }
        val found = ArrayList<Int>()
        for (file in (if (own) SoundPack.own(context).list() else context.assets.list(folder)).orEmpty().sorted()) {
            if (own && SoundPack.OWN_KEYS.none { it.first == file }) continue
            val id = if (own) pool.load(File(SoundPack.own(context), file).path, 1)
                else context.assets.openFd("$folder/$file").use { pool.load(it, 1) }
            when (file.substringBefore('.')) {
                "delete" -> special[Feel.DELETE] = id
                "space" -> special[Feel.SPACE] = id
                "enter" -> special[Feel.ENTER] = id
                else -> { found += id; if (first == 0) first = id }
            }
        }
        letters = found.toIntArray()
        loaded = pack
    }

    private fun buzz(strength: Int) {
        val v = vibrator ?: return
        val ms = if (strength <= 2) 9L else if (strength == 3) 14L else 22L
        if (Build.VERSION.SDK_INT >= 26) {
            v.vibrate(VibrationEffect.createOneShot(ms, if (strength <= 2) 70 else if (strength == 3) 140 else 255))
        } else @Suppress("DEPRECATION") v.vibrate(ms)
    }
}
