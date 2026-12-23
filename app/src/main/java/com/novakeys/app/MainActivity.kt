package com.novakeys.app

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.*

/**
 * The Lumi Keys app: setup and settings, AMOLED black like the keyboard. Sections are cards; on/off settings are
 * switches and choices are segmented pills. Every setting keeps its old key, so nothing is lost on update.
 */
class MainActivity : Activity() {
    companion object {
        /** Opened from the keyboard's "Turn on" chip: switch screenshots on and ask for photos straight away. */
        const val ASK_SHOTS = "askShots"
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun c(s: String) = Color.parseColor(s)

    // AMOLED palette, matching the keyboard: black, dark cards, the keyboard's teal for "on", purple brand.
    private val bg by lazy { c("#000000") }
    private val card by lazy { c("#121212") }
    private val field by lazy { c("#1E1E1E") }
    private val fg by lazy { c("#FFFFFF") }
    private val dim by lazy { c("#A8A8A8") }
    private val teal by lazy { c("#91C9C4") }
    private val purple by lazy { c("#8B7FF0") }
    private val green by lazy { c("#7DD3A5") }
    private val red by lazy { c("#F28B82") }

    private val setupStatus by lazy { TextView(this).apply { textSize = 14f } }
    private val accessStatus by lazy { TextView(this).apply { textSize = 14f } }
    private val setupButtons = ArrayList<View>()

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, results)
        if (requestCode == 7 && Recent.canReadShots(this)) {
            Toast.makeText(this, "Screenshots are on. Take one and it shows above the keys.", Toast.LENGTH_LONG).show()
            recreate()
        } else if (requestCode == 7) {
            Prefs.p(this).edit().putBoolean("shots", false).apply()
            // "Allow limited access" only shares photos you pick, so new screenshots can never be seen.
            val limited = android.os.Build.VERSION.SDK_INT >= 34 &&
                checkSelfPermission(android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == android.content.pm.PackageManager.PERMISSION_GRANTED
            Toast.makeText(this, if (limited) "Screenshots need \"Allow all\". Change it in Settings > Apps > Lumi Keys > Photos and videos."
                else "Screenshots stay off without access to photos", Toast.LENGTH_LONG).show()
            recreate()
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun lumiEnabled(): Boolean {
        val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        return imm.enabledInputMethodList.any { it.packageName == packageName }
    }
    private fun lumiSelected() =
        Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD).orEmpty().startsWith(packageName)

    private fun refreshStatus() {
        val (msg, ok) = when {
            !lumiEnabled() -> "Step 1: turn on Lumi Keys in your keyboard list" to false
            !lumiSelected() -> "Step 2: switch to Lumi Keys" to false
            else -> "Lumi Keys is your keyboard" to true
        }
        setupStatus.text = (if (ok) "●  " else "○  ") + msg
        setupStatus.setTextColor(if (ok) green else red)
        // Once set up, the buttons get out of the way.
        setupButtons.forEach { it.visibility = if (ok) View.GONE else View.VISIBLE }
        accessStatus.text = if (NovaAccess.isOn) "●  Auto-read is on" else "○  Auto-read is off"
        accessStatus.setTextColor(if (NovaAccess.isOn) green else dim)
    }

    // ---- Building blocks ----
    private fun rounded(color: Int, r: Int, stroke: Int? = null) = GradientDrawable().apply {
        cornerRadius = dp(r).toFloat(); setColor(color); if (stroke != null) setStroke(dp(1), stroke)
    }

    private fun text(t: String, size: Float = 14f, color: Int = dim, bold: Boolean = false) = TextView(this).apply {
        text = t; textSize = size; setTextColor(color); setLineSpacing(0f, 1.15f)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setPadding(0, dp(4), 0, dp(4))
    }

    private fun button(t: String, primary: Boolean = true, click: () -> Unit) = TextView(this).apply {
        text = t; textSize = 15f; gravity = Gravity.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(if (primary) c("#0B1F1D") else fg)
        background = if (primary) rounded(teal, 24) else rounded(field, 24)
        layoutParams = LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(10) }
        setOnClickListener { click() }
    }

