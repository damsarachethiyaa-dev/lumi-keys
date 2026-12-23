package com.novakeys.app

import android.content.Context
import java.io.File
import kotlin.math.ln

/**
 * What you type, learned on the phone only: how often you use each word, which word you tend to type after
 * which (and after which two words), and how you write names ("Kasun", not "kasun"). Used to rank suggestions,
 * to stop correcting your own words, and to guess the next word. Never learned in password or private boxes.
 * Stored in the app's private files; nothing is sent anywhere.
 */
object UserWords {
    private const val FILE = "lumi_user_words.txt"
    private val uni = HashMap<String, Int>()
    private val bi = HashMap<String, HashMap<String, Int>>()
    /** Three-word phrases: "see|you" -> {"soon": 4, "tomorrow": 2}. */
    private val tri = HashMap<String, HashMap<String, Int>>()
    /** How you write words that are not all lower case, mostly names: "kasun" -> "Kasun". */
    private val forms = HashMap<String, String>()
    @Volatile private var loaded = false
    private var dirty = 0

    /** Common next words, so predictions work before anything is learned. Most likely first. */
    private val STARTER: Map<String, List<String>> = """
        i:am,have,will,don't,think,love,was,can,just,miss
        i'm:not,so,going,sorry,just,here,fine,good,at,home
        you:are,can,have,know,want,too,guys,and,look,doing
        are:you,we,they,there,not,going,so,the,doing,coming
        how:are,about,much,was,many,do,is,long,did,can
        what:are,is,do,time,about,the,a,happened,you,did
        where:are,is,do,did,you,the,were,can,have,should
        when:are,is,you,do,will,i,we,did,can,the
        why:are,is,do,did,not,would,you,don't,i,the
        who:is,are,was,did,you,knows,cares,said,the,else
        is:it,that,the,a,not,there,this,so,he,she
        it:is,was,will,would,doesn't,looks,sounds,makes,has,can
        it's:not,a,so,the,ok,okay,fine,been,just,good
        that's:so,a,the,what,why,it,good,great,right,fine
        thank:you,god,goodness,u
        thanks:for,so,a,again,babe,man,bro,u,dear,anyway
        good:morning,night,luck,to,job,idea,day,afternoon,evening,one
        see:you,u,it,the,what,if,ya,that,them,this
        let:me,us,it,go,her,him,them,you,know
        let's:go,do,see,get,talk,meet,just,try,eat,start
        do:you,it,not,that,we,they,the,this,something,i
        don't:know,worry,have,want,think,like,be,forget,care,need
        can:you,i,we,be,not,do,see,get,help,go
        can't:wait,believe,sleep,be,do,find,go,stop,see,help
        will:be,you,do,see,have,not,send,try,go,call
        want:to,you,me,it,some,a,this,that,the,more
        going:to,on,out,home,back,for,there,well,crazy,through
        have:a,to,you,been,the,fun,it,no,an,any
        miss:you,u,me,her,him,it,that,them,this,our
        love:you,u,it,this,that,the,your,to,him,her
        on:the,my,it,a,your,time,me,our,that,this
        in:the,a,my,your,bed,love,class,time,this,an
        at:home,the,work,school,night,all,least,my,first,it
        to:the,be,me,you,do,go,get,see,make,have
        of:the,my,course,your,it,a,them,us,this,that
        for:the,you,me,a,your,my,it,that,now,sure
        with:you,me,the,my,your,it,her,him,them,us
        are you:ok,okay,sure,free,there,home,coming,going,doing,serious
        how are:you,u,things,we,they,ya,your,the
        what are:you,we,they,u,your,the,doing
        i am:so,not,going,sorry,here,fine,good,at,home,a
        good morning:babe,my,love,dear,everyone,to,beautiful,sweetheart
        good night:babe,my,love,dear,sweet,everyone,sleep,and
        see you:soon,later,tomorrow,tonight,then,there,again,at,in,next
        i love:you,u,it,this,that,your,how,the,my,to
        i miss:you,u,your,it,that,the,my,talking,her,him
        thank you:so,for,very,babe,dear,my,too,again,all,sir
        on my:way,own,phone,mind,side,god,end,own
        talk to:you,u,me,her,him,them,the,your
        happy:birthday,new,to,for,anniversary,holidays,valentine's
        happy birthday:to,my,dear,babe,brother,sister,mom,dad,love,bro
        hope:you,u,it,so,that,to,your,we,everything,all
        hope you:are,have,had,feel,get,like,enjoy,doing,slept,can
    """.trimIndent().lines().filter { ':' in it }.associate { line ->
        val (k, v) = line.split(':', limit = 2)
        k.trim() to v.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    }

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val f = File(ctx.applicationContext.filesDir, FILE)
        if (!f.exists()) return
        runCatching {
            synchronized(this) { f.forEachLine { line ->
                val p = line.split('\t')
                when {
                    p.size == 3 && p[0] == "u" -> uni[p[1]] = p[2].toIntOrNull() ?: 0
                    p.size == 4 && p[0] == "b" -> bi.getOrPut(p[1]) { HashMap() }[p[2]] = p[3].toIntOrNull() ?: 0
                    p.size == 4 && p[0] == "t" -> tri.getOrPut(p[1]) { HashMap() }[p[2]] = p[3].toIntOrNull() ?: 0
                    p.size == 3 && p[0] == "f" -> forms[p[1]] = p[2]
                }
            } }
        }
    }

    fun save(ctx: Context) {
        if (dirty == 0) return
        dirty = 0
        val lines = ArrayList<String>()
        synchronized(this) {
            // Keep the file small: your 5000 most used words and the 20 most common follow-ups of each.
            uni.entries.sortedByDescending { it.value }.take(5000).forEach { lines.add("u\t${it.key}\t${it.value}") }
            for ((a, m) in bi) m.entries.sortedByDescending { it.value }.take(20).forEach { lines.add("b\t$a\t${it.key}\t${it.value}") }
            // Phrases: the 4000 most used two-word starts, and their 10 most common next words.
            tri.entries.sortedByDescending { e -> e.value.values.sum() }.take(4000).forEach { (a, m) ->
                m.entries.sortedByDescending { it.value }.take(10).forEach { lines.add("t\t$a\t${it.key}\t${it.value}") }
            }
            forms.forEach { (k, v) -> lines.add("f\t$k\t$v") }
        }
        val dir = ctx.applicationContext.filesDir
        Thread { runCatching { File(dir, "$FILE.tmp").apply { writeText(lines.joinToString("\n")); renameTo(File(dir, FILE)) } } }.start()
    }

    /**
     * Remembers that you typed [word], after [prev] (and [prev2] before that). [asWritten] is how you wrote it when
     * the capital was your choice (not the start of a sentence), so names keep their capital in suggestions.
     */
    fun note(ctx: Context, prev: String?, word: String, prev2: String? = null, asWritten: String? = null) {
        val w = word.lowercase().trim('\'')
        // Letters and apostrophes, or Sinhala (whose vowel signs are not "letters" to Java).
        if (w.isEmpty() || w.any { !it.isLetter() && it != '\'' && it !in '඀'..'෿' && it != '‍' } || w.length > 30) return
        synchronized(this) {
            uni[w] = (uni[w] ?: 0) + 1
            val p = prev?.lowercase()?.trim('\'')
            if (!p.isNullOrEmpty()) { val m = bi.getOrPut(p) { HashMap() }; m[w] = (m[w] ?: 0) + 1 }
            val p2 = prev2?.lowercase()?.trim('\'')
            if (!p.isNullOrEmpty() && !p2.isNullOrEmpty()) { val m = tri.getOrPut("$p2|$p") { HashMap() }; m[w] = (m[w] ?: 0) + 1 }
            if (asWritten != null && asWritten != w && asWritten.lowercase() == w) forms[w] = asWritten
        }
        if (++dirty >= 8) save(ctx)
    }

    /** How you write [word] (a lower-case word): "kasun" -> "Kasun" if that is how you type it. */
    fun form(word: String): String = synchronized(this) { forms[word] } ?: word

    /** Forgets everything learned from your typing. */
    fun clear(ctx: Context) {
        synchronized(this) { uni.clear(); bi.clear(); tri.clear(); forms.clear() }
        dirty = 0
        File(ctx.applicationContext.filesDir, FILE).delete()
    }

    /** Sinhala words you have typed, with how often. */
    fun sinhalaWords(): List<Pair<String, Int>> = synchronized(this) {
        uni.entries.filter { e -> e.key.isNotEmpty() && e.key[0] in '඀'..'෿' }.map { it.key to it.value }
    }

    fun count(word: String) = synchronized(this) { uni[word.lowercase()] ?: 0 }

    /** Extra score for [word] (lower case) from how often you use it and whether it often follows [prev]. */
    fun boost(word: String, prev: String?, prev2: String?): Float = synchronized(this) {
        var b = 0f
        val c = uni[word] ?: 0
        if (c > 0) b += 0.8f * ln(1f + c)
        if (prev != null) {
            if (prev2 != null) { val tc = tri["$prev2|$prev"]?.get(word) ?: 0; if (tc > 0) b += 2f + 0.6f * ln(1f + tc) }
            val u = bi[prev]?.get(word) ?: 0
            if (u > 0) b += 1.5f + 0.5f * ln(1f + u)
            if (prev2 != null && STARTER["$prev2 $prev"]?.contains(word) == true) b += 2f
            else if (STARTER[prev]?.contains(word) == true) b += 1.2f
        }
        b
    }

    /** Your own words (typed at least twice) that start with [prefix], most used first. */
    fun completions(prefix: String, n: Int): List<String> = synchronized(this) {
        uni.entries.filter { it.value >= 2 && it.key.length > prefix.length && it.key.startsWith(prefix) }
            .sortedByDescending { it.value }.take(n).map { it.key }
    }

    /** Likely next words after [prev] (and the word before it, [prev2]), best first. */
    fun predict(prev: String, prev2: String?, n: Int): List<String> {
        val score = HashMap<String, Float>()
        synchronized(this) {
            if (prev2 != null) tri["$prev2|$prev"]?.forEach { (w, c) -> score[w] = (score[w] ?: 0f) + 4f + ln(c.toFloat()) }
            bi[prev]?.forEach { (w, c) -> score[w] = (score[w] ?: 0f) + 3f + ln(c.toFloat()) }
        }
        if (prev2 != null) STARTER["$prev2 $prev"]?.forEachIndexed { i, w -> score[w] = (score[w] ?: 0f) + 2.6f - 0.15f * i }
        STARTER[prev]?.forEachIndexed { i, w -> score[w] = (score[w] ?: 0f) + 2f - 0.15f * i }
        return score.entries.sortedByDescending { it.value }.take(n).map { it.key }
    }
}
