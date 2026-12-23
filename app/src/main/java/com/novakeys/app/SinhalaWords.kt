package com.novakeys.app

import android.content.Context
import kotlin.math.ln

/**
 * Sinhala word suggestions for Singlish typing, and the choice between English and Sinhala for each word.
 *
 * Every Sinhala word gets one or more loose Latin spellings ("කොහොමද" -> "kohomada", "නැහැ" -> "naha" and "nehe"),
 * and what you type is loosened the same way (th -> t, dh -> d, aa -> a, ee -> e, v -> w, ai -> ayi), so the many
 * ways people spell Singlish all find the same word. Words come from assets/si_words.txt plus every Sinhala word
 * you type (UserWords).
 */
object SinhalaWords {
    class Cand(val word: String, val exact: Boolean, val freq: Int, val score: Float)
    /** What space puts in, and the choices for the suggestion row (default first). */
    class Mixed(val default: String, val defaultIsSinhala: Boolean, val choices: List<String>)

    private class Entry(val word: String, val keys: List<String>, val freq: Int)
    @Volatile private var entries: List<Entry> = emptyList()
    private val keyCache = HashMap<String, List<String>>()

    fun load(ctx: Context) {
        if (entries.isNotEmpty()) return
        runCatching {
            val list = ArrayList<Entry>()
            ctx.applicationContext.assets.open("si_words.txt").bufferedReader(Charsets.UTF_8).useLines { lines ->
                for (line in lines) {
                    val sp = line.lastIndexOf(' ')
                    if (sp <= 0) continue
                    val w = line.substring(0, sp).trim()
                    list.add(Entry(w, keys(w), line.substring(sp + 1).trim().toIntOrNull() ?: 1))
                }
            }
            entries = list
        }
    }

    private val cons = mapOf('ක' to "k", 'ඛ' to "k", 'ග' to "g", 'ඝ' to "g", 'ඞ' to "n", 'ඟ' to "ng", 'ච' to "c", 'ඡ' to "c",
        'ජ' to "j", 'ඣ' to "j", 'ඤ' to "ny", 'ඥ' to "gn", 'ට' to "t", 'ඨ' to "t", 'ඩ' to "d", 'ඪ' to "d", 'ණ' to "n", 'ඬ' to "nd",
        'ත' to "t", 'ථ' to "t", 'ද' to "d", 'ධ' to "d", 'න' to "n", 'ඳ' to "nd", 'ප' to "p", 'ඵ' to "p", 'බ' to "b", 'භ' to "b",
        'ම' to "m", 'ඹ' to "mb", 'ය' to "y", 'ර' to "r", 'ල' to "l", 'ව' to "w", 'ශ' to "s", 'ෂ' to "s", 'ස' to "s", 'හ' to "h",
        'ළ' to "l", 'ෆ' to "f")
    // ැ ෑ ඇ ඈ are written both "a" and "e" in Singlish (නැහැ: "naha", "nehe"), so they give two spellings.
    private val signs = mapOf('ා' to listOf("a"), 'ැ' to listOf("a", "e"), 'ෑ' to listOf("a", "e"), 'ි' to listOf("i"),
        'ී' to listOf("i"), 'ු' to listOf("u"), 'ූ' to listOf("u"), 'ෘ' to listOf("ru"), 'ෙ' to listOf("e"), 'ේ' to listOf("e"),
        'ෛ' to listOf("ai"), 'ො' to listOf("o"), 'ෝ' to listOf("o"), 'ෞ' to listOf("au"), 'ෟ' to listOf("lu"))
    private val vowels = mapOf('අ' to listOf("a"), 'ආ' to listOf("a"), 'ඇ' to listOf("a", "e"), 'ඈ' to listOf("a", "e"),
        'ඉ' to listOf("i"), 'ඊ' to listOf("i"), 'උ' to listOf("u"), 'ඌ' to listOf("u"), 'ඍ' to listOf("ru"), 'එ' to listOf("e"),
        'ඒ' to listOf("e"), 'ඓ' to listOf("ai"), 'ඔ' to listOf("o"), 'ඕ' to listOf("o"), 'ඖ' to listOf("au"))

