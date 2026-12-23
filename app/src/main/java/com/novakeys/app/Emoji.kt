package com.novakeys.app

/** Emoji for the picker, by category. The first entry of each category is its tab icon. */
object Emoji {
    class Category(val icon: String, val name: String, val items: List<String>)

    private fun split(s: String): List<String> {
        // Emoji can be several code points (skin tones, joiners, flags); entries are separated by spaces.
        return s.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    }

    /** Text faces for the :-) tab. */
    val emoticons = listOf(":-)", ":)", ";)", ":D", "XD", ":P", ":(", ":'(", "<3", ":O", ":/", "-_-", "^_^", "^^",
        ">_<", "T_T", "o_O", "UwU", "OwO", "xD", "¯\\_(ツ)_/¯", "(╯°□°)╯︵ ┻━┻", "┬─┬ノ( º _ ºノ)", "( ͡° ͜ʖ ͡°)",
        "ʕ•ᴥ•ʔ", "(づ｡◕‿‿◕｡)づ", "♥‿♥", "(ಥ﹏ಥ)", "(¬‿¬)", "ヽ(•‿•)ノ", "(⌐■_■)", "(｡♥‿♥｡)", "(✿◠‿◠)",
        "(ﾉ◕ヮ◕)ﾉ*:･ﾟ✧", "(っ˘ω˘ς)", "(•_•)", "( ˘ ³˘)♥", "(ง •̀_•́)ง", "(*^▽^*)", "(ᵔᴥᵔ)")

