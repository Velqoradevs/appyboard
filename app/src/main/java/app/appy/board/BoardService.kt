package app.appy.board

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Paint
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import java.io.FileDescriptor
import java.io.PrintWriter

/** The keyboard itself: connects the app being typed in with the view, the editor and the settings. */
class BoardService : InputMethodService(), KeyboardView.Listener, SharedPreferences.OnSharedPreferenceChangeListener {
    private val engine = WordEngine()
    private val editor = TextEditor({ currentInputConnection }, engine, ::sendKey, SystemClock::uptimeMillis)
    private val clipboard = ClipboardHistory()
    private lateinit var feedback: Feedback
    private lateinit var prefs: SharedPreferences
    private lateinit var clipboardManager: ClipboardManager
    private var view: KeyboardView? = null
    private var emoji: EmojiData? = null
    private val recent = ArrayList<String>()
    private var policy = FieldPolicy()
    private var autocap = true
    private var dark = false
    private var saved = ""
    private var savedPairs = ""
    /** The word a swipe just wrote with the others it could have been, for as long as the cursor stays behind it. */
    private var swiped: Suggestions? = null
    /** When the microphone was asked for, or 0. The answer comes back as a new visit to the field. */
    private var askedAt = 0L
    private lateinit var voice: Voice
    private val latency = if (BuildConfig.DEBUG) Latency() else null

    // ---- Life of the service ----

    override fun onCreate() {
        super.onCreate()
        feedback = Feedback(this)
        prefs = Prefs.of(this)
        prefs.registerOnSharedPreferenceChangeListener(this)
        recent += (prefs.getString("recent", null) ?: STARTERS).split(' ').filter { it.isNotEmpty() }
        saved = prefs.getString("learned", "").orEmpty()
        for (entry in saved.split('\n')) {
            val n = entry.substringAfter('=', "").toIntOrNull() ?: continue
            engine.learned[entry.substringBefore('=')] = n
        }
        savedPairs = prefs.getString("pairs", "").orEmpty()
        for (entry in savedPairs.split('\n')) engine.pairs[entry.substringBefore('=')] = entry.substringAfter('=', "").toIntOrNull() ?: continue
        voice = Voice(this, { view?.voice = it }, { view?.hear(it) }) { words, done ->
            if (policy.isPrivate && !policy.suggest) voice.stop() else editor.dictate(words, done)
        }
        clipboardManager = getSystemService(ClipboardManager::class.java)
        clipboardManager.addPrimaryClipChangedListener(clipListener)
        Background.words.execute {
            try {
                val t = SystemClock.uptimeMillis()
                engine.load(assets.open("words.txt").bufferedReader())
                if (prefs.getBoolean("swipe", true)) engine.prepareSwipe()
                latency?.wordsReady = SystemClock.uptimeMillis() - t
                val paint = Paint()
                val data = EmojiData.load(assets.open("emoji.txt").bufferedReader()) { paint.hasGlyph(it) }
                engine.setEmoji(data.byWord)
                Background.main.post { emoji = data; view?.emoji = data; refresh() }
            } catch (e: java.io.IOException) {
                Log.e(TAG, "Could not load the word list or emoji", e)
            }
        }
    }

    override fun onDestroy() {
        Background.main.removeCallbacks(refreshLater)
        clipboardManager.removePrimaryClipChangedListener(clipListener)
        prefs.unregisterOnSharedPreferenceChangeListener(this)
        voice.stop()
        feedback.release()
        view?.listener = null
        view = null
        super.onDestroy()
    }

    override fun onCreateInputView(): View {
        view?.listener = null
        return KeyboardView(this, resources.displayMetrics.density).also { v ->
            view = v
            v.listener = this
            v.emoji = emoji
            v.recent = recent
            v.clips = clipboard.items
            v.setOnApplyWindowInsetsListener { _, insets ->
                v.setInset(bottomInset(insets))
                bars()
                insets
            }
            restyle()
        }
    }

