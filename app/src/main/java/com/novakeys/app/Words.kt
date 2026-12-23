package com.novakeys.app

import android.content.Context
import kotlin.math.abs
import kotlin.math.ln

/**
 * Word suggestions and spelling correction, like Gboard: completions for what you are typing, plus
 * close words for typos ("wprking" -> "working"). Scoring mirrors design/proto_suggest.py, where it was
 * tuned against Gboard. The dictionary is assets/words.txt (built by design/build_words.py).
 */
object Words {
    val DEFAULTS = listOf("I", "you", "the")

    /** What the suggestion row shows, and the word space will change the typed word into, if any. */
    class Result(val words: List<String>, val autocorrect: String?)

    // Chat words that look like typos but are meant; never corrected.
    private val SLANG = setOf("lol", "lmao", "lmfao", "rofl", "omg", "omfg", "idk", "idc", "btw", "brb", "ty", "thx",
        "pls", "plz", "u", "ur", "ya", "yea", "ok", "k", "kk", "haha", "hahaha", "hehe", "wtf", "smh", "tbh", "imo",
        "imho", "ikr", "nvm", "gn", "gm", "bday", "bro", "sis", "babe", "bae", "luv", "xoxo", "hbu", "wyd", "hmu",
        "irl", "fr", "rn", "ngl", "lmk", "jk", "np", "yw", "gtg", "ttyl", "asap", "fyi", "dm", "pm", "tho", "cuz",
        "coz", "gonna", "wanna", "gotta", "kinda", "sorta", "lemme", "gimme", "dunno", "ain't", "y'all", "xd", "xx")

    // Small list used only until the full dictionary has loaded.
    private val COMMON = ("the be to of and a in that have I it for not on with he as you do at this but his by from they we " +
        "say her she or an will my one all would there their what so up out if about who get which go me when make can like " +
        "time no just him know take people into year your good some could them see other than then now look only come its over " +
        "think also back after use two how our work first well way even new want because any these give day most us is are was " +
        "were been has had did said got going great thanks thank please sorry hello hey hi yes okay really very much more many " +
        "here where why still need feel love best better right let tell help call try ask start stop keep put find mean life " +
        "home today tomorrow yesterday night morning week month always never maybe sure nice happy friend family money school").split(" ")

    /** Set from the "Don't suggest offensive words" setting. */
    @Volatile var blockOffensive = true
    private val OFFENSIVE = setOf("fuck", "fucking", "fucked", "fucker", "fuckers", "fucks", "motherfucker", "motherfucking",
        "shit", "shitty", "bullshit", "bitch", "bitches", "bitching", "cunt", "cunts", "dick", "dicks", "dickhead", "cock",
        "cocks", "pussy", "pussies", "asshole", "assholes", "arsehole", "bastard", "bastards", "slut", "sluts", "whore",
        "whores", "nigger", "niggers", "nigga", "niggas", "faggot", "faggots", "fag", "fags", "retard", "retards", "retarded",
        "twat", "wanker", "wankers", "prick", "pricks", "douche", "douchebag", "jackass", "dumbass", "piss", "pissed", "tits",
        "boobs", "cum", "jizz", "porn", "horny", "dildo", "rape", "raped", "rapist", "spic", "chink", "kike", "tranny")
    /** Word parts that make any word offensive (fuckin, shitload...). */
    private val ROOTS = listOf("fuck", "shit", "cunt", "nigg", "fagg", "bitch", "whore", "pussy", "asshole", "dickhead", "wank")
    private fun bad(w: String) = w in OFFENSIVE || ROOTS.any { it in w }
    fun offensive(w: String) = blockOffensive && bad(w.lowercase())

    @Volatile private var dict: Dict? = null
    @Volatile private var loading = false

    private class Dict(val forms: Array<String>, val lower: Array<String>, val logf: FloatArray, val freq: HashMap<String, Int>) {
        /** Every word once, sorted, to tell quickly whether any word starts with some letters. */
        val sorted: Array<String> = lower.distinct().sorted().toTypedArray()
    }

    /** Reads the dictionary on a background thread; suggestions use the small list until it is ready. */
    fun load(ctx: Context) {
        if (dict != null || loading) return
        loading = true
        val app = ctx.applicationContext
        Thread {
            UserWords.load(app)
            runCatching {
                val forms = ArrayList<String>(48000)
                val counts = ArrayList<Int>(48000)
                app.assets.open("words.txt").bufferedReader().useLines { lines ->
                    for (line in lines) {
                        val sp = line.indexOf(' ')
                        if (sp <= 0) continue
                        forms.add(line.substring(0, sp)); counts.add(line.substring(sp + 1).trim().toInt())
                    }
                }
                val lower = Array(forms.size) { forms[it].lowercase() }
                val freq = HashMap<String, Int>(forms.size * 2)
                for (i in lower.indices) if (counts[i] > (freq[lower[i]] ?: 0)) freq[lower[i]] = counts[i]
                dict = Dict(forms.toTypedArray(), lower, FloatArray(forms.size) { ln(counts[it].toFloat()) }, freq)
            }
            loading = false
        }.start()
    }

