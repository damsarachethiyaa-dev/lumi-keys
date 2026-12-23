package com.novakeys.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * What you and the other person have already said, so replies stay consistent and don't repeat or contradict you.
 *
 * It lives only in this app's private storage on the phone. It is sent to your chosen AI as background
 * with each Reply request, and nowhere else. Turn it off or clear it in the Lumi Keys app.
 */
object Memory {
    private const val MAX_SAVED = 40       // exchanges kept on the phone
    private const val MAX_SENT = 10        // most recent exchanges sent as background
    private const val MAX_FIELD = 400      // characters kept per message
    private const val MAX_BACKGROUND = 3000

    fun enabled(c: Context) = Prefs.p(c).getBoolean("memoryOn", true)
    fun setEnabled(c: Context, on: Boolean) = Prefs.p(c).edit().putBoolean("memoryOn", on).apply()

    fun notes(c: Context) = Prefs.p(c).getString("aboutHer", "").orEmpty()
    fun setNotes(c: Context, s: String) = Prefs.p(c).edit().putString("aboutHer", s.trim().take(1500)).apply()

    private fun load(c: Context): JSONArray =
        runCatching { JSONArray(Prefs.p(c).getString("memory", "[]")) }.getOrDefault(JSONArray())

    fun count(c: Context) = load(c).length()

    fun clear(c: Context) = Prefs.p(c).edit().remove("memory").apply()

    /** Remember one exchange: what they said (may be empty) and what you sent. */
    fun add(c: Context, them: String, me: String) {
        if (!enabled(c) || me.isBlank()) return
        val old = load(c)
        val out = JSONArray()
        val start = maxOf(0, old.length() - (MAX_SAVED - 1))
        for (i in start until old.length()) out.put(old.get(i))
        out.put(JSONObject().put("her", them.trim().take(MAX_FIELD)).put("me", me.trim().take(MAX_FIELD)))
        Prefs.p(c).edit().putString("memory", out.toString()).apply()
    }

    /** Background text for the AI, or null when memory is off or empty. */
    fun background(c: Context): String? {
        if (!enabled(c)) return null
        val notes = notes(c).trim()
        val all = load(c)
        if (notes.isEmpty() && all.length() == 0) return null
        val sb = StringBuilder()
        if (notes.isNotEmpty()) sb.append("What I know about them:\n").append(notes).append("\n\n")
        if (all.length() > 0) {
            sb.append("Our recent messages, oldest first (Them = their message, Me = what I sent):\n")
            for (i in maxOf(0, all.length() - MAX_SENT) until all.length()) {
                val e = all.getJSONObject(i)
                val them = e.optString("her")
                if (them.isNotEmpty()) sb.append("Them: ").append(them).append('\n')
                sb.append("Me: ").append(e.optString("me")).append('\n')
            }
        }
        // Keep the newest part if it is too long.
        return sb.toString().trim().let { if (it.length > MAX_BACKGROUND) it.takeLast(MAX_BACKGROUND) else it }
    }
}