    // Unicode names of each emoji ("SMILING FACE WITH HEART-SHAPED EYES"), for search. Built on first search.
    private val names by lazy {
        val all = categories.flatMap { it.items }.distinct()
        all.associateWith { e ->
            val sb = StringBuilder(); var i = 0
            while (i < e.length) {
                val cp = e.codePointAt(i)
                Character.getName(cp)?.let { if (!it.startsWith("VARIATION") && !it.startsWith("ZERO WIDTH")) sb.append(it).append(' ') }
                i += Character.charCount(cp)
            }
            sb.toString().lowercase()
        }
    }
    /**
     * Everyday words people search with, beyond the official names: feelings, slang, and a few Singlish words
     * (adare, hinaa, dukai...). One line per emoji: the emoji, then its words.
     */
    private val keywords: Map<String, List<String>> by lazy {
        """
        😀 happy smile grin glad yay good
        😃 happy smile joy yay excited
        😄 happy smile laugh joy haha
        😁 grin happy teeth cheese smile
        😆 laugh haha lol xd happy
        😅 sweat nervous phew awkward relief haha
        🤣 rofl lmao lol laugh funny haha dying hinaa
        😂 lol laugh crying funny haha joy tears lmao hinaa hina
        🙂 smile ok fine slight
        🙃 upside sarcasm silly irony
        😉 wink flirt joke kidding
        😊 blush happy shy smile cute sweet
        😇 angel innocent halo good blessed
        🥰 love adore hearts crush inlove cute adare
        😍 love heart eyes crush wow beautiful adare
        🤩 star wow amazing excited starstruck
        😘 kiss love muah xoxo adare
        😚 kiss love
        😋 yum tasty delicious food hungry rasai
        😛 tongue silly playful
        😜 wink tongue crazy silly playful
        🤪 crazy silly wild goofy
        😝 tongue silly yuck
        🤑 money rich cash dollar salli
        🤗 hug hugs warm thanks
        🤭 oops giggle shy secret
        🤫 shh quiet secret silence
        🤔 think hmm thinking wonder question
        🤐 zip quiet secret silent
        🤨 suspicious doubt hmm really sure
        😐 neutral meh blank
        😑 expressionless annoyed meh
        😶 speechless silent quiet
        😏 smirk sly flirt
        😒 unamused annoyed bored meh
        🙄 eyeroll whatever annoyed bored
        😬 grimace awkward yikes nervous
        😮‍💨 sigh exhale relief tired
        😌 relieved calm peace content
        😔 sad pensive down disappointed dukai
        😪 sleepy tired
        🤤 drool hungry want
        😴 sleep sleeping tired night zzz nidi nidimathai
        😷 sick mask ill covid
        🤒 sick fever ill thermometer
        🤕 hurt injured bandage
        🤢 sick nausea gross yuck
        🤮 vomit sick gross puke
        🤧 sneeze cold sick flu
        🥵 hot heat sweat
        🥶 cold freezing ice
        🥴 dizzy drunk woozy
        😵 dizzy dead shocked
        🤯 mindblown shocked wow explode
        🤠 cowboy yeehaw
        🥳 party celebrate birthday bday congrats yay
        😎 cool sunglasses chill swag
        🤓 nerd geek smart glasses
        🧐 monocle curious inspect
        😕 confused unsure
        😟 worried concerned
        🙁 sad frown
        ☹️ sad frown unhappy dukai
        😮 wow surprised oh shocked
        😲 shocked astonished wow
        😳 flushed embarrassed shocked omg
        🥺 please puppy beg cute pleading sad aney
        🥹 touched grateful tears emotional
        😨 scared fearful afraid
        😰 anxious worried sweat
        😥 sad relieved disappointed
        😢 sad cry tear crying upset dukai
        😭 cry crying sob sad tears upset dukai
        😱 scream shocked scared omg horror
        😖 confounded frustrated
        😣 persevere struggle
        😞 disappointed sad down
        😓 sweat tired hard
        😩 weary tired ugh
        😫 tired exhausted ugh
        🥱 yawn bored tired sleepy
        😤 triumph angry huff proud
        😡 angry mad rage furious tharaha
        😠 angry mad annoyed tharaha
        🤬 swearing angry curse rage
        😈 devil evil naughty mischief
        💀 dead skull dying lmao
        💩 poop shit crap
        🤡 clown joke fool
        👻 ghost boo halloween spooky holman
        👽 alien ufo
        🤖 robot bot ai
        🙈 monkey shy oops
        🙉 monkey hear
        🙊 monkey oops secret
        👋 hi hello bye wave hey
        👌 ok okay perfect fine nice
        🤌 italian what chef
        ✌️ peace victory two
        🤞 fingers crossed luck hope
        🤟 love
        🤘 rock metal
        🤙 call shaka chill
        👈 left point
        👉 right point
        👆 up point
        👇 down point
        ☝️ one up point wait
        👍 like yes ok good thumbs agree approve hari
        👎 dislike no bad thumbs down
        ✊ fist power
        👊 punch fist bump
        👏 clap applause bravo congrats well done
        🙌 praise yay celebrate hooray
        🫶 heart hands love
        🤝 handshake deal agree
        🙏 pray please thanks thank thx ty hope bless namaste sthuthi
        💪 strong muscle power gym flex
        🧠 brain smart think
        👀 eyes look see watching
        👶 baby
        🤦 facepalm ugh
        🤷 shrug idk dunno whatever
        🙋 raise hand hi me
        🙇 bow sorry thanks
        💃 dance party
        🕺 dance party disco
        ❤️ love heart red adare like
        🧡 orange heart love
        💛 yellow heart love friendship
        💚 green heart love
        💙 blue heart love
        💜 purple heart love
        🖤 black heart love dark
        🤍 white heart love
        🤎 brown heart love
        🩷 pink heart love
        💔 broken heart sad breakup heartbreak
        ❤️‍🔥 heart fire passion love
        ❤️‍🩹 healing heart mend
        💕 love hearts two
        💞 love hearts
        💓 love heartbeat
        💗 love growing heart
        💖 love sparkle heart
        💘 love cupid arrow
        💝 love gift heart
        💋 kiss lips love
        💯 hundred perfect 100 score real
        💢 anger angry
        💥 boom explosion bang
        💫 dizzy star
        💦 sweat water splash
        💨 dash wind fast
        💬 speech chat message
        💭 thought think
        💤 sleep zzz tired
        🌹 rose love flower romantic
        🥀 wilted sad rose
        💐 bouquet flowers gift
        🌸 cherry blossom flower spring
        💍 ring marry engagement wedding
        🎁 gift present birthday bday
        🍫 chocolate sweet
        🐶 dog puppy pet
        🐱 cat kitty pet
        🐵 monkey
        🦁 lion
        🐯 tiger
        🐘 elephant aliya
        🦋 butterfly
        🐍 snake
        🌞 sun sunny morning
        🌙 moon night
        ⭐ star
        🌟 star glow shine
        ✨ sparkles magic shine new
        ⚡ lightning electric power zap
        🔥 fire hot lit flame awesome
        🌈 rainbow pride
        ☀️ sun sunny weather
        🌧️ rain rainy weather wahinawa
        ❄️ snow cold winter
        🌊 wave ocean sea beach
        🍕 pizza food
        🍔 burger food
        🍟 fries food
        🍛 curry rice food bath kaema
        🍚 rice food bath
        🍜 noodles ramen food
        🍰 cake sweet dessert
        🎂 birthday bday cake party
        ☕ coffee tea morning
        🍵 tea
        🍺 beer drink
        🍻 cheers beers drink
        🥂 cheers celebrate toast champagne
        ⚽ football soccer
        🏏 cricket
        🏆 trophy win champion winner
        🎉 party celebrate congrats tada yay birthday bday
        🎊 confetti party celebrate
        🎈 balloon party birthday
        🎵 music note song
        🎶 music notes song
        🎮 game gaming
        🚗 car drive
        ✈️ plane flight travel trip
        🏠 home house gedara
        📱 phone mobile call
        💻 laptop computer work
        📞 call phone
        💰 money bag rich salli
        💵 money cash dollar salli
        💸 money spend flying
        📝 note write memo
        ⏰ alarm clock time wake
        🔑 key
        💊 pill medicine
        ✅ yes done check correct ok
        ❌ no wrong cross cancel
        ❓ question what
        ❗ exclamation important
        ⚠️ warning careful
        🚫 no forbidden prohibited
        🆗 ok okay
        🆒 cool
        🆕 new
        👑 crown king queen
        """.trimIndent().lines().mapNotNull { line ->
            val parts = line.trim().split(Regex("\\s+"))
            if (parts.size < 2) null else parts[0] to parts.drop(1)
        }.groupBy({ it.first }, { it.second }).mapValues { (_, v) -> v.flatten().distinct() }
    }

