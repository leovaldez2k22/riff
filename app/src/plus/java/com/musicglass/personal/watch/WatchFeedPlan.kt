package com.musicglass.personal.watch

import androidx.compose.runtime.Immutable

/*
 * What Riff makes of a feed the user described in their own words. No machine reads them: a few plain English limits are
 * recognised and taken out, and what is left is split into subjects, each a search at YouTube.
 */

/** [longest] and [shortest] in seconds, 0 for none; [days] how old a video may be; [shorts] true for nothing else, otherwise there are none. */
@Immutable internal data class FeedPlan(val subjects: List<String> = emptyList(), val longest: Int = 0, val shortest: Int = 0, val days: Int = 0, val shorts: Boolean = false, val noLive: Boolean = false, val followed: Boolean = false, val without: List<String> = emptyList()) {
    /** There is something to look for. */
    val any get() = subjects.isNotEmpty() || followed
}

private const val MANY = "(\\d{1,3}|an?|one|half an|half a)"; private const val UNIT = "(seconds?|secs?|minutes?|mins?|hours?|hrs?)"
private val SPACES = Regex("[ \\t\u00a0]+")
private fun rule(text: String) = Regex(text, RegexOption.IGNORE_CASE)
private val BETWEEN = listOf(rule("\\b(?:between|from)\\s+(\\d{1,3})\\s*(?:and|to|-|–)\\s*(\\d{1,3})\\s*-?$UNIT\\b(?:\\s+long)?"), rule("\\b(\\d{1,3})\\s*(?:to|-|–)\\s*(\\d{1,3})\\s*-?$UNIT\\b(?:\\s+long)?"))
private val AT_MOST = listOf(rule("\\b(?:no longer than|not longer than|no more than|not more than|not over|at most|up to|under|below|max(?:imum)?|(?<!no )(?<!not )(?:less|shorter) than)\\s+$MANY\\s*-?$UNIT\\b(?:\\s+long)?"), rule("\\b$MANY\\s*-?$UNIT\\s+(?:or less|or shorter|or under|at most|max(?:imum)?)\\b"))
private val AT_LEAST = listOf(rule("\\b(?:no shorter than|not shorter than|no less than|not less than|not under|at least|over|above|min(?:imum)?|(?:more|longer) than)\\s+$MANY\\s*-?$UNIT\\b(?:\\s+long)?"), rule("\\b$MANY\\s*-?$UNIT\\s+(?:or more|or longer|and up|at least|min(?:imum)?)\\b"))
private val LATELY = rule("\\b(?:only\\s+)?(?:new\\s+)?(?:(?:from|in|of|within|uploaded|posted|published)\\s+){0,2}(?:the\\s+)?(?:last|past)\\s+(?:(\\d{1,3})\\s+)?(day|week|month|year)s?\\b")
private val THIS = rule("\\b(?:only\\s+)?(?:new\\s+)?(?:(?:from|in|of|uploaded|posted|published)\\s+){0,2}(today|this week|this month|this year)\\b")
private val ONLY_SHORTS = rule("\\b(?:only|just)\\s+shorts\\b|\\bshorts\\s+only\\b")
private val FOLLOWED = rule("\\b(?:(?:only|just)\\s+)?(?:(?:from|by|of)\\s+)?(?:only\\s+)?(?:(?:the\\s+)?(?:channels|people|creators|makers|those|everyone|anyone)\\s+(?:that\\s+|who\\s+|whom\\s+)?(?:i\\s+am\\s+|i'm\\s+|i’m\\s+|i\\s+have\\s+|i've\\s+|i’ve\\s+|i\\s+)(?:follow(?:ing|ed)?|subscribed?)(?:\\s+to)?|my\\s+(?:subscriptions|subs|channels))\\b")
/** Names that begin with "no" and leave nothing out. */
private const val NO_NAMES = "(?!man['’]?s sky|code\\b|time to die|way home|country for|limits?\\b|more heroes)"
private val WITHOUT = rule("\\b(?:without|except(?:\\s+for)?|excluding|but\\s+not|not\\s+about|nothing\\s+(?:about|with|from)|no)\\s+$NO_NAMES(?:any\\s+|the\\s+)?([^,;\\n]+?)(?=\\s*(?:[,;\\n]|\\.(?:\\s|$)|$)|\\s+(?:but|and|plus|with|without|from|for|that|which|in|on|no|only|please)\\b)")
private val WORD_OR = rule("\\s+(?:or|nor)\\s+|\\s*/\\s*")
private val ALL_LIVE = setOf("live", "lives", "live stream", "live streams", "live streaming", "livestream", "livestreams", "stream", "streams", "live videos", "live shows")

