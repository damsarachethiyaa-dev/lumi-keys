package com.novakeys.app

/**
 * Sinhala typing: Singlish (phonetic: type "kohomadha", get "කොහොමද") and the standard Wijesekara layout.
 *
 * Singlish follows Helakuru's table (its Help screen), longest match first: a consonant takes the vowel sign that
 * follows it, or the hal (්) when no vowel follows; a vowel with no consonant before it is the full vowel letter.
 * t ට, th ත, d ඩ, dh ද; doubled h for the aspirated ones (thh ථ, dhh ධ, chh ඡ); capitals for the others
 * (N ණ, L ළ, T ඨ, D ඪ, J ඣ, S ෂ, B ඹ, G ඝ, P ඵ, A ඇ, E ඓ), q ද; z for the prenasal and rare letters (zga ඟ, zja ඦ, zda ඬ, zdha ඳ,
 * zka ඤ, zha ඥ); kru කෘ; x or zn ං, H ඃ, X ඞ; kya ක්‍ය but kYa ක්ය, kra ක්‍ර but kRa ක්ර.
 */
object Sinhala {
    private const val HAL = "්"
    private const val ZWJ = "‍"

    private val consonants = linkedMapOf(
        "chh" to "ඡ", "thh" to "ථ", "dhh" to "ධ", "zdh" to "ඳ",
        "kh" to "ඛ", "gh" to "ඝ", "ch" to "ච", "th" to "ත", "dh" to "ද", "ph" to "ඵ", "bh" to "භ", "sh" to "ශ",
        "Sh" to "ෂ", "zg" to "ඟ", "zj" to "ඦ", "zd" to "ඬ", "zk" to "ඤ", "zh" to "ඥ",
        "k" to "ක", "g" to "ග", "c" to "ච", "j" to "ජ", "J" to "ඣ", "t" to "ට", "T" to "ඨ", "d" to "ඩ", "D" to "ඪ",
        "n" to "න", "N" to "ණ", "p" to "ප", "b" to "බ", "B" to "ඹ", "m" to "ම", "y" to "ය", "Y" to "ය", "r" to "ර",
        "l" to "ල", "L" to "ළ", "w" to "ව", "v" to "ව", "s" to "ස", "S" to "ෂ", "h" to "හ", "f" to "ෆ", "q" to "ද",
        "z" to "ස",
        // Capitals Helakuru gives no letter of their own type the plain one.
        "K" to "ක", "G" to "ඝ", "C" to "ච", "P" to "ඵ", "M" to "ම", "W" to "ව", "V" to "ව", "F" to "ෆ", "Q" to "ද",
        "Z" to "ස")

    /** Vowel: (sign after a consonant, letter when on its own). "a" has no sign. */
    private val vowels = linkedMapOf(
        "aee" to ("ෑ" to "ඈ"), "Aa" to ("ෑ" to "ඈ"), "AA" to ("ෑ" to "ඈ"), "aa" to ("ා" to "ආ"), "ae" to ("ැ" to "ඇ"),
        "A" to ("ැ" to "ඇ"), "ai" to ("ෛ" to "ඓ"), "au" to ("ෞ" to "ඖ"), "ou" to ("ෞ" to "ඖ"), "ii" to ("ී" to "ඊ"),
        "ee" to ("ේ" to "ඒ"), "uu" to ("ූ" to "ඌ"), "oo" to ("ෝ" to "ඕ"), "I" to ("ී" to "ඊ"), "E" to ("ෛ" to "ඓ"),
        "U" to ("ු" to "උ"), "O" to ("ො" to "ඔ"),
        "a" to ("" to "අ"), "i" to ("ි" to "ඉ"), "u" to ("ු" to "උ"), "e" to ("ෙ" to "එ"), "o" to ("ො" to "ඔ"))

    /** Marks that stand alone: x or zn ං, H ඃ, X ඞ. */
    private val marks = linkedMapOf("zn" to "ං", "x" to "ං", "H" to "ඃ", "X" to "ඞ")

    private fun match(map: Map<String, *>, s: String, i: Int): String? {
        for (len in 3 downTo 1) {
            if (i + len > s.length) continue
            val k = s.substring(i, i + len)
            if (map.containsKey(k)) return k
        }
        return null
    }