    private val stopWords = setOf("i", "a", "an", "the", "my", "me", "you", "your", "of", "to", "is", "and", "face", "with")

    /** Popularity: the order emoji appear in the picker (smileys and hearts first). */
    private val rank by lazy { categories.flatMap { it.items }.distinct().withIndex().associate { it.value to it.index } }

    /** One letter wrong, missing, extra, or two letters swapped. */
    private fun close(a: String, b: String): Boolean {
        if (kotlin.math.abs(a.length - b.length) > 1) return false
        if (a.length == b.length) {
            // A wrong letter only counts in longer words, so "fire" does not find "fine".
            if (a.length < 5) return false
            val diff = a.indices.filter { a[it] != b[it] }
            return diff.size == 1 || (diff.size == 2 && diff[1] == diff[0] + 1 && a[diff[0]] == b[diff[1]] && a[diff[1]] == b[diff[0]])
        }
        val (s, l) = if (a.length < b.length) a to b else b to a
        var i = 0; var j = 0; var skipped = false
        while (i < s.length && j < l.length) {
            if (s[i] == l[j]) { i++; j++ } else if (!skipped) { skipped = true; j++ } else return false
        }
        return true
    }

    /** How well one search word fits one emoji's words; 0 if not at all. */
    private fun wordScore(q: String, kws: List<String>, nameWords: List<String>): Float {
        var best = 0f
        for (k in kws) best = maxOf(best, when {
            k == q -> 10f
            k.startsWith(q) -> 7f - 0.15f * (k.length - q.length)
            q.length >= 4 && close(q, k) -> 5f
            q.length >= 3 && k.contains(q) -> 2.5f
            else -> 0f
        })
        for (n in nameWords) best = maxOf(best, when {
            n == q -> 6f
            n.startsWith(q) -> 4f - 0.1f * (n.length - q.length)
            q.length >= 5 && close(q, n) -> 3f
            q.length >= 4 && n.contains(q) -> 1.5f
            else -> 0f
        })
        return best
    }

    /**
     * Smart emoji search: everyday words and slang ("lol", "bday", "sad"), the start of a word ("hap"), small typos
     * ("hapy"), and the emoji you use most first. [recent]: your recent emoji, newest first.
     */
    fun search(query: String, recent: List<String> = emptyList()): List<String> {
        val all = query.lowercase().split(Regex("[^\\p{L}\\p{N}']+")).filter { it.isNotEmpty() }
        val words = all.filter { it !in stopWords }.ifEmpty { all }
        if (words.isEmpty()) return emptyList()
        val scored = ArrayList<Pair<String, Float>>()
        for ((e, name) in names) {
            val kws = keywords[e].orEmpty()
            val nameWords = name.split(' ', '-').filter { it.isNotEmpty() }
            var total = 0f
            var ok = true
            for (q in words) {
                val s = wordScore(q, kws, nameWords)
                if (s == 0f) { ok = false; break }
                total += s
            }
            if (!ok) continue
            val r = recent.indexOf(e)
            if (r >= 0) total += 3f - 0.08f * r
            total -= 0.004f * (rank[e] ?: 999)
            scored.add(e to total)
        }
        return scored.sortedByDescending { it.second }.map { it.first }.take(80)
    }