private val PAIRS = listOf("black and white", "rock and roll", "drum and bass", "pen and paper", "arts and crafts", "salt and pepper", "bed and breakfast", "hide and seek", "stop and go", "track and field", "rhythm and blues", "dungeons and dragons", "tom and jerry", "rick and morty", "fish and chips", "mac and cheese")
private const val JOINED = "\u0002"
private val CUTS = rule("[,;\\n]+|\\.(?=\\s|$)|\\s+(?:and\\s+also|as\\s+well\\s+as|or|plus|also)\\s+|\\s+&\\s+")
private val AND = rule("\\s+and\\s+"); private val TELLS = rule("^(?:how|why|what|when|where|who)\\b")
private val BEFORE = rule("^(?:i(?:['’]d|\\s+would)?\\s+(?:want|wish|like|love|need)(?:\\s+to)?(?:\\s+(?:see|watch|have))?|show\\s+me|give\\s+me|find\\s+me|let\\s+me\\s+see|please|only|just|some|any|more|mostly|mainly|(?:videos?|clips|films|things|stuff|something|anything)\\s+(?:about|of|on|with|like|from)|about|and|with|but|from|for|on|or|also|that\\s+(?:are|is)|which\\s+(?:are|is)|are|is|videos?|clips|a\\s+feed\\s+(?:of|about|with))(?:\\s+|$)")
private val BEHIND = rule("(?:^|(?<!\\bmusic)\\s+)(?:videos?|clips|please|only|and|or|but|with|from|that\\s+(?:are|is)|which\\s+(?:are|is)|are|is|long|in\\s+length|for\\s+me|too)$")
private val SAYS_NOTHING = setOf("new", "newest", "latest", "recent", "good", "best")
private const val SUBJECTS_MOST = 4; private const val SUBJECT_LONG = 60; private const val WITHOUT_MOST = 6; private const val ONE_SIDE = 3

private fun seconds(many: String, unit: String): Int { val number = many.toIntOrNull(); val times = if (unit.startsWith("h", true)) 3600 else if (unit.startsWith("m", true)) 60 else 1
    return if (number != null) number * times else if (many.startsWith("half", true)) times / 2 else times }
private fun daysOf(unit: String): Int = when (unit.lowercase()) { "day" -> 1; "week" -> 7; "month" -> 31; else -> 366 }

/** Reads [words]: the limits first, each of which leaves a comma where it stood, then the subjects between them. */
internal fun feedPlanOf(words: String): FeedPlan {
    var rest = words.take(FEED_WORDS_MOST).replace('\r', '\n').replace(SPACES, " "); var longest = 0; var shortest = 0; var days = 0; var followed = false; var only = false; val not = mutableListOf<String>()
    fun takes(rule: Regex, found: (List<String>) -> Unit) { rest = rule.replace(rest) { one -> found(one.groupValues); " , " } }
    BETWEEN.forEach { rule -> takes(rule) { (_, from, to, unit) -> val a = seconds(from, unit); val b = seconds(to, unit); shortest = minOf(a, b); longest = maxOf(a, b) } }
    AT_MOST.forEach { rule -> takes(rule) { (_, many, unit) -> longest = seconds(many, unit) } }
    AT_LEAST.forEach { rule -> takes(rule) { (_, many, unit) -> shortest = seconds(many, unit) } }
    takes(LATELY) { (_, many, unit) -> days = (many.toIntOrNull() ?: 1).coerceAtLeast(1) * daysOf(unit) }
    takes(THIS) { (_, when_) -> days = if (when_.equals("today", true)) 1 else daysOf(when_.substringAfter(' ')) }
    takes(FOLLOWED) { followed = true }; takes(ONLY_SHORTS) { only = true }
    takes(WITHOUT) { (_, what) -> what.split(WORD_OR).forEach { not += it } }
    val out = not.map { one -> one.lowercase().trim(' ', '.', '!', '"', '\'').removePrefix("no ").removePrefix("any ").trim() }.filter { it.length > 1 }.distinct()
    if (out.any { it == "shorts" }) only = false
    // A limit that ends before it begins is a slip; the later one counts alone.
    if (longest in 1 until shortest) shortest = 0
    return FeedPlan(subjectsIn(rest), longest, shortest, days, only, out.any { it in ALL_LIVE }, followed, out.filter { it != "shorts" && it !in ALL_LIVE }.take(WITHOUT_MOST))
}
internal const val FEED_WORDS_MOST = 400

