package com.novakeys.app

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.abs

class NovaService : InputMethodService() {
    companion object {
        const val ACTION_VOICE = "com.novakeys.app.VOICE"
        // Gboard 18.5 geometry, measured on the user's Pixel 7 Pro (1440x3120, display size 476 dpi,
        // font 0.85, so 2.975 px = 1 dp).
        /** Screen margin beside each row beyond the half gap, in key pitches: 40 px of a 136 px pitch (46 px drawn). */
        private const val EDGE = 0.294f
        /** Half the 16 px gap between keys. */
        private const val GAP_HALF = 2.69f
        /** Key cell height: a 145 px key plus the 35 px row gap, 180 px in all. */
        private const val ROW_H = 60.5f
        /** Top bar (toolbar or suggestions): 138 px. */
        private const val BAR_H = 46
        /** Circles at both ends of the top bar: 101 px wide, 50 px from the screen edge. */
        private const val CIRCLE = 34
        private const val CIRCLE_MARGIN = 16.8f
        private const val REPLY_PANEL = 2
        private const val TAB_REPLY = 0
        private const val TAB_HUMANISE = 1
        private const val TAB_ADD_MORE = 2
        private const val TAB_MEANING = 3
        private const val TRANSLATE_PANEL = 3
        private const val CN_STYLE = "Write natural, modern Mainland China Simplified Chinese, the way people really text on WeChat: warm, relaxed, never stiff or textbook-like."
        private const val CHECK = " After it, add a line containing only --- and then, on the next line, a short English meaning so I can check it."
    }

    private var suggestionSpace = false

    private enum class Mode { KEYS, EMOJI, EMOJI_SEARCH, CLIP, PANEL, MORE, EDIT }

    private class AiTab(val label: String, val instruction: String)
    private class AiPanel(val title: String, val tabs: List<AiTab>)

    /** One toolbar icon opens one panel; each tab does its own job. */
    private val panels = listOf(
        AiPanel("Rewrite", listOf(
            AiTab("Professional", "Rewrite in a professional, polished tone. Keep the meaning and language."),
            AiTab("Friendly", "Rewrite in a warm, friendly tone. Keep the meaning and language."),
            AiTab("Casual", "Rewrite in a relaxed, casual tone. Keep the meaning and language."),
            AiTab("Humanise", "Rewrite so it sounds natural, like a real person wrote it. Keep the meaning and language."),
            AiTab("Shorter", "Make it shorter and clearer. Keep the meaning and language."),
            AiTab("Longer", "Expand it with a little more useful detail. Keep the meaning and language."))),
        AiPanel("Fix my mistakes", listOf(
            AiTab("Fix all", "Correct all spelling, grammar and punctuation mistakes. Keep the meaning, tone and language. Change nothing else."),
            AiTab("Spelling", "Correct spelling mistakes only. Change nothing else."),
            AiTab("Punctuation", "Correct punctuation and capitalisation only. Change nothing else."),
            AiTab("Clearer", "Fix the mistakes and make awkward sentences clearer. Keep the meaning and language."))),
        AiPanel("Reply", listOf(
            AiTab("💬 Reply", "You are helping me text someone I care about. Write the message I should send them next. Answer what they actually said. If rough notes are given, keep what I mean, fix the spelling and add a few more words. One to three short sentences. It must sound like a real person, with no cliches."),
            AiTab("🤵 Humanise", "Rewrite my message so it sounds like a real person wrote it, not AI or a textbook. Fix the spelling. Keep what I mean and add no new facts."),
            AiTab("✍️ Add more", "Correct the spelling and grammar in my message and expand it with more words so it feels warmer and more complete. The result must be clearly longer than my message, about two to three times, using feelings and caring phrases. Keep what I mean."),
            AiTab("👀 Meaning", "Explain in English what this message says and its real tone, including any slang or anything they may be hinting at, in two or three short sentences."),
            AiTab("🤖 Ask AI", "Treat the text as a question or request. Answer it directly and briefly."))),
        AiPanel("Translate", listOf(
            AiTab("中文", "Translate to Chinese. $CN_STYLE$CHECK"),
            AiTab("English", "Translate to natural, everyday English, keeping the tone. The text may be Sinhala, Singlish (Sinhala written in English letters) or a mix of Sinhala and English. Output only the translation."),
            AiTab("සිංහල", "Translate to natural, everyday Sinhala in Sinhala script, the way people really text in Sri Lanka, keeping the tone.$CHECK"),
            AiTab("繁體", "Translate to natural, warm Traditional Chinese.$CHECK"),
            AiTab("Pinyin", "Write this in Simplified Chinese on the first line, translating it if needed, and its pinyin with tone marks on the second line."),
            AiTab("Japanese", "Translate to Japanese. Output only the translation."),
            AiTab("Korean", "Translate to Korean. Output only the translation."),
            AiTab("Spanish", "Translate to Spanish. Output only the translation."),
            AiTab("French", "Translate to French. Output only the translation.")))
    )