    // ---- keyboard geometry, for "near key" typos ----
    private val ROWS = arrayOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
    private val NEAR = Array(26) { BooleanArray(26) }.also { near ->
        val pos = HashMap<Char, Pair<Int, Float>>()
        ROWS.forEachIndexed { r, row -> row.forEachIndexed { i, ch -> pos[ch] = r to (i + 0.5f * r) } }
        for ((a, pa) in pos) for ((b, pb) in pos)
            if (abs(pa.first - pb.first) <= 1 && abs(pa.second - pb.second) <= 1f) near[a - 'a'][b - 'a'] = true
    }
    private fun near(a: Char, b: Char) = a in 'a'..'z' && b in 'a'..'z' && NEAR[a - 'a'][b - 'a']

    private const val SUB_NEAR = 0.6f
    private const val SUB = 1f
    private const val INS = 1f
    private const val DEL = 1f
    private const val DOUBLE = 0.25f
    private const val APOS = 0.1f
    private const val SWAP = 0.6f
    private const val FIRST = 0.5f
    private const val NONE = 99f

    /** Weighted typo distance from typed [t] to word [w], both lower case; NONE if clearly unrelated. */
    private fun cost(t: String, w: String, limit: Float = 2.2f): Float {
        val n = t.length; val m = w.length
        if (abs(n - m) > 2) return NONE
        var prev2 = FloatArray(m + 1)
        var prev = FloatArray(m + 1)
        var cur = FloatArray(m + 1)
        for (j in 1..m) prev[j] = prev[j - 1] + if (w[j - 1] == '\'') APOS else INS
        for (i in 1..n) {
            cur[0] = prev[0] + DEL
            var best = cur[0]
            val a = t[i - 1]
            for (j in 1..m) {
                val b = w[j - 1]
                val s = prev[j - 1] + if (a == b) 0f else if (near(a, b)) SUB_NEAR else SUB
                val insC = if (b == '\'') APOS else if ((j >= 2 && w[j - 2] == b) || (j < m && w[j] == b)) DOUBLE else INS
                val delC = if (i >= 2 && t[i - 2] == a) DOUBLE else DEL
                var v = minOf(s, cur[j - 1] + insC, prev[j] + delC)
                if (i > 1 && j > 1 && a == w[j - 2] && t[i - 2] == b) v = minOf(v, prev2[j - 2] + SWAP)
                cur[j] = v
                if (v < best) best = v
            }
            if (best > limit) return NONE
            val tmp = prev2; prev2 = prev; prev = cur; cur = tmp
        }
        var c = prev[m]
        if (t[0] != w[0]) c += FIRST
        return c
    }

    /** Suggestions for the word being typed, best first, and the autocorrection if Lumi Keys is sure. */
    fun suggest(typed: String, learned: Set<String> = emptySet(), max: Int = 2, prev: String? = null, prev2: String? = null): Result {
        val t = typed.lowercase()
        val d = dict
        if (d == null) return Result(COMMON.filter { it.lowercase().startsWith(t) && it.lowercase() != t }.take(max), null)
        val p = prev?.lowercase(); val p2 = prev2?.lowercase()

        // Keep the best few candidates: score, index, whether it is a typo fix, and its cost.
        val keep = 6
        val scores = FloatArray(keep) { -1e9f }
        val idx = IntArray(keep) { -1 }
        val isFix = BooleanArray(keep)
        val costs = FloatArray(keep)
        fun offer(score: Float, i: Int, fix: Boolean, c: Float) {
            if (score <= scores[keep - 1]) return
            if (blockOffensive && d.lower[i] != t && bad(d.lower[i])) return
            var k = keep - 1
            while (k > 0 && scores[k - 1] < score) {
                scores[k] = scores[k - 1]; idx[k] = idx[k - 1]; isFix[k] = isFix[k - 1]; costs[k] = costs[k - 1]; k--
            }
            scores[k] = score; idx[k] = i; isFix[k] = fix; costs[k] = c
        }
        for (i in d.lower.indices) {
            val w = d.lower[i]
            if (w == t) continue
            if (w.length > t.length && w.startsWith(t) && w[t.length] != '\'') {
                offer(d.logf[i] - 1f - 0.15f * (w.length - t.length) + UserWords.boost(w, p, p2), i, false, 0f)
            } else if (t.length >= 2 && abs(w.length - t.length) <= 2) {
                val c = cost(t, w)
                if (c < NONE) offer(d.logf[i] - 4f * c + UserWords.boost(w, p, p2), i, true, c)
            }
        }
        // Your own words also complete: ones you kept after a correction, and ones you type often.
        for (w in learned + UserWords.completions(t, 3).filter { it !in d.freq }) if (w.length > t.length && w.startsWith(t)) {
            // Your own word, scored with how often you use it and whether it fits the words before it.
            val s = ln(5000f) - 1f - 0.15f * (w.length - t.length) + UserWords.boost(w, p, p2)
            if (s > scores[max - 1]) return finish(d, t, learned, scores, idx, isFix, costs, max, extra = w)
        }
        return finish(d, t, learned, scores, idx, isFix, costs, max, extra = null)
    }