private fun subjectsIn(text: String): List<String> {
    var kept = text; PAIRS.forEach { pair -> kept = kept.replace(pair, pair.replace(" and ", " and$JOINED"), ignoreCase = true) }
    return kept.split(CUTS).flatMap { raw -> val part = bare(raw); val sides = part.split(AND).filter { it.isNotBlank() }
        // "Pottery and glass" are two subjects; "how planes take off and land" is one.
        if (sides.size > 1 && !TELLS.containsMatchIn(part) && sides.all { it.trim().split(' ').size <= ONE_SIDE }) sides else listOf(part) }
        .map { bare(it.replace(JOINED, " ")) }.filter { one -> one.count(Char::isLetterOrDigit) > 1 && one.lowercase() !in SAYS_NOTHING }.distinctBy { it.lowercase() }.take(SUBJECTS_MOST)
}
/** Without the words that only lead up to a subject, or trail behind it. */
private fun bare(part: String): String { var now = part.trim(' ', '.', '!', '?', ':', '"', '\t', '\n')
    while (true) { val next = BEHIND.replace(BEFORE.replace(now, ""), "").trim(' ', '.', '!', '?', ':', '"'); if (next == now) return now.take(SUBJECT_LONG); now = next } }

/** What people without these write into a title, so it is searched for as they write it. */
private val NO_SAID = setOf("talking", "talk", "music", "commentary", "voice", "voiceover", "narration", "speaking", "facecam", "ads")
/** What YouTube is asked for [subject]. */
internal fun FeedPlan.asks(subject: String): String = (listOf(subject) + without.map { one -> if (one in NO_SAID) "no $one" else if (' ' in one) "-\"$one\"" else "-$one" }).joinToString(" ")
/** YouTube's own filters, as far as they surely let through all that fits; the rest is looked at here. */
internal val FeedPlan.sift: SearchSift get() = SearchSift(buildMap { put(SiftPart.Type, if (shorts) 9 else 1)
    if (!shorts) { if (shortest >= 1200) put(SiftPart.Length, 2) else if (longest in 1..180) put(SiftPart.Length, 1) else if (shortest >= 240 && longest in 1..1200) put(SiftPart.Length, 3) }
    when (days) { 0 -> Unit; 1 -> put(SiftPart.Date, 2); in 2..7 -> put(SiftPart.Date, 3); in 8..31 -> put(SiftPart.Date, 4); in 32..366 -> put(SiftPart.Date, 5) } })

/** Whether [text] says that it goes without [word]: "no talking", "music-free". Then the word in it is no reason to leave it out. */
private fun denies(text: String, word: String): Boolean = Regex("\\b(?:no|without|zero|not)\\s+(?:\\p{L}+\\s*(?:,|&|/|or|and|\\+)\\s*(?:no\\s+)?){0,2}${Regex.escape(word)}\\b|\\b${Regex.escape(word)}[ -]free\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)
internal fun FeedPlan.leavesOut(title: String, channel: String): Boolean = without.any { (title.holds(it) && !denies(title, it)) || channel.holds(it) }
/** Whether a video that was found belongs in the feed. A length or an age that YouTube does not say is no reason against it. */
internal fun FeedPlan.keeps(video: WatchVideo): Boolean = !video.upcoming && !video.short && !(video.live && (noLive || longest > 0 || shortest > 0 || days > 0)) &&
    (video.seconds == 0 || (longest == 0 || video.seconds <= longest) && video.seconds >= shortest) && (days == 0 || ageOf(video.age) <= days * 1_440L) && !leavesOut(video.title, video.channel)
/** Whether a title speaks of [subject]: by one of its longer words. */
internal fun speaksOf(title: String, subject: String): Boolean = subject.split(' ').filter { it.length > 3 }.ifEmpty { listOf(subject) }.any { title.contains(it, ignoreCase = true) }