    /** The emoji for a word you are typing, for the suggestion row: one whose everyday words include it exactly. */
    fun forWord(word: String): String? {
        if (word in stopWords || word.length < 3) return null
        return keywords.entries.filter { word in it.value }
            .minWithOrNull(compareBy({ it.value.indexOf(word) }, { rank[it.key] ?: 999 }))?.key
    }

    /** Searches to try, shown before you type. */
    val ideas = listOf("love", "laugh", "sad", "happy", "party", "fire", "ok", "thanks", "hug", "angry", "food", "sleep")

    val categories = listOf(
        Category("😀", "Smileys & Emotions", split("""
            😀 😃 😄 😁 😆 😅 🤣 😂 🙂 🙃 🫠 😉 😊 😇 🥰 😍 🤩 😘 😗 ☺️ 😚 😙 🥲 😋 😛 😜 🤪 😝 🤑 🤗 🤭 🫢 🫣 🤫 🤔 🫡
            🤐 🤨 😐 😑 😶 🫥 😏 😒 🙄 😬 😮‍💨 🤥 😌 😔 😪 🤤 😴 😷 🤒 🤕 🤢 🤮 🤧 🥵 🥶 🥴 😵 🤯 🤠 🥳 🥸 😎 🤓 🧐
            😕 🫤 😟 🙁 ☹️ 😮 😯 😲 😳 🥺 🥹 😦 😧 😨 😰 😥 😢 😭 😱 😖 😣 😞 😓 😩 😫 🥱 😤 😡 😠 🤬 😈 👿 💀 💩 🤡
            👻 👽 🤖 😺 😸 😹 😻 😼 😽 🙀 😿 😾 🙈 🙉 🙊
        """)),
        Category("👋", "People", split("""
            👋 🤚 🖐️ ✋ 🖖 🫱 🫲 👌 🤌 🤏 ✌️ 🤞 🫰 🤟 🤘 🤙 👈 👉 👆 👇 ☝️ 👍 👎 ✊ 👊 🤛 🤜 👏 🙌 🫶 👐 🤲 🤝 🙏
            ✍️ 💅 🤳 💪 🦵 🦶 👂 👃 🧠 👀 👁️ 👅 👄 🫦 👶 🧒 👦 👧 🧑 👱 👨 🧔 👩 🧓 👴 👵 🙍 🙎 🙅 🙆 💁 🙋 🧏 🙇
            🤦 🤷 👮 💂 👷 🤴 👸 👰 🤵 🤰 🤱 👼 🎅 🤶 🦸 🦹 🧙 🧚 🧛 🧜 🧝 💆 💇 🚶 🧍 🧎 🏃 💃 🕺 👯 🧖 🧗 🤸 ⛹️
            🏋️ 🚴 🤼 🧘 🛀 🛌 👭 👫 👬 💏 💑 👪
        """)),
        Category("❤️", "Hearts & Love", split("""
            ❤️ 🧡 💛 💚 💙 💜 🤎 🖤 🤍 🩷 🩵 🩶 💔 ❤️‍🔥 ❤️‍🩹 ❣️ 💕 💞 💓 💗 💖 💘 💝 💟 💌 💋 💯 💢 💥 💫 💦 💨
            🕳️ 💬 💭 💤 🌹 🥀 💐 🌷 🌸 💍 💎 🎁 🎀 🧸 🍫 🍾 🥂 🕯️
        """)),
        Category("🐶", "Animals & Nature", split("""
            🐶 🐱 🐭 🐹 🐰 🦊 🐻 🐼 🐻‍❄️ 🐨 🐯 🦁 🐮 🐷 🐸 🐵 🐔 🐧 🐦 🐤 🦆 🦅 🦉 🦇 🐺 🐗 🐴 🦄 🐝 🪱 🐛 🦋 🐌 🐞
            🐜 🪰 🐢 🐍 🦎 🐙 🦑 🦐 🦀 🐡 🐠 🐟 🐬 🐳 🐋 🦈 🐊 🐅 🐆 🦓 🦍 🐘 🦛 🦏 🐪 🦒 🦘 🐃 🐄 🐎 🐖 🐏 🐑 🐐
            🦌 🐕 🐩 🐈 🐓 🦃 🦚 🦜 🦢 🕊️ 🐇 🦝 🦨 🦡 🦫 🦦 🦥 🐁 🐿️ 🦔 🌵 🎄 🌲 🌳 🌴 🌱 🌿 ☘️ 🍀 🍃 🍂 🍁 🍄 🌾
            🌺 🌻 🌼 🌞 🌝 🌛 🌙 🌎 🪐 ⭐ 🌟 ✨ ⚡ 🔥 🌈 ☀️ ⛅ ☁️ 🌧️ ⛈️ ❄️ ☃️ 🌊 💧
        """)),
        Category("🍕", "Food & Drink", split("""
            🍏 🍎 🍐 🍊 🍋 🍌 🍉 🍇 🍓 🫐 🍈 🍒 🍑 🥭 🍍 🥥 🥝 🍅 🍆 🥑 🥦 🥬 🥒 🌶️ 🫑 🌽 🥕 🧄 🧅 🥔 🍠 🥐 🥯
            🍞 🥖 🥨 🧀 🥚 🍳 🧈 🥞 🧇 🥓 🥩 🍗 🍖 🌭 🍔 🍟 🍕 🥪 🌮 🌯 🥗 🍝 🍜 🍲 🍛 🍣 🍱 🥟 🍤 🍙 🍚 🍘 🥮
            🍢 🍡 🍧 🍨 🍦 🥧 🧁 🍰 🎂 🍮 🍭 🍬 🍫 🍿 🍩 🍪 🥜 🍯 🥛 ☕ 🫖 🍵 🧋 🥤 🧃 🍺 🍻 🥂 🍷 🥃 🍸 🍹 🍾
        """)),
        Category("⚽", "Activities & Travel", split("""
            ⚽ 🏀 🏈 ⚾ 🎾 🏐 🏉 🎱 🏓 🏸 🥅 🏒 🏏 ⛳ 🏹 🎣 🥊 🥋 🎽 🛹 ⛸️ 🎿 🏂 🏆 🥇 🥈 🥉 🏅 🎖️ 🎗️ 🎫 🎟️ 🎪
            🎭 🎨 🎬 🎤 🎧 🎼 🎹 🥁 🎷 🎺 🎸 🎻 🎲 ♟️ 🎯 🎳 🎮 🧩 🎉 🎊 🎈 🚗 🚕 🚌 🏎️ 🚓 🚑 🚒 🚲 🛵 🏍️ ✈️ 🚀
            🛸 🚁 ⛵ 🚢 🚂 🗺️ 🏖️ 🏝️ 🏔️ 🏕️ 🏠 🏡 🏢 🏥 🏫 ⛪ 🕌 🗼 🗽 🎡 🎢 🌃 🌆 🌇 🌉
        """)),
        Category("💡", "Objects", split("""
            ⌚ 📱 💻 ⌨️ 🖥️ 🖨️ 🖱️ 💾 💿 📷 📸 📹 🎥 📞 ☎️ 📺 📻 ⏰ ⏳ 🔋 🔌 💡 🔦 🧯 💸 💵 💴 💶 💷 💰 💳 🧾 ✉️
            📧 📦 📮 📝 📁 📅 📆 📌 📎 ✂️ 🔒 🔓 🔑 🗝️ 🔨 🛠️ 🧰 🧲 💊 💉 🩺 🧬 🔬 🔭 🛏️ 🛋️ 🚪 🪞 🧴 🧼 🪥 🧻
            🛒 🎒 👓 🕶️ 👔 👕 👖 🧣 🧤 🧥 🧦 👗 👘 👙 👚 👛 👜 👝 🛍️ 👞 👟 👠 👡 👢 👑 👒 🎩 🎓 🧢 💄 💼 🌂
        """)),
        Category("✅", "Symbols", split("""
            ✅ ❌ ⭕ ❗ ❓ ‼️ ⁉️ 💯 🔞 📵 🚫 ⛔ ⚠️ 🔆 ♻️ ✔️ ☑️ ➕ ➖ ➗ ✖️ 🟰 ♾️ 💲 ©️ ®️ ™️ 🔴 🟠 🟡 🟢 🔵 🟣
            ⚫ ⚪ 🟤 🔺 🔻 🔸 🔹 🔶 🔷 ⬆️ ⬇️ ⬅️ ➡️ ↩️ ↪️ 🔄 🔃 🔁 🔀 ▶️ ⏸️ ⏹️ ⏺️ ⏭️ ⏮️ 🔊 🔇 🔔 🔕 🎵 🎶 ♈ ♉
            ♊ ♋ ♌ ♍ ♎ ♏ ♐ ♑ ♒ ♓ ☮️ ☯️ ✝️ ☪️ 🕉️ ✡️ 🆗 🆕 🆒 🆓 🆙 🔝 🔜 🏁 🚩 🏳️ 🏴 🏳️‍🌈
        """)),
    )
}