    /** Loose Latin spellings of a Sinhala word (at most 4). */
    fun keys(word: String): List<String> = synchronized(keyCache) { keyCache[word] } ?: run {
        var outs = listOf("")
        fun add(opts: List<String>) { outs = outs.flatMap { o -> opts.map { o + it } }.take(4) }
        var i = 0
        while (i < word.length) {
            val ch = word[i]
            val c = cons[ch]
            when {
                c != null -> {
                    // Prenasal letters are typed both ways: හොඳ "honda" and "hoda".
                    add(when (ch) { 'ඳ', 'ඬ' -> listOf("nd", "d"); 'ඟ' -> listOf("ng", "g"); 'ඹ' -> listOf("mb", "b"); else -> listOf(c) })
                    val next = word.getOrNull(i + 1)
                    when {
                        next == '්' -> { i++; if (word.getOrNull(i + 1) == '‍') i++ }
                        next != null && signs.containsKey(next) -> { add(signs.getValue(next)); i++ }
                        else -> add(listOf("a"))
                    }
                }
                vowels.containsKey(ch) -> add(vowels.getValue(ch))
                ch == 'ං' -> add(listOf("n"))
                ch == 'ඃ' -> add(listOf("h"))
            }
            i++
        }
        val k = outs.distinct()
        synchronized(keyCache) { keyCache[word] = k }
        k
    }

    /** What you typed, loosened the same way as [keys]. */
    fun loose(latin: String): String {
        // Helakuru's z letters first (zdh ඳ, zga ඟ, zka ඤ, zha ඥ), and the doubled-h aspirates (thh ථ).
        var s = latin
        for ((a, b) in listOf("zdh" to "nd", "zd" to "nd", "zg" to "ng", "zj" to "j", "zk" to "ny", "zh" to "gn", "zn" to "n",
            "B" to "mb")) s = s.replace(a, b)
        s = s.lowercase()
        for ((a, b) in listOf("thh" to "t", "dhh" to "d", "chh" to "c", "th" to "t", "dh" to "d", "kh" to "k", "gh" to "g", "ph" to "p", "bh" to "b", "ch" to "c",
            "sh" to "s", "jh" to "j", "aa" to "a", "ae" to "a", "ee" to "e", "ii" to "i", "oo" to "o", "uu" to "u",
            "v" to "w", "q" to "d", "z" to "s", "x" to "n")) s = s.replace(a, b)
        return s.replace("ai", "ayi")
    }

    /** Sinhala words for what you typed: exact spellings first, then words it starts. */
    fun suggest(latin: String, n: Int = 3): List<Cand> {
        val t = loose(latin)
        if (t.isEmpty()) return emptyList()
        val all = ArrayList<Entry>(entries)
        for ((w, c) in UserWords.sinhalaWords()) if (all.none { it.word == w }) all.add(Entry(w, keys(w), 2000 + 500 * c))
        val out = ArrayList<Cand>()
        for (e in all) {
            var best: Cand? = null
            for (k in e.keys) {
                val exact = k == t
                if (!exact && !(t.length >= 2 && k.startsWith(t))) continue
                val s = ln(e.freq.toFloat()) + UserWords.boost(e.word, null, null) + if (exact) 3f else -0.45f * (k.length - t.length)
                if (best == null || s > best.score) best = Cand(e.word, exact, e.freq, s)
            }
            best?.let { out.add(it) }
        }
        return out.sortedByDescending { it.score }.take(n)
    }

    /** Wijesekara: Sinhala words that start with the Sinhala letters typed so far, most common first. */
    fun complete(prefix: String, n: Int = 3): List<String> {
        if (prefix.isEmpty()) return emptyList()
        val all = entries.map { it.word to it.freq } + UserWords.sinhalaWords().map { it.first to 2000 + 500 * it.second }
        return all.filter { it.first.startsWith(prefix) && it.first != prefix }.sortedByDescending { it.second }
            .map { it.first }.distinct().take(n)
    }

    /**
     * English or Sinhala for this word. A common English word stays English unless a common Sinhala word is spelled the
     * same way; the language of the word before it tips close calls. [prevScript]: 0 none, 1 English, 2 Sinhala.
     */
    fun mixed(latin: String, prevScript: Int): Mixed {
        val si = suggest(latin, 3)
        val translit = Sinhala.fromSinglish(latin)
        val eFreq = Words.freqOf(latin.lowercase())
        val siExact = si.firstOrNull { it.exact }
        var eScore = if (eFreq > 0) ln(eFreq / 2.87e7).toFloat() else -99f
        var sScore = if (siExact != null) ln(siExact.freq / 2.0e5).toFloat() else -12f
        when (prevScript) { 2 -> sScore += 1.5f; 1 -> eScore += 1.5f }
        val siBest = siExact?.word ?: translit
        val englishFirst = eScore > sScore
        val english = if (eFreq > 0) latin else Words.suggest(latin, max = 1).words.firstOrNull() ?: latin
        val otherSi = si.map { it.word }.filter { it != siBest } + translit
        val choices = (if (englishFirst) listOf(latin, siBest) + otherSi else listOf(siBest, english) + otherSi).distinct().take(3)
        return Mixed(if (englishFirst) latin else siBest, !englishFirst, choices)
    }
}