    private val ui = Handler(Looper.getMainLooper())
    private var mode = Mode.KEYS
    private var shift = false
    private var caps = false
    private var symbols = false
    private var symPage = 0
    private lateinit var root: LinearLayout
    private lateinit var topBars: FrameLayout
    private lateinit var body: LinearLayout
    private lateinit var strip: LinearLayout
    private lateinit var tool: LinearLayout
    private var clipMgr: ClipboardManager? = null
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
        val clip = clipMgr?.primaryClip
        val t = clip?.getItemAt(0)?.text?.toString()
        // Passwords and other copies an app marks sensitive are not offered in the suggestion row.
        val sensitive = Build.VERSION.SDK_INT >= 24 && clip?.description?.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true
        if (!t.isNullOrBlank()) {
            if (!sensitive) {
                if (Prefs.clipHistory(this)) ClipStore.add(this, t)
                Recent.noteClip(t); chipsLive = true; ui.post { updateStrip() }
            }
        }
    }
    private val voiceReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) { i?.getStringExtra("text")?.let { type("$it ") } }
    }

    // Letter keys, so case can change in place. Rebuilding views mid-typing would drop other fingers.
    private val charLabels = ArrayList<Pair<TextView, Char>>()
    private var shiftIcon: ImageView? = null

    // ---- theme ----
    /**
     * bg: keyboard and nav bar, key: letter keys, fn: shift/delete/comma/period, fg: labels, dim: hint digits,
     * accent/onAccent: Enter and selected chips, mod/onMod: the ?123 pill, divider: lines between suggestions,
     * apps/mic: the two circles at the ends of the top bar.
     */
    private data class Theme(val bg: Int, val key: Int, val fn: Int, val fg: Int, val dim: Int, val accent: Int, val onAccent: Int,
                             val mod: Int, val onMod: Int, val divider: Int, val apps: Int, val mic: Int)
    private fun c(s: String) = Color.parseColor(s)
    // Dark and Light are Gboard's own colours, sampled from its keyboard on a 1440x3120 screen.
    private fun theme() = when (Prefs.theme(this)) {
        1 -> Theme(c("#F1F0F7"), c("#FFFFFF"), c("#DCE2F9"), c("#1A1B20"), c("#48494D"), c("#B0C6FF"), c("#1A1B20"),
            c("#C0C6DC"), c("#1A1B20"), c("#CDCCD2"), c("#B0C6FF"), c("#FFFFFF"))
        2 -> Theme(c("#160D28"), c("#2E1F4A"), c("#241839"), c("#FFFFFF"), c("#B7A8D6"), c("#FF8AD0"), c("#3A0B2A"),
            c("#B7A8D6"), c("#160D28"), c("#3A2A5A"), c("#2E1F4A"), c("#2E1F4A"))
        // AMOLED black: the user's own Gboard (black theme) on their phone. Shift, Delete, comma, period and
        // ?123 are darker than the letters; Enter is teal with a white arrow; no circle behind the apps button.
        3 -> Theme(c("#000000"), c("#2E2E2E"), c("#141414"), c("#FFFFFF"), c("#D5D5D5"), c("#91C9C4"), c("#FFFFFF"),
            c("#141414"), c("#FFFFFF"), c("#2E2E2E"), c("#000000"), c("#2E2E2E"))
        else -> Theme(c("#1A1B20"), c("#2F3036"), c("#45464C"), c("#F1F0F7"), c("#CACAD1"), c("#D9E2FF"), c("#1A1B20"),
            c("#A4ABC1"), c("#1A1B20"), c("#3C3D41"), c("#2F3036"), c("#2F3036"))
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun dpf(v: Float) = (v * resources.displayMetrics.density).toInt()
    private fun round(color: Int, r: Int) = GradientDrawable().apply { cornerRadius = dp(r).toFloat(); setColor(color) }
    private val keyFont: Typeface by lazy { Typeface.create("google-sans", Typeface.NORMAL) }

    // The receiver is registered not-exported on Android 13+; older versions have no such flag.
    @android.annotation.SuppressLint("UnspecifiedRegisterReceiverFlag")
    override fun onCreate() {
        super.onCreate()
        clipMgr = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        clipMgr?.addPrimaryClipChangedListener(clipListener)
        runCatching { contentResolver.registerContentObserver(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, shotObserver) }
        val f = IntentFilter(ACTION_VOICE)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(voiceReceiver, f, RECEIVER_NOT_EXPORTED) else registerReceiver(voiceReceiver, f)
        Words.load(this)
        Thread { SinhalaWords.load(this) }.start()
    }

    override fun onDestroy() {
        clipMgr?.removePrimaryClipChangedListener(clipListener)
        runCatching { contentResolver.unregisterContentObserver(shotObserver) }
        unregisterReceiver(voiceReceiver)
        super.onDestroy()
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        if (restarting && (mode == Mode.PANEL || mode == Mode.MORE)) return
        val cls = (info?.inputType ?: 0) and InputType.TYPE_MASK_CLASS
        mode = Mode.KEYS; shift = false; caps = false; symPage = 0; suggestionSpace = false
        // Number, phone and date fields open on the digits page.
        symbols = cls == InputType.TYPE_CLASS_NUMBER || cls == InputType.TYPE_CLASS_PHONE || cls == InputType.TYPE_CLASS_DATETIME
        Words.blockOffensive = Prefs.noOffensive(this)
        chipsLive = true; undoAction = null
        setInputView(onCreateInputView())
        refreshState()
        checkShot()
    }

    override fun onUpdateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int, candStart: Int, candEnd: Int) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candStart, candEnd)
        // The app ended the Singlish word (cursor moved, text sent): start a new one.
        if (latinBuf.isNotEmpty() && candStart < 0) latinBuf = ""
        refreshState()
    }

    /** Stay a normal keyboard in landscape instead of taking over the whole screen. */
    override fun onEvaluateFullscreenMode() = false

    override fun onFinishInputView(finishingInput: Boolean) {
        hidePreview(null)
        closeAlts(false); clipMenu?.dismiss(); clipMenu = null
        finishSinhala()
        UserWords.save(this)
        super.onFinishInputView(finishingInput)
    }

    // ---- top of the keyboard ----
    override fun onCreateInputView(): View {
        val t = theme()
        // 20 dp under the last row of keys, as Gboard on the phone: 6 dp of the key cell plus 14 dp here.
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(t.bg); setPadding(0, 0, 0, dp(14)) }
        colorNavBar(t)

        // One bar, like Gboard: an apps circle on the left, a mic circle on the right, and between them
        // either the tools or the word suggestions.
        topBars = FrameLayout(this).apply { layoutParams = LinearLayout.LayoutParams(-1, dp(BAR_H)) }
        // Clean bar: the grid button on the left, the four tools spread across the rest (no mic).
        val sideRoom = dpf(CIRCLE_MARGIN + CIRCLE)
        tool = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(sideRoom, 0, dpf(CIRCLE_MARGIN), 0)
            // Only the four tools used most; everything else is in the Tools panel behind the grid button.
            addView(tile(R.drawable.ic_ask) { openPanel(2) })
            addView(tile(R.drawable.ic_rewrite) { openPanel(0) })
            addView(tile(R.drawable.ic_translate) { openPanel(3) })
            addView(tile(R.drawable.ic_clipboard) { openClipboard() })
        }
        topBars.addView(tool, FrameLayout.LayoutParams(-1, -1))
        // Word slots start under the circles' inner half.
        strip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dpf(CIRCLE_MARGIN + CIRCLE - 8f), 0, dpf(CIRCLE_MARGIN), 0)
        }
        topBars.addView(strip, FrameLayout.LayoutParams(-1, -1))
        // The grid button opens the Tools panel, like Gboard's.
        topBars.addView(circle(R.drawable.ic_apps, t.apps, Gravity.START, 24f) { mode = Mode.MORE; render() })
        root.addView(topBars)

        body = GlideBody(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(body)
        render()
        return root
    }

    /** The nav bar under the keyboard takes the keyboard colour, with dark buttons on a light keyboard. */
    private fun colorNavBar(t: Theme) {
        val w = window?.window ?: return
        @Suppress("DEPRECATION")
        w.navigationBarColor = t.bg
        val light = Color.luminance(t.bg) > 0.5f
        if (Build.VERSION.SDK_INT >= 30) {
            val flag = android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            w.insetsController?.setSystemBarsAppearance(if (light) flag else 0, flag)
        } else if (Build.VERSION.SDK_INT >= 26) {
            @Suppress("DEPRECATION")
            val v = w.decorView
            @Suppress("DEPRECATION")
            v.systemUiVisibility = if (light) v.systemUiVisibility or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
                else v.systemUiVisibility and View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()
        }
    }

    private fun tile(icon: Int, click: () -> Unit): FrameLayout {
        val t = theme()
        return FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
            addView(ImageView(context).apply {
                setImageResource(icon)
                setColorFilter(toolTint(t))
                layoutParams = FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER)
            })
            setOnClickListener { buzz(this); click() }
        }
    }

    /** Gboard draws its toolbar icons dimmer than the key labels: about 60% of the way from the background. */
    private fun toolTint(t: Theme): Int {
        fun mix(a: Int, b: Int) = (b + (a - b) * 0.6f).toInt()
        return Color.rgb(mix(Color.red(t.fg), Color.red(t.bg)), mix(Color.green(t.fg), Color.green(t.bg)), mix(Color.blue(t.fg), Color.blue(t.bg)))
    }

    private fun circle(icon: Int, fill: Int, side: Int, iconDp: Float, click: () -> Unit) = ImageView(this).apply {
        val t = theme()
        setImageResource(icon); setColorFilter(t.fg)
        scaleType = ImageView.ScaleType.FIT_CENTER
        val pad = dpf((CIRCLE - iconDp) / 2)
        setPadding(pad, pad, pad, pad)
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(fill) }
        layoutParams = FrameLayout.LayoutParams(dp(CIRCLE), dp(CIRCLE), side or Gravity.CENTER_VERTICAL).apply {
            marginStart = dpf(CIRCLE_MARGIN); marginEnd = dpf(CIRCLE_MARGIN)
        }
        setOnClickListener { buzz(this); click() }
    }

    private fun noSuggestions(): Boolean {
        val noSuggest = ((currentInputEditorInfo?.inputType ?: 0) and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0
        return isPassword() || isAddressField() || noSuggest
    }

    /** Tools show in an empty box or where there is nothing to suggest; otherwise the word suggestions do. */
    private fun toolsShown(): Boolean {
        if (noSuggestions()) return true
        // Typing Sinhala: the row shows the Singlish choices while a word is in progress, the tools otherwise.
        if (sinhalaOn()) return if (wijeOn()) sinhalaPrefix().isEmpty() else latinBuf.isEmpty()
        val ic = currentInputConnection ?: return true
        return textBefore(1).isEmpty() && ic.getTextAfterCursor(1, 0).isNullOrEmpty()
    }

    // Every read of the app's text waits for that app (WhatsApp and so on) to answer, and key presses queue
    // behind it. So each refresh reads the text before the cursor once and the helpers share it.
    private var textBeforeCache: String? = null
    private fun textBefore(n: Int): String {
        textBeforeCache?.let { return if (it.length > n) it.substring(it.length - n) else it }
        return currentInputConnection?.getTextBeforeCursor(n, 0)?.toString().orEmpty()
    }

    // ---- suggestion row ----
    private fun isPassword(): Boolean {
        val type = currentInputEditorInfo?.inputType ?: return false
        val variation = type and InputType.TYPE_MASK_VARIATION
        return when (type and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }

    private fun currentPrefix(): String = textBefore(32).takeLastWhile { it.isLetter() || it == '\'' }

    private fun updateStrip() {
        if (!::strip.isInitialized) return
        if (recentChips()) return
        val showTools = toolsShown()
        tool.visibility = if (showTools) View.VISIBLE else View.GONE
        strip.visibility = if (showTools) View.GONE else View.VISIBLE
        if (showTools) { strip.removeAllViews(); return }
        if (sinhalaOn()) { sinhalaStrip(); return }
        // While typing a word, suggestions are worked out in the background; the row updates when they are
        // ready, so a key press never waits for the dictionary.
        if (!(glideAlts.isNotEmpty() && glideStillThere())) {
            val prefix = currentPrefix()
            if (prefix.isNotEmpty() && cachedSuggestions(prefix) == null) { suggestLater(prefix); return }
        }
        strip.removeAllViews()
        val t = theme()
        val prefix = currentPrefix()
        // Like Gboard: the word as typed (tap it to keep your spelling), then the best guess in the middle,
        // shown in bold when space will put it in for you, then the next guess.
        val words: List<String>
        var bold = -1
        if (glideAlts.isNotEmpty() && glideStillThere()) {
            // Right after glide typing: the other words it might have been. Tapping one swaps it in.
            words = glideAlts.take(3)
        } else if (prefix.isEmpty()) {
            val upper = shift || caps
            // Between words: guess the next one from the last two words, like Gboard.
            val (p, p2) = prevWords()
            val base = if (p == null) Words.DEFAULTS else Words.predict(p, p2)
            words = base.map { w -> if (upper && w != "I") w.replaceFirstChar { it.uppercaseChar() } else w }
        } else {
            val r = suggestionsFor(prefix)
            val emoji = if (prefix.length >= 3) Emoji.forWord(prefix.lowercase()) else null
            // Like Gboard: a word with a matching emoji ("pizza") offers it in the last place.
            words = (listOf(prefix) + r.words.map { Words.matchCase(prefix, it) }).let { if (emoji != null) it.take(2) + emoji else it }
            if (r.autocorrect != null && autocorrectAllowed()) bold = 1
        }
        for (i in 0 until 3) {
            if (i > 0) strip.addView(View(this).apply {
                setBackgroundColor(t.divider)
                layoutParams = LinearLayout.LayoutParams(dp(1), dp(24))
            })
            val w = words.getOrNull(i)
            strip.addView(TextView(this).apply {
                text = w.orEmpty(); textSize = 18.5f; setTextColor(t.fg); gravity = Gravity.CENTER
                typeface = if (i == bold) Typeface.create(keyFont, Typeface.BOLD) else keyFont; maxLines = 1
                layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
                if (w != null) setOnClickListener {
                    buzz(this)
                    if (glideAlts.isNotEmpty() && glideStillThere()) swapGlide(w)
                    else if (prefix.isNotEmpty() && isEmoji(w)) addEmojiAfter(prefix, w)
                    else pickWord(w, keepTyped = i == 0 && prefix.isNotEmpty())
                }
            })
        }
    }

    // ---- just copied or screenshotted: offered in the suggestion row, like Gboard ----
    private var pendingShot: Recent.Shot? = null
    private var shotThumb: android.graphics.Bitmap? = null
    /**
     * Watches for new pictures. Only a new row counts (its id is higher than any seen): loading a thumbnail, or other
     * apps editing photos, also send change notices, and reacting to those made a loop that kept the phone busy.
     * Several notices for one screenshot are handled once, a moment later.
     */
    private var newestPictureId = -1L
    private val shotObserver = object : android.database.ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = onChange(selfChange, null)
        override fun onChange(selfChange: Boolean, uri: android.net.Uri?) {
            val id = uri?.lastPathSegment?.toLongOrNull() ?: return
            if (id <= newestPictureId) return
            newestPictureId = id
            ui.removeCallbacks(onNewPicture); ui.postDelayed(onNewPicture, 700)
        }
    }
    private val onNewPicture = Runnable {
        if (!isInputViewShown) return@Runnable
        if (Prefs.shots(this) && Recent.canReadShots(this)) checkShot()
        // A new picture while screenshots are not set up: offer to turn them on, as Gboard does.
        else if (!Prefs.shotPromptDone(this) && System.currentTimeMillis() - shotPromptAt > 60_000) {
            shotPromptAt = System.currentTimeMillis(); chipsLive = true; updateStrip()
        }
    }

    /** Screenshot ids whose thumbnail was already tried, so a failed one is not asked for again and again. */
    private var thumbTriedFor = -1L
    private var checking = false

    /** Looks for a screenshot from the last two minutes (in the background) and shows it if there is one. */
    private fun checkShot() {
        if (!Prefs.shots(this)) { pendingShot = null; return }
        if (checking) return
        checking = true
        val known = pendingShot?.id
        val knownThumb = shotThumb
        val tried = thumbTriedFor
        worker.execute {
            val s = Recent.latestShot(this)
            val thumb = when {
                s == null -> null
                s.id == known -> knownThumb
                s.id == tried -> null
                Build.VERSION.SDK_INT >= 29 -> runCatching { contentResolver.loadThumbnail(s.uri, android.util.Size(dp(96), dp(96)), null) }.getOrNull()
                else -> null
            }
            ui.post {
                checking = false
                if (s != null) { thumbTriedFor = s.id; if (s.id > newestPictureId) newestPictureId = s.id }
                if (s?.id == pendingShot?.id && thumb === shotThumb) return@post   // nothing new: no redraw
                if (s != null && s.id != pendingShot?.id) chipsLive = true
                pendingShot = s; shotThumb = thumb; updateStrip()
            }
        }
    }

    /** When a screenshot was taken while screenshots were not set up (the "Turn on" chip shows for a while). */
    private var shotPromptAt = 0L

    /** Chips show from when something is copied, captured or can be undone until you type, as on Gboard. */
    private var chipsLive = false
    /** What the Undo chip does (after pasting from a chip, or deleting a selection or whole words). */
    private var undoAction: (() -> Unit)? = null

    private fun offerUndo(action: () -> Unit) {
        undoAction = { action(); undoAction = null; updateStrip() }
        chipsLive = true
        updateStrip()
    }

    /** You started typing: the chips make way for word suggestions and do not come back. */
    private fun chipsOff() {
        if (!chipsLive && undoAction == null) return
        chipsLive = false; undoAction = null
        Recent.clipUsed()
        pendingShot?.let { Recent.shotDone = it.id }
    }

    /**
     * Gboard's chip row, measured on the phone: chips are 34 dp pills (#191919 on black) 8 dp apart, centred when they
     * fit and scrolling sideways when they do not. Screenshot, what you copied, a phone number / email / link pulled
     * out of it, then Undo. Returns true when it showed any.
     */
    private fun recentChips(): Boolean {
        if (mode != Mode.KEYS || isPassword() || !chipsLive || latinBuf.isNotEmpty()) return false
        val now = System.currentTimeMillis()
        val shot = pendingShot?.takeIf { now - it.takenAt < Recent.WINDOW_MS && it.id != Recent.shotDone }
        val clip = if (Prefs.clipSuggest(this)) Recent.pendingClip() else null
        val undo = undoAction
        val prompt = System.currentTimeMillis() - shotPromptAt < Recent.WINDOW_MS && !Prefs.shotPromptDone(this) &&
            !(Prefs.shots(this) && Recent.canReadShots(this))
        if (shot == null && clip == null && undo == null && !prompt) return false
        val t = theme()
        tool.visibility = View.GONE; strip.visibility = View.VISIBLE
        strip.removeAllViews()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            setPadding(dp(4), 0, dp(4), 0)
        }
        strip.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false; isFillViewport = true; overScrollMode = View.OVER_SCROLL_NEVER
            layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
            addView(row, FrameLayout.LayoutParams(-2, -1))
        })
        val chipColor = if (Prefs.theme(this) == 3) c("#191919") else mixC(t.bg, t.key, 0.55f)
        fun chip(icon: View, label: String, maxW: Int = 120, tap: () -> Unit) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = round(chipColor, 17)
            layoutParams = LinearLayout.LayoutParams(-2, dp(34)).apply { setMargins(dp(4), 0, dp(4), 0) }
            addView(icon)
            addView(TextView(context).apply {
                text = label; textSize = 14f; setTextColor(t.fg); typeface = keyFont; isSingleLine = true
                ellipsize = android.text.TextUtils.TruncateAt.END; maxWidth = dp(maxW)
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { setMargins(dp(10), 0, dp(15), 0) }
            })
            setOnClickListener { buzz(this); tap() }
        }
        fun icon(res: Int) = ImageView(this).apply {
            setImageResource(res); setColorFilter(t.fg)
            layoutParams = LinearLayout.LayoutParams(dp(18), dp(18)).apply { setMargins(dp(13), 0, 0, 0) }
        }
        if (shot != null) row.addView(chip(ImageView(this).apply {
            val b = shotThumb
            if (b != null) setImageBitmap(b) else { setImageResource(R.drawable.ic_smile); setColorFilter(t.fg) }
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(mixC(t.key, t.fg, 0.2f)) }
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(dp(26), dp(26)).apply { setMargins(dp(3), 0, 0, 0) }
        }, "Screenshot") { pasteShot(shot) })
        if (clip != null) row.addView(chip(icon(R.drawable.ic_clipboard), clip.replace('\n', ' ').trim()) { pasteClip(clip) })
        val item = if (clip != null) Recent.pulledItem(clip) else null
        if (item != null) row.addView(chip(icon(pulledIcon(item)), item) { pasteClip(item) })
        if (undo != null) row.addView(chip(icon(R.drawable.ic_undo), "Undo") { undo() })
        if (prompt) row.addView(chip(icon(R.drawable.ic_smile), "Turn on screenshot pasting", maxW = 260) {
            shotPromptAt = 0L
            Prefs.p(this).edit().putBoolean("shotPromptDone", true).apply()
            startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.ASK_SHOTS, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        })
        // Take the chips away by themselves once the two minutes are over.
        ui.removeCallbacks(expireChips); ui.postDelayed(expireChips, Recent.WINDOW_MS)
        return true
    }
    private val expireChips = Runnable { updateStrip() }

    private fun pulledIcon(item: String) = when {
        '@' in item -> R.drawable.ic_mail
        item.any { it.isLetter() } -> R.drawable.ic_link
        else -> R.drawable.ic_phone
    }

    /** Pastes a chip's text. The copy chips go; an Undo chip takes the paste back. */
    private fun pasteClip(text: String) {
        Recent.clipUsed()
        currentInputConnection?.commitText(text, 1)
        offerUndo {
            val ic = currentInputConnection
            if (ic?.getTextBeforeCursor(text.length, 0)?.toString() == text) ic.deleteSurroundingText(text.length, 0)
        }
    }

    /** Pastes the screenshot as an image where the app takes images; elsewhere copies it so you can paste it. */
    private fun pasteShot(shot: Recent.Shot) {
        Recent.shotDone = shot.id
        updateStrip()
        worker.execute {
            val uri = Recent.shareable(this, shot) ?: return@execute
            ui.post {
                val info = currentInputEditorInfo
                val ic = currentInputConnection
                val takesImages = Build.VERSION.SDK_INT >= 25 &&
                    info?.contentMimeTypes?.any { android.content.ClipDescription.compareMimeTypes("image/png", it) } == true
                val sent = takesImages && ic != null && Build.VERSION.SDK_INT >= 25 && ic.commitContent(
                    android.view.inputmethod.InputContentInfo(uri, android.content.ClipDescription("Screenshot", arrayOf("image/png")), null),
                    android.view.inputmethod.InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null)
                if (!sent) {
                    clipMgr?.setPrimaryClip(ClipData.newUri(contentResolver, "Screenshot", uri))
                    android.widget.Toast.makeText(this, "Screenshot copied. Hold the text box and tap Paste.", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    /** Keeps the word and puts the emoji after it: "pizza" -> "pizza 🍕 ". */
    private fun addEmojiAfter(word: String, emoji: String) {
        val ic = currentInputConnection ?: return
        noteWord(word)
        ic.commitText(" $emoji ", 1)
        Prefs.useEmoji(this, emoji)
        suggestionSpace = true
        updateStrip()
    }

    // ---- glide typing: slide across the letters, lift to type the word ----
    /** Other words the last glide could have been; shown in the suggestion row until you type on. */
    private var glideAlts: List<String> = emptyList()
    /** Exactly what the last glide put in the text (with its leading space, if any, and trailing space). */
    private var glideCommitted = ""
    private var glideLead = ""

    private fun glideStillThere(): Boolean {
        if (glideCommitted.isEmpty()) return false
        val before = currentInputConnection?.getTextBeforeCursor(glideCommitted.length, 0)?.toString()
        return before == glideCommitted
    }

    private fun swapGlide(word: String) {
        val ic = currentInputConnection ?: return
        val text = "$glideLead$word "
        ic.beginBatchEdit(); ic.deleteSurroundingText(glideCommitted.length, 0); ic.commitText(text, 1); ic.endBatchEdit()
        glideCommitted = text
        glideAlts = emptyList()
        suggestionSpace = true
    }

    private fun glideAllowed() = mode == Mode.KEYS && !symbols && Prefs.glide(this) && !noSuggestions() && !sinhalaOn()

    /** Centres of the letter keys, in [body] coordinates, and the key width. */
    private fun letterCentres(): Pair<Map<Char, android.graphics.PointF>, Float> {
        val out = HashMap<Char, android.graphics.PointF>()
        val bodyLoc = IntArray(2); body.getLocationInWindow(bodyLoc)
        var keyW = 1f
        for ((label, ch) in charLabels) {
            val key = label.parent as? View ?: continue
            val loc = IntArray(2); key.getLocationInWindow(loc)
            val drawnW = key.width - key.paddingLeft - key.paddingRight
            keyW = drawnW.toFloat().coerceAtLeast(keyW)
            out[ch] = android.graphics.PointF(loc[0] - bodyLoc[0] + key.paddingLeft + drawnW / 2f,
                loc[1] - bodyLoc[1] + key.height / 2f)
        }
        return out to keyW
    }

    /** Evenly spaced points along a polyline, so paths of any speed can be compared. */
    private fun resample(pts: List<android.graphics.PointF>, n: Int): List<android.graphics.PointF> {
        if (pts.size < 2) return List(n) { pts.firstOrNull() ?: android.graphics.PointF() }
        var total = 0f
        for (i in 1 until pts.size) total += kotlin.math.hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y)
        if (total == 0f) return List(n) { pts[0] }
        val step = total / (n - 1)
        val out = ArrayList<android.graphics.PointF>(n); out.add(pts[0])
        var acc = 0f; var i = 1; var prev = pts[0]
        while (i < pts.size && out.size < n) {
            val cur = pts[i]
            val seg = kotlin.math.hypot(cur.x - prev.x, cur.y - prev.y)
            if (acc + seg >= step && seg > 0f) {
                val t = (step - acc) / seg
                val np = android.graphics.PointF(prev.x + t * (cur.x - prev.x), prev.y + t * (cur.y - prev.y))
                out.add(np); prev = np; acc = 0f
            } else { acc += seg; prev = cur; i++ }
        }
        while (out.size < n) out.add(pts.last())
        return out
    }

    /** Best words for a glide path, best first. */
    private fun decodeGlide(path: List<android.graphics.PointF>): List<String> {
        val (centres, keyW) = letterCentres()
        if (centres.isEmpty() || path.size < 2) return emptyList()
        fun near(p: android.graphics.PointF, r: Float) =
            centres.filter { kotlin.math.hypot(it.value.x - p.x, it.value.y - p.y) < r * keyW }.keys
        val first = near(path.first(), 1.1f).ifEmpty { near(path.first(), 1.8f) }
        val last = near(path.last(), 1.1f).ifEmpty { near(path.last(), 1.8f) }
        val n = 40
        val user = resample(path, n)
        val prev = prevWords().first
        val scored = ArrayList<Pair<String, Float>>()
        for ((form, letters, logf) in Words.glideCandidates(first, last, prev)) {
            // The ideal path visits each letter's key centre once (double letters count once).
            val pts = ArrayList<android.graphics.PointF>()
            for (c in letters) { val p = centres[c] ?: break; if (pts.isEmpty() || pts.last() != p) pts.add(p) }
            if (pts.size < 2 && letters.length > 1) continue
            // Quick prune: every letter must lie close to the finger's path.
            if (pts.any { k -> user.none { kotlin.math.hypot(it.x - k.x, it.y - k.y) < 1.3f * keyW } }) continue
            val ideal = resample(pts, n)
            var dist = 0f
            for (i in 0 until n) dist += kotlin.math.hypot(user[i].x - ideal[i].x, user[i].y - ideal[i].y)
            dist /= n * keyW
            scored.add(form to (-7f * dist + 0.35f * logf))
        }
        return scored.sortedByDescending { it.second }.take(4).map { it.first }
    }

    /** Types the glided word, with a space before it if needed, and offers the runners-up. */
    private fun commitGlide(words: List<String>) {
        val ic = currentInputConnection ?: return
        if (words.isEmpty()) return
        chipsOff()
        val up = shift || caps
        val cased = words.map { if (caps) it.uppercase() else if (up && !it.startsWith("I")) it.replaceFirstChar { c -> c.uppercaseChar() } else it }
        val before = ic.getTextBeforeCursor(1, 0)?.toString().orEmpty()
        glideLead = if (before.isNotEmpty() && !before[0].isWhitespace()) " " else ""
        noteWord(cased[0])
        val text = "$glideLead${cased[0]} "
        ic.commitText(text, 1)
        glideCommitted = text
        glideAlts = cased.drop(1)
        suggestionSpace = true
        lastCorrection = null
        if (shift && !caps) { shift = false; refreshCase() }
        updateStrip()
    }

    /** The key area: passes taps to the keys, but takes over a slide that starts on a letter. */
    private inner class GlideBody(ctx: Context) : LinearLayout(ctx) {
        private val path = ArrayList<android.graphics.PointF>()
        private var downX = 0f
        private var downY = 0f
        private var onLetter = false
        private var gliding = false
        private val trail = android.graphics.Path()
        private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE; strokeCap = android.graphics.Paint.Cap.ROUND
            strokeJoin = android.graphics.Paint.Join.ROUND
        }

        init { setWillNotDraw(false) }

        /** The letter key under (x, y), or null. */
        private fun letterAt(x: Float, y: Float): Char? {
            val bodyLoc = IntArray(2); getLocationInWindow(bodyLoc)
            return charLabels.firstOrNull { (label, _) ->
                val key = label.parent as? View ?: return@firstOrNull false
                val loc = IntArray(2); key.getLocationInWindow(loc)
                val l = loc[0] - bodyLoc[0]; val t = loc[1] - bodyLoc[1]
                x >= l && x < l + key.width && y >= t && y < t + key.height
            }?.second
        }

        /** The letter the finger first landed on, so a tap that was mistaken for a glide still types it. */
        private var downLetter: Char? = null
        private var downAt = 0L
        /** One key's width: a glide has to travel further than this before it starts. */
        private fun pitch() = resources.displayMetrics.widthPixels / (10f + 2 * EDGE)

        /** The finger that started the gesture; a glide only ever follows this finger. */
        private var downId = -1
        /** Two-thumb typing: once a second finger lands, this gesture is taps, never a glide. */
        private var multiTouch = false

        override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.x; downY = e.y; gliding = false; multiTouch = false
                    downId = e.getPointerId(0); downAt = e.eventTime
                    downLetter = letterAt(e.x, e.y)
                    onLetter = glideAllowed() && downLetter != null
                }
                MotionEvent.ACTION_POINTER_DOWN -> multiTouch = true
                MotionEvent.ACTION_MOVE -> {
                    val i = e.findPointerIndex(downId)
                    // Holding for accents keeps the slide for the popup instead. A thumb rolls a little on a fast
                    // tap, often half a key up or down, so a glide only starts after more than a key's travel.
                    if (i >= 0 && onLetter && !gliding && !multiTouch && altPopup == null && e.pointerCount == 1 &&
                        kotlin.math.hypot(e.getX(i) - downX, e.getY(i) - downY) > maxOf(dp(30).toFloat(), 1.25f * pitch())) {
                        gliding = true
                        hidePreview(null)
                        path.clear(); path.add(android.graphics.PointF(downX, downY)); path.add(android.graphics.PointF(e.getX(i), e.getY(i)))
                        rebuildTrail()
                        return true
                    }
                }
            }
            return false
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (!gliding) return false
            when (e.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    for (h in 0 until e.historySize) path.add(android.graphics.PointF(e.getHistoricalX(h), e.getHistoricalY(h)))
                    path.add(android.graphics.PointF(e.x, e.y))
                    rebuildTrail()
                }
                MotionEvent.ACTION_UP -> {
                    gliding = false
                    path.add(android.graphics.PointF(e.x, e.y))
                    var length = 0f
                    for (k in 1 until path.size) length += kotlin.math.hypot(path[k].x - path[k - 1].x, path[k].y - path[k - 1].y)
                    // A short or very quick slide was a tap that drifted: type the key it started on.
                    val tapLike = length < 1.8f * pitch() || (e.eventTime - downAt < 160 && length < 2.6f * pitch())
                    val words = if (tapLike) emptyList() else decodeGlide(path)
                    path.clear(); trail.reset(); invalidate()
                    val c = downLetter
                    if (tapLike && c != null) {
                        typeChar(currentLabel(correctTap(c)))
                        if (shift && !caps) { shift = false; refreshCase() }
                    } else commitGlide(words)
                }
                MotionEvent.ACTION_CANCEL -> { gliding = false; path.clear(); trail.reset(); invalidate() }
            }
            return true
        }

        private fun rebuildTrail() {
            trail.reset()
            path.forEachIndexed { i, p -> if (i == 0) trail.moveTo(p.x, p.y) else trail.lineTo(p.x, p.y) }
            invalidate()
        }

        override fun dispatchDraw(canvas: android.graphics.Canvas) {
            super.dispatchDraw(canvas)
            if (!trail.isEmpty && Prefs.glideTrail(this@NovaService)) {
                val t = theme()
                paint.color = t.accent; paint.alpha = 200; paint.strokeWidth = dp(6).toFloat()
                canvas.drawPath(trail, paint)
            }
        }
    }

    /** The two words before the one being typed, or nulls at the start of a sentence. */
    private fun prevWords(): Pair<String?, String?> {
        val before = textBefore(80).dropLast(currentPrefix().length)
        val trimmed = before.trimEnd()
        if (trimmed.isEmpty() || trimmed.last() in ".!?\n") return null to null
        val tokens = trimmed.split(Regex("[^\\p{L}']+")).filter { it.isNotEmpty() }
        // Only words separated by spaces count; punctuation like a comma still keeps the phrase.
        return tokens.lastOrNull() to tokens.getOrNull(tokens.size - 2)
    }

    /** Learns the word that was just finished (before a space, punctuation or a tapped suggestion). */
    private fun noteWord(word: String) {
        if (!learningAllowed() || word.isBlank() || sinhalaOn()) return
        val (p, p2) = prevWords()
        // A capital you chose (not the start of a sentence) is remembered, so names keep it: "Kasun".
        val asWritten = if (p != null && word.firstOrNull()?.isUpperCase() == true) word else null
        UserWords.note(this, p, word, p2, asWritten)
    }

    /** Never learn from password boxes, boxes without suggestions, or boxes an app marks private (incognito). */
    private fun learningAllowed(): Boolean {
        if (noSuggestions()) return false
        val opts = currentInputEditorInfo?.imeOptions ?: 0
        return Build.VERSION.SDK_INT < 26 || (opts and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) == 0
    }

    private fun pickWord(word: String, keepTyped: Boolean = false) {
        val ic = currentInputConnection ?: return
        // Tapping your own spelling teaches it, so it is not corrected next time.
        if (keepTyped) { Prefs.learn(this, word); learnedCache = null }
        noteWord(word)
        ic.beginBatchEdit()
        ic.deleteSurroundingText(currentPrefix().length, 0)
        val space = Prefs.autoSpace(this)
        ic.commitText(if (space) "$word " else word, 1)
        ic.endBatchEdit()
        suggestionSpace = space
        lastCorrection = null
    }

    // ---- spelling correction ----
    private var lastSuggestFor: String? = null
    private var lastSuggest: Words.Result? = null
    private var learnedCache: Set<String>? = null
    private fun learned() = learnedCache ?: Prefs.learned(this).also { learnedCache = it }

    /** Suggestions for the word being typed; reused until the word changes. */
    private fun suggestionsFor(prefix: String): Words.Result {
        cachedSuggestions(prefix)?.let { return it }
        val (p, p2) = prevWords()
        val r = Words.suggest(prefix, learned(), prev = p, prev2 = p2)
        lastSuggestFor = "$p2 $p|$prefix"; lastSuggest = r
        return r
    }

    private fun cachedSuggestions(prefix: String): Words.Result? {
        val (p, p2) = prevWords()
        return if ("$p2 $p|$prefix" == lastSuggestFor) lastSuggest else null
    }

    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var pendingSuggest: String? = null

    /** Works out suggestions on a background thread, then refreshes the row if you are still on that word. */
    private fun suggestLater(prefix: String) {
        val (p, p2) = prevWords()
        val key = "$p2 $p|$prefix"
        if (pendingSuggest == key) return
        pendingSuggest = key
        val learned = learned()
        worker.execute {
            val t0 = System.nanoTime()
            val r = Words.suggest(prefix, learned, prev = p, prev2 = p2)
            android.util.Log.d("LumiPerf", "suggest (background) ${(System.nanoTime() - t0) / 100_000 / 10.0} ms")
            ui.post {
                if (pendingSuggest != key) return@post
                pendingSuggest = null
                lastSuggestFor = key; lastSuggest = r
                refreshState()
            }
        }
    }

    /** The word space changed, and what you had typed, so Delete can put your spelling back. */
    private var lastCorrection: Pair<String, String>? = null
    /** A word you put back with Delete; it is left alone until you type another word. */
    private var rejected: String? = null

    private fun autocorrectAllowed(): Boolean {
        if (!Prefs.autocorrect(this) || noSuggestions() || sinhalaOn()) return false
        return ((currentInputEditorInfo?.inputType ?: 0) and InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT
    }

    /** Before a space or punctuation: swaps a typo for the bold suggestion, as Gboard does. */
    private fun autocorrectWord() {
        if (!autocorrectAllowed()) return
        val ic = currentInputConnection ?: return
        val prefix = currentPrefix()
        if (prefix.length < 2 || prefix.equals(rejected, ignoreCase = true)) return
        // Not in the middle of a word.
        val after = ic.getTextAfterCursor(1, 0)?.toString().orEmpty()
        if (after.isNotEmpty() && (after[0].isLetter() || after[0] == '\'')) return
        val fix = suggestionsFor(prefix).autocorrect ?: return
        val word = Words.matchCase(prefix, fix)
        ic.beginBatchEdit()
        ic.deleteSurroundingText(prefix.length, 0)
        ic.commitText(word, 1)
        ic.endBatchEdit()
        lastCorrection = prefix to word
    }

    /** Delete right after a correction puts back what you typed, and remembers it as your word. */
    private fun undoCorrection(): Boolean {
        val (typed, word) = lastCorrection ?: return false
        lastCorrection = null
        val ic = currentInputConnection ?: return false
        val before = ic.getTextBeforeCursor(word.length + 2, 0)?.toString() ?: return false
        val tail = before.takeLastWhile { !it.isLetterOrDigit() && it != '\'' }
        if (tail.length > 2 || !before.dropLast(tail.length).endsWith(word)) return false
        ic.beginBatchEdit()
        ic.deleteSurroundingText(word.length + tail.length, 0)
        ic.commitText(typed, 1)
        ic.endBatchEdit()
        rejected = typed
        Prefs.learn(this, typed); learnedCache = null; lastSuggestFor = null
        return true
    }

    /** Runs after every text or cursor change: automatic capitals and fresh suggestions. */
    private fun refreshState() {
        if (!::body.isInitialized) return
        val started = System.nanoTime()
        // One read of the app's text for the whole refresh (see textBefore).
        textBeforeCache = currentInputConnection?.getTextBeforeCursor(120, 0)?.toString().orEmpty()
        try {
            if (mode == Mode.KEYS && !symbols && !caps && !sinhalaOn() && Prefs.autoCap(this)) {
                // Automatic capitals worked out from that text, rather than asking the app again.
                val type = currentInputEditorInfo?.inputType ?: 0
                val capFlags = type and (InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_CAP_WORDS or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
                val before = textBeforeCache.orEmpty()
                shift = capFlags != 0 && android.text.TextUtils.getCapsMode(before, before.length, capFlags) != 0
            }
            // A word you put back with Delete stays yours until you start another word.
            val p = currentPrefix()
            if (rejected != null && p.length == 1 && !p.equals(rejected, ignoreCase = true)) rejected = null
            refreshCase()
            updateStrip()
        } finally {
            textBeforeCache = null
        }
        android.util.Log.d("LumiPerf", "refresh ${(System.nanoTime() - started) / 100_000 / 10.0} ms")
    }

    private fun refreshCase() {
        val up = (shift || caps) && !symbols
        for ((label, ch) in charLabels) label.text = if (up) ch.uppercaseChar().toString() else ch.toString()
        shiftIcon?.setImageResource(if (caps) R.drawable.ic_caps else if (shift) R.drawable.ic_shift_on else R.drawable.ic_shift)
    }

    // ---- keys ----
    /** One key: label or icon, an optional corner hint, and press feedback. */
    /** Key cell height for the chosen keyboard height. */
    private fun rowH() = ROW_H * when (Prefs.height(this)) { 0 -> 0.88f; 2 -> 1.12f; else -> 1f }
    private fun numberRowOn() = Prefs.numberRow(this) || (isPassword() && Prefs.numberRowPasswords(this))
    /** Height of the key area, so panels, emoji and clipboard keep the keyboard the same size. */
    private fun keysHeight() = rowH() * (4f + if (numberRowOn()) 0.8f else 0f)

    private fun key(label: String = "", w: Float = 1f, fill: Int = theme().key, fg: Int = theme().fg,
                    hint: String? = null, radius: Int = 7, size: Float = 26.5f, icon: Int? = null, iconSize: Float = 24f,
                    preview: (() -> String)? = null, edgeL: Float = 0f, edgeR: Float = 0f,
                    alts: (() -> List<String>)? = null, h: Float = rowH(), hold: (() -> Unit)? = null, tap: () -> Unit): FrameLayout {
        val t = theme()
        val bg = round(fill, radius)
        // The whole cell is touchable and only the drawn key is inset, so gaps between keys are not dead zones.
        val pitch = resources.displayMetrics.widthPixels / (10f + 2 * EDGE)
        val pl = dpf(GAP_HALF) + (edgeL * pitch).toInt()
        val pr = dpf(GAP_HALF) + (edgeR * pitch).toInt()
        val pv = (dp(6) * h / ROW_H).toInt()
        return FrameLayout(this).apply {
            background = InsetDrawable(bg, pl, pv, pr, pv)
            setPadding(pl, pv, pr, pv)
            layoutParams = LinearLayout.LayoutParams(0, dpf(h), w + edgeL + edgeR)
            if (icon != null) addView(ImageView(context).apply {
                setImageResource(icon); setColorFilter(fg)
                layoutParams = FrameLayout.LayoutParams(dpf(iconSize), dpf(iconSize), Gravity.CENTER)
            }) else addView(TextView(context).apply {
                text = label; textSize = size; setTextColor(fg); gravity = Gravity.CENTER; typeface = keyFont
                includeFontPadding = false
                if (label == "," || label == ".") setPadding(0, dp(10), 0, 0)
                layoutParams = FrameLayout.LayoutParams(-1, -1)
            })
            // Hint digit as on the phone: 3.7 dp from the top and 2.7 dp from the right of the key.
            if (hint != null) addView(TextView(context).apply {
                text = hint; textSize = 13.7f; setTextColor(t.dim); typeface = keyFont
                layoutParams = FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply { setMargins(0, 0, dpf(1.75f), 0) }
            })
            // The buzz fires the moment your finger lands (below), like Gboard, not when it lifts.
            var longFired = false
            val longRun = Runnable {
                if (hold != null) { longFired = true; buzz(this); hidePreview(this); hold(); return@Runnable }
                val options = alts?.invoke().orEmpty()
                if (options.isNotEmpty()) { longFired = true; buzz(this); hidePreview(this); showAlts(this, options) }
            }
            // The key you pressed is the key you get: it types when your finger lifts, even if a fast tap drifted
            // onto the next key (a normal click would drop it). Holding opens the popup instead.
            setOnTouchListener { v, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        longFired = false
                        lastDownRaw = android.graphics.PointF(e.rawX, e.rawY)
                        buzz(v)
                        glowOn(bg, fill)
                        pressAnim(v, true)
                        preview?.let { showPreview(v, it()) }
                        if (alts != null || hold != null) ui.postDelayed(longRun, Prefs.holdDelay(this@NovaService).toLong())
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (longFired) { moveAlts(e.rawX); return@setOnTouchListener true }
                        if (e.x < -v.width || e.y < -v.height || e.x > 2 * v.width || e.y > 2 * v.height) ui.removeCallbacks(longRun)
                    }
                    MotionEvent.ACTION_CANCEL -> { ui.removeCallbacks(longRun); glowOff(bg, fill); pressAnim(v, false); hidePreview(v); closeAlts(false) }
                    MotionEvent.ACTION_UP -> {
                        ui.removeCallbacks(longRun); glowOff(bg, fill); pressAnim(v, false); hidePreview(v)
                        if (longFired) { closeAlts(true); Haptics.keyRelease(this@NovaService, v) } else tap()
                    }
                }
                true
            }
        }
    }

    /** Space bar: tap for a space, or slide left and right to move the cursor. */
    private fun spaceKey(w: Float): FrameLayout {
        val t = theme()
        val k = key(if (sinhalaOn()) "සිංහල" else "", w, t.key, toolTint(t), size = 14f) {}
        val bg = (k.background as InsetDrawable).drawable as GradientDrawable
        var startX = 0f
        var lastX = 0f
        var moved = false
        // Hold space to switch to another keyboard, like Gboard.
        var held = false
        val pickKeyboard = Runnable {
            held = true; buzz(k)
            (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).showInputMethodPicker()
        }
        k.setOnClickListener(null)
        k.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = e.x; lastX = e.x; moved = false; held = false; buzz(v); glowOn(bg, t.key); pressAnim(v, true, 0.96f)
                    ui.postDelayed(pickKeyboard, 550)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(e.x - startX) > dp(14)) { moved = true; ui.removeCallbacks(pickKeyboard) }
                    if (moved && abs(e.x - lastX) >= dp(12)) {
                        sendDownUpKeyEvents(if (e.x > lastX) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT)
                        lastX = e.x
                        buzz(v)
                    }
                }
                MotionEvent.ACTION_UP -> { ui.removeCallbacks(pickKeyboard); glowOff(bg, t.key); pressAnim(v, false); if (!moved && !held) space() }
                MotionEvent.ACTION_CANCEL -> { ui.removeCallbacks(pickKeyboard); glowOff(bg, t.key); pressAnim(v, false) }
            }
            true
        }
        return k
    }

    private var lastSpaceAt = 0L

    /** A quick second space becomes ". ", as on other phone keyboards. */
    private fun space() {
        if (searchInput(" ")) return
        finishSinhala()
        val ic = currentInputConnection ?: return
        val now = System.currentTimeMillis()
        val before = ic.getTextBeforeCursor(2, 0)?.toString().orEmpty()
        val type = currentInputEditorInfo?.inputType ?: 0
        val plainText = (type and InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT && !isPassword() && !isAddressField()
        if (plainText && now - lastSpaceAt < 800 && before.length == 2 && before[1] == ' ' && before[0].isLetterOrDigit()) {
            ic.beginBatchEdit()
            ic.deleteSurroundingText(1, 0)
            ic.commitText(". ", 1)
            ic.endBatchEdit()
            lastSpaceAt = 0L
        } else {
            autocorrectWord()
            noteWord(currentPrefix())
            val fixed = lastCorrection
            typeChar(" ")
            lastCorrection = fixed
            lastSpaceAt = now
        }
    }

    private fun isAddressField(): Boolean {
        val type = currentInputEditorInfo?.inputType ?: return false
        if ((type and InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return false
        val v = type and InputType.TYPE_MASK_VARIATION
        return v == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS || v == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS || v == InputType.TYPE_TEXT_VARIATION_URI
    }

    /** "," normally, but "@" in email fields and "/" in web address fields. */
    private fun commaSlot(): String {
        val type = currentInputEditorInfo?.inputType ?: return ","
        if ((type and InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return ","
        return when (type and InputType.TYPE_MASK_VARIATION) {
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> "@"
            InputType.TYPE_TEXT_VARIATION_URI -> "/"
            else -> ","
        }
    }

    /** The Enter icon shows what Enter will do: search, send, or a new line. */
    private fun enterIcon(): Int {
        val info = currentInputEditorInfo
        if (!enterActs(info)) return R.drawable.ic_enter
        return when (enterAction(info)) {
            EditorInfo.IME_ACTION_SEARCH -> R.drawable.ic_search
            EditorInfo.IME_ACTION_SEND -> R.drawable.ic_send
            else -> R.drawable.ic_enter
        }
    }

    private fun pressedColor(fill: Int): Int {
        val fg = theme().fg
        val a = 0.3f
        fun mix(x: Int, y: Int) = (x + (y - x) * a).toInt()
        return Color.rgb(mix(Color.red(fill), Color.red(fg)), mix(Color.green(fill), Color.green(fg)), mix(Color.blue(fill), Color.blue(fg)))
    }

    // ---- letter bubble shown above a pressed key ----
    private var previewOwner: View? = null
    private val previewText by lazy { TextView(this).apply { textSize = 30f; gravity = Gravity.CENTER; typeface = keyFont } }
    private val previewPopup by lazy {
        PopupWindow(previewText).apply { isClippingEnabled = false; isTouchable = false; animationStyle = 0 }
    }

    private fun showPreview(v: View, label: String) {
        if (!v.isAttachedToWindow || !Prefs.keyPopup(this)) return
        val t = theme()
        previewText.text = label
        previewText.setTextColor(t.fg)
        previewText.background = round(pressedColor(t.key), 12)
        val drawnW = v.width - v.paddingLeft - v.paddingRight
        val drawnH = v.height - v.paddingTop - v.paddingBottom
        val w = drawnW + dp(10)
        val h = drawnH + dp(14)
        val loc = IntArray(2)
        v.getLocationInWindow(loc)
        val x = (loc[0] + v.paddingLeft - dp(5)).coerceIn(0, (resources.displayMetrics.widthPixels - w).coerceAtLeast(0))
        val y = loc[1] + v.paddingTop - h - dp(2)
        previewOwner = v
        if (previewPopup.isShowing) previewPopup.update(x, y, w, h)
        else {
            previewPopup.width = w
            previewPopup.height = h
            previewPopup.showAtLocation(v, Gravity.NO_GRAVITY, x, y)
        }
        // The bubble pops up from the key: grows from 70% and fades in.
        previewText.pivotX = w / 2f; previewText.pivotY = h.toFloat()
        previewText.scaleX = 0.7f; previewText.scaleY = 0.7f; previewText.alpha = 0.3f
        previewText.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(90)
            .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
    }

    /** Typing feel: a key sinks a little under your finger and springs back when you let go. */
    /**
     * The key press you can feel: the key sinks (shrinks and drops 2 dp) the moment you touch it, then springs back
     * past its size and settles when you let go.
     */
    private fun pressAnim(v: View, down: Boolean, scale: Float = 0.86f) {
        v.animate().cancel()
        if (down) v.animate().scaleX(scale).scaleY(scale).translationY(dp(2).toFloat()).setDuration(40)
            .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        else v.animate().scaleX(1f).scaleY(1f).translationY(0f).setDuration(260)
            .setInterpolator(android.view.animation.OvershootInterpolator(4.5f)).start()
    }

    /** Running glow fades, one per key, so a key pressed again mid-fade starts cleanly. */
    private val glowFades = HashMap<GradientDrawable, android.animation.ValueAnimator>()

    /** A pressed key lights up, tinted with the theme's accent (teal on AMOLED black). */
    private fun glowColor(fill: Int): Int {
        val t = theme()
        val lit = pressedColor(fill)
        fun mix(x: Int, y: Int, f: Float) = (x + (y - x) * f).toInt()
        return Color.rgb(mix(Color.red(lit), Color.red(t.accent), 0.35f), mix(Color.green(lit), Color.green(t.accent), 0.35f),
            mix(Color.blue(lit), Color.blue(t.accent), 0.35f))
    }

    private fun glowOn(bg: GradientDrawable, fill: Int) {
        glowFades.remove(bg)?.cancel()
        bg.setColor(glowColor(fill))
    }

    /** The glow fades out after you let go, instead of switching off. */
    private fun glowOff(bg: GradientDrawable, fill: Int) {
        glowFades.remove(bg)?.cancel()
        val anim = android.animation.ValueAnimator.ofArgb(glowColor(fill), fill).apply {
            duration = 220
            addUpdateListener { bg.setColor(it.animatedValue as Int) }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) { if (glowFades[bg] === a) glowFades.remove(bg) }
            })
        }
        glowFades[bg] = anim
        anim.start()
    }

    /** With fast two-thumb typing, only the key that last opened the bubble may close it. */
    private fun hidePreview(v: View?) {
        if (v != null && v !== previewOwner) return
        previewOwner = null
        if (previewPopup.isShowing) previewPopup.dismiss()
    }

    // ---- hold a key for more characters (accents, the digit, punctuation) ----
    private var altPopup: PopupWindow? = null
    private var altCells: List<TextView> = emptyList()
    private var altOptions: List<String> = emptyList()
    private var altIndex = 0
    private var altLeft = 0
    private var altCellW = 1

    private fun showAlts(v: View, options: List<String>) {
        if (!v.isAttachedToWindow) return
        closeAlts(false)
        val t = theme()
        val drawnW = v.width - v.paddingLeft - v.paddingRight
        val drawnH = v.height - v.paddingTop - v.paddingBottom
        altCellW = drawnW
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = round(pressedColor(t.key), 12)
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        altCells = options.map { o ->
            TextView(this).apply {
                text = o; textSize = 24f; gravity = Gravity.CENTER; typeface = keyFont; setTextColor(t.fg)
                layoutParams = LinearLayout.LayoutParams(drawnW, drawnH)
            }.also { row.addView(it) }
        }
        altOptions = options
        val w = drawnW * options.size + dp(8)
        val h = drawnH + dp(8)
        val loc = IntArray(2)
        v.getLocationInWindow(loc)
        val screenW = resources.displayMetrics.widthPixels
        // The first option sits right above the key; the row grows to the right, or left near the edge.
        altLeft = (loc[0] + v.paddingLeft - dp(4)).coerceIn(0, (screenW - w).coerceAtLeast(0))
        val y = loc[1] + v.paddingTop - h - dp(4)
        val keyLoc = IntArray(2); v.getLocationOnScreen(keyLoc)
        altScreenOffset = keyLoc[0] - loc[0]
        altPopup = PopupWindow(row, w, h).apply { isClippingEnabled = false; isTouchable = false; animationStyle = 0
            showAtLocation(v, Gravity.NO_GRAVITY, altLeft, y) }
        // Start on the option above the finger.
        selectAlt(((keyLoc[0] + v.width / 2 - altScreenOffset - altLeft - dp(4)) / altCellW).coerceIn(0, options.lastIndex))
    }

    private var altScreenOffset = 0

    private fun selectAlt(i: Int) {
        val t = theme()
        altIndex = i
        altCells.forEachIndexed { k, c ->
            c.background = if (k == i) round(t.accent, 8) else null
            c.setTextColor(if (k == i) t.onAccent else t.fg)
        }
    }

    private fun moveAlts(rawX: Float) {
        if (altPopup == null || altCells.isEmpty()) return
        val i = ((rawX - altScreenOffset - altLeft - dp(4)) / altCellW).toInt().coerceIn(0, altCells.lastIndex)
        if (i != altIndex) selectAlt(i)
    }

    /** Closes the popup; [commit] types the chosen character. */
    private fun closeAlts(commit: Boolean) {
        val p = altPopup ?: return
        altPopup = null
        p.dismiss()
        if (commit) altOptions.getOrNull(altIndex)?.let { o ->
            typeChar(o)
            if (shift && !caps && o.length == 1 && o[0].isLetter()) { shift = false; refreshCase() }
        }
    }

    /** Extra characters for a held letter: its digit first (as before), then accented forms. */
    private val accents = mapOf(
        'a' to "àáâäæãåā", 'c' to "çćč", 'e' to "èéêëēėę", 'i' to "îïíīįì", 'n' to "ñń", 'o' to "ôöòóœøōõ",
        's' to "ßśš", 'u' to "ûüùúū", 'y' to "ÿý", 'z' to "žźż", 'l' to "ł", 'g' to "ğ", 'd' to "ď", 'r' to "ř", 't' to "ť")

    private fun altsFor(c: Char, digit: String?): List<String> {
        val up = (shift || caps) && !symbols
        val list = ArrayList<String>()
        if (digit != null) list.add(digit)
        accents[c]?.forEach { a -> list.add(if (up) a.uppercase() else a.toString()) }
        return list
    }

    /**
     * The same keyboard haptic Gboard uses. Android plays it as keyboard feedback, so it follows the
     * phone's own "keyboard vibration" setting. Measured on this phone it gives the identical click
     * (keyboard usage, click at 0.62 strength) for every key, including held Delete repeats.
     */
    private fun buzz(v: View) = Haptics.keyTap(this, v)

    private fun rowOf(padded: Boolean = true) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
        if (padded) setPadding(dpf(12.8f), 0, dpf(12.8f), 0)
    }

    private fun render() {
        hidePreview(null)
        body.removeAllViews()
        charLabels.clear()
        shiftIcon = null
        topBars.visibility = if (mode == Mode.PANEL || mode == Mode.MORE || mode == Mode.EMOJI || mode == Mode.EMOJI_SEARCH || mode == Mode.CLIP) View.GONE else View.VISIBLE
        when (mode) {
            Mode.KEYS -> renderKeys()
            Mode.EMOJI -> renderEmoji()
            Mode.EMOJI_SEARCH -> renderEmojiSearch()
            Mode.CLIP -> renderClips()
            Mode.EDIT -> renderEdit()
            Mode.PANEL -> renderPanel()
            Mode.MORE -> renderMore()
        }
        refreshState()
    }

    private fun renderKeys() {
        val t = theme()
        val r1: String; val r2: String; val r3: String
        when {
            !symbols -> { r1 = "qwertyuiop"; r2 = "asdfghjkl"; r3 = "zxcvbnm" }
            symPage == 0 -> { r1 = "1234567890"; r2 = "@#\$%&-+()/"; r3 = "*\"':;!?" }
            else -> { r1 = "~`|^_=<>{}"; r2 = "[]\\€£¥°•√π"; r3 = "×÷©®™¶∆" }
        }
        // Optional number row, as in Gboard's settings; the corner digits then go away.
        val numbers = numberRowOn() && !symbols
        if (numbers) body.addView(rowOf(false).apply {
            "1234567890".forEachIndexed { i, d ->
                addView(key(d.toString(), 1f, t.key, size = 21f, preview = { d.toString() }, h = rowH() * 0.8f,
                    edgeL = if (i == 0) EDGE else 0f, edgeR = if (i == 9) EDGE else 0f) { typeChar(d.toString()) })
            }
        })
        if (wijeOn() && !symbols) renderWijesekara() else renderLetterRows(r1, r2, r3)
        body.addView(rowOf(false).apply {
            addView(key(if (symbols) "ABC" else "?123", 1.5f, t.mod, t.onMod, size = 18f, radius = 24, edgeL = EDGE) { finishSinhala(); symbols = !symbols; symPage = 0; render() })
            val slot = commaSlot()
            addView(key(slot, 1f, t.fn, size = 20f, preview = { slot }) { typeChar(slot) })
            // With Sinhala on, this is the language key (hold for emoji); otherwise the emoji key.
            if (Prefs.sinhala(this@NovaService) != 0) addView(languageKey())
            else addView(key(w = 1f, fill = t.key, icon = R.drawable.ic_smile, iconSize = 20.7f) { mode = Mode.EMOJI; render() })
            addView(spaceKey(4f))
            addView(key(".", 1f, t.fn, size = 20f, preview = { "." },
                alts = { listOf("?", "!", ",", "'", "\"", ":", ";", "-", "@", "#") }) { typeChar(".") })
            addView(key(w = 1.5f, fill = t.accent, fg = t.onAccent, radius = 24, icon = enterIcon(), edgeR = EDGE) { enter() })
        })
    }

    private fun renderLetterRows(r1: String, r2: String, r3: String) {
        val t = theme()
        // Keys on the ends also own the empty margin beside them, so nothing near the edge is missed.
        body.addView(rowOf(false).apply {
            r1.forEachIndexed { i, ch ->
                addView(ch(ch, null,
                    if (i == 0) EDGE else 0f, if (i == r1.lastIndex) EDGE else 0f, digit = if (!symbols) ((i + 1) % 10).toString() else null))
            }
        })
        val r2Edge = if (symbols) EDGE else EDGE + 0.5f
        body.addView(rowOf(false).apply {
            r2.forEachIndexed { i, ch -> addView(ch(ch, null, if (i == 0) r2Edge else 0f, if (i == r2.lastIndex) r2Edge else 0f)) }
        })
        body.addView(rowOf(false).apply {
            if (symbols) addView(key(if (symPage == 0) "=\\<" else "?123", 1.5f, t.fn, size = 18f, edgeL = EDGE) { symPage = 1 - symPage; render() })
            else {
                val k = key(w = 1.5f, fill = t.fn, icon = R.drawable.ic_shift, iconSize = 21.7f, edgeL = EDGE) {
                    if (caps) { caps = false; shift = false } else if (shift) caps = true else shift = true
                    refreshCase()
                }
                shiftIcon = k.getChildAt(0) as ImageView
                addView(k)
            }
            r3.forEach { addView(ch(it, null)) }
            addView(delKey(EDGE))
        })
    }

    /** Where the finger last landed on a key, in screen pixels. */
    private var lastDownRaw: android.graphics.PointF? = null

    /**
     * Key correction, as Gboard does: a tap near the edge of a key, where no word starts with what you have typed
     * plus that letter, but one does with the neighbouring letter the finger was also touching, types the neighbour.
     * Taps near the middle of a key, and anything that could still be a word (or one of your words), are kept.
     */
    private fun correctTap(c: Char): Char {
        val p = lastDownRaw ?: return c
        if (mode != Mode.KEYS || symbols || sinhalaOn() || isPassword() || noSuggestions()) return c
        val prefix = currentPrefix().lowercase()
        if (prefix.isEmpty() || prefix.any { it !in 'a'..'z' }) return c
        fun possible(start: String): Boolean = Words.startsWord(start) != false ||
            UserWords.count(start) > 0 || UserWords.completions(start, 1).isNotEmpty() || learned().any { it.lowercase().startsWith(start) }
        if (possible(prefix + c)) return c
        val (centres, keyW) = letterCentres()
        val own = centres[c] ?: return c
        val rowPx = (centres['a']?.y ?: return c) - (centres['q']?.y ?: return c)
        if (rowPx <= 0f) return c
        val bodyLoc = IntArray(2); body.getLocationOnScreen(bodyLoc)
        val x = p.x - bodyLoc[0]; val y = p.y - bodyLoc[1]
        fun dist(k: android.graphics.PointF) = kotlin.math.hypot((x - k.x) / keyW, (y - k.y) / rowPx)
        val dOwn = dist(own)
        if (dOwn < 0.3f) return c   // squarely on the key: you meant it
        return centres.entries.filter { (k, pt) -> k != c && dist(pt) < 0.85f && possible(prefix + k) }
            .minByOrNull { dist(it.value) }?.key ?: c
    }

    private fun currentLabel(c: Char) = if ((shift || caps) && !symbols) c.uppercaseChar().toString() else c.toString()

    private fun ch(c: Char, hint: String?, edgeL: Float = 0f, edgeR: Float = 0f, digit: String? = hint): FrameLayout {
        val hasAlts = digit != null || (!symbols && c in accents)
        val k = key(c.toString(), hint = hint, preview = { currentLabel(c) }, edgeL = edgeL, edgeR = edgeR,
            alts = if (hasAlts) ({ altsFor(c, digit) }) else null) {
            typeChar(currentLabel(correctTap(c)))
            if (shift && !caps) { shift = false; refreshCase() }
        }
        charLabels.add((k.getChildAt(0) as TextView) to c)
        return k
    }

    private fun delKey(edgeR: Float = 0f): FrameLayout {
        val fill = theme().fn
        val k = key(w = 1.5f, fill = fill, icon = R.drawable.ic_backspace, iconSize = 21.3f, edgeR = edgeR) {}
        val bg = (k.background as InsetDrawable).drawable as GradientDrawable
        // Hold Delete: letters first, then (after about a second and a half) whole words, like Gboard.
        var reps = 0
        val rep = object : Runnable { override fun run() {
            buzz(k); reps++
            if (reps > 20 && !sinhalaOn() && mode == Mode.KEYS) deleteWordBack() else backspace()
            ui.postDelayed(this, if (reps > 20) 150 else 60)
        } }
        // Slide left from Delete to select whole words (one more per step), then let go to erase them.
        var startX = 0f
        var swiping = false
        var words = 0
        var cursor = -1
        var snapshot = ""
        k.setOnClickListener(null)
        k.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = e.x; swiping = false; words = 0
                    reps = 0
                    glowOn(bg, fill); pressAnim(v, true); buzz(v); backspace(); ui.postDelayed(rep, 400)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = startX - e.x
                    if (!swiping && dx > dp(24)) {
                        swiping = true; ui.removeCallbacks(rep); cursor = cursorPos()
                        snapshot = currentInputConnection?.getTextBeforeCursor(1000, 0)?.toString().orEmpty()
                    }
                    if (swiping && cursor >= 0) {
                        val n = ((dx - dp(24)) / dp(28)).toInt().coerceAtLeast(0) + if (dx > dp(24)) 1 else 0
                        if (n != words) {
                            words = n
                            val start = cursor - charsForWords(snapshot, n)
                            currentInputConnection?.setSelection(start, cursor)
                            buzz(v)
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    glowOff(bg, fill); pressAnim(v, false); ui.removeCallbacks(rep)
                    // Letting go after holding Delete gets Gboard's release tick.
                    if (!swiping && e.actionMasked == MotionEvent.ACTION_UP && e.eventTime - e.downTime > 400) Haptics.keyRelease(this, v)
                    if (swiping && cursor >= 0) {
                        val ic = currentInputConnection
                        if (words > 0 && e.actionMasked == MotionEvent.ACTION_UP) {
                            val gone = ic?.getSelectedText(0)?.toString().orEmpty()
                            ic?.commitText("", 1)
                            if (gone.isNotEmpty()) offerUndo { currentInputConnection?.commitText(gone, 1) }
                        }
                        else ic?.setSelection(cursor, cursor)
                    }
                    swiping = false
                }
            }
            true
        }
        return k
    }

    /** Where the cursor is in the whole text, or -1 if the app does not say. */
    private fun cursorPos(): Int {
        val et = currentInputConnection?.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0) ?: return -1
        return if (et.selectionStart < 0) -1 else et.startOffset + et.selectionStart
    }

    /** Characters covered by the last [n] words before the cursor, with the spaces after each word. */
    private fun charsForWords(before: String, n: Int): Int {
        if (n <= 0) return 0
        var i = before.length
        repeat(n) {
            while (i > 0 && before[i - 1].isWhitespace()) i--
            while (i > 0 && !before[i - 1].isWhitespace()) i--
        }
        return before.length - i
    }

    // ---- emoji panel, laid out like Gboard's (measured on the user's phone) ----
    /** 0 = emoji, 1 = text faces (:-) tab). */
    private var emojiPage = 0
    private var emojiQuery = ""
    private var searchBox: TextView? = null
    private var searchResults: LinearLayout? = null

    private fun mixC(a: Int, b: Int, f: Float): Int {
        fun m(x: Int, y: Int) = (x + (y - x) * f).toInt()
        return Color.rgb(m(Color.red(a), Color.red(b)), m(Color.green(a), Color.green(b)), m(Color.blue(a), Color.blue(b)))
    }

    /** Emoji cell: 9 per row with 6 dp at each side, 46.9 dp tall; the emoji itself about 34 dp. */
    private fun emojiCell(e: String, w: Int): TextView = TextView(this).apply {
        text = e; gravity = Gravity.CENTER
        setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 29.5f)
        layoutParams = GridLayout.LayoutParams().apply { width = w; height = dpf(46.9f) }
        setOnClickListener { buzz(this); type(e); Prefs.useEmoji(this@NovaService, e) }
    }

    private fun roundIcon(icon: Int, fill: Int, tint: Int, size: Int, click: () -> Unit) = ImageView(this).apply {
        setImageResource(icon); setColorFilter(tint)
        val pad = (size - dp(22)) / 2
        setPadding(pad, pad, pad, pad)
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(fill) }
        layoutParams = LinearLayout.LayoutParams(size, size)
        setOnClickListener { buzz(this); click() }
    }

    /** Delete for the emoji screens: tap to delete, hold to keep deleting. */
    private fun plainDelete(tint: Int): FrameLayout = FrameLayout(this).apply {
        layoutParams = LinearLayout.LayoutParams(dp(56), -1)
        addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_backspace); setColorFilter(tint)
            layoutParams = FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER)
        })
        val rep = object : Runnable { override fun run() { buzz(this@apply); backspace(); ui.postDelayed(this, 60) } }
        setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { buzz(v); backspace(); ui.postDelayed(rep, 400) }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> ui.removeCallbacks(rep)
            }
            true
        }
    }

    private fun renderEmoji() {
        val t = theme()
        // AMOLED black: the emoji panel is pure black like the keys, with dark grey pills.
        val amoled = Prefs.theme(this) == 3
        val panel = if (amoled) t.bg else mixC(t.key, t.fg, 0.04f)
        val chip = if (amoled) mixC(t.bg, t.key, 0.7f) else t.key
        val cellW = (resources.displayMetrics.widthPixels - dp(12)) / 9
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(panel) }

        // Top row: back, Search, category icons (current one in a grey circle).
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(-1, dp(44))
        }
        top.addView(roundIcon(R.drawable.ic_back, chip, t.fg, dp(34)) { mode = Mode.KEYS; render() })
        top.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = round(chip, 17); setPadding(dp(10), 0, dp(12), 0)
            layoutParams = LinearLayout.LayoutParams(dp(109), dp(34)).apply { setMargins(dp(8), 0, dp(4), 0) }
            addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_search); setColorFilter(mixC(t.key, t.fg, 0.7f))
                layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
            })
            addView(TextView(context).apply {
                text = "Search"; textSize = 15f; typeface = keyFont; setTextColor(mixC(t.key, t.fg, 0.7f)); setPadding(dp(6), 0, 0, 0)
            })
            setOnClickListener { buzz(this); emojiQuery = ""; mode = Mode.EMOJI_SEARCH; render() }
        })
        val catRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
            addView(catRow)
        })
        wrap.addView(top)

        val sv = ScrollView(this).apply { layoutParams = LinearLayout.LayoutParams(-1, dpf(325f)); isVerticalScrollBarEnabled = false }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(6), 0, dp(6), dp(8)) }
        sv.addView(col)
        val headerColor = mixC(panel, t.fg, 0.6f)
        val catIcons = ArrayList<ImageView>()
        val headers = ArrayList<View>()
        val catIconRes = listOf(R.drawable.ic_smile, R.drawable.ic_cat_person, R.drawable.ic_cat_heart, R.drawable.ic_cat_paw,
            R.drawable.ic_cat_food, R.drawable.ic_cat_activity, R.drawable.ic_cat_objects, R.drawable.ic_cat_symbols)
        val selFill = mixC(t.key, t.fg, 0.27f)
        fun select(i: Int) = catIcons.forEachIndexed { k, v ->
            (v.background as GradientDrawable).setColor(if (k == i) selFill else Color.TRANSPARENT)
            v.setColorFilter(if (k == i) t.fg else mixC(panel, t.fg, 0.65f))
        }

        if (emojiPage == 0) {
            val sections = ArrayList<Triple<Int, String, List<String>>>()
            val recent = Prefs.recentEmoji(this)
            if (recent.isNotEmpty()) sections.add(Triple(R.drawable.ic_recent, "Recent Emoji", recent))
            Emoji.categories.forEachIndexed { i, c -> sections.add(Triple(catIconRes[i], c.name, c.items)) }
            sections.forEachIndexed { si, (icon, title, items) ->
                val header = TextView(this).apply {
                    text = title; textSize = 13f; typeface = keyFont; setTextColor(headerColor)
                    setPadding(dp(6), dp(8), 0, dp(4))
                }
                headers.add(header); col.addView(header)
                col.addView(GridLayout(this).apply { columnCount = 9; items.forEach { addView(emojiCell(it, cellW)) } })
                catRow.addView(roundIcon(icon, Color.TRANSPARENT, t.fg, dp(34)) {
                    sv.smoothScrollTo(0, headers[si].top); select(si)
                }.apply { (layoutParams as LinearLayout.LayoutParams).setMargins(dp(4), 0, dp(5), 0) }.also { catIcons.add(it) })
            }
            select(0)
            // The circle follows the section you scroll to.
            sv.setOnScrollChangeListener { _, _, y, _, _ ->
                val i = headers.indexOfLast { it.top <= y + dp(8) }.coerceAtLeast(0)
                select(i)
            }
        } else {
            val faces = GridLayout(this).apply { columnCount = 3 }
            val faceW = (resources.displayMetrics.widthPixels - dp(12)) / 3
            for (f in Emoji.emoticons) faces.addView(TextView(this).apply {
                text = f; textSize = 16f; gravity = Gravity.CENTER; setTextColor(t.fg); maxLines = 1
                layoutParams = GridLayout.LayoutParams().apply { width = faceW; height = dp(52) }
                setOnClickListener { buzz(this); type(f) }
            })
            col.addView(faces)
        }
        wrap.addView(sv)
        body.addView(wrap)

        // Bottom row: ABC, the emoji and :-) tabs as pills, Delete.
        val labelColor = mixC(t.bg, t.fg, 0.7f)
        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(t.bg)
            layoutParams = LinearLayout.LayoutParams(-1, dp(46))
            addView(TextView(context).apply {
                text = "ABC"; textSize = 19f; typeface = keyFont; setTextColor(labelColor); gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(dp(64), -1)
                setOnClickListener { buzz(this); mode = Mode.KEYS; render() }
            })
            fun pill(page: Int, icon: Int?, label: String?) = FrameLayout(context).apply {
                val on = emojiPage == page
                background = round(if (on) mixC(t.key, t.fg, 0.11f) else mixC(t.bg, t.fg, 0.1f), 19)
                layoutParams = LinearLayout.LayoutParams(dp(80), dp(38)).apply { setMargins(dp(3), 0, dp(3), 0) }
                val tint = if (on) t.fg else mixC(t.bg, t.fg, 0.45f)
                if (icon != null) addView(ImageView(context).apply {
                    setImageResource(icon); setColorFilter(tint)
                    layoutParams = FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER)
                }) else addView(TextView(context).apply {
                    text = label; textSize = 15f; setTextColor(tint); gravity = Gravity.CENTER
                    layoutParams = FrameLayout.LayoutParams(-1, -1)
                })
                setOnClickListener { buzz(this); emojiPage = page; render() }
            }
            addView(pill(0, R.drawable.ic_smile, null))
            addView(pill(1, null, ":-)"))
            addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
            addView(plainDelete(labelColor))
        })
    }

    /** Emoji search, AMOLED black: a search pill on the keyboard's own background; results (or ideas) above the keys. */
    private fun renderEmojiSearch() {
        val t = theme()
        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(t.bg); setPadding(dp(8), dp(6), dp(10), dp(2))
            layoutParams = LinearLayout.LayoutParams(-1, dp(52))
            addView(roundIcon(R.drawable.ic_back, t.bg, t.fg, dp(38)) { mode = Mode.EMOJI; render() })
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), 0, dp(4), 0)
                layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f).apply { setMargins(dp(6), 0, 0, 0) }
                addView(ImageView(context).apply {
                    setImageResource(R.drawable.ic_search); setColorFilter(t.dim)
                    layoutParams = LinearLayout.LayoutParams(dp(20), dp(20))
                })
                addView(TextView(context).apply {
                    textSize = 16f; typeface = keyFont; gravity = Gravity.CENTER_VERTICAL; isSingleLine = true
                    setPadding(dp(10), 0, 0, 0); layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
                }.also { searchBox = it })
                addView(TextView(context).apply {
                    text = "✕"; textSize = 15f; setTextColor(t.dim); gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
                    setOnClickListener { buzz(this); emojiQuery = ""; updateEmojiSearch() }
                }.also { searchClear = it })
            }.also { searchPill = it })
        })
        body.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false; setBackgroundColor(t.bg)
            layoutParams = LinearLayout.LayoutParams(-1, dpf(54f))
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(6), 0, dp(6), 0)
            }.also { searchResults = it })
        })
        renderKeys()
        updateEmojiSearch()
    }

    private var searchPill: LinearLayout? = null
    private var searchClear: View? = null

    private fun updateEmojiSearch() {
        val t = theme()
        val typing = emojiQuery.isNotEmpty()
        val pill = mixC(t.bg, t.key, 0.7f)
        searchPill?.background = GradientDrawable().apply {
            cornerRadius = dp(20).toFloat(); setColor(pill)
            if (typing) setStroke(dp(1), t.accent)
        }
        searchBox?.apply {
            text = if (typing) "$emojiQuery|" else "Search emoji"
            setTextColor(if (typing) t.fg else t.dim)
        }
        searchClear?.visibility = if (typing) View.VISIBLE else View.GONE
        val row = searchResults ?: return
        row.removeAllViews()
        (row.parent as? HorizontalScrollView)?.scrollTo(0, 0)
        val cellW = (resources.displayMetrics.widthPixels - dp(12)) / 9
        fun cell(e: String) = row.addView(emojiCell(e, cellW).apply { layoutParams = LinearLayout.LayoutParams(cellW, -1) })
        if (!typing) {
            // Before you type: your recent emoji, then searches to try.
            Prefs.recentEmoji(this).take(8).forEach { cell(it) }
            for (idea in Emoji.ideas) row.addView(TextView(this).apply {
                text = idea; textSize = 14f; setTextColor(t.fg); gravity = Gravity.CENTER; typeface = keyFont
                background = round(pill, 16); setPadding(dp(14), 0, dp(14), 0)
                layoutParams = LinearLayout.LayoutParams(-2, dp(32)).apply { setMargins(dp(4), 0, dp(4), 0) }
                setOnClickListener { buzz(this); emojiQuery = idea; updateEmojiSearch() }
            })
            return
        }
        val found = Emoji.search(emojiQuery, Prefs.recentEmoji(this))
        if (found.isEmpty()) row.addView(TextView(this).apply {
            text = "No emoji for \"$emojiQuery\""; textSize = 14f; setTextColor(t.dim); gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, 0, 0); layoutParams = LinearLayout.LayoutParams(-2, -1)
        })
        found.forEach { cell(it) }
    }

    // ---- Sinhala: Singlish (phonetic) and Wijesekara ----
    private fun sinhalaOn() = Prefs.lang(this) == 1 && !isPassword()
    private fun singlishOn() = sinhalaOn() && Prefs.sinhala(this) == 1
    private fun wijeOn() = sinhalaOn() && Prefs.sinhala(this) == 2
    /** The Singlish letters of the word being typed; shown in the app as Sinhala (underlined) until committed. */
    private var latinBuf = ""
    private var wijeShift = false
    /** Wijesekara: a kombuva (ෙ) typed before its consonant waits here for that consonant. */
    private var kombuPending: String? = null

    /** Singlish letters build the word; anything else first commits it. Returns true when the key was used. */
    private fun singlishType(s: String): Boolean {
        if (!singlishOn() || mode != Mode.KEYS || symbols) return false
        if (s.length == 1 && (s[0] in 'a'..'z' || s[0] in 'A'..'Z')) {
            latinBuf += s
            showComposing(Sinhala.fromSinglish(latinBuf))
            updateStrip()
            mixedLater()
            return true
        }
        commitSinglish()
        return false
    }

    /** What the app shows underlined for the word in progress. */
    private var composingShown = ""
    private fun showComposing(text: String) { composingShown = text; currentInputConnection?.setComposingText(text, 1) }

    /** English or Sinhala, and the choices for the row, for the word being typed (worked out in the background). */
    private var mixedFor: String? = null
    private var mixedResult: SinhalaWords.Mixed? = null

    /** The script of the word before this one: 0 none, 1 English, 2 Sinhala. It tips close calls. */
    private fun prevScript(): Int {
        val before = currentInputConnection?.getTextBeforeCursor(60, 0)?.toString().orEmpty()
        val ch = before.dropLast(composingShown.length).trimEnd().lastOrNull() ?: return 0
        return when { ch in '඀'..'෿' -> 2; ch.isLetter() -> 1; else -> 0 }
    }

    private fun mixedLater() {
        val buf = latinBuf
        val ps = prevScript()
        worker.execute {
            val r = SinhalaWords.mixed(buf, ps)
            ui.post {
                if (latinBuf != buf) return@post
                mixedFor = buf; mixedResult = r
                // Show the word as it will go in: Sinhala, or the English word as you typed it.
                if (composingShown != r.default) showComposing(r.default)
                updateStrip()
            }
        }
    }

    /** Puts the word in: [text] if given, else the best choice (Sinhala or English), and learns it. */
    private fun commitSinglish(text: String? = null) {
        if (latinBuf.isEmpty()) return
        val ic = currentInputConnection
        val out = text ?: (if (mixedFor == latinBuf) mixedResult?.default else null)
            ?: SinhalaWords.mixed(latinBuf, prevScript()).default
        ic?.setComposingText(out, 1)
        ic?.finishComposingText()
        if (learningAllowed()) UserWords.note(this, null, out)
        latinBuf = ""; composingShown = ""; mixedFor = null; mixedResult = null
    }

    private fun singlishBackspace(): Boolean {
        if (latinBuf.isEmpty()) return false
        latinBuf = latinBuf.dropLast(1)
        val ic = currentInputConnection
        if (latinBuf.isEmpty()) { ic?.setComposingText("", 1); ic?.finishComposingText(); composingShown = "" }
        else { showComposing(Sinhala.fromSinglish(latinBuf)); mixedLater() }
        updateStrip()
        return true
    }

    /** One Wijesekara key: handles the kombuva typed before its consonant, and ෙ+ා → ො, ෙ+් → ේ, ෙ+ෟ → ෞ. */
    private fun wijeType(s: String) {
        val ic = currentInputConnection ?: return
        if (s == "ෙ") {
            if (kombuPending == "ෙ") kombuPending = "ෛ"
            else { kombuPending?.let { ic.commitText(it, 1) }; kombuPending = "ෙ" }
            return
        }
        val k = kombuPending
        if (k != null) {
            kombuPending = null
            if (Sinhala.isConsonant(s)) { ic.commitText(s + k, 1); afterWije(); return }
            ic.commitText(k, 1)
        }
        val join = Sinhala.kombuJoins[s]
        if (join != null && ic.getTextBeforeCursor(1, 0)?.toString() == "ෙ") {
            ic.beginBatchEdit(); ic.deleteSurroundingText(1, 0); ic.commitText(join, 1); ic.endBatchEdit()
        } else ic.commitText(s, 1)
        afterWije()
    }

    private fun afterWije() { if (wijeShift) { wijeShift = false; render() } }

    /** Sinhala letters just before the cursor (the Wijesekara word being typed). */
    private fun sinhalaPrefix(): String = textBefore(30).takeLastWhile { it in '඀'..'෿' || it == '‍' }

    private fun wijeStrip(t: Theme) {
        val prefix = sinhalaPrefix()
        val words = SinhalaWords.complete(prefix)
        for (i in 0 until 3) {
            if (i > 0) strip.addView(View(this).apply {
                setBackgroundColor(t.divider); layoutParams = LinearLayout.LayoutParams(dp(1), dp(24))
            })
            val w = words.getOrNull(i)
            strip.addView(TextView(this).apply {
                text = w.orEmpty(); textSize = 18.5f; setTextColor(t.fg); gravity = Gravity.CENTER; maxLines = 1; typeface = keyFont
                layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
                if (w != null) setOnClickListener {
                    buzz(this)
                    val ic = currentInputConnection
                    ic?.beginBatchEdit(); ic?.deleteSurroundingText(sinhalaPrefix().length, 0); ic?.commitText("$w ", 1); ic?.endBatchEdit()
                    if (learningAllowed()) UserWords.note(this@NovaService, null, w)
                    suggestionSpace = true
                }
            })
        }
    }

    /**
     * The row while typing in සිං: what space will put in (bold, Sinhala or English), then the other language, then
     * more Sinhala words. In Wijesekara: Sinhala words that start with what you typed.
     */
    private fun sinhalaStrip() {
        strip.removeAllViews()
        val t = theme()
        if (wijeOn()) { wijeStrip(t); return }
        if (latinBuf.isEmpty()) return
        val choices = if (mixedFor == latinBuf && mixedResult != null) mixedResult!!.choices
            else listOf(Sinhala.fromSinglish(latinBuf), latinBuf)
        for (i in 0 until 3) {
            if (i > 0) strip.addView(View(this).apply {
                setBackgroundColor(t.divider); layoutParams = LinearLayout.LayoutParams(dp(1), dp(24))
            })
            val w = choices.getOrNull(i)
            strip.addView(TextView(this).apply {
                text = w.orEmpty(); textSize = 18.5f; setTextColor(t.fg); gravity = Gravity.CENTER; maxLines = 1
                typeface = if (i == 0) Typeface.create(keyFont, Typeface.BOLD) else keyFont
                layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
                if (w != null) setOnClickListener {
                    buzz(this); commitSinglish(w); currentInputConnection?.commitText(" ", 1); suggestionSpace = true
                }
            })
        }
    }

    /** Ends any Sinhala word in progress, e.g. before switching language or leaving the box. */
    private fun finishSinhala() {
        commitSinglish()
        kombuPending?.let { currentInputConnection?.commitText(it, 1) }
        kombuPending = null
    }

    private fun switchLanguage() {
        finishSinhala()
        Prefs.setLang(this, 1 - Prefs.lang(this))
        wijeShift = false; shift = false; caps = false
        render()
    }

    /** The key between comma and space: EN / සිං, hold for emoji. Only when Sinhala is turned on. */
    private fun languageKey(): FrameLayout {
        val t = theme()
        return key(if (Prefs.lang(this) == 1) "සිං" else "EN", 1f, t.key, size = 16f,
            hold = { finishSinhala(); mode = Mode.EMOJI; render() }) { switchLanguage() }
    }

    /** Wijesekara letter rows; vowel signs show on a dotted circle so they can be read on the key. */
    private fun renderWijesekara() {
        val t = theme()
        val rows = if (wijeShift) Sinhala.wijeShiftRows else Sinhala.wijeRows
        fun wk(s: String, edgeL: Float = 0f, edgeR: Float = 0f, w: Float = 1f) =
            key(if (Sinhala.isSign(s)) "◌$s" else s, w, t.key, size = 22f, preview = { s }, edgeL = edgeL, edgeR = edgeR) { wijeType(s) }
        for (r in 0..1) body.addView(rowOf(false).apply {
            rows[r].forEachIndexed { i, s -> addView(wk(s, if (i == 0) EDGE else 0f, if (i == rows[r].lastIndex) EDGE else 0f)) }
        })
        body.addView(rowOf(false).apply {
            val sh = key(w = 1f, fill = if (wijeShift) t.accent else t.fn, fg = if (wijeShift) t.onAccent else t.fg,
                icon = R.drawable.ic_shift, iconSize = 21.7f, edgeL = EDGE) { wijeShift = !wijeShift; render() }
            addView(sh)
            rows[2].forEach { addView(wk(it)) }
            addView(delKey(EDGE).apply { (layoutParams as LinearLayout.LayoutParams).weight = 1f + EDGE })
        })
    }

    /** In emoji search, letters go into the search box instead of the app. */
    private fun searchInput(s: String?): Boolean {
        if (mode != Mode.EMOJI_SEARCH) return false
        emojiQuery = if (s == null) emojiQuery.dropLast(1) else (emojiQuery + s.lowercase()).take(30)
        updateEmojiSearch()
        return true
    }

    // ---- text editing panel, with Gboard's keys (from its own layout): arrows round Select, line start/end,
    // Select all, Cut, Copy, Paste and Delete ----
    /** Select is on: the arrows and line start/end stretch the selection instead of moving the cursor. */
    private var editSelect = false

    private fun openTextEditing() { mode = Mode.EDIT; editSelect = false; render() }

    /** Where the selection started and where its moving end is, while Select is on (text positions). */
    private var selAnchor = -1
    private var selFocus = -1

    private fun extracted() = currentInputConnection?.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)

    /** Select on: the selection starts at the cursor (or keeps the one you already have). */
    private fun toggleSelect() {
        editSelect = !editSelect
        if (editSelect) {
            val et = extracted()
            if (et != null) { selAnchor = et.startOffset + et.selectionStart; selFocus = et.startOffset + et.selectionEnd }
        }
        render()
    }

    /**
     * A cursor key. Without Select it is a plain key press (moves the cursor the way the app likes). With Select on,
     * the selection is set directly, one character (or to the line's start / end) at a time; many text boxes ignore
     * Shift + arrow keys sent from a keyboard app.
     */
    private fun editKey(code: Int) {
        val ic = currentInputConnection ?: return
        val now = android.os.SystemClock.uptimeMillis()
        fun press(meta: Int) {
            ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0, meta))
            ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0, meta))
        }
        if (!editSelect) { press(0); return }
        val et = extracted()
        if (et == null || code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) {
            press(KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON); return
        }
        val text = et.text?.toString().orEmpty()
        val off = et.startOffset
        var f = (selFocus - off).coerceIn(0, text.length)
        val bi = android.icu.text.BreakIterator.getCharacterInstance().apply { setText(text) }
        f = when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (f > 0) bi.preceding(f).coerceAtLeast(0) else 0
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (f < text.length) bi.following(f).let { if (it < 0) text.length else it } else text.length
            KeyEvent.KEYCODE_MOVE_HOME -> text.lastIndexOf('\n', f - 1) + 1
            KeyEvent.KEYCODE_MOVE_END -> text.indexOf('\n', f).let { if (it < 0) text.length else it }
            else -> f
        }
        selFocus = f + off
        ic.setSelection(selAnchor, selFocus)
    }

    private fun renderEdit() {
        val t = theme()
        val h = keysHeight()
        val unit = h / 4f
        // A key for the panel: the same look as the keyboard's keys, and it repeats while held when [repeat] is set.
        fun editBtn(icon: Int?, label: String?, fill: Int, w: Float, rows: Float, repeat: Boolean = false, tap: () -> Unit): FrameLayout {
            val k = key(label ?: "", w, fill, if (fill == t.accent) t.onAccent else t.fg, size = 15f, icon = icon, iconSize = 22f,
                h = unit * rows, radius = 10) {}
            val bg = (k.background as InsetDrawable).drawable as GradientDrawable
            val rep = object : Runnable { override fun run() { buzz(k); tap(); ui.postDelayed(this, 70) } }
            k.setOnTouchListener { v, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        buzz(v); glowOn(bg, fill); pressAnim(v, true, 0.94f); tap()
                        if (repeat) ui.postDelayed(rep, 400)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { ui.removeCallbacks(rep); glowOff(bg, fill); pressAnim(v, false) }
                }
                true
            }
            return k
        }
        val selFill = if (editSelect) t.accent else t.key
        val pad = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(0, dpf(h), 3f)
            // ← (three rows tall) | ↑ Select ↓ | → (three rows tall); then ⇤ ⇥ below.
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
                addView(rowOf(false).apply {
                    addView(editBtn(R.drawable.ic_arrow_left, null, t.key, 1f, 3f, repeat = true) { editKey(KeyEvent.KEYCODE_DPAD_LEFT) })
                    addView(LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                        addView(rowOf(false).apply { addView(editBtn(R.drawable.ic_arrow_up, null, t.key, 1f, 1f, repeat = true) { editKey(KeyEvent.KEYCODE_DPAD_UP) }) })
                        addView(rowOf(false).apply { addView(editBtn(null, "Select", selFill, 1f, 1f) { toggleSelect() }) })
                        addView(rowOf(false).apply { addView(editBtn(R.drawable.ic_arrow_down, null, t.key, 1f, 1f, repeat = true) { editKey(KeyEvent.KEYCODE_DPAD_DOWN) }) })
                    })
                    addView(editBtn(R.drawable.ic_arrow_right, null, t.key, 1f, 3f, repeat = true) { editKey(KeyEvent.KEYCODE_DPAD_RIGHT) })
                })
                addView(rowOf(false).apply {
                    addView(editBtn(null, "ABC", t.mod, 1f, 1f) { editSelect = false; mode = Mode.KEYS; render() })
                    addView(editBtn(R.drawable.ic_line_start, null, t.fn, 1f, 1f) { editKey(KeyEvent.KEYCODE_MOVE_HOME) })
                    addView(editBtn(R.drawable.ic_line_end, null, t.fn, 1f, 1f) { editKey(KeyEvent.KEYCODE_MOVE_END) })
                })
            })
        }
        fun action(id: Int) { currentInputConnection?.performContextMenuAction(id) }
        val side = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, dpf(h), 1.4f)
            addView(rowOf(false).apply { addView(editBtn(null, "Select all", t.fn, 1f, 0.8f) { action(android.R.id.selectAll); editSelect = false }) })
            addView(rowOf(false).apply { addView(editBtn(null, "Cut", t.fn, 1f, 0.8f) { action(android.R.id.cut); editSelect = false; render() }) })
            addView(rowOf(false).apply { addView(editBtn(null, "Copy", t.fn, 1f, 0.8f) { action(android.R.id.copy); editSelect = false; render() }) })
            addView(rowOf(false).apply { addView(editBtn(null, "Paste", t.fn, 1f, 0.8f) { action(android.R.id.paste) }) })
            addView(rowOf(false).apply { addView(editBtn(R.drawable.ic_backspace, null, t.fn, 1f, 0.8f, repeat = true) { backspace() }) })
        }
        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; setPadding(dpf(4f), 0, dpf(4f), 0)
            addView(pad); addView(side)
        })
    }

    // ---- clipboard panel, laid out like Gboard's (measured on the phone) ----
    private var clipEdit = false
    private val clipSelected = HashSet<ClipStore.Item>()
    private var panelShots: List<Pair<Recent.Shot, android.graphics.Bitmap?>> = emptyList()
    private var clipMenu: PopupWindow? = null

    private fun openClipboard() {
        mode = Mode.CLIP; clipEdit = false; clipSelected.clear()
        render()
        loadPanelShots()
    }

    /** Screenshots from the last hour, loaded in the background; the panel redraws when they are ready. */
    private fun loadPanelShots() {
        if (!Prefs.shots(this)) { panelShots = emptyList(); return }
        worker.execute {
            val list = Recent.recentShots(this, ClipStore.KEEP_MS).take(6).map { s ->
                s to (if (Build.VERSION.SDK_INT >= 29) runCatching { contentResolver.loadThumbnail(s.uri, android.util.Size(dp(220), dp(330)), null) }.getOrNull() else null)
            }
            ui.post { panelShots = list; if (mode == Mode.CLIP) render() }
        }
    }

    /**
     * Header: back, "Clipboard", the on/off switch and edit (34 dp circles, 17 dp from the edges). Then "Recent" and
     * "Pinned", each a two-column grid of rounded cards 8 dp apart: copied text, phone numbers / emails / links pulled
     * out of it, and screenshots. Tap a card to paste; hold it for Paste, Pin, Delete.
     */
    private fun renderClips() {
        val t = theme()
        val amoled = Prefs.theme(this) == 3
        val cardColor = if (amoled) c("#4C4C4C") else mixC(t.key, t.fg, 0.12f)
        val on = Prefs.clipHistory(this)
        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(t.bg); setPadding(dp(17), 0, dp(17), 0)
            layoutParams = LinearLayout.LayoutParams(-1, dp(46))
            addView(roundIcon(R.drawable.ic_back, t.key, t.fg, dp(34)) {
                if (clipEdit) { clipEdit = false; clipSelected.clear(); render() } else { mode = Mode.KEYS; render() }
            })
            addView(TextView(context).apply {
                text = if (clipEdit) "${clipSelected.size} selected" else "Clipboard"
                textSize = 20f; setTextColor(t.fg); typeface = keyFont; setPadding(dp(13), 0, 0, 0)
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            })
            fun button(icon: Int, click: () -> Unit) = roundIcon(icon, t.key, t.fg, dp(34), click).apply {
                (layoutParams as LinearLayout.LayoutParams).marginStart = dp(16)
            }
            if (clipEdit) {
                addView(button(R.drawable.ic_pin) {
                    val pin = clipSelected.any { !it.pinned }
                    clipSelected.forEach { ClipStore.setPinned(this@NovaService, it, pin) }
                    clipEdit = false; clipSelected.clear(); render()
                })
                addView(button(R.drawable.ic_delete) {
                    ClipStore.delete(this@NovaService, clipSelected); clipEdit = false; clipSelected.clear(); render()
                })
            } else {
                addView(button(if (on) R.drawable.ic_toggle_on else R.drawable.ic_toggle_off) {
                    Prefs.p(this@NovaService).edit().putBoolean("clipHistory", !on).apply(); render()
                })
                addView(button(R.drawable.ic_edit) { clipEdit = true; clipSelected.clear(); render() })
            }
        })

        val sv = ScrollView(this).apply {
            setBackgroundColor(t.bg); isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(-1, dpf(keysHeight()))
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(17), 0, dp(17), dp(12)) }
        sv.addView(col)
        body.addView(sv)
        fun note(s: String) = col.addView(TextView(this).apply {
            text = s; textSize = 14f; setTextColor(t.dim); gravity = Gravity.CENTER; setPadding(dp(12), dp(28), dp(12), 0)
        })
        if (!on) { note("Clipboard is off. Turn it on with the switch above to keep what you copy for an hour."); return }

        val colW = (resources.displayMetrics.widthPixels - dp(17) * 2 - dp(8)) / 2
        fun cardBg(selected: Boolean) = GradientDrawable().apply {
            cornerRadius = dp(8).toFloat(); setColor(cardColor); if (selected) setStroke(dp(2), t.accent)
        }
        /** A text card; [item] is set for real history entries (they can be selected, pinned and deleted). */
        fun textCard(text: String, icon: Int?, item: ClipStore.Item?): View = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(item != null && item in clipSelected)
            setPadding(dp(12), dp(11), dp(12), dp(11))
            if (icon != null) addView(ImageView(context).apply {
                setImageResource(icon); setColorFilter(t.fg)
                layoutParams = LinearLayout.LayoutParams(dp(18), dp(18)).apply { bottomMargin = dp(6) }
            })
            addView(TextView(context).apply {
                this.text = text.take(400); textSize = 15f; setTextColor(t.fg); typeface = keyFont; maxLines = 5
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            setOnClickListener {
                buzz(this)
                if (clipEdit && item != null) { if (!clipSelected.add(item)) clipSelected.remove(item); render() }
                else if (!clipEdit) type(text)
            }
            if (item != null) setOnLongClickListener { if (!clipEdit) { buzz(this); showClipMenu(this, item) }; true }
        }
        fun shotCard(shot: Recent.Shot, b: android.graphics.Bitmap?): View = ImageView(this).apply {
            if (b != null) setImageBitmap(b)
            adjustViewBounds = true; scaleType = ImageView.ScaleType.FIT_CENTER
            background = round(cardColor, 8); clipToOutline = true
            minimumHeight = dp(60)
            setOnClickListener { if (!clipEdit) { buzz(this); pasteShot(shot) } }
        }
        /** Two columns; each card goes to the shorter one. */
        fun grid(cards: List<Pair<View, Int>>) {
            val cols = List(2) { LinearLayout(this).apply { orientation = LinearLayout.VERTICAL } }
            val heights = IntArray(2)
            for ((v, h) in cards) {
                val k = if (heights[1] < heights[0]) 1 else 0
                cols[k].addView(v, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
                heights[k] += h + dp(8)
            }
            col.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(cols[0], LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) })
                addView(cols[1], LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4) })
            })
        }
        fun label(s: String) = col.addView(TextView(this).apply {
            text = s; textSize = 13f; setTextColor(t.dim); typeface = keyFont; setPadding(dp(4), dp(6), 0, dp(8))
        })
        fun textHeight(s: String, icon: Boolean) = dp(42) + dp(19) * ((s.length / 22).coerceAtMost(4)) + if (icon) dp(22) else 0

        // Recent: screenshots and copies together, newest first.
        class Entry(val time: Long, val cards: List<Pair<View, Int>>)
        val entries = ArrayList<Entry>()
        for ((shot, b) in panelShots) {
            val h = if (b != null) colW * b.height / b.width else dp(60)
            entries.add(Entry(shot.takenAt, listOf(shotCard(shot, b) to h)))
        }
        for (item in ClipStore.recent(this)) {
            val cards = ArrayList<Pair<View, Int>>()
            cards.add(textCard(item.text, null, item) to textHeight(item.text, false))
            Recent.pulledItem(item.text)?.let { cards.add(textCard(it, pulledIcon(it), null) to textHeight(it, true)) }
            entries.add(Entry(item.time, cards))
        }
        val pinned = ClipStore.pinned(this)
        if (entries.isEmpty() && pinned.isEmpty()) { note("Copy text or take a screenshot and it will show here for an hour. Hold a card to pin it."); return }
        if (entries.isNotEmpty()) { label("Recent"); grid(entries.sortedByDescending { it.time }.flatMap { it.cards }) }
        if (pinned.isNotEmpty()) { label("Pinned"); grid(pinned.map { textCard(it.text, null, it) to textHeight(it.text, false) }) }
    }

    /** Hold a card: Paste, Pin (or Unpin), Delete, as a small menu beside it. */
    private fun showClipMenu(anchor: View, item: ClipStore.Item) {
        clipMenu?.dismiss()
        val t = theme()
        val fill = if (Prefs.theme(this) == 3) c("#5A5A5A") else mixC(t.key, t.fg, 0.2f)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = round(fill, 8) }
        val popup = PopupWindow(list, dp(150), -2).apply { isOutsideTouchable = true; isTouchable = true; elevation = dp(6).toFloat() }
        fun row(icon: Int, label: String, last: Boolean = false, act: () -> Unit) {
            list.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(18), 0, dp(12), 0)
                layoutParams = LinearLayout.LayoutParams(-1, dp(50))
                addView(ImageView(context).apply { setImageResource(icon); setColorFilter(t.fg); layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)) })
                addView(TextView(context).apply { text = label; textSize = 16f; setTextColor(t.fg); typeface = keyFont; setPadding(dp(18), 0, 0, 0) })
                setOnClickListener { buzz(this); popup.dismiss(); act() }
            })
            if (!last) list.addView(View(this).apply { setBackgroundColor(t.bg); layoutParams = LinearLayout.LayoutParams(-1, dp(1)) })
        }
        row(R.drawable.ic_clipboard, "Paste") { type(item.text) }
        row(R.drawable.ic_pin, if (item.pinned) "Unpin" else "Pin") { ClipStore.setPinned(this, item, !item.pinned); render() }
        row(R.drawable.ic_delete, "Delete", last = true) { ClipStore.delete(this, listOf(item)); render() }
        val loc = IntArray(2); anchor.getLocationInWindow(loc)
        val x = (if (loc[0] > resources.displayMetrics.widthPixels / 2) loc[0] - dp(158) else loc[0] + anchor.width + dp(8))
            .coerceIn(dp(8), resources.displayMetrics.widthPixels - dp(158))
        runCatching { popup.showAtLocation(body, Gravity.NO_GRAVITY, x, loc[1]) }
        clipMenu = popup
    }

    // ---- AI panels ----
    private var panelIdx = 0
    private var tabIdx = 0
    private var requestId = 0L
    private var draft = ""
    private var theirs: String? = null
    private var copied: String? = null
    private var sourceUsesSelection = false
    private var clipboardApproved = false
    private var beforeLen = 0
    private var afterLen = 0
    private val results = HashMap<String, Result<String>>()
    private var undoOut: String? = null
    private var undoIn: String? = null

    private class Feeling(val label: String, val tone: String)

    private val feelings = listOf(
        Feeling("🥰 Sweet", "loving and affectionate, sweet but not cheesy"),
        Feeling("😊 Happy", "cheerful, happy and excited"),
        Feeling("😘 Flirty", "playful, teasing and flirty, but tasteful"),
        Feeling("😂 Funny", "light-hearted and funny, with gentle teasing"),
        Feeling("🥺 Miss you", "missing them, soft and longing"),
        Feeling("🤗 Comfort", "caring and comforting: acknowledge how they feel first, listen, with no lecturing or quick fixes"),
        Feeling("😔 Sorry", "sincerely apologetic: take responsibility, with no excuses and no blaming them"),
        Feeling("😢 Sad", "honest and gentle about feeling sad or hurt, without guilt-tripping"),
        Feeling("😡 Angry", "honestly upset and firm: say calmly what bothered me, with no insults, threats or name-calling")
    )
    private val languages = listOf("Auto", "中文", "EN")

    private fun feelingIdx() = Prefs.p(this).getInt("feeling", 0).coerceIn(0, feelings.lastIndex)
    private fun languageIdx() = Prefs.p(this).getInt("replyLang", 0).coerceIn(0, languages.lastIndex)

    private fun chip(label: String, on: Boolean, height: Int, click: () -> Unit): TextView {
        val t = theme()
        return TextView(this).apply {
            text = label; textSize = 14f; gravity = Gravity.CENTER; typeface = keyFont
            setTextColor(if (on) t.onAccent else t.fg)
            background = round(if (on) t.accent else t.key, 10)
            setPadding(dp(14), 0, dp(14), 0)
            layoutParams = LinearLayout.LayoutParams(-2, dp(height)).apply { rightMargin = dp(8) }
            setOnClickListener { buzz(this); click() }
        }
    }

    private fun chipRow(labels: List<String>, selected: Int, height: Int, pick: (Int) -> Unit): HorizontalScrollView {
        val scroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(2), 0, dp(6)) }
        labels.forEachIndexed { i, l -> row.addView(chip(l, i == selected, height) { pick(i) }) }
        scroll.addView(row)
        // Keep the selected chip in view; its position is only known after layout.
        if (selected > 2) scroll.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
            override fun onLayoutChange(v: View, l: Int, t: Int, r: Int, b: Int, ol: Int, ot: Int, or: Int, ob: Int) {
                v.removeOnLayoutChangeListener(this)
                v.post { scroll.scrollTo(row.getChildAt(selected).left - dp(8), 0) }
            }
        })
        return scroll
    }

    /** Text to send to the AI, and whether copied text is waiting for your OK first. */
    private class PanelInput(val text: String?, val needsApproval: Boolean = false, val shown: String? = null)

    private fun fromCopied(wrap: (String) -> String = { it }): PanelInput {
        val c = copied
        return when {
            c.isNullOrBlank() -> PanelInput(null)
            !clipboardApproved -> PanelInput(null, needsApproval = true)
            else -> PanelInput(wrap(c), shown = "Copied: $c")
        }
    }

    private fun replyText(message: String, notes: String) =
        "Their message:\n$message" + if (notes.isBlank()) "" else "\n\nWhat I want to say (rough notes):\n$notes"

    private fun panelInput(): PanelInput {
        val h = theirs
        if (panelIdx != REPLY_PANEL) return when {
            draft.isNotBlank() -> PanelInput(draft)
            h != null -> PanelInput(h, shown = "Them: $h")
            else -> fromCopied()
        }
        return when (tabIdx) {
            TAB_REPLY -> when {
                h != null -> PanelInput(replyText(h, draft), shown = "Them: $h")
                draft.isNotBlank() -> PanelInput(replyText(draft, ""), shown = "Replying to: $draft")
                else -> fromCopied { replyText(it, "") }
            }
            TAB_HUMANISE, TAB_ADD_MORE -> if (draft.isBlank()) PanelInput(null) else PanelInput(draft)
            TAB_MEANING -> when {
                h != null -> PanelInput(h, shown = "Them: $h")
                draft.isNotBlank() -> PanelInput(draft)
                else -> fromCopied()
            }
            else -> if (draft.isNotBlank()) PanelInput(draft) else fromCopied()
        }
    }

    private fun usesFeeling() = panelIdx == REPLY_PANEL && tabIdx <= TAB_ADD_MORE

    private fun instructionFor(): String {
        val base = panels[panelIdx].tabs[tabIdx].instruction
        if (!usesFeeling()) return base
        val language = when (languageIdx()) {
            1 -> "$CN_STYLE$CHECK"
            2 -> "Write natural, everyday English, the way people really text. Output only the message."
            else -> {
                // Decided here rather than by the AI, which sometimes answered English text in Chinese.
                val basis = if (tabIdx == TAB_REPLY) theirs ?: draft.ifBlank { copied.orEmpty() } else draft
                if (basis.any { it in '一'..'鿿' }) "$CN_STYLE$CHECK"
                else "Write in the same language as ${if (tabIdx == TAB_REPLY) "their message" else "my message"}, in natural everyday words. Output only the message."
            }
        }
        val honest = "Never invent events, accusations, reasons or plans that are not in the text you were given. Adding feelings and caring words is fine."
        return "$base Feeling to convey: ${feelings[feelingIdx()].tone}. $honest $language"
    }

    private fun openAccessSettings() {
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun panelFrame(title: String, tabs: View?, content: View, actions: List<View>, headerExtra: View? = null) {
        val t = theme()
        val frame = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(-1, dpf(BAR_H + keysHeight()))
            setPadding(dp(12), dp(6), dp(12), 0)
        }
        frame.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_back); setColorFilter(t.fg)
                setPadding(dp(6), dp(6), dp(6), dp(6))
                layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
                setOnClickListener { buzz(this); closePanel() }
            })
            addView(TextView(context).apply {
                text = title; textSize = 18f; setTextColor(t.fg); typeface = keyFont
                setPadding(dp(8), 0, 0, 0)
            })
            if (headerExtra != null) {
                addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
                addView(headerExtra)
            }
        })
        if (tabs != null) frame.addView(tabs)
        frame.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
        frame.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            actions.forEach { addView(it) }
            addView(View(context).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
            addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_keyboard); setColorFilter(t.onAccent)
                background = round(t.accent, 10)
                setPadding(dp(8), dp(4), dp(8), dp(4))
                contentDescription = "Back to keyboard"
                layoutParams = LinearLayout.LayoutParams(dp(52), dp(36))
                setOnClickListener { buzz(this); closePanel() }
            })
        }, LinearLayout.LayoutParams(-1, dp(48)))
        body.addView(frame)
    }

    private fun closePanel() { requestId++; mode = Mode.KEYS; render() }

    private fun actionButton(label: String, primary: Boolean, click: (TextView) -> Unit): TextView {
        val t = theme()
        return TextView(this).apply {
            text = label; textSize = 14f; gravity = Gravity.CENTER; typeface = keyFont
            setTextColor(if (primary) t.onAccent else t.fg)
            background = round(if (primary) t.accent else t.key, 10)
            setPadding(dp(14), 0, dp(14), 0)
            layoutParams = LinearLayout.LayoutParams(-2, dp(36)).apply { rightMargin = dp(8) }
            setOnClickListener { buzz(this); click(this) }
        }
    }

    private fun openPanel(index: Int) {
        finishSinhala()
        panelIdx = index
        tabIdx = 0
        results.clear()
        clipboardApproved = false
        captureSource()
        // Sinhala you typed opens Translate straight on English.
        if (index == TRANSLATE_PANEL && draft.ifBlank { copied.orEmpty() }.any { it in '඀'..'෿' })
            tabIdx = panels[index].tabs.indexOfFirst { it.label == "English" }.coerceAtLeast(0)
        mode = Mode.PANEL
        render()
    }

    /** What you typed or selected, their latest message from the chat, and the latest copied text. */
    private fun captureSource() {
        draft = ""; theirs = null; copied = null; sourceUsesSelection = false; beforeLen = 0; afterLen = 0
        if (isPassword()) return
        val ic = currentInputConnection ?: return
        theirs = NovaAccess.readIncoming(currentInputEditorInfo?.packageName)
        copied = runCatching { clipMgr?.primaryClip?.getItemAt(0)?.text?.toString() }.getOrNull()
        val sel = ic.getSelectedText(0)?.toString()
        if (!sel.isNullOrBlank()) { draft = sel; sourceUsesSelection = true; return }
        val before = ic.getTextBeforeCursor(4000, 0)?.toString().orEmpty()
        val after = ic.getTextAfterCursor(4000, 0)?.toString().orEmpty()
        if ((before + after).isNotBlank()) { draft = before + after; beforeLen = before.length; afterLen = after.length }
    }

    private fun renderPanel() {
        val t = theme()
        val panel = panels[panelIdx]
        val top = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        top.addView(chipRow(panel.tabs.map { it.label }, tabIdx, 38) { i -> tabIdx = i; render() })
        if (usesFeeling()) top.addView(chipRow(feelings.map { it.label }, feelingIdx(), 32) { i ->
            Prefs.p(this).edit().putInt("feeling", i).apply(); render()
        })
        val langRow = if (usesFeeling()) LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            languages.forEachIndexed { i, l -> addView(chip(l, i == languageIdx(), 30) {
                Prefs.p(this@NovaService).edit().putInt("replyLang", i).apply(); render()
            }) }
        } else null

        val content = ScrollView(this)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(4), dp(4), dp(4), dp(4)) }
        content.addView(col)
        val actions = ArrayList<View>()
        fun message(s: String) = TextView(this).apply { text = s; textSize = 15f; setTextColor(t.fg); gravity = Gravity.CENTER; setPadding(dp(8), dp(24), dp(8), dp(12)) }

        val cacheKey = "$panelIdx:$tabIdx:${if (usesFeeling()) "${feelingIdx()}:${languageIdx()}" else ""}"
        val result = results[cacheKey]
        val input = panelInput()
        val readsChat = panelIdx == REPLY_PANEL && (tabIdx == TAB_REPLY || tabIdx == TAB_MEANING)
        if (input.shown != null && !isPassword()) col.addView(TextView(this).apply {
            text = input.shown; textSize = 12f; setTextColor(t.dim); maxLines = 2; setPadding(0, 0, 0, dp(6))
        })
        when {
            isPassword() -> col.addView(message("AI is off in password fields, so your password is never sent anywhere."))
            input.needsApproval -> {
                col.addView(TextView(this).apply { text = "Use your copied text?"; textSize = 13f; setTextColor(t.dim); setPadding(0, 0, 0, dp(6)) })
                col.addView(TextView(this).apply { text = copied.orEmpty().take(300); textSize = 16f; setTextColor(t.fg); typeface = keyFont })
                actions.add(actionButton("Use copied text", true) { clipboardApproved = true; render() })
            }
            input.text == null -> col.addView(message(when {
                panelIdx == REPLY_PANEL && (tabIdx == TAB_HUMANISE || tabIdx == TAB_ADD_MORE) -> "Type what you want to say first, then tap this."
                readsChat && NovaAccess.isOn -> "Open the chat and tap the message box, then try again. If their message still is not found, copy it."
                readsChat -> "Turn on Auto-read so you never have to copy their messages. Until then, copy their message first."
                else -> "Type or select some text, or copy a message, then open this again."
            }))
            result == null -> {
                col.addView(LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, dp(24), 0, 0)
                    addView(ProgressBar(context), LinearLayout.LayoutParams(dp(40), dp(40)))
                    addView(TextView(context).apply { text = "Working..."; textSize = 14f; setTextColor(t.dim); gravity = Gravity.CENTER; setPadding(0, dp(8), 0, 0) },
                        LinearLayout.LayoutParams(-1, -2))
                })
                runTab(cacheKey, instructionFor(), input.text)
            }
            result.isSuccess -> {
                val raw = result.getOrThrow()
                val cut = raw.indexOf("\n---")
                val out = if (cut >= 0) raw.substring(0, cut).trim() else raw
                val meaning = if (cut >= 0) raw.substring(cut + 4).trim() else ""
                col.addView(TextView(this).apply { text = out; textSize = 16f; setTextColor(t.fg); typeface = keyFont; setLineSpacing(0f, 1.15f) })
                if (meaning.isNotEmpty()) col.addView(TextView(this).apply {
                    text = meaning; textSize = 13f; setTextColor(t.dim); setPadding(0, dp(10), 0, 0)
                })
                // An explanation of their message is for you to read, not something to send.
                if (!(panelIdx == REPLY_PANEL && tabIdx == TAB_MEANING)) actions.add(actionButton("Use this", true) { applyResult(out) })
                actions.add(actionButton("Copy", false) { b ->
                    clipMgr?.setPrimaryClip(ClipData.newPlainText("Lumi Keys", out)); b.text = "Copied"
                })
                actions.add(actionButton("Retry", false) { results.remove(cacheKey); render() })
            }
            else -> {
                val msg = result.exceptionOrNull()?.message ?: "Something went wrong"
                col.addView(message(msg))
                actions.add(actionButton("Retry", true) { results.remove(cacheKey); render() })
                if (Prefs.key(this).isEmpty()) actions.add(actionButton("Settings", false) { openSettings() })
            }
        }
        if (readsChat && !NovaAccess.isOn && !isPassword()) actions.add(actionButton("Auto-read", false) { openAccessSettings() })
        panelFrame(panel.title, top, content, actions, langRow)
    }

    private fun runTab(cacheKey: String, instruction: String, text: String) {
        val id = ++requestId
        // Earlier messages help the Reply tabs stay consistent; the other tools don't need them.
        val background = if (panelIdx == REPLY_PANEL && tabIdx <= TAB_MEANING) Memory.background(this) else null
        Thread {
            val r = Ai.run(this, instruction, text, background)
            ui.post {
                results[cacheKey] = r
                // A result for a tab you already left is kept for later but must not redraw this one.
                if (id == requestId && mode == Mode.PANEL) render()
            }
        }.start()
    }

    private fun applyResult(out: String) {
        val ic = currentInputConnection ?: return
        ic.beginBatchEdit()
        if (!sourceUsesSelection) ic.deleteSurroundingText(beforeLen, afterLen)
        ic.commitText(out, 1)
        ic.endBatchEdit()
        undoOut = out
        undoIn = draft
        if (panelIdx == REPLY_PANEL && tabIdx <= TAB_ADD_MORE) {
            // On the Reply tab, what was in the box (or read from the chat) was their message.
            val said = if (tabIdx == TAB_REPLY) theirs ?: draft.ifBlank { if (clipboardApproved) copied.orEmpty() else "" } else theirs.orEmpty()
            Memory.add(this, said, out)
        }
        closePanel()
    }

    /** Puts back the text from the last "Use this"; otherwise asks the app to undo. */
    private fun undo() {
        val ic = currentInputConnection ?: return
        val out = undoOut
        if (out != null && ic.getTextBeforeCursor(out.length, 0)?.toString() == out) {
            ic.beginBatchEdit()
            ic.deleteSurroundingText(out.length, 0)
            ic.commitText(undoIn.orEmpty(), 1)
            ic.endBatchEdit()
            undoOut = null
            return
        }
        val now = System.currentTimeMillis()
        ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_Z, 0, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON))
        ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_Z, 0, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON))
    }

    private fun openSettings() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** The Tools panel behind the grid button: every feature as a labelled tile, 3 by 3. */
    private fun renderMore() {
        val t = theme()
        class Tool(val icon: Int, val label: String, val go: () -> Unit)
        val tools = listOf(
            Tool(R.drawable.ic_ask, "Reply") { openPanel(2) },
            Tool(R.drawable.ic_rewrite, "Rewrite") { openPanel(0) },
            Tool(R.drawable.ic_sparkle, "Fix mistakes") { openPanel(1) },
            Tool(R.drawable.ic_translate, "Translate") { openPanel(3) },
            Tool(R.drawable.ic_smile, "Emoji") { mode = Mode.EMOJI; render() },
            Tool(R.drawable.ic_clipboard, "Clipboard") { openClipboard() },
            Tool(R.drawable.ic_text_edit, "Text editing") { openTextEditing() },
            Tool(R.drawable.ic_undo, "Undo") { mode = Mode.KEYS; render(); undo() },
            Tool(R.drawable.ic_more, "Theme") {
                Prefs.p(this).edit().putInt("theme", (Prefs.theme(this) + 1) % 4).apply()
                mode = Mode.KEYS; setInputView(onCreateInputView())
            },
            Tool(R.drawable.ic_keyboard, "Settings") { openSettings() })
        val grid = GridLayout(this).apply { columnCount = 3 }
        val cellW = (resources.displayMetrics.widthPixels - dp(24)) / 3
        // The rows fit the space between the panel's title row (46 dp) and its bottom row (48 dp).
        val rows = (tools.size + 2) / 3
        val cellH = ((dpf(BAR_H + keysHeight()) - dp(46) - dp(48) - dp(8)) / rows).coerceAtLeast(dp(42))
        for (tool in tools) grid.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            background = InsetDrawable(round(t.key, 14), dp(4), dp(3), dp(4), dp(3))
            layoutParams = GridLayout.LayoutParams().apply { width = cellW; height = cellH }
            addView(ImageView(context).apply {
                setImageResource(tool.icon); setColorFilter(t.fg)
                layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
            })
            addView(TextView(context).apply {
                text = tool.label; textSize = 12.5f; setTextColor(t.fg); typeface = keyFont; gravity = Gravity.CENTER
                setPadding(0, dp(2), 0, 0)
            })
            setOnClickListener { buzz(this); tool.go() }
        })
        panelFrame("Tools", null, grid, emptyList())
    }

    // ---- input helpers ----
    private fun type(s: String) { currentInputConnection?.commitText(s, 1) }

    /** Typed character. Punctuation right after a tapped suggestion replaces the space it added. */
    private fun typeChar(s: String) {
        if (searchInput(s)) return
        chipsOff()
        if (singlishType(s)) return
        if (kombuPending != null) { currentInputConnection?.commitText(kombuPending, 1); kombuPending = null }
        val ic = currentInputConnection ?: return
        val punct = s in listOf(".", ",", "!", "?", ";", ":")
        var fixed: Pair<String, String>? = null
        if (suggestionSpace && punct &&
            ic.getTextBeforeCursor(1, 0)?.toString() == " ") {
            ic.beginBatchEdit()
            ic.deleteSurroundingText(1, 0)
            ic.commitText("$s ", 1)
            ic.endBatchEdit()
        } else {
            if (punct) { autocorrectWord(); fixed = lastCorrection; noteWord(currentPrefix()) }
            ic.commitText(s, 1)
        }
        // The correction just made stays undoable.
        lastCorrection = fixed
        suggestionSpace = false
    }

    private fun backspace() {
        if (searchInput(null)) return
        if (singlishBackspace()) return
        if (kombuPending != null) { kombuPending = null; return }
        suggestionSpace = false
        if (undoCorrection()) return
        val ic = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)?.toString().orEmpty()
        if (selected.isEmpty()) { deleteOne(ic); return }
        ic.commitText("", 1)
        if (selected.length > 1) offerUndo { currentInputConnection?.commitText(selected, 1) }
    }

    /**
     * One press of Delete. An emoji goes in one press even though it is several characters inside (😂 is 2, ❤️ is 2,
     * 👍🏽 is 4, a family emoji up to 11). Everything else loses one character, so Sinhala drops its vowel sign first.
     */
    private fun deleteOne(ic: android.view.inputmethod.InputConnection) {
        val before = ic.getTextBeforeCursor(32, 0)?.toString().orEmpty()
        // Like Gboard: a real Delete key press, so the app decides what one "character" is. WeChat, QQ and others keep
        // their own emoji as codes like [Smile] drawn as a picture, and only a key press removes the whole picture;
        // plain text boxes remove a whole emoji too. Sinhala is the exception: it drops the vowel sign first (below).
        val last = before.lastOrNull()
        if (last == null || !(last in '඀'..'෿' || last == '‍')) { sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL); return }
        val bi = android.icu.text.BreakIterator.getCharacterInstance()
        bi.setText(before)
        val start = bi.preceding(before.length).coerceAtLeast(0)
        val cluster = before.substring(start)
        val n = if (isEmoji(cluster)) cluster.length else Character.charCount(before.codePointBefore(before.length))
        ic.deleteSurroundingText(n, 0)
    }

    /** Deletes the word before the cursor (and the spaces after it), for holding Delete. */
    private fun deleteWordBack() {
        val ic = currentInputConnection ?: return
        if (!ic.getSelectedText(0).isNullOrEmpty()) { ic.commitText("", 1); return }
        val before = ic.getTextBeforeCursor(64, 0)?.toString().orEmpty()
        val spaces = before.length - before.trimEnd().length
        val word = before.dropLast(spaces).takeLastWhile { it.isLetterOrDigit() || it == '\'' }.length
        if (word == 0) { if (spaces > 0) ic.deleteSurroundingText(spaces, 0) else backspace(); return }
        ic.deleteSurroundingText(spaces + word, 0)
    }

    private fun isEmoji(s: String): Boolean = s.codePoints().anyMatch { cp ->
        cp >= 0x1F000 || cp in 0x2600..0x27BF || cp in 0x2B00..0x2BFF || cp in 0x2190..0x21FF || cp in 0x2300..0x23FF ||
            cp == 0xFE0F || cp == 0x20E3 || cp == 0x00A9 || cp == 0x00AE || cp == 0x2122
    }

    private fun enter() {
        if (mode == Mode.EMOJI_SEARCH) { mode = Mode.EMOJI; render(); return }
        finishSinhala()
        val ic = currentInputConnection ?: return
        val info = currentInputEditorInfo
        // Same rules as Android's own keyboard (and Gboard): do the app's action (Send, Search, Go, Done...) unless the
        // app says Enter should not act. Many chat apps have a multi-line box that still wants Enter to send.
        if (enterActs(info)) {
            val label = info?.actionLabel
            if (!label.isNullOrEmpty() && info.actionId != 0 && ic.performEditorAction(info.actionId)) return
            if (ic.performEditorAction(enterAction(info))) return
        }
        // A new line, or a plain Enter: a real Enter key press, which text boxes, web pages and terminals all handle
        // (some ignore a typed "\n").
        sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
    }

    private fun enterAction(info: EditorInfo?) = (info?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION

    /** Whether Enter performs the app's action instead of starting a new line. */
    private fun enterActs(info: EditorInfo?): Boolean {
        val opts = info?.imeOptions ?: return false
        if ((opts and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0) return false
        if (!info.actionLabel.isNullOrEmpty() && info.actionId != 0) return true
        val a = enterAction(info)
        return a != EditorInfo.IME_ACTION_NONE && a != EditorInfo.IME_ACTION_UNSPECIFIED
    }
}