    private fun finish(d: Dict, t: String, learned: Set<String>, scores: FloatArray, idx: IntArray, isFix: BooleanArray,
                       costs: FloatArray, max: Int, extra: String?): Result {
        val words = ArrayList<String>()
        if (extra != null) words.add(UserWords.form(extra))
        for (k in idx.indices) if (idx[k] >= 0 && words.size < max) words.add(d.forms[idx[k]])

        var auto: String? = null
        val best = idx[0]
        // Words you have typed a few times are yours: never corrected.
        if (extra == null && best >= 0 && isFix[0] && t.length >= 2 && t !in SLANG && t !in learned && UserWords.count(t) < 3) {
            val limit = if (t.length <= 4) 1f else if (t.length <= 7) 1.6f else 2f
            val margin = scores[0] - scores[1]
            // A typed word that is itself common (like "ill" or "its") is left alone.
            val typedIsWord = (d.freq[t] ?: 0) >= 0.01f * (d.freq[d.lower[best]] ?: 1)
            if (costs[0] <= limit && margin >= 0.5f && !typedIsWord) auto = d.forms[best]
        }
        return Result(words, auto)
    }

    /** How often [w] appears in the English list (0 if not a word there). */
    fun freqOf(w: String): Int = dict?.freq?.get(w.lowercase()) ?: 0

    /** Whether any dictionary word starts with [prefix] (lower case). Null while the dictionary is loading. */
    fun startsWord(prefix: String): Boolean? {
        val d = dict ?: return null
        var lo = 0; var hi = d.sorted.size
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (d.sorted[mid] < prefix) lo = mid + 1 else hi = mid }
        return lo < d.sorted.size && d.sorted[lo].startsWith(prefix)
    }

    /** Next-word guesses after [prev] (and [prev2] before it), padded with common words; "I" forms keep their capital. */
    fun predict(prev: String, prev2: String?, n: Int = 3): List<String> {
        val out = UserWords.predict(prev.lowercase(), prev2?.lowercase(), n + 2).filter { !offensive(it) }.take(n).toMutableList()
        for (w in listOf("the", "to", "and", "a", "you", "I")) if (out.size < n && w !in out) out.add(w)
        return out.map { if (it == "i" || it.startsWith("i'")) it.replaceFirstChar { c -> c.uppercaseChar() } else UserWords.form(it) }
    }

    /**
     * Glide typing candidates: dictionary words (letters only) whose first letter is in [first] and last letter in
     * [last], with their log frequency plus your own usage. Words with apostrophes come back without them
     * matched by letters ("dont" path finds "don't").
     */
    fun glideCandidates(first: Set<Char>, last: Set<Char>, prev: String?): List<Triple<String, String, Float>> {
        val d = dict ?: return emptyList()
        val out = ArrayList<Triple<String, String, Float>>()
        val p = prev?.lowercase()
        for (i in d.lower.indices) {
            val w = d.lower[i]
            val letters = if ('\'' in w) w.replace("'", "") else w
            if (letters.length < 2 || letters[0] !in first || letters[letters.length - 1] !in last) continue
            if (letters.any { it !in 'a'..'z' }) continue
            if (blockOffensive && bad(w)) continue
            out.add(Triple(d.forms[i], letters, d.logf[i] + UserWords.boost(w, p, null)))
        }
        return out
    }

    /** Gives [word] the capitals you typed in [typed]: "Wprking" -> "Working", "WPRKING" -> "WORKING". */
    fun matchCase(typed: String, word: String): String {
        if (word == "I" || word.startsWith("I'")) return word
        if (typed.length > 1 && typed.all { !it.isLetter() || it.isUpperCase() }) return word.uppercase()
        if (typed.firstOrNull()?.isUpperCase() == true) return word.replaceFirstChar { it.uppercaseChar() }
        return word
    }
}