    private fun input(hint: String, password: Boolean = false, lines: Int = 1) = EditText(this).apply {
        this.hint = hint; textSize = 15f; setTextColor(fg); setHintTextColor(c("#6F6F6F"))
        background = rounded(field, 14); setPadding(dp(14), dp(12), dp(14), dp(12))
        inputType = if (password) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or (if (lines > 1) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0)
        if (lines > 1) { minLines = lines; gravity = Gravity.TOP } else setSingleLine()
        typeface = Typeface.DEFAULT   // password boxes otherwise switch to a typewriter font
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
    }

    /** A setting that is on or off: title, optional note, and a switch on the right. */
    private fun toggle(title: String, note: String?, on: Boolean, change: (Boolean) -> Unit): LinearLayout {
        val sw = Switch(this).apply {
            isChecked = on
            thumbTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(teal, c("#BDBDBD")))
            trackTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(c("#3E6A66"), c("#3A3A3A")))
            setOnCheckedChangeListener { _, v -> change(v) }
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(10))
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                addView(text(title, 16f, fg).apply { setPadding(0, 0, 0, 0) })
                if (note != null) addView(text(note, 12.5f).apply { setPadding(0, dp(2), 0, 0) })
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(sw)
            setOnClickListener { sw.toggle() }
        }
    }

    /** Pick one of [options]: pills in a row, the chosen one filled. [values] are what gets saved (default 0, 1, 2...). */
    private fun segmented(options: List<String>, selected: Int, values: List<Int> = options.indices.toList(), pick: (Int) -> Unit): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; background = rounded(field, 22); setPadding(dp(4), dp(4), dp(4), dp(4))
            layoutParams = LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(8) }
        }
        var current = selected
        val pills = ArrayList<TextView>()
        fun paint() = pills.forEachIndexed { i, p ->
            val on = values[i] == current
            p.background = if (on) rounded(teal, 18) else null
            p.setTextColor(if (on) c("#0B1F1D") else dim)
        }
        options.forEachIndexed { i, label ->
            val p = TextView(this).apply {
                text = label; textSize = 13.5f; gravity = Gravity.CENTER; isSingleLine = true
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setOnClickListener { current = values[i]; paint(); pick(values[i]) }
            }
            pills.add(p); row.addView(p, LinearLayout.LayoutParams(0, -1, 1f))
        }
        paint()
        return row
    }

    private fun label(t: String) = text(t, 13f, dim).apply { setPadding(0, dp(14), 0, 0) }
    private fun divider() = View(this).apply {
        setBackgroundColor(c("#222222")); layoutParams = LinearLayout.LayoutParams(-1, dp(1)).apply { setMargins(0, dp(4), 0, dp(4)) }
    }

    /** A section: a small coloured heading, then a rounded card holding its rows. */
    private fun section(root: LinearLayout, title: String, fill: LinearLayout.() -> Unit) {
        root.addView(text(title.uppercase(), 12.5f, purple, bold = true).apply {
            letterSpacing = 0.08f; setPadding(dp(6), dp(22), 0, dp(8))
        })
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = rounded(card, 22); setPadding(dp(18), dp(10), dp(18), dp(16))
            fill()
        })
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(36), dp(16), dp(28)) }

        // Header: icon, name, what it is, and whether setup is done.
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), 0, 0, 0)
            addView(ImageView(context).apply {
                setImageResource(R.mipmap.ic_launcher)
                layoutParams = LinearLayout.LayoutParams(dp(56), dp(56))
            })
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, 0, 0)
                addView(text("Lumi Keys", 28f, fg, bold = true).apply { setPadding(0, 0, 0, 0) })
                addView(text("Smart keyboard · English & සිංහල · AI tools", 13f).apply { setPadding(0, 0, 0, 0) })
            })
        })

        section(root, "Setup") {
            addView(setupStatus.apply { setPadding(0, dp(6), 0, dp(4)) })
            setupButtons += button("Turn on Lumi Keys") { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
            setupButtons += button("Switch to Lumi Keys", primary = false) {
                (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker() }
            setupButtons.forEach { addView(it) }
        }

        section(root, "Try it here") {
            addView(input("Tap and type with Lumi Keys", lines = 2).apply {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            })
            addView(text("Hold a letter for accents and its number, hold . for punctuation, slide left on Delete to erase whole words.", 12.5f).apply { setPadding(0, dp(10), 0, 0) })
        }

        section(root, "Typing") {
            addView(toggle("Auto-correct", "Fix spelling when you press space. Press Delete right after to undo it.", Prefs.autocorrect(this@MainActivity)) {
                Prefs.p(this@MainActivity).edit().putBoolean("autocorrectOn", it).apply() })
            addView(divider())
            addView(toggle("Glide typing", "Slide across the letters to type a word", Prefs.glide(this@MainActivity)) {
                Prefs.p(this@MainActivity).edit().putBoolean("glide", it).apply() })
            addView(divider())
            addView(toggle("Number row", "Numbers above the letters", Prefs.numberRow(this@MainActivity)) {
                Prefs.p(this@MainActivity).edit().putBoolean("numberRow", it).apply() })
            addView(divider())
            addView(toggle("Number row for passwords", "Always show numbers in password boxes", Prefs.numberRowPasswords(this@MainActivity)) {
                Prefs.p(this@MainActivity).edit().putBoolean("numberRowPasswords", it).apply() })
            addView(divider())
            addView(toggle("Auto-capitalization", "Capital letter at the start of each sentence", Prefs.autoCap(this@MainActivity)) {
                Prefs.p(this@MainActivity).edit().putBoolean("autoCap", it).apply() })
            addView(divider())
            addView(toggle("Auto-space after suggestions", "Add a space after you pick a suggested word", Prefs.autoSpace(this@MainActivity)) {
                Prefs.p(this@MainActivity).edit().putBoolean("autoSpace", it).apply() })
            addView(divider())
            addView(toggle("Don't suggest offensive words", null, Prefs.noOffensive(this@MainActivity)) {
                Prefs.p(this@MainActivity).edit().putBoolean("noOffensive", it).apply() })
            addView(divider())
            addView(toggle("Key pop-up", "Show the letter above your finger", Prefs.keyPopup(this@MainActivity)) {
                Prefs.p(this@MainActivity).edit().putBoolean("keyPopup", it).apply() })
            addView(divider())
            addView(toggle("Glide trail", "Show the line your finger draws when gliding", Prefs.glideTrail(this@MainActivity)) {
                Prefs.p(this@MainActivity).edit().putBoolean("glideTrail", it).apply() })
            val holdLabel = label("Touch & hold duration: ${Prefs.holdDelay(this@MainActivity)} ms")
            addView(holdLabel)
            addView(SeekBar(this@MainActivity).apply {
                max = 50; progress = (Prefs.holdDelay(context) - 150) / 10
                progressTintList = ColorStateList.valueOf(teal); thumbTintList = ColorStateList.valueOf(teal)
                setPadding(dp(4), dp(10), dp(4), dp(6))
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                        val ms = 150 + p * 10
                        holdLabel.text = "Touch & hold duration: $ms ms"
                        if (fromUser) Prefs.p(context).edit().putInt("holdDelay", ms).apply()
                    }
                    override fun onStartTrackingTouch(sb: SeekBar) {}
                    override fun onStopTrackingTouch(sb: SeekBar) {}
                })
            })
            addView(label("Keyboard height"))
            addView(segmented(listOf("Small", "Normal", "Tall"), Prefs.height(this@MainActivity)) {
                Prefs.p(this@MainActivity).edit().putInt("height", it).apply() })
        }

        section(root, "Clipboard") {
            addView(toggle("Suggest what I copy", "For 2 minutes after you copy, the text waits in the suggestion row: tap to paste", Prefs.clipSuggest(this@MainActivity)) {
                Prefs.p(this@MainActivity).edit().putBoolean("clipSuggest", it).apply() })
            addView(divider())
            addView(toggle("Suggest screenshots", "Your newest screenshot waits in the suggestion row for 2 minutes. Needs access to photos", Prefs.shots(this@MainActivity) && Recent.canReadShots(this@MainActivity)) {
                Prefs.p(this@MainActivity).edit().putBoolean("shots", it).apply()
                if (it && !Recent.canReadShots(this@MainActivity)) requestPermissions(arrayOf(
                    if (android.os.Build.VERSION.SDK_INT >= 33) android.Manifest.permission.READ_MEDIA_IMAGES else android.Manifest.permission.READ_EXTERNAL_STORAGE), 7)
            })
        }

        section(root, "Vibration") {
            val strengthLabel = text("Strength: ${Prefs.vibeStrength(this@MainActivity)}", 13f)
            val strength = SeekBar(this@MainActivity).apply {
                max = 99; progress = Prefs.vibeStrength(context) - 1; isEnabled = Prefs.customVibe(context)
                progressTintList = ColorStateList.valueOf(teal); thumbTintList = ColorStateList.valueOf(teal)
                setPadding(dp(4), dp(10), dp(4), dp(6))
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                        strengthLabel.text = "Strength: ${p + 1}"
                        if (fromUser) { Prefs.p(context).edit().putInt("vibeStrength", p + 1).apply(); Haptics.preview(context, p + 1) }
                    }
                    override fun onStartTrackingTouch(sb: SeekBar) {}
                    override fun onStopTrackingTouch(sb: SeekBar) {}
                })
            }
            fun shade(on: Boolean) { strength.isEnabled = on; strength.alpha = if (on) 1f else 0.35f; strengthLabel.alpha = if (on) 1f else 0.35f }
            addView(toggle("Vibrate on key press", null, Prefs.haptic(this@MainActivity)) {
                Prefs.p(this@MainActivity).edit().putBoolean("haptic", it).apply() })
            addView(divider())
            addView(toggle("Custom strength", "Off uses Android's own keyboard tap", Prefs.customVibe(this@MainActivity)) {
                Prefs.p(this@MainActivity).edit().putBoolean("customVibe", it).apply()
                shade(it); if (it) Haptics.preview(this@MainActivity, Prefs.vibeStrength(this@MainActivity))
            })
            addView(strengthLabel); addView(strength)
            shade(Prefs.customVibe(this@MainActivity))
        }

        section(root, "Sinhala") {
            addView(segmented(listOf("Off", "Singlish", "Wijesekara"), Prefs.sinhala(this@MainActivity)) {
                Prefs.p(this@MainActivity).edit().putInt("sinhala", it).apply() })
            addView(text("With Sinhala on, the key next to space switches EN / සිං (hold it for emoji).", 12.5f).apply { setPadding(0, dp(12), 0, 0) })
            addView(text("Singlish works like Helakuru: kohomadha → කොහොමද. t ට th ත, d ඩ dh ද, thh ථ dhh ධ; q ද; capitals N ණ L ළ T ඨ D ඪ S ෂ B ඹ G ඝ P ඵ A ඇ E ඓ; zdh ඳ zga ඟ zka ඤ zha ඥ; x ං, kru කෘ.", 12.5f))
        }

        section(root, "Look") {
            addView(label("Theme").apply { setPadding(0, dp(4), 0, 0) })
            addView(segmented(listOf("AMOLED", "Dark", "Light", "Violet"), Prefs.theme(this@MainActivity), listOf(3, 0, 1, 2)) {
                Prefs.p(this@MainActivity).edit().putInt("theme", it).apply() })
        }

        section(root, "AI") {
            var sel = Prefs.provider(this@MainActivity)
            val key = input("", password = true)
            val model = input("")
            fun load() {
                key.hint = when (sel) { 0 -> "Claude key (sk-ant-...)"; 1 -> "Gemini key (AIza...)"; 2 -> "DeepSeek key (sk-...)"; else -> "Groq key (gsk_...)" }
                key.setText(Prefs.key(this@MainActivity, sel))
                model.hint = "Model (default: ${Prefs.DEFAULT_MODELS[sel]})"
                model.setText(Prefs.p(this@MainActivity).getString("model$sel", ""))
            }
            addView(text("Reply, Rewrite, Fix mistakes and Translate use your own key. It stays on this phone.", 12.5f))
            // Gemini is the main AI, so it comes first; Groq is the fast free one.
            addView(segmented(listOf(1, 3, 2, 0).map { Prefs.PROVIDERS[it] }, sel, listOf(1, 3, 2, 0)) {
                sel = it; Prefs.p(this@MainActivity).edit().putInt("provider", it).apply(); load() })
            addView(key); addView(model)
            addView(button("Save key") {
                Prefs.p(this@MainActivity).edit()
                    .putString(if (sel == 0) "key" else "key$sel", key.text.toString().trim())
                    .putString("model$sel", model.text.toString().trim())
                    .putInt("provider", sel).apply()
                Toast.makeText(this@MainActivity, "Saved for ${Prefs.PROVIDERS[sel]}", Toast.LENGTH_SHORT).show() })
            load()
        }

        section(root, "Auto-read messages") {
            addView(accessStatus.apply { setPadding(0, dp(6), 0, dp(2)) })
            addView(text("Lets Reply read their latest message from the open chat, so you never copy it. Works only in WeChat, QQ, WhatsApp, Telegram, Messenger, Instagram, LINE and Signal. It looks only when you tap Reply or Meaning, and stores nothing.", 12.5f))
            addView(button("Open Accessibility settings", primary = false) { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
        }

        section(root, "Memory") {
            addView(toggle("Remember our conversation", "When you tap Use this on a Reply, later replies stay consistent and don't repeat you. Stored on this phone; recent messages go to your AI with each Reply.", Memory.enabled(this@MainActivity)) {
                Memory.setEnabled(this@MainActivity, it) })
            addView(label("About them (optional)"))
            val notes = input("e.g. Their name is ..., they live in ..., we met ...", lines = 3).apply { setText(Memory.notes(context)) }
            addView(notes)
            addView(button("Save notes", primary = false) {
                Memory.setNotes(this@MainActivity, notes.text.toString())
                Toast.makeText(this@MainActivity, "Saved", Toast.LENGTH_SHORT).show() })
            val memoryCount = text("", 12.5f).apply { setPadding(0, dp(12), 0, 0) }
            fun showCount() { memoryCount.text = "${Memory.count(this@MainActivity)} messages remembered" }
            showCount()
            addView(memoryCount)
            addView(button("Clear remembered messages", primary = false) {
                Memory.clear(this@MainActivity); showCount()
                Toast.makeText(this@MainActivity, "Cleared", Toast.LENGTH_SHORT).show() })
        }

        section(root, "Privacy") {
            addView(text("Lumi Keys learns your words, phrases, names and Sinhala words to get smarter. It stays on this phone, and nothing is learned in password or private boxes.", 12.5f))
            addView(button("Clear what Lumi Keys learned", primary = false) {
                UserWords.clear(this@MainActivity)
                Prefs.p(this@MainActivity).edit().remove("learned").apply()
                Toast.makeText(this@MainActivity, "Cleared", Toast.LENGTH_SHORT).show() })
        }

        root.addView(text("English word list: FrequencyWords by Hermit Dave. Sinhala words counted from Sinhala Wikipedia. Both CC BY-SA 4.0", 11.5f, c("#6F6F6F")).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(24), 0, 0)
        })

        setContentView(ScrollView(this).apply { setBackgroundColor(bg); isVerticalScrollBarEnabled = false; addView(root) })
        refreshStatus()
        if (intent?.getBooleanExtra(ASK_SHOTS, false) == true) askShots()
    }

    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        if (i.getBooleanExtra(ASK_SHOTS, false)) askShots()
    }

    private fun askShots() {
        Prefs.p(this).edit().putBoolean("shots", true).apply()
        if (Recent.canReadShots(this)) { Toast.makeText(this, "Screenshots are on", Toast.LENGTH_SHORT).show(); recreate(); return }
        requestPermissions(arrayOf(if (android.os.Build.VERSION.SDK_INT >= 33) android.Manifest.permission.READ_MEDIA_IMAGES
            else android.Manifest.permission.READ_EXTERNAL_STORAGE), 7)
    }
}