    override fun onEvaluateFullscreenMode() = false

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        applyField(info)
        editor.begin()
        swiped = null
        val v = view ?: return
        v.swipeWriting = editor.suggest && prefs.getBoolean("swipe", true)
        val page = when {
            restarting && v.page == Page.EMOJI -> Page.EMOJI
            // Android may announce a field twice. Nobody left it, or listening would have ended.
            v.page == Page.VOICE && voice.listening && policy.suggest -> Page.VOICE
            else -> policy.page
        }
        v.open(page, policy.kind, FieldPolicy.actionLabel(info.imeOptions, info.actionLabel))
        v.shift = KeyboardView.SHIFT_OFF
        capitals()
        v.requestApplyInsets()
        bars()
        refresh()
        // Back from the question about the microphone.
        if (askedAt > 0 && Voice.allowed(this)) {
            Background.main.removeCallbacks(resumeVoice)
            Background.main.postDelayed(resumeVoice, 300)
        }
    }

    override fun onFinishInputView(finishing: Boolean) {
        silence()
        super.onFinishInputView(finishing)
        Background.main.removeCallbacks(refreshLater)
        Background.main.removeCallbacks(resumeVoice)
        save()
    }

    override fun onUpdateSelection(oldStart: Int, oldEnd: Int, start: Int, end: Int, from: Int, to: Int) {
        super.onUpdateSelection(oldStart, oldEnd, start, end, from, to)
        capitals()
        refresh()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (!isInputViewShown) view?.freeMemory()
    }

    /** Debug builds only: `adb shell dumpsys activity service app.appy.board`. Times, never text. */
    override fun dump(fd: FileDescriptor, out: PrintWriter, args: Array<out String>) {
        super.dump(fd, out, args)
        latency?.print(out)
        if (latency != null && Build.VERSION.SDK_INT >= 30) {
            val i = window?.window?.decorView?.rootWindowInsets
            fun of(t: Int) = i?.getInsets(t)?.bottom
            val bar = WindowInsets.Type.navigationBars()
            out.println("AppyBoard room below: bars ${of(bar)}, tappable ${of(WindowInsets.Type.tappableElement())}, gestures ${of(WindowInsets.Type.mandatorySystemGestures())}, " +
                "used ${view?.inset}, window ${window?.window?.decorView?.height}, view ${view?.height}")
        }
        if (latency != null) out.println("AppyBoard glass made in ${view?.glassMs} ms")
    }

    // ---- Settings ----

    override fun onSharedPreferenceChanged(p: SharedPreferences, key: String?) {
        if (key in Prefs.INTERNAL) return
        if (key == "forget") {
            engine.learned.clear()
            engine.pairs.clear()
            saved = ""
            savedPairs = ""
            recent.clear()
            recent += STARTERS.split(' ')
            view?.invalidate()
            return
        }
        if (key == "clips" && !p.getBoolean("clips", true)) { clipboard.clear(); view?.clips = emptyList() }
        restyle()
        applyField(currentInputEditorInfo)
    }

    private fun restyle() {
        val v = view ?: return
        val style = Style.read(this)
        dark = style.dark
        feedback.read()
        v.setStyle(style)
        v.soundOn = feedback.volume > 0
        v.vibrationOn = feedback.vibration > 0
        v.tools = Tool.order(prefs.getString(Tool.KEY, null))
        v.invalidate()
        bars()
    }

    private fun applyField(info: EditorInfo?) {
        policy = if (info == null) FieldPolicy() else FieldPolicy.of(info.inputType, info.imeOptions)
        autocap = prefs.getBoolean("autocap", true)
        editor.policy = policy
        editor.suggest = policy.suggest && prefs.getBoolean("suggest", true)
        editor.autocorrect = policy.correct && editor.suggest && prefs.getBoolean("autocorrect", true)
        editor.doubleSpacePeriod = prefs.getBoolean("period", true)
        view?.swipeWriting = editor.suggest && prefs.getBoolean("swipe", true)
    }

    /** Learned words and recent emoji; both only ever filled in where [FieldPolicy] allows it. */
    private fun save() {
        val words = HashMap(engine.learned)
        val pairs = HashMap(engine.pairs)
        val emoji = recent.joinToString(" ")
        Background.words.execute {
            val text = words.entries.joinToString("\n") { "${it.key}=${it.value}" }
            val editor = prefs.edit().putString("recent", emoji)
            if (text != saved) { saved = text; editor.putString("learned", text) }
            val follow = pairs.entries.joinToString("\n") { "${it.key}=${it.value}" }
            if (follow != savedPairs) { savedPairs = follow; editor.putString("pairs", follow) }
            editor.apply()
        }
    }

    // ---- Bar and capitals ----

    private val refreshLater = Runnable {
        val v = view ?: return@Runnable
        if (!editor.suggest) { v.suggestions = Suggestions(); return@Runnable }
        val word = editor.currentWord()
        val autocorrect = editor.autocorrect
        val mine = ++lookup
        swiped?.let { if (it.word == word) { v.suggestions = it; return@Runnable } else swiped = null }
        // Between words: what may come next, and emoji for what was said.
        val before = if (word.isEmpty()) editor.beforeCursor() else null
        if (word.isEmpty() && before.isNullOrBlank()) { v.suggestions = Suggestions(); return@Runnable }
        Background.words.execute {
            if (mine != lookup) return@execute        // more was typed since
            val s = if (word.isEmpty()) engine.after(before) else engine.suggest(word, autocorrect)
            Background.main.post { if (mine == lookup) view?.suggestions = s }
        }
    }
    @Volatile private var lookup = 0

    private fun refresh() {
        lookup++
        Background.main.removeCallbacks(refreshLater)
        Background.main.postDelayed(refreshLater, 25)
    }

    private fun capitals() {
        val v = view ?: return
        if (v.shift == KeyboardView.SHIFT_LOCK) return
        val info = currentInputEditorInfo ?: return
        if (info.inputType == 0) return
        val on = autocap && (currentInputConnection ?: return).getCursorCapsMode(info.inputType) != 0
        v.shift = if (on) KeyboardView.SHIFT_ON else KeyboardView.SHIFT_OFF
    }

    // ---- From the view ----

    private inline fun timed(work: () -> Unit) {
        val l = latency
        if (l == null) { work(); return }
        val t = System.nanoTime()
        work()
        l.add(System.nanoTime() - t)
    }

    override fun onText(text: String) {
        // A letter tapped straight after a swiped word starts the next one.
        val next = text.first().isLetter() && swiped?.word == editor.currentWord()
        swiped = null
        timed { editor.type(if (next) " $text" else text) }
        refresh()
    }
    override fun onSpace() { timed { editor.space() }; refresh() }
    override fun onDelete(wholeWord: Boolean) { timed { editor.delete(wholeWord) }; refresh() }
    override fun onEnter() { currentInputEditorInfo?.let { editor.enter(it) }; refresh() }
    override fun onCursor(steps: Int) = editor.moveCursor(steps)
    override fun onEdit(action: EditAction, selecting: Boolean) = editor.edit(action, selecting)
    override fun onShiftUsed() {}
    override fun onFeedback(feel: Feel) = feedback.give(feel, view)

    override fun onEmoji(emoji: String) {
        remember(emoji)
        editor.insert(emoji)
        refresh()
    }

    private fun remember(emoji: String) {
        if (!policy.mayRemember) return
        recent.remove(emoji)
        recent.add(0, emoji)
        while (recent.size > 32) recent.removeAt(recent.size - 1)
    }

    override fun onSwipe(line: FloatArray, n: Int, keyX: FloatArray, keyY: FloatArray, unit: Float) {
        val v = view ?: return
        val shift = v.shift
        fun shaped(w: String) = when (shift) {
            KeyboardView.SHIFT_LOCK -> w.uppercase(java.util.Locale.ROOT)
            KeyboardView.SHIFT_ON -> w.replaceFirstChar { it.uppercaseChar() }
            else -> w
        }
        timed {
            val words = engine.swipe(line, n, keyX, keyY, unit).map(::shaped).distinct()
            if (words.isNotEmpty()) swiped = Suggestions(editor.swiped(words[0]), words)
        }
        if (shift == KeyboardView.SHIFT_ON) v.shift = KeyboardView.SHIFT_OFF
        refresh()
    }

    // ---- Voice ----

    private fun speak() {
        view?.show(Page.VOICE)
        voice.start(prefs.getString("voiceLanguage", null))
    }

    private fun silence() { voice.stop(); editor.endDictation(); view?.voice = VoiceState() }

    override fun onVoiceLeft() = silence()

    override fun onMic() {
        if (voice.listening) voice.finish()
        else if (Voice.allowed(this)) speak()
        else askForMic()
    }

    /** Waits until the field has settled after the question, which can close and open the keyboard once more. */
    private val resumeVoice = Runnable {
        val soon = SystemClock.uptimeMillis() - askedAt < 60_000
        if (isInputViewShown) { askedAt = 0; if (soon) startVoice() }
    }

    private fun askForMic() {
        askedAt = SystemClock.uptimeMillis()
        startActivity(Intent(this, MicActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun startVoice() = when {
        policy.isPrivate && !policy.suggest -> Toast.makeText(this, "Voice typing is off in password fields", Toast.LENGTH_SHORT).show()
        !Voice.available(this) -> otherVoice()
        !Voice.allowed(this) -> askForMic()
        else -> speak()
    }

    override fun onSuggestion(shown: Suggestions, index: Int) {
        // The bar can be a moment behind the text. Never replace a word it was not made for.
        val word = editor.currentWord()
        if (word.isEmpty() && shown.word.isNotEmpty()) return
        val s = if (word == shown.word) shown else engine.suggest(word, editor.autocorrect)
        val choice = s.items.getOrNull(index) ?: return
        swiped = null
        editor.accept(word, choice, index == 0)
        if (isEmoji(choice)) remember(choice)
        refresh()
    }

    override fun onClip(index: Int) {
        clipboard.items.getOrNull(index)?.let { editor.insert(it); view?.show(Page.LETTERS) }
    }

    override fun onClipClear() { clipboard.clear(); view?.clips = clipboard.items }

    override fun onPicker() = getSystemService(InputMethodManager::class.java).showInputMethodPicker()

    override fun onHand(swap: Boolean) {
        val now = prefs.getInt("hand", 0)
        prefs.edit().putInt("hand", if (!swap) 0 else if (now == 2) 1 else 2).apply()
    }

    override fun onTool(tool: Tool) {
        val change = prefs.edit()
        when (tool) {
            Tool.SETTINGS -> {
                requestHideSelf(0)
                startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            Tool.VOICE -> startVoice()
            Tool.ONE_HAND -> { change.putInt("hand", if (prefs.getInt("hand", 0) == 0) 2 else 0).apply(); view?.show(Page.LETTERS) }
            Tool.BACKDROP -> {
                val at = Prefs.ORDER.indexOf(prefs.getInt("scene", 0))
                var next = Prefs.ORDER[(at + 1) % Prefs.ORDER.size]
                if (next == Prefs.SCENE_PHOTO && !Prefs.photo(this).exists()) next = Prefs.ORDER[0]
                change.putInt("scene", next).apply()
            }
            Tool.LIGHT_DARK -> change.putInt("theme", if (dark) 1 else 2).apply()
            Tool.NUMBERS -> change.putBoolean("numbers", !prefs.getBoolean("numbers", false)).apply()
            Tool.SOUND -> change.putBoolean("sound", !Prefs.sounds(prefs)).apply()
            Tool.VIBRATION -> change.putBoolean("haptic", !Prefs.vibrates(prefs)).apply()
            Tool.SWITCH -> onPicker()
            Tool.HIDE -> requestHideSelf(0)
            Tool.CLIPBOARD, Tool.EDIT_TEXT -> {}
        }
    }

    /** For phones without a speech service: hands over to another keyboard that can listen. */
    private fun otherVoice() {
        val manager = getSystemService(InputMethodManager::class.java)
        for (ime in manager.enabledInputMethodList) {
            if (ime.packageName == packageName) continue
            for (type in manager.getEnabledInputMethodSubtypeList(ime, true)) if (type.mode == "voice") {
                if (Build.VERSION.SDK_INT >= 28) switchInputMethod(ime.id, type)
                else window?.window?.attributes?.token?.let {
                    @Suppress("DEPRECATION") manager.setInputMethodAndSubtype(it, ime.id, type)
                }
                return
            }
        }
        Toast.makeText(this, "No voice typing is turned on in your keyboard settings", Toast.LENGTH_LONG).show()
    }

    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
        if (!prefs.getBoolean("clips", true)) return@OnPrimaryClipChangedListener
        val clip = try { clipboardManager.primaryClip } catch (e: SecurityException) { null }
        if (clip == null || clip.itemCount == 0) return@OnPrimaryClipChangedListener
        val sensitive = Build.VERSION.SDK_INT >= 24 &&
            clip.description?.extras?.getBoolean(SENSITIVE, false) == true
        // What was typed in matters only while a field is open; afterwards the last field says nothing.
        val where = if (isInputViewShown) policy else FieldPolicy(isPrivate = false)
        if (clipboard.offer(clip.getItemAt(0).text, sensitive, where)) view?.clips = clipboard.items
    }

    private fun sendKey(code: Int, meta: Int) {
        val ic = currentInputConnection ?: return
        val t = SystemClock.uptimeMillis()
        for (action in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) ic.sendKeyEvent(KeyEvent(t, t, action, code, 0,
            meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE))
    }

    // ---- Navigation bar ----

    private fun bottomInset(i: WindowInsets) =
        if (Build.VERSION.SDK_INT >= 30) i.getInsets(WindowInsets.Type.systemBars()).bottom
        else @Suppress("DEPRECATION") i.systemWindowInsetBottom

    /** Lets the glass run under the navigation bar, with buttons that can be seen on it. */
    @Suppress("DEPRECATION")
    private fun bars() {
        val w = window?.window ?: return
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val decor = w.decorView
        var flags = decor.systemUiVisibility
        if (Build.VERSION.SDK_INT >= 30) w.setDecorFitsSystemWindows(landscape)
        else flags = LAYOUT_BEHIND.let { if (landscape) flags and it.inv() else flags or it }
        if (Build.VERSION.SDK_INT >= 26) flags = if (dark) flags and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv() else flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        if (flags != decor.systemUiVisibility) decor.systemUiVisibility = flags
        if (Build.VERSION.SDK_INT >= 29) w.isNavigationBarContrastEnforced = false
        // Before Android 8 the buttons are always white, so they need something dark behind them.
        w.navigationBarColor = if (landscape) view?.baseColour() ?: Color.BLACK
            else if (Build.VERSION.SDK_INT < 26 && !dark) 0x66000000 else Color.TRANSPARENT
    }

    private companion object {
        const val TAG = "AppyBoard"
        const val STARTERS = "😂 ❤️ 👍 🙏 😊 😭 🎉 🔥"
        /** [ClipDescription.EXTRA_IS_SENSITIVE], which has a name only from Android 13. */
        const val SENSITIVE = "android.content.extra.IS_SENSITIVE"
        @Suppress("DEPRECATION")
        const val LAYOUT_BEHIND = View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
    }
}
