package app.appy.board

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.MessageQueue
import android.provider.OpenableColumns
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewOutlineProvider
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Space
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The app itself: a live preview, sections of settings, and a floating glass bar. Only the open page is built, and a
 * change is saved at once, so the keyboard follows while you look at it.
 */
class SettingsActivity : Activity() {
    private lateinit var prefs: SharedPreferences
    private lateinit var feedback: Feedback
    private lateinit var ui: Ui
    private lateinit var root: GlassRoot
    private lateinit var page: FrameLayout
    private lateinit var top: LinearLayout
    private lateinit var veil: View
    private lateinit var menu: FrameLayout
    private lateinit var push: PushDrawer
    private lateinit var drawer: FrameLayout
    private lateinit var drop: Drop
    private lateinit var link: ScrollLink
    private lateinit var heading: TextView
    private lateinit var back: FrameLayout
    private lateinit var preview: KeyboardView
    private lateinit var scroll: PullScroll
    private lateinit var column: LinearLayout
    private lateinit var dock: Dock
    private lateinit var tryIt: FrameLayout
    private var place = Place.HOME
    private var dp = 1f
    private var bottom = 0
    private var wide = false

    private enum class Place(val title: String, val tab: Int) {
        HOME("AppyBoard", 0), LOOK("Look", 1), KEYS("Keys", 2), TYPING("Typing", 3),
        TOOLBAR("Toolbar", -1), LANGUAGES("Languages", -1), TRY("Try It", -1), TIPS("Tips", -1), PRIVACY("Private by Design", -1), ABOUT("About", -1)
    }