    /** Singlish (Latin letters) to Sinhala. */
    fun fromSinglish(latin: String): String {
        val out = StringBuilder()
        var i = 0
        // After a consonant: its vowel sign, kru කෘ / kruu කෲ, or the hal.
        fun afterConsonant() {
            when {
                latin.startsWith("ruu", i) -> { out.append("ෲ"); i += 3 }
                latin.startsWith("ru", i) -> { out.append("ෘ"); i += 2 }
                else -> {
                    val vk = match(vowels, latin, i)
                    if (vk != null) { out.append(vowels.getValue(vk).first); i += vk.length } else out.append(HAL)
                }
            }
        }
        while (i < latin.length) {
            val mk = match(marks, latin, i)
            // None of x, H, X is a letter key, and "zn" wins over z (ස) because it is longer.
            if (mk != null) {
                out.append(marks.getValue(mk)); i += mk.length; continue
            }
            if (latin[i] == 'R') {
                // Straight after a consonant, R is ර without the joiner (kRa ක්ර); on its own it is ඍ, Ru ඎ.
                if (out.endsWith(HAL)) { out.append("ර"); i++; afterConsonant() }
                else if (latin.startsWith("Ru", i)) { out.append("ඎ"); i += 2 }
                else { out.append("ඍ"); i++ }
                continue
            }
            val ck = match(consonants, latin, i)
            if (ck != null) {
                val base = consonants.getValue(ck)
                // y or r straight after a consonant with hal joins it: ක්‍ය, ප්‍ර (Y and R do not).
                if ((ck == "y" || ck == "r") && out.endsWith(HAL)) out.append(ZWJ)
                out.append(base)
                i += ck.length
                afterConsonant()
                continue
            }
            val vk = match(vowels, latin, i)
            if (vk != null) { out.append(vowels.getValue(vk).second); i += vk.length; continue }
            out.append(latin[i]); i++
        }
        return out.toString()
    }

    /** Other likely readings of what you typed, for the suggestion row (d/dh, t/th, a long final a, N and L). */
    fun variants(latin: String): List<String> {
        val main = fromSinglish(latin)
        val out = LinkedHashSet<String>()
        fun add(s: String) { val c = fromSinglish(s); if (c != main) out.add(c) }
        if (latin.endsWith("a") && !latin.endsWith("aa")) add(latin + "a")
        // Helakuru: d ඩ, dh ද; t ට, th ත. People mix them up, so offer the other one.
        add(latin.replace(Regex("(?<!z)d(?!h)"), "dh").replace(Regex("t(?!h)"), "th"))
        add(latin.replace(Regex("(?<!z)dh(?!h)"), "d").replace(Regex("th(?!h)"), "t"))
        add(latin.replace('n', 'N').replace('l', 'L'))
        return out.toList()
    }

    // ---- Wijesekara (SLS 1134), the standard Sinhala typewriter layout ----
    val wijeRows = listOf(
        listOf("ු", "අ", "ැ", "ර", "එ", "හ", "ම", "ස", "ද", "ච"),
        listOf("්", "ි", "ා", "ෙ", "ට", "ය", "ව", "න", "ක", "ත"),
        listOf("ං", "ජ", "ඩ", "ඉ", "බ", "ප", "ල", "ග"))
    val wijeShiftRows = listOf(
        listOf("ූ", "උ", "ෑ", "ඍ", "ඔ", "ශ", "ඹ", "ෂ", "ධ", "ඡ"),
        listOf("ෟ", "ී", "ෘ", "ෆ", "ඨ", "්‍ය", "ළු", "ණ", "ඛ", "ථ"),
        listOf("ඞ", "ඣ", "ඪ", "ඊ", "භ", "ඵ", "ළ", "ඝ"))

    /** Kombuva (ෙ) is typed before its consonant on Wijesekara; these join it with a sign typed after. */
    val kombuJoins = mapOf("ා" to "ො", "්" to "ේ", "ෟ" to "ෞ")

    /** Vowel signs and marks: shown on a dotted circle so they are readable on the key. */
    fun isSign(s: String) = s.isNotEmpty() && Character.getType(s[0]).let {
        it == Character.NON_SPACING_MARK.toInt() || it == Character.COMBINING_SPACING_MARK.toInt()
    }
    fun isConsonant(s: String) = s.length == 1 && s[0] in 'ක'..'ෆ'
}