    private val changed = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key !in Prefs.INTERNAL) { built.clear(); restyle() }
    }

    /** Finished tabs, so that going back and forth builds nothing. Emptied whenever a setting changes. */
    private val built = HashMap<Place, LinearLayout>()

    private fun newColumn() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(px(16), 0, px(16), 0)
    }

    private fun fill(p: Place) = when (p) {
        Place.HOME -> home()
        Place.LOOK -> look()
        Place.KEYS -> keys()
        Place.TYPING -> typing()
        Place.TOOLBAR -> toolbar()
        Place.LANGUAGES -> languages()
        Place.TRY -> tryPage()
        Place.TIPS -> group("GOOD TO KNOW").run { for ((a, b) in TIPS) addView(line(a, b)) }
        Place.PRIVACY -> group("WHAT STAYS WITH YOU").run { for ((a, b) in PRIVACY) addView(line(a, b)) }
        Place.ABOUT -> about()
    }

    /** Builds the other tabs one at a time while nothing else is happening. */
    private val ahead = MessageQueue.IdleHandler {
        val next = Place.entries.firstOrNull { it.tab >= 0 && it != place && it !in built }
        if (next != null && !isDestroyed) {
            val shown = column
            column = newColumn()
            startPage(next)
            fill(next)
            built[next] = column
            column = shown
        }
        next != null
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        prefs = Prefs.of(this)
        feedback = Feedback(this)
        dp = resources.displayMetrics.density
        place = Place.entries[state?.getInt("place") ?: 0]
        if (state == null) asked(intent)?.let { place = it }
        ui = Ui(resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES)

        link = ScrollLink(this)
        wide = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        page = FrameLayout(this)
        top = LinearLayout(this)
        top.gravity = Gravity.CENTER_VERTICAL
        top.setPadding(px(18), px(8), px(18), px(8))
        back = round(Icons.BACK, "Back") { go(Place.HOME) }
        back.background = shape(ui.card, 22f)
        top.addView(back, LinearLayout.LayoutParams(px(44), px(44)).apply { rightMargin = px(14) })
        heading = label("", 34f, ui.text, Typeface.BOLD)
        if (Build.VERSION.SDK_INT >= 28) heading.isAccessibilityHeading = true
        top.addView(heading, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        menu = round(Icons.MENU, "Menu") { push.set(true); watchBack() }
        menu.background = shape(ui.card, 22f)
        swells(menu)
        top.addView(menu, LinearLayout.LayoutParams(px(44), px(44)))

        preview = KeyboardView(this, dp * PREVIEW)
        preview.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        preview.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) = o.setRoundRect(0, 0, v.width, v.height, 20 * dp)
        }
        preview.clipToOutline = true
        val narrow = min(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels)
        previewWidth = (narrow * PREVIEW).roundToInt()

        scroll = PullScroll(this, { pulled(it) }) { freshen() }
        scroll.isVerticalScrollBarEnabled = false
        scroll.clipToPadding = false
        scroll.overScrollMode = View.OVER_SCROLL_NEVER
        column = newColumn()
        scroll.addView(column)
        drop = Drop(this, ui)

        // The page runs under the heading and the preview, which shrink out of its way. Lying down, the preview stands beside it.
        page.addView(scroll, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT).apply { if (wide) leftMargin = previewWidth + px(18) })
        val still = object : FrameLayout(this) {
            override fun dispatchTouchEvent(e: MotionEvent) = false   // a picture, not a keyboard
        }
        still.addView(preview, FrameLayout.LayoutParams(previewWidth, WRAP_CONTENT).apply {
            gravity = if (wide) Gravity.START else Gravity.CENTER_HORIZONTAL
            topMargin = px(HEAD + 4)
            if (wide) leftMargin = px(18)
        })
        still.addView(drop, FrameLayout.LayoutParams(px(60), px(60), Gravity.CENTER_HORIZONTAL).apply { topMargin = px(HEAD - 34) })
        veil = View(this)
        veil.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(ui.page, ui.page, ui.page and 0xffffff or (0xd0 shl 24), ui.page and 0xffffff))
        still.addView(veil, FrameLayout.LayoutParams(MATCH_PARENT, px(HEAD + 26)))
        page.addView(still, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        page.addView(top, FrameLayout.LayoutParams(MATCH_PARENT, px(HEAD)))

        root = GlassRoot(this, ui, page)
        dock = Dock(this, ui, listOf(Dock.Tab("Home", Icons.TAB_HOME), Dock.Tab("Look", Icons.TAB_LOOK), Dock.Tab("Keys", Icons.TAB_KEYS),
            Dock.Tab("Typing", Icons.TAB_TYPING)), { root.invalidate() }) { i -> go(Place.entries.first { it.tab == i }) }
        tryIt = round(Icons.KEYBOARD, "Try the keyboard") { go(Place.TRY) }
        swells(tryIt)
        root.addView(dock, FrameLayout.LayoutParams(MATCH_PARENT, px(62), Gravity.BOTTOM))
        root.addView(tryIt, FrameLayout.LayoutParams(px(62), px(62), Gravity.BOTTOM or Gravity.END))
        root.glassBehind(dock)
        root.glassBehind(tryIt)
        scroll.setOnScrollChangeListener { _, _, _, _, _ -> linked() }
        scroll.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> scroll.post { linked() } }
        drawer = FrameLayout(this)
        push = PushDrawer(this, drawer, root, { x, y ->
            // Sliders and strips need their own sideways drags, so elsewhere only the heading opens the drawer.
            !(dock.visibility == View.VISIBLE && y > dock.y - px(12)) && (place == Place.HOME || y < page.paddingTop + px(HEAD) || x < px(26))
        }) { root.invalidate() }
        root.setOnApplyWindowInsetsListener { _, i -> inset(i); i }
        bars()
        setContentView(push)
        fillDrawer()

        prefs.registerOnSharedPreferenceChangeListener(changed)
        dock.start(max(0, place.tab))
        restyle()
        show()
        // Only when opened by its icon: someone coming from the keyboard wants the settings, not a show.
        if (state == null && motionOn() && intent.hasCategory(Intent.CATEGORY_LAUNCHER)) {
            addContentView(Opening(this) { (it.parent as? ViewGroup)?.removeView(it) }, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }
    }

    /** The keyboard can open a certain page. */
    private fun asked(i: Intent?): Place? = i?.getStringExtra("place")?.let { name -> Place.entries.firstOrNull { it.name == name } }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); asked(i)?.let { if (it != place) go(it) } }

    @Suppress("DEPRECATION")
    private fun bars() {
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = if (Build.VERSION.SDK_INT >= 26 || ui.dark) Color.TRANSPARENT else 0x66000000
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        var flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        if (!ui.dark) flags = flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        if (!ui.dark && Build.VERSION.SDK_INT >= 26) flags = flags or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        root.systemUiVisibility = flags
    }

    @Suppress("DEPRECATION")
    private fun inset(i: WindowInsets) {
        val typing: Boolean
        val l: Int; val t: Int; val r: Int; val b: Int
        if (Build.VERSION.SDK_INT >= 30) {
            val bars = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val ime = i.getInsets(WindowInsets.Type.ime()).bottom
            typing = ime > 0
            l = bars.left; t = bars.top; r = bars.right; b = max(bars.bottom, ime)
        } else {
            l = i.systemWindowInsetLeft; t = i.systemWindowInsetTop; r = i.systemWindowInsetRight; b = i.systemWindowInsetBottom
            typing = b > px(120)
        }
        page.setPadding(l, t, r, 0)
        drawer.setPadding(l + px(16), t + px(14), 0, b + px(10))
        // While you type, the bar gets out of the way.
        dock.visibility = if (typing) View.GONE else View.VISIBLE
        tryIt.visibility = dock.visibility
        val room = root.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val left = max(l + px(18), room - r - px(18 + 62 + 9) - px(400))
        (dock.layoutParams as FrameLayout.LayoutParams).setMargins(left, 0, r + px(18 + 62 + 9), b + px(8))
        (tryIt.layoutParams as FrameLayout.LayoutParams).setMargins(0, 0, r + px(18), b + px(8))
        dock.requestLayout()
        bottom = b + if (typing) px(12) else px(62 + 28)
        scroll.setPadding(0, 0, 0, bottom)
        // Lying down there is little room over the keyboard, so the field is brought into it.
        if (typing && wide && place == Place.TRY) scroll.postDelayed({ scroll.fullScroll(View.FOCUS_DOWN) }, 250)
    }

    override fun onDestroy() {
        prefs.unregisterOnSharedPreferenceChangeListener(changed)
        Looper.myQueue().removeIdleHandler(ahead)
        feedback.release()
        super.onDestroy()
    }

    override fun onSaveInstanceState(out: Bundle) { super.onSaveInstanceState(out); out.putInt("place", place.ordinal) }
    override fun onResume() { super.onResume(); setupChanged() }
    override fun onWindowFocusChanged(has: Boolean) { super.onWindowFocusChanged(has); if (has) setupChanged() }

    // Android 13 and later ask a callback, which is only there while there is somewhere to go back to;
    // that way the phone can still show its own animation when back leaves the app.
    private var backCall: Any? = null
    private fun watchBack() {
        if (Build.VERSION.SDK_INT < 33) return
        val call = backCall as? OnBackInvokedCallback
        val stay = place != Place.HOME || push.isOpen
        if (stay && call == null) {
            backCall = OnBackInvokedCallback { stepBack() }.also { onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, it) }
        } else if (!stay && call != null) {
            onBackInvokedDispatcher.unregisterOnBackInvokedCallback(call)
            backCall = null
        }
    }

    private fun stepBack() { if (push.isOpen) push.set(false).also { watchBack() } else { dock.start(0); go(Place.HOME) } }

    @SuppressLint("GestureBackNavigation") // for phones before Android 13
    @Deprecated("The replacement needs a library this app does not carry")
    override fun onBackPressed() {
        if (place != Place.HOME || push.isOpen) stepBack() else @Suppress("DEPRECATION") super.onBackPressed()
    }

    private fun keyboards() = getSystemService(InputMethodManager::class.java)
    private fun isOn() = keyboards().enabledInputMethodList.any { it.packageName == packageName }
    private fun isCurrent() = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.startsWith("$packageName/") == true
    private var setup = 0
    private fun setupChanged() { val now = if (isCurrent()) 2 else if (isOn()) 1 else 0; if (now != setup) { setup = now; built.clear(); if (place == Place.HOME) show() } }

    private fun restyle() {
        val s = Style.read(this)
        preview.setStyle(s.copy(glint = false, landscape = false, split = LayoutSpec.WIDE, lift = min(s.lift, 12f)))
        preview.tools = Tool.order(prefs.getString(Tool.KEY, null))
        preview.languages = Language.chosen(prefs.getString(Language.KEY, null))
        preview.language = Language.now(preview.languages, prefs.getString(Language.NOW, null))
        preview.soundOn = Prefs.sounds(prefs)
        preview.vibrationOn = Prefs.vibrates(prefs)
        preview.measure(View.MeasureSpec.makeMeasureSpec(previewWidth, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
        previewHeight = preview.measuredHeight
        (column.getChildAt(0) as? Space)?.let { sizeSpace(it, place) }
        root.invalidate()
    }

    // ---- What moves with the page ----

    private var previewWidth = 0
    private var previewHeight = 0

    private fun hasPreview(p: Place) = p == Place.HOME || p == Place.LOOK || p == Place.KEYS || p == Place.TOOLBAR || p == Place.LANGUAGES

    /** Every page starts with room for what stands over it. */
    private fun sizeSpace(v: Space, p: Place) {
        val h = px(HEAD) + if (hasPreview(p) && !wide) previewHeight + px(10) else 0
        if (v.layoutParams.height != h) { v.layoutParams.height = h; v.requestLayout() }
    }

    private fun startPage(p: Place) = column.addView(Space(this).also {
        it.layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, 0)
        sizeSpace(it, p)
    })

    /** Heading, preview and cards take their size, place, light and sharpness from how far the page is scrolled. */
    private fun linked() {
        val y = scroll.scrollY
        if (hasPreview(place) && !wide) link.leave(preview, y, previewHeight * .85f)
        val p = (y / (70 * dp)).coerceIn(0f, 1f)
        veil.alpha = p
        val s = if (place.tab >= 0) 1 - .36f * p else 1f
        heading.pivotX = 0f; heading.pivotY = heading.height / 2f
        heading.scaleX = s; heading.scaleY = s
        // What is being written stays sharp, however little room there is.
        if (wide && place == Place.TRY) link.cards(column, y, 0, -1e6f, 1e6f)
        else link.cards(column, y, max(0, column.height + scroll.paddingBottom - scroll.height - y), y + HEAD * dp * .9f, y + scroll.height - scroll.paddingBottom + 34 * dp)
        root.invalidate()
    }

    private fun pulled(by: Float) {
        drop.show(by, scroll.far)
        if (hasPreview(place) && !wide) {
            preview.translationY = by * .8f
            val s = 1 + by / (2600 * dp / 2.6f)
            preview.scaleX = s; preview.scaleY = s
        }
        root.invalidate()
    }

    /** Pulling down looks at everything again that may have changed outside the app: set-up, fonts, sounds and the picture. */
    private fun freshen() {
        built.clear()
        feedback.release()
        if (prefs.getString(Fonts.KEY, null)?.let { it !in Fonts.own(this) } == true) prefs.edit().remove(Fonts.KEY).apply()
        preview.freeMemory()
        restyle()
        show()
        fillDrawer()
        drop.tick()
        root.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    // ---- Drawer ----

    /** What stands behind the app: the listener's own backdrop, far out of focus, with the menu on glass. */
    private fun fillDrawer() {
        val style = Style.read(this).copy(dark = ui.dark, ripples = false)
        push.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, Glass.palette(style).let { intArrayOf(it[2], it[0], it[3]) })
        drawer.removeAllViews()
        val ink = if (ui.dark) Color.WHITE else 0xff10141c.toInt()
        val list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        val head = LinearLayout(this)
        head.gravity = Gravity.CENTER_VERTICAL
        head.addView(label("AppyBoard", 26f, ink, Typeface.BOLD), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        head.addView(FrameLayout(this).apply {
            contentDescription = "Close menu"
            background = pane(22f)
            addView(IconView(this@SettingsActivity, Icons.CLOSE, ink, .9f), FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            setOnClickListener { push.set(false); watchBack() }
        }, LinearLayout.LayoutParams(px(44), px(44)))
        list.addView(head)
        fun card(vararg items: Triple<Int, String, () -> Unit>) {
            val c = LinearLayout(this)
            c.orientation = LinearLayout.VERTICAL
            c.background = pane(24f)
            c.setPadding(0, px(6), 0, px(6))
            for ((icon, title, tap) in items) c.addView(LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = px(50)
                setPadding(px(16), 0, px(16), 0)
                press(this)
                addView(IconView(this@SettingsActivity, icon, ink, .9f), LinearLayout.LayoutParams(px(26), px(26)))
                addView(label(title, 16.5f, ink), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = px(14) })
                setOnClickListener { push.set(false); tap(); watchBack() }
            })
            list.addView(c, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = px(14) })
        }
        card(Triple(Icons.LANGUAGES, "Languages") { go(Place.LANGUAGES) }, Triple(Icons.EFFECTS, "Press Effects") { dock.choose(2); jump("PRESS EFFECTS") },
            Triple(Icons.MENU, "Sort the Toolbar") { go(Place.TOOLBAR) }, Triple(Icons.LETTER, "Add a Font") { dock.choose(2); jump("LETTERS") },
            Triple(Icons.SPEAKER, "Key Sounds") { dock.choose(2); jump("SOUND") }, Triple(3, "Voice Typing") { dock.choose(3); jump("VOICE") })
        card(Triple(Icons.KEYBOARD, "Try It") { go(Place.TRY) }, Triple(Icons.SPARK, "Tips") { go(Place.TIPS) },
            Triple(Icons.LOCK, "Private by Design") { go(Place.PRIVACY) }, Triple(Icons.INFO, "About") { go(Place.ABOUT) })
        val room = min(resources.displayMetrics.widthPixels * .74f, 330 * dp).roundToInt() - px(34)
        drawer.addView(ScrollView(this).apply { isVerticalScrollBarEnabled = false; clipChildren = false; addView(list) }, FrameLayout.LayoutParams(room, MATCH_PARENT))
    }

    /** A sheet of clear glass for the drawer: see-through, brighter at the top, with a lit edge. */
    private fun pane(r: Float) = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
        if (ui.dark) intArrayOf(0x34ffffff, 0x1cffffff) else intArrayOf(0x9affffff.toInt(), 0x66ffffff)).apply {
        cornerRadius = r * dp
        setStroke(max(1, px(1)), if (ui.dark) 0x3cffffff else 0xb0ffffff.toInt())
    }

    // ---- Pages ----

    private fun go(to: Place) {
        if (to == place) { scroll.smoothScrollTo(0, 0); return }
        val left = place; val leaving = column
        if (place == Place.TRY) currentFocus?.let { keyboards().hideSoftInputFromWindow(it.windowToken, 0) }
        place = to
        if (to.tab >= 0 && dock.selected != to.tab) dock.start(to.tab)
        val before = built.remove(to)
        show(before ?: newColumn(), before != null)
        if (left.tab >= 0) built[left] = leaving
        scroll.scrollTo(0, 0)
        scroll.alpha = .2f
        scroll.translationY = 10 * dp
        scroll.animate().alpha(1f).translationY(0f).setDuration(180).setUpdateListener { root.invalidate() }.start()
    }

    /**
     * Shows the place we are at. Without [into] the page on screen is refilled where it stands, so it keeps its scroll
     * position; [ready] says that [into] was filled before.
     */
    private fun show(into: LinearLayout? = null, ready: Boolean = false) {
        val y = scroll.scrollY
        watchBack()
        setup = if (isCurrent()) 2 else if (isOn()) 1 else 0
        heading.text = place.title
        heading.textSize = if (place.tab >= 0) 34f else 24f
        scroll.pullable = place.tab >= 0
        menu.visibility = if (place.tab >= 0) View.VISIBLE else View.GONE
        back.visibility = if (place.tab >= 0) View.GONE else View.VISIBLE
        preview.visibility = if (hasPreview(place)) View.VISIBLE else View.GONE
        if (into != null) {
            column = into
            scroll.removeAllViews()
            scroll.addView(column)
        } else column.removeAllViews()
        if (!ready) { startPage(place); fill(place) } else (column.getChildAt(0) as? Space)?.let { sizeSpace(it, place) }
        Looper.myQueue().removeIdleHandler(ahead)
        Looper.myQueue().addIdleHandler(ahead)
        scroll.scrollTo(0, y)
        root.invalidate()
    }

    private fun home() {
        if (setup < 2) group("SET UP").apply {
            addView(row(if (setup > 0) Icons.TICK else Icons.KEYBOARD, "Turn On AppyBoard", if (setup > 0) "On" else "Step 1") {
                startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) })
            addView(row(10, "Switch to AppyBoard", "Step 2") {
                if (isOn()) keyboards().showInputMethodPicker() else Toast.makeText(this@SettingsActivity, "Turn it on first", Toast.LENGTH_SHORT).show() })
        }
        group("YOUR KEYBOARD").apply {
            addView(row(Icons.PICTURE, "Backdrop and Glass", Prefs.SCENES[prefs.getInt("scene", 0).coerceIn(0, 11)]) { dock.choose(1) })
            addView(row(Icons.LANGUAGES, "Languages", Language.chosen(prefs.getString(Language.KEY, null)).let { if (it.size == 1) it[0].name else "${it.size}" }) { go(Place.LANGUAGES) })
            addView(row(Icons.EFFECTS, "Press Effects", Effects.NAMES[prefs.getInt(Effects.KEY, 0).coerceIn(Effects.NAMES.indices)]) { dock.choose(2); jump("PRESS EFFECTS") })
            addView(row(Icons.KEYS, "Keys and Size", if (prefs.getBoolean("numbers", false)) "Number row" else "") { dock.choose(2) })
            addView(row(Icons.SPEAKER, "Sound and Touch", if (Prefs.sounds(prefs)) "On" else if (Prefs.vibrates(prefs)) "Vibration" else "Off") { dock.choose(2); jump("SOUND") })
            addView(row(Icons.PENCIL, "Typing", if (prefs.getBoolean("autocorrect", true)) "Auto-correct" else "") { dock.choose(3) })
        }
        group("MORE").apply {
            addView(row(Icons.MENU, "Sort the Toolbar") { go(Place.TOOLBAR) })
            addView(row(Icons.SPARK, "Tips") { go(Place.TIPS) })
            addView(row(Icons.LOCK, "Private by Design") { go(Place.PRIVACY) })
            addView(row(Icons.INFO, "About", BuildConfig.VERSION_NAME) { go(Place.ABOUT) })
        }
    }

    /** Scrolls to the section with this title once the page has been laid out. */
    private fun jump(title: String) = scroll.post {
        for (i in 0 until column.childCount) (column.getChildAt(i) as? TextView)?.let { if (it.text == title) scroll.smoothScrollTo(0, it.top - px(HEAD - 8)) }
    }

    private fun look() {
        val scene = prefs.getInt("scene", 0)
        group("BACKDROP").apply {
            swatches(this)
            if (scene == Prefs.SCENE_CUSTOM) {
                slider(this, "First Colour", "hue1", 200, 359)
                slider(this, "Second Colour", "hue2", 280, 359)
            }
            if (scene == Prefs.SCENE_PHOTO) {
                addView(row(Icons.PICTURE, "Change Photo") { pickPhoto() })
                slider(this, "Photo Blur", "blur", 20)
                slider(this, "Photo Fade", "dim", 40)
            }
        }
        group("LIQUID GLASS").apply {
            choice(this, "Key Glass", "glass", Prefs.GLASS_DEWDROP, Prefs.GLASSES) { show() }
            addView(name("Quick Styles"))
            addView(strip(MIXES.map { m -> chip(m.name, false).also { it.setOnClickListener {
                prefs.edit().putInt("clear", m.clear).putInt("bend", m.bend).putInt("radius", m.radius)
                    .putInt("gap", m.gap).putBoolean("borders", m.borders).apply()
                show()
            } } }))
            slider(this, "Clarity", "clear", 50)
            slider(this, "Edge Bending", "bend", 50)
            val ios = prefs.getInt("glass", Prefs.GLASS_DEWDROP) == Prefs.GLASS_IOS
            if (ios) slider(this, "Rainbow Edges", "prism", 60)
            slider(this, "Roundness", "radius", 40)
            toggle(this, "Glass Behind Each Letter", "", "borders", true)
            if (ios) toggle(this, "Liquid Lens", "A pressed key rises as a drop of glass. Needs Android 13; older phones show a simpler pop-up.", "lens", true)
        }
        group("LIGHT AND COLOUR").apply {
            choice(this, "Appearance", "theme", 0, listOf("Automatic", "Light", "Dark"))
            accents(this)
            toggle(this, "Ripples of Light", "", "ripples", true)
            toggle(this, "Glint", "Light runs over the keys when the keyboard opens.", "glint", true)
        }
        group("START AGAIN").apply {
            addView(action("Reset All Looks") {
                val e = prefs.edit()
                LOOKS.forEach { e.remove(it) }
                e.apply()
                show()
            })
        }
    }

    private fun keys() {
        group("ICONS AND LAYOUT").apply {
            choice(this, "Style", "icons", 0, listOf("AppyBoard", "Galaxy Style")) {
                // Those keyboards always have their row of numbers. It can be switched off again below.
                if (prefs.getInt("icons", 0) == 1) prefs.edit().putBoolean("numbers", true).apply()
                show()
            }
            addView(label("Galaxy Style has round tool buttons, comma and full stop beside space, and emoji in the bar.", 13f, ui.dim)
                .apply { setPadding(px(16), 0, px(16), px(8)) })
        }
        group("PRESS EFFECTS").apply { effects(this) }
        group("SIZE").apply {
            slider(this, "Keyboard Height", "height", 40)
            slider(this, "Raise From the Bottom", "lift", 0)
            slider(this, "Space Between Keys", "gap", 40)
            choice(this, "One-Handed", "hand", 0, listOf("Off", "Left", "Right"))
        }
        group("LANDSCAPE").apply {
            choice(this, "When You Turn the Phone", "split", LayoutSpec.NUMBERS, listOf("Wide", "Split", "Split + 123"))
            addView(label("Split brings the letters to your thumbs. 123 puts a number pad between them.", 13f, ui.dim).apply { setPadding(px(16), 0, px(16), px(4)) })
            slider(this, "Height in Landscape", "heightWide", 40)
        }
        group("LETTERS").apply {
            slider(this, "Letter Size", "label", 50)
            fonts(this)
            toggle(this, "Number Row", "", "numbers", false)
            toggle(this, "Small Numbers on Top Row", "", "hints", true)
            toggle(this, "Always Show Capitals", "", "capsLabels", false)
            toggle(this, "Pop-Up on Press", "", "popup", true)
        }
        group("SOUND").apply {
            toggle(this, "Key Sounds", "Silent when your phone is on silent or vibrate.", "sound", false)
            sounds(this)
            choice(this, "Volume", "volume", 2, listOf(null, "Quiet", "Medium", "Loud")) { hear() }
        }
        group("TOUCH").apply {
            toggle(this, "Vibration", "", "haptic", true)
            choice(this, "Strength", "vibe", 1, listOf(null, "Phone", "Light", "Medium", "Strong")) { feel() }
            slider(this, "Long-Press Delay", "hold", 35)
        }
    }

    private fun typing() {
        group("HELP WHILE YOU TYPE").apply {
            toggle(this, "Word Suggestions", "Words, the next word, and emoji, everywhere except in passwords.", "suggest", true)
            toggle(this, "Swipe to Write", "Draw a line through the letters of a word without lifting.", "swipe", true)
            toggle(this, "Auto-Correct", "Backspace right after a correction brings back what you typed.", "autocorrect", true)
            toggle(this, "Capital After a Full Stop", "", "autocap", true)
            toggle(this, "Double Space for a Full Stop", "", "period", true)
        }
        group("LANGUAGES").apply {
            addView(row(Icons.LANGUAGES, "Languages", Language.chosen(prefs.getString(Language.KEY, null)).joinToString(limit = 2) { it.name }) { go(Place.LANGUAGES) })
        }
        group("VOICE").apply {
            addView(line("Voice to Text", "Tap the microphone in the bar over the keys. Your phone's own speech service listens, only until you stop speaking. It may use the internet if the language is not on your phone."))
            val now = Voice.LANGUAGES.indexOfFirst { it.first == prefs.getString("voiceLanguage", null) }.coerceAtLeast(0)
            addView(name("Language"))
            addView(Segments(this@SettingsActivity, ui, Voice.LANGUAGES.map { it.second }, now) { i -> prefs.edit().putString("voiceLanguage", Voice.LANGUAGES[i].first).apply() },
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(px(16), 0, px(16), px(6)) })
            if (!Voice.allowed(this@SettingsActivity)) addView(row(3, "Microphone", "Allow") { startActivity(Intent(this@SettingsActivity, MicActivity::class.java)) })
        }
        group("MEMORY").apply {
            toggle(this, "Remember Copied Text", "The last 6, in memory only. Never what an app marks as private, and never from a password or private field.", "clips", true)
            addView(action("Forget Learned Words and Recent Emoji") {
                prefs.edit().putString("learned", "").putString("pairs", "").remove("recent").putLong("forget", System.currentTimeMillis()).apply()
                Toast.makeText(this@SettingsActivity, "Forgotten", Toast.LENGTH_SHORT).show()
            })
        }
    }

    /** The languages of the keys. At least one always stays on. */
    private fun languages() {
        val chosen = Language.chosen(prefs.getString(Language.KEY, null)).toMutableList()
        fun save(now: Language) = prefs.edit().putString(Language.KEY, chosen.joinToString(",") { it.code })
            .putString(Language.NOW, (if (now in chosen) now else chosen[0]).code).apply()
        group("ON YOUR KEYBOARD").addView(line("Changing Languages", "Tap the globe, or slide quickly along the space key."))
        group("ALL LANGUAGES").apply {
            for (l in Language.ALL) {
                val switch = GlassSwitch(this@SettingsActivity, ui)
                switch.isChecked = l in chosen
                switch.contentDescription = l.english
                switch.setOnCheckedChangeListener { v, on ->
                    if (on) { if (l !in chosen) { chosen += l; save(l) } }
                    else if (chosen.size == 1) { v.isChecked = true; Toast.makeText(this@SettingsActivity, "Keep at least one language", Toast.LENGTH_SHORT).show() }
                    else { chosen -= l; save(Language.now(Language.ALL, prefs.getString(Language.NOW, null))) }
                }
                addView(LinearLayout(this@SettingsActivity).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = px(56)
                    setPadding(px(16), px(7), px(16), px(7))
                    addView(LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        addView(label(l.name, 16.5f, ui.text).apply { textDirection = View.TEXT_DIRECTION_LTR })
                        if (l !== Language.ENGLISH) addView(label(l.english + if (l.words) "" else ", without suggestions", 13f, ui.dim))
                    }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                    addView(switch)
                    setOnClickListener { switch.toggle() }
                    isFocusable = false
                })
            }
        }
        column.addView(note("Hold a letter for its accents. In Hindi, Bengali and the like, shift shows the second half of the letters."))
    }

    /** How keys move and what flies off them. Every choice shows itself on the keyboard above. */
    private fun effects(into: LinearLayout) {
        val demo = { scroll.smoothScrollTo(0, 0); preview.postDelayed({ preview.perform() }, 380); Unit }
        choice(into, "Key Movement", KeyMotion.KEY, KeyMotion.SQUISH, KeyMotion.NAMES) { demo() }
        into.addView(name("When You Press"))
        val now = prefs.getInt(Effects.KEY, Effects.OFF).coerceIn(Effects.NAMES.indices)
        val has = Effects.hasOwn(this)
        into.addView(strip(Effects.ORDER.mapNotNull { i ->
            if (i == Effects.OWN && !has) null
            else chip(Effects.NAMES[i], i == now).also { v -> v.isSelected = i == now; v.setOnClickListener { prefs.edit().putInt(Effects.KEY, i).apply(); show(null, false); demo() } }
        }))
        if (now != Effects.OFF) {
            slider(into, if (now == Effects.OIL) "How Strong" else "How Many", "effectAmount", 50)
            slider(into, "How Big", "effectSize", 50)
        }
        into.addView(row(Icons.PICTURE, "Add a Picture", "PNG, WebP or JPG") {
            val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
            try { @Suppress("DEPRECATION") startActivityForResult(pick, EFFECT) }
            catch (e: ActivityNotFoundException) { Toast.makeText(this, "No picture picker found", Toast.LENGTH_SHORT).show() }
        })
        into.addView(label("Your own stickers, emotes or textures, up to ${Effects.PICTURES}. Pictures with a see-through background look best.", 13f, ui.dim)
            .apply { setPadding(px(16), 0, px(16), px(8)) })
        if (now == Effects.OWN && has) choice(into, "How My Pictures Move", "effectMove", Effects.FLOAT, Effects.MOVES) { demo() }
        if (has) into.addView(action("Remove My Pictures") {
            Effects.folder(this).deleteRecursively()
            val e = prefs.edit().putLong("effectAt", System.currentTimeMillis())
            if (now == Effects.OWN) e.putInt(Effects.KEY, Effects.OFF)
            e.apply()
            show(null, false)
        })
    }

    private fun keepEffect(uri: Uri) = Thread({
        val why = try { Effects.add(this) { contentResolver.openInputStream(uri) }; null }
            catch (e: IOException) { e.message } catch (e: SecurityException) { "" }
        runOnUiThread {
            if (why == null) {
                prefs.edit().putLong("effectAt", System.currentTimeMillis()).putInt(Effects.KEY, Effects.OWN).apply()
                if (!isDestroyed) { if (place == Place.KEYS) show(); scroll.smoothScrollTo(0, 0); preview.postDelayed({ preview.perform() }, 420) }
            } else Toast.makeText(this, if (why == "full") "That is ${Effects.PICTURES} already. Remove them to start again" else "Could not open that picture", Toast.LENGTH_LONG).show()
        }
    }, "appyboard-effect").start()

    /** The order of the tools in the bar over the keys, put right by dragging. */
    private fun toolbar() {
        val tools = Tool.order(prefs.getString(Tool.KEY, null))
        val card = group("DRAG TO SORT")
        val rows = ArrayList<Pair<LinearLayout, TextView>>()
        fun mark(v: TextView, i: Int) { v.text = if (i < Tool.ON_BAR) "On the bar" else "Behind the squares"; v.setTextColor(if (i < Tool.ON_BAR) ui.accent else ui.dim) }
        val list = SortList(this) { order ->
            order.forEachIndexed { i, from -> mark(rows[from].second, i) }
            prefs.edit().putString(Tool.KEY, order.joinToString(",") { tools[it].name }).apply()
        }
        tools.forEachIndexed { i, t ->
            val where = label("", 13f, ui.dim)
            mark(where, i)
            val v = LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                background = shape(ui.card, 14f)
                setPadding(px(14), 0, px(14), 0)
                minimumHeight = px(52)
                isFocusable = true
                addView(IconView(this@SettingsActivity, t.art, ui.text, .9f), LinearLayout.LayoutParams(px(28), px(28)))
                addView(label(t.label, 16f, ui.text), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = px(13) })
                addView(where)
                addView(IconView(this@SettingsActivity, Icons.GRIP, ui.dim, 1f), LinearLayout.LayoutParams(px(26), px(26)).apply { leftMargin = px(10) })
            }
            rows += v to where
            list.add(v, t.label)
        }
        card.clipChildren = false
        card.addView(list)
        group("START AGAIN").addView(action("Usual Order") { prefs.edit().remove(Tool.KEY).apply(); show() })
    }

    private fun tryPage() {
        val field = EditText(this).apply {
            hint = "Type something"
            setTextColor(ui.text)
            setHintTextColor(ui.dim)
            textSize = 19f
            gravity = Gravity.TOP
            minLines = if (wide) 1 else 4
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setPadding(px(16), px(14), px(16), px(14))
            background = null
        }
        group("YOUR TEXT").addView(field)
        if (setup < 2) column.addView(note("AppyBoard is not your keyboard yet. Set it up on the Home tab."))
        field.requestFocus()
        field.postDelayed({ if (place == Place.TRY) keyboards().showSoftInput(field, 0) }, 120)
    }

    private fun about() {
        group("APPYBOARD").apply { addView(line("Version ${BuildConfig.VERSION_NAME}", "By Velqora Technologies")) }
        group("THANKS TO").apply {
            addView(line("Words", "wordfreq by Robyn Speer, CC BY-SA 4.0, filtered."))
            addView(line("Emoji", "Emojibase, MIT, and Unicode."))
            addView(line("Key glass", "liquid_glass_widgets by Sebastian Degenaar, MIT."))
            addView(line("Glass bar", "liquid-glass by Dimitry Kozlov, MIT, and AndroidLiquidGlass by Kyant, Apache 2.0."))
            addView(line("Key sounds", "The Android Open Source Project, Apache 2.0. iPhone Style is made from a recording in kbsim by Thomas Lai, MIT."))
            addView(line("Logo", "Oil rendered with apple-music-effect by Travis Fischer, MIT."))
        }
        val full = assets.open("NOTICES.txt").bufferedReader().use { it.readText() }
        group("LICENCES").addView(note(full).apply { setPadding(px(16), px(10), px(16), px(10)) })
    }

    // ---- Pieces with their own logic ----

    private fun swatches(into: LinearLayout) {
        val s = Style.read(this)
        val now = prefs.getInt("scene", 0)
        var line = LinearLayout(this)
        Prefs.ORDER.forEachIndexed { i, scene ->
            if (i % 3 == 0) line = LinearLayout(this).also {
                it.setPadding(px(11), 0, px(11), 0)
                into.addView(it, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            }
            val on = now == scene
            val c = Glass.palette(Style(scene = scene, dark = s.dark, hue1 = s.hue1, hue2 = s.hue2))
            val look = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(c[2], c[0], c[3]))
            look.cornerRadius = 16 * dp
            look.setStroke(px(if (on) 3 else 1), if (on) ui.accent else ui.line)
            val t = label(Prefs.SCENES[scene], 14f, if (s.dark || scene == Prefs.SCENE_BLACK) Color.WHITE else 0xff10141c.toInt(), if (on) Typeface.BOLD else Typeface.NORMAL)
            t.gravity = Gravity.CENTER
            t.background = look
            t.isSelected = on
            t.setOnClickListener {
                if (scene == Prefs.SCENE_PHOTO && !Prefs.photo(this).exists()) pickPhoto()
                else { prefs.edit().putInt("scene", scene).apply(); show() }
            }
            line.addView(t, LinearLayout.LayoutParams(0, px(62), 1f).apply { setMargins(px(4), px(4), px(4), px(4)) })
        }
    }

    /** The phone's letter styles and the person's own font files, each written in itself. */
    private fun fonts(into: LinearLayout) {
        into.addView(name("Letter Style"))
        val own = Fonts.own(this)
        val file = prefs.getString(Fonts.KEY, null).takeIf { it in own }
        val now = prefs.getInt("font", 0)
        val chips = ArrayList<TextView>()
        fun add(s: String, face: Typeface, on: Boolean, tap: () -> Unit) {
            val c = chip(s, on)
            c.typeface = face
            c.isSelected = on
            c.setOnClickListener { chips.forEach { light(it, it === c) }; tap() }
            chips += c
        }
        for (f in own) add(f.substringBeforeLast('.'), Fonts.face(this, f, 0), f == file) { prefs.edit().putString(Fonts.KEY, f).apply() }
        Prefs.FONTS.forEachIndexed { i, s -> add(s, Fonts.face(this, null, i), file == null && i == now) { prefs.edit().putInt("font", i).remove(Fonts.KEY).apply() } }
        into.addView(strip(chips))
        into.addView(row(Icons.LETTER, "Add a Font", "TTF or OTF") {
            val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
            try { @Suppress("DEPRECATION") startActivityForResult(pick, FONT) }
            catch (e: ActivityNotFoundException) { Toast.makeText(this, "No file picker found", Toast.LENGTH_SHORT).show() }
        })
        if (file != null) into.addView(action("Remove " + file.substringBeforeLast('.')) {
            Fonts.remove(this, file)
            prefs.edit().remove(Fonts.KEY).apply()
            show()
        })
    }

    private fun keepFont(uri: Uri) {
        val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "Font"
        Thread({
            val added = try { contentResolver.openInputStream(uri)?.use { Fonts.add(this, it, name) } }
                catch (e: IOException) { null } catch (e: SecurityException) { null }
            runOnUiThread {
                if (added != null) {
                    prefs.edit().putString(Fonts.KEY, added).apply()
                    if (!isDestroyed && place == Place.KEYS) show()
                } else Toast.makeText(this, "That is not a font this phone can use", Toast.LENGTH_LONG).show()
            }
        }, "appyboard-font").start()
    }

    private fun accents(into: LinearLayout) {
        into.addView(name("Return Key"))
        val now = prefs.getInt("accent", 0)
        into.addView(strip(Prefs.ACCENTS.mapIndexed { i, colour ->
            val v = if (i == 0) chip("Auto", now == 0) else TextView(this).apply {
                background = shape(colour, 22f).apply { if (colour == now) setStroke(px(3), ui.text) }
                layoutParams = LinearLayout.LayoutParams(px(44), px(44)).apply { rightMargin = px(8) }
            }
            v.contentDescription = Prefs.ACCENT_NAMES[i]
            v.isSelected = colour == now
            v.setOnClickListener { prefs.edit().putInt("accent", colour).apply(); show() }
            v
        }))
    }

    /** The key sounds: iPhone, Android and the listener's own. A tap plays them. */
    private fun sounds(into: LinearLayout) {
        val all = ArrayList<Pair<Int, TextView>>()
        val now = prefs.getInt(SoundPack.KEY, 0)
        for (family in listOf("iPhone", "Android")) {
            into.addView(name(family))
            into.addView(strip(SoundPack.ALL.withIndex().filter { it.value.name.startsWith(family) }.map { (i, p) ->
                chip(p.name, i == now).also { v ->
                    v.isSelected = i == now
                    all += i to v
                    v.setOnClickListener {
                        prefs.edit().putInt(SoundPack.KEY, i).apply()
                        all.forEach { (k, o) -> light(o, k == i) }
                        hear()
                    }
                }
            }))
        }
        // Files from the phone itself: nothing of them is ever part of the app.
        into.addView(name("My Sounds"))
        into.addView(label("Pick sound files from your phone, up to 2 seconds each. Letters first; the rest may stay empty.", 13f, ui.dim)
            .apply { setPadding(px(16), 0, px(16), px(4)) })
        val has = SoundPack.hasOwn(this)
        if (has) into.addView(strip(listOf(chip("Use My Sounds", now == SoundPack.OWN).also { v ->
            all += SoundPack.OWN to v
            v.isSelected = now == SoundPack.OWN
            v.setOnClickListener {
                prefs.edit().putInt(SoundPack.KEY, SoundPack.OWN).apply()
                all.forEach { (k, o) -> light(o, k == SoundPack.OWN) }
                hear()
            }
        })))
        SoundPack.OWN_KEYS.forEachIndexed { i, (file, title) ->
            if (i == 0 || has) into.addView(row(Icons.SPEAKER, title, if (File(SoundPack.own(this), file).exists()) "Added" else "Choose") {
                val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*")
                try { @Suppress("DEPRECATION") startActivityForResult(pick, SOUND + i) }
                catch (e: ActivityNotFoundException) { Toast.makeText(this, "No file picker found", Toast.LENGTH_SHORT).show() }
            })
        }
        if (has) into.addView(action("Remove My Sounds") {
            SoundPack.own(this).deleteRecursively()
            val e = prefs.edit().putLong("ownAt", System.currentTimeMillis())
            if (prefs.getInt(SoundPack.KEY, 0) == SoundPack.OWN) e.putInt(SoundPack.KEY, 0)
            e.apply()
            show()
        })
    }

    /** Copies a chosen sound into the app, if it is one and short enough to be a key press. */
    private fun keepSound(uri: Uri, name: String) {
        val folder = SoundPack.own(this)
        folder.mkdirs()
        val part = File(folder, "$name.part")
        try {
            contentResolver.openInputStream(uri)?.use { from -> part.outputStream().use { to ->
                val buffer = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val n = from.read(buffer)
                    if (n < 0) break
                    total += n
                    if (total > 1_000_000) throw IOException("too large")
                    to.write(buffer, 0, n)
                }
            } } ?: throw IOException("nothing there")
            val info = MediaMetadataRetriever()
            val long = try { info.setDataSource(part.path); info.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() }
                catch (e: RuntimeException) { null } finally { info.release() }
            if (long == null || long > 2000) throw IOException("not a short sound")
            if (!part.renameTo(File(folder, name))) throw IOException("could not save")
        } finally { part.delete() }
    }

    private fun light(chip: TextView, on: Boolean) {
        chip.isSelected = on
        chip.background = shape(if (on) ui.accent else ui.tint(.09f), 22f)
        chip.setTextColor(if (on) Color.WHITE else ui.text)
    }

    private fun hear() {
        if (!Prefs.sounds(prefs)) { prefs.edit().putBoolean("sound", true).apply(); show() }
        feedback.preview()
    }

    private fun feel() {
        if (!Prefs.vibrates(prefs)) { prefs.edit().putBoolean("haptic", true).apply(); show() }
        feedback.read()
        feedback.vibrate(preview)
        if (!Prefs.sounds(prefs)) feedback.release()
    }

    // ---- Photo ----

    private fun pickPhoto() {
        val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
        try { @Suppress("DEPRECATION") startActivityForResult(pick, PHOTO) }
        catch (e: ActivityNotFoundException) { Toast.makeText(this, "No photo picker found", Toast.LENGTH_SHORT).show() }
    }

    @Deprecated("The replacement needs a library this app does not carry")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(request, result, data)
        val uri = data?.data
        if (request == EFFECT) { if (result == RESULT_OK && uri != null) keepEffect(uri); return }
        if (request == FONT) { if (result == RESULT_OK && uri != null) keepFont(uri); return }
        if (request in SOUND until SOUND + SoundPack.OWN_KEYS.size && result == RESULT_OK && uri != null) {
            Thread({
                val ok = try { keepSound(uri, SoundPack.OWN_KEYS[request - SOUND].first); true }
                    catch (e: IOException) { false } catch (e: SecurityException) { false }
                runOnUiThread {
                    if (ok) {
                        prefs.edit().putLong("ownAt", System.currentTimeMillis()).putInt(SoundPack.KEY, SoundPack.OWN).apply()
                        if (!isDestroyed) { if (place == Place.KEYS) show(); hear() }
                    } else Toast.makeText(this, "Choose a sound of 2 seconds or less", Toast.LENGTH_LONG).show()
                }
            }, "appyboard-sound").start()
            return
        }
        if (request != PHOTO || result != RESULT_OK || uri == null) return
        Thread({
            val ok = try { keepPhoto(uri); true } catch (e: IOException) { false } catch (e: SecurityException) { false }
            runOnUiThread {
                if (ok) {
                    prefs.edit().putLong("photoAt", System.currentTimeMillis()).putInt("scene", Prefs.SCENE_PHOTO).apply()
                    if (!isDestroyed) show()
                } else Toast.makeText(this, "Could not open that picture", Toast.LENGTH_SHORT).show()
            }
        }, "appyboard-photo").start()
    }

    /** Saves a small copy inside the app, so the original is never needed again. */
    private fun keepPhoto(uri: Uri) {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, size) }
        if (size.outWidth <= 0) throw IOException("not an image")
        val o = BitmapFactory.Options()
        o.inSampleSize = 1
        while (min(size.outWidth, size.outHeight) / (o.inSampleSize * 2) >= 1000 ||
            max(size.outWidth, size.outHeight) / o.inSampleSize > 4000) o.inSampleSize *= 2
        val b = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) } ?: throw IOException("not an image")
        val file = Prefs.photo(this)
        val part = java.io.File(file.path + ".part")
        part.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        if (!part.renameTo(file)) throw IOException("could not save")
    }

    // ---- Building blocks ----

    private fun px(v: Int) = (v * dp).roundToInt()
    private fun shape(colour: Int, r: Float) = GradientDrawable().apply { setColor(colour); cornerRadius = r * dp }

    private fun label(s: String, size: Float, colour: Int, weight: Int = Typeface.NORMAL) = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(colour)
        if (weight == Typeface.BOLD) typeface = Typeface.DEFAULT_BOLD
    }

    private fun note(s: String) = label(s, 13.5f, ui.dim).apply { setPadding(px(16), px(12), px(16), px(6)); setLineSpacing(0f, 1.15f) }
    private fun name(s: String) = label(s, 16f, ui.text).apply { setPadding(px(16), px(12), px(16), px(4)) }

    /** A titled card, added to the page. */
    private fun group(title: String): LinearLayout {
        column.addView(label(title, 12.5f, ui.dim, Typeface.BOLD).apply {
            setPadding(px(16), px(20), px(16), px(8))
            if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
        })
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, px(5), 0, px(5))
            background = shape(ui.card, 20f)
            column.addView(this, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
    }

    private fun press(v: View) {
        val t = android.util.TypedValue()
        theme.resolveAttribute(android.R.attr.selectableItemBackground, t, true)
        v.setBackgroundResource(t.resourceId)
    }

    private fun row(icon: Int, title: String, value: String = "", tap: () -> Unit) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = px(52)
        setPadding(px(14), px(4), px(14), px(4))
        press(this)
        addView(IconView(this@SettingsActivity, icon, ui.accent, .74f).apply { background = shape(ui.tint(.09f), 9f) }, LinearLayout.LayoutParams(px(30), px(30)))
        addView(label(title, 16f, ui.text), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = px(13); rightMargin = px(8) })
        if (value.isNotEmpty()) addView(label(value, 14.5f, ui.dim))
        addView(IconView(this@SettingsActivity, Icons.NEXT, ui.dim, .7f), LinearLayout.LayoutParams(px(18), px(18)).apply { leftMargin = px(4) })
        setOnClickListener { tap() }
    }

    private fun line(title: String, about: String) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(px(16), px(10), px(16), px(10))
        addView(label(title, 16f, ui.text))
        addView(label(about, 13.5f, ui.dim).apply { setPadding(0, px(3), 0, 0); setLineSpacing(0f, 1.12f) })
    }

    private fun action(title: String, tap: () -> Unit) = label(title, 16f, ui.accent).apply {
        gravity = Gravity.CENTER_VERTICAL
        minHeight = px(50)
        setPadding(px(16), px(8), px(16), px(8))
        press(this)
        setOnClickListener { tap() }
    }

    private fun round(icon: Int, says: String, tap: () -> Unit) = FrameLayout(this).apply {
        contentDescription = says
        addView(IconView(this@SettingsActivity, icon, ui.text, 1f), FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        setOnClickListener { tap() }
    }

    /** A round glass button grows under the finger, on the press spring measured on iOS. */
    @SuppressLint("ClickableViewAccessibility") // only watches; the click still happens
    private fun swells(v: View) {
        val spring = Spring(1f, .63f, 511f)
        val tick = object : Runnable {
            override fun run() {
                spring.step(.0166f)
                v.scaleX = spring.value; v.scaleY = spring.value
                root.invalidate()
                if (!spring.still) v.postOnAnimation(this)
            }
        }
        v.setOnTouchListener { _, e ->
            if (e.actionMasked == MotionEvent.ACTION_DOWN) spring.target = 1.12f
            else if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) spring.target = 1f
            else return@setOnTouchListener false
            v.removeCallbacks(tick)
            v.postOnAnimation(tick)
            false
        }
    }

    private fun chip(s: String, on: Boolean) = label(s, 14.5f, if (on) Color.WHITE else ui.text).apply {
        gravity = Gravity.CENTER
        minWidth = px(48)
        setPadding(px(16), 0, px(16), 0)
        background = shape(if (on) ui.accent else ui.tint(.09f), 22f)
        layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, px(44)).apply { rightMargin = px(8) }
    }

    private fun strip(items: List<View>) = HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        clipToPadding = false
        setPadding(px(16), px(2), px(8), px(8))
        addView(LinearLayout(context).apply { isBaselineAligned = false; items.forEach { addView(it) } })
    }

    /** [options] may start with null where 0 means "off" and has its own switch. */
    private fun choice(into: LinearLayout, title: String, key: String, default: Int, options: List<String?>, then: () -> Unit = {}) {
        into.addView(name(title))
        val first = options.indexOfFirst { it != null }
        val names = options.filterNotNull()
        val now = (prefs.getInt(key, default) - first).coerceIn(0, names.size - 1)
        val pick = { i: Int -> prefs.edit().putInt(key, i + first).apply(); then() }
        if (names.size <= 4) {
            into.addView(Segments(this, ui, names, now, pick), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { setMargins(px(16), 0, px(16), px(6)) })
            return
        }
        val chips = names.mapIndexed { i, s -> chip(s, i == now).also { if (key == "font") it.typeface = Typeface.create(Prefs.FAMILIES[i], Typeface.NORMAL) } }
        chips.forEachIndexed { i, c -> c.isSelected = i == now; c.setOnClickListener {
            chips.forEachIndexed { k, o -> light(o, k == i) }
            pick(i)
        } }
        into.addView(strip(chips))
    }

    private fun slider(into: LinearLayout, title: String, key: String, default: Int, most: Int = 100) {
        into.addView(name(title))
        into.addView(GlassSlider(this, ui).apply {
            max = most
            progress = prefs.getInt(key, default)
            contentDescription = title
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, value: Int, byUser: Boolean) { if (byUser) prefs.edit().putInt(key, value).apply() }
                override fun onStartTrackingTouch(bar: SeekBar) {}
                override fun onStopTrackingTouch(bar: SeekBar) {}
            })
        }, LinearLayout.LayoutParams(MATCH_PARENT, px(44)).apply { setMargins(px(16), 0, px(16), px(4)) })
    }

    private fun toggle(into: LinearLayout, title: String, about: String, key: String, default: Boolean) {
        val switch = GlassSwitch(this, ui)
        switch.isChecked = prefs.getBoolean(key, default)
        switch.contentDescription = title
        switch.setOnCheckedChangeListener { _, on -> prefs.edit().putBoolean(key, on).apply() }
        into.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = px(52)
            setPadding(px(16), px(9), px(16), px(9))
            // TalkBack finds the switch, which says the title; the row is only a bigger target for a finger.
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(label(title, 16f, ui.text).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO })
                if (about.isNotEmpty()) addView(label(about, 13f, ui.dim).apply { setPadding(0, px(3), 0, 0) })
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { rightMargin = px(14) })
            addView(switch)
            setOnClickListener { switch.toggle() }
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
    }

    private class Mix(val name: String, val clear: Int, val bend: Int, val radius: Int, val gap: Int, val borders: Boolean)

    private companion object {
        const val PREVIEW = .62f
        /** Height of the heading, dp. */
        const val HEAD = 62
        const val FONT = 40
        const val EFFECT = 41
        const val PHOTO = 7
        const val SOUND = 20
        val MIXES = listOf(Mix("Balanced", 50, 50, 40, 40, true), Mix("Crystal", 100, 90, 55, 45, true),
            Mix("Bubble", 70, 100, 100, 55, true), Mix("Frosted", 22, 30, 40, 40, true), Mix("Solid", 0, 0, 25, 35, true),
            Mix("Floating Letters", 60, 50, 40, 40, false))
        val LOOKS = ("scene theme accent hue1 hue2 blur dim ripples glint clear bend radius gap borders height lift label font fontFile " +
            "hand numbers hints capsLabels popup prism lens glass icons split heightWide press effect effectMove effectAmount effectSize").split(' ')
        val TIPS = listOf("Fancy letters in any app" to "Tap Aa over the keys and pick a style. Plain brings the usual letters back. Friends see it without AppyBoard. Screen readers can stumble over such letters, so keep important messages plain.",
            "Change what you already wrote" to "Select the text, then pick a letter style.",
            "Send your own font" to "Write the message, tap the four squares, then Fonts and As picture. It uses the font chosen under Keys, in apps that take pictures from a keyboard.",
            "Typing in landscape" to "Turn the phone: the letters split for your thumbs, with numbers in the middle. One hand in the toolbar changes the arrangement.",
            "Another language" to "Tap the globe, or slide quickly along the space key.",
"Move the cursor" to "Hold space and slide.", "Delete whole words" to "Slide left from delete.",
            "Numbers and accents" to "Hold a letter.", "Skin tones" to "Hold an emoji of a hand or a person.",
            "Write by swiping" to "Draw through the letters. Backspace takes the whole word away.",
            "Tools over the keys" to "Drag them into your own order under Sort the Toolbar. The rest are behind the four squares.",
            "Open the menu" to "Swipe the Home page to the right.",
            "Undo a correction" to "Backspace right after it.", "Caps lock" to "Tap shift twice.")
        val PRIVACY = listOf("No internet permission" to "AppyBoard itself cannot send anything anywhere.",
            "Words it learns" to "They stay on this phone and are left out of backups.",
            "Your voice" to "The microphone is used only after you tap it. Your phone's speech service, not AppyBoard, turns it into text, and may use the internet to do so.",
            "Passwords and private fields" to "Nothing is learned or remembered: no words, no emoji, no copied text.",
            "Messages sent as a picture" to "Made on this phone. Only the last one is kept, until the next, and only the app you sent it to may open it.",
            "The clipboard" to "Kept in memory only, and gone when the phone restarts.")
    }
}
