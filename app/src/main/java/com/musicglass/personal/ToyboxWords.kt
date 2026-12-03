package com.musicglass.personal

import java.text.Normalizer
import java.util.Locale

/*
 * Toybox, the year-end story: what can be counted in song titles alone. Pure, and only about the titles of songs that
 * were really played; one song counts once however often it was played.
 */

/** A thing to count in titles: every spelling that counts, and how the count is written. */
private class Word(val one: String, val many: String, vararg val also: String)

private fun words(vararg text: String) = text.map { line ->
    val parts = line.split("/")
    Word(parts[0], parts.getOrElse(1) { parts[0] + "s" }.ifEmpty { parts[0] + "s" }, *parts.drop(2).toTypedArray())
}

private val ANIMALS = words("bird", "wolf/wolves", "fox/foxes", "dog", "cat", "lion", "tiger", "bear", "horse", "snake", "butterfly/butterflies", "bee", "whale", "shark",
    "rabbit", "monkey", "elephant", "mouse/mice", "dove", "raven", "crow", "eagle", "swan", "spider", "pony/ponies", "buffalo/buffaloes", "dragonfly/dragonflies", "peacock", "nightingale", "goose/geese", "duck", "cow", "pig", "sheep/sheep", "zebra", "camel")
private val WEATHER = words("storm", "rain/rains/rainy/raining/baarish/barish", "thunder/thunders/thunderstruck", "lightning/lightnings", "snow/snows/snowing", "wind/winds/windy", "cloud/clouds/cloudy",
    "sunshine/sunshines", "hurricane", "fog/fogs", "flood", "rainbow", "breeze/breezes", "tornado/tornadoes", "monsoon")
private val FOOD = words("cherry/cherries", "honey/honeys", "coffee", "sugar/sugars", "peach/peaches", "apple", "candy/candies", "strawberry/strawberries", "lemon", "lemonade", "banana", "tangerine", "waffle",
    "cake", "butter/butters", "chocolate", "pie", "bread/breads", "cookie", "mango/mangoes", "watermelon", "orange", "whiskey/whiskeys/whisky", "wine", "tequila", "milk/milks", "ice cream/ice creams", "toast/toasts", "jam")
private val BODY = words("heart/hearts/dil/corazon", "eye/eyes/aankhen/ojos", "hand", "face", "lip", "bone", "skin/skins", "brain", "shoulder", "finger", "knee", "foot/feet", "arm", "tongue", "neck", "spine", "tooth/teeth", "blood/pints of blood")
private val VEHICLES = words("car", "train", "cadillac", "truck", "bus/buses", "motorcycle", "bike", "plane/planes/airplane", "boat", "ship", "tractor", "rocket", "taxi", "mercedes/mercedes", "ferrari", "submarine", "limousine", "chevrolet", "porsche", "subway")
private val ROYALS = words("queen", "king", "prince", "princess/princesses", "emperor", "duke", "raja", "rani")
private val MONEY = words("money/moneys/paisa", "dollar", "cash/cashes", "diamond", "gold/golds", "million", "rich/rich ones", "bank", "penny/pennies", "price", "bill")
private val SPOOKY = words("ghost", "witch/witches", "vampire", "zombie", "monster", "demon", "devil", "haunted/haunted ones", "graveyard", "skeleton", "halloween/halloweens", "werewolf/werewolves", "bhoot", "spirit")
private val PLACES = listOf("Paris", "London", "New York", "Tokyo", "Berlin", "Rome", "Memphis", "Nashville", "Chicago", "California", "Mumbai", "Delhi", "Bombay", "Punjab", "Havana", "Rio", "Barcelona", "Madrid", "Vienna",
    "Amsterdam", "Moscow", "Texas", "Tennessee", "Alabama", "Los Angeles", "Hollywood", "Brooklyn", "Harlem", "Miami", "Las Vegas", "Vegas", "San Francisco", "Seattle", "Detroit", "Boston", "Philadelphia", "Kentucky",
    "Mexico", "Brazil", "Africa", "America", "Egypt", "Istanbul", "Jerusalem", "Kashmir", "Goa", "Kolkata", "Dubai", "Seoul", "Sydney", "Liverpool", "Manchester", "Dublin", "Galway", "Belfast", "Copenhagen", "Stockholm",
    "Lisbon", "Venice", "Milan", "Naples", "Ibiza", "Jamaica", "Kingston", "Bali", "Hawaii", "Alaska", "Georgia", "Oklahoma", "Louisiana", "New Orleans", "Houston", "Dallas", "Phoenix", "Toronto", "Montreal", "Colombia", "Cuba", "Spain", "Japan", "India")
private val NAMES = ("Maria Jolene Jenny Julia Michelle Roxanne Layla Laila Angie Sara Sarah Billie Jane Johnny Jimmy Eileen Rhiannon Gloria Daniel Kevin Stan Louis Laura Lola Lucy Emily Anna Annie Cecilia Delilah Elena Eva Diana " +
    "Valerie Veronica Natalie Caroline Mandy Peggy Susie Sally Molly Mary Martha Marie Julie Juliet Romeo Joe Jack James John David Michael Peter Paul Andy Charlie Henry Harry George Bobby Billy Tommy Danny Frankie " +
    "Alejandro Fernando Carmen Dolores Rosalita Rosie Amy Alice Amelia Sophie Nina Heather Zoe Stella Ophelia Radha Sheila Munni Heer Ranjha Simran Priya Isabella Camila Lisa Linda Rita Suzanne Suzie Virginia Christine Elvis Marvin").split(" ")
private val LOVE = setOf("love", "loves", "loved", "loving", "lover", "lovers", "pyaar", "pyar", "ishq", "mohabbat", "amor", "amour", "liebe")
private val HATE = setOf("hate", "hates", "hated", "nafrat", "odio")
private val MOON = setOf("moon", "moonlight", "night", "nights", "midnight", "star", "stars", "tonight", "chaand", "chand", "raat", "noche", "luna")
private val SUN = setOf("sun", "sunlight", "sunshine", "day", "days", "morning", "sunrise", "noon", "subah", "suraj", "sol")
private val XMAS = setOf("christmas", "xmas", "santa", "jingle", "noel", "reindeer", "rudolph", "snowman", "navidad", "sleigh", "mistletoe")
private val DONT = setOf("don't", "dont", "won't", "wont", "can't", "cant")

/** A title as the lists above see it: lower case, no accents, curly quotes made straight. */
internal fun toyTitle(title: String): String =
    Normalizer.normalize(title, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "").replace('’', '\'').lowercase(Locale.ROOT)

internal fun toyTokens(title: String): List<String> = Regex("[a-z]+(?:'[a-z]+)?").findAll(toyTitle(title)).map { it.value }.toList()

internal fun isChristmasTitle(title: String) = toyTokens(title).any(XMAS::contains)
internal fun isSpookyTitle(title: String) = toyTokens(title).any { t -> SPOOKY.any { t == it.one || t == it.many || t in it.also } }

private fun holds(title: String, tokens: Set<String>, phrase: String) =
    if (' ' in phrase) Regex("(?<![a-z])" + Regex.escape(phrase) + "(?![a-z])").containsMatchIn(title) else phrase in tokens

/** One song's title, ready to be counted. */
private class Titled(val title: String) { val low = toyTitle(title); val tokens = toyTokens(title).toSet() }

/** How many titles hold any of [list], and the three found most often, commonest first. */
private fun count(songs: List<Titled>, list: List<Word>): Pair<Int, List<ToyCount>> {
    val found = list.map { w -> w to songs.count { s -> (listOf(w.one, w.many) + w.also).any { holds(s.low, s.tokens, it) } } }.filter { it.second > 0 }
    val any = songs.count { s -> list.any { w -> (listOf(w.one, w.many) + w.also).any { holds(s.low, s.tokens, it) } } }
    return any to found.sortedByDescending { it.second }.take(3).map { (w, n) -> ToyCount(n, w.one, w.many) }
}

/** The quirks about words. [songs]: title, artist and plays of every song played, most played first. */
internal fun toyWordQuirks(songs: List<ToySong>, artists: List<String>, out: ToyQuirks) {
    val titled = songs.map { Titled(it.title) }
    fun list(id: String, words: List<Word>, least: Int = 3) {
        val (n, top) = count(titled, words)
        if (n >= least && top.isNotEmpty()) out.put(id, "n" to n, "w" to top)
    }
    list("zoo", ANIMALS); list("storm", WEATHER); list("lunch", FOOD); list("garage", VEHICLES); list("broke", MONEY); list("royal", ROYALS)
    if (titled.none { "elbow" in it.tokens || "elbows" in it.tokens }) list("bones", BODY, 6)

    val names = NAMES.map { n -> n to titled.count { n.lowercase(Locale.ROOT) in it.tokens } }.filter { it.second > 0 }
    names.maxByOrNull { it.second }?.takeIf { it.second >= 2 }?.let { (name, n) -> out.put("names", "n" to names.size, "one" to name, "many" to name + if (name.last() in "sxz") "es" else "s", "c" to n) }

    titled.count { t -> t.title.filter(Char::isLetter).let { l -> l.length >= 4 && l.all(Char::isUpperCase) } }.let { if (it >= 5) out.put("shout", "n" to it) }
    titled.filter { it.title.trimEnd().endsWith("?") }.let { if (it.size >= 3) out.put("ask", "n" to it.size, "t" to it.first().title.trim()) }
    val love = titled.count { it.tokens.any(LOVE::contains) }; val hate = titled.count { it.tokens.any(HATE::contains) }
    if (love >= 3 && love > hate * 2) out.put("love", "love" to love, "hate" to hate)
    val moon = titled.count { it.tokens.any(MOON::contains) }; val sun = titled.count { it.tokens.any(SUN::contains) }
    if (moon >= 6 && moon > sun) out.put("night", "moon" to moon, "sun" to sun)
    val numbers = titled.flatMap { t -> Regex("(?<![\\d.,:/-])\\d{1,4}(?![\\d.,:/-])").findAll(t.low.substringBefore(" - ").replace(Regex("[(\\[].*"), "")).map { it.value.toInt() } }
    if (numbers.size >= 3) out.put("sums", "sum" to numbers.sum(), "n" to numbers.size, "max" to numbers.max())

    songs.map { it to it.title.substringBefore(" (").substringBefore(" [").trim() }.maxByOrNull { (_, t) -> t.split(Regex("\\s+")).size }
        ?.let { (_, t) -> val n = t.split(Regex("\\s+")).size; if (n >= 6 && t.length <= 120) out.put("longt", "n" to n, "t" to t) }
    songs.map { it to it.title.trim() }.filter { (_, t) -> t.isNotEmpty() && t.all(Char::isLetterOrDigit) }.minByOrNull { (_, t) -> t.codePointCount(0, t.length) }
        ?.let { (s, t) -> val n = t.codePointCount(0, t.length); if (n <= 4) out.put("shortt", "n" to n, "t" to t, "by" to s.artist, "p" to s.plays) }
    val letters = artists.mapNotNull { toyTitle(it).firstOrNull { c -> c in 'a'..'z' }?.uppercaseChar() }.toSet()
    if (letters.size >= 18) out.put("az", "n" to letters.size, "miss" to ('A'..'Z').filter { it !in letters }.map(Char::toString))
    val places = PLACES.map { p -> p to titled.count { holds(it.low, it.tokens, p.lowercase(Locale.ROOT)) } }.filter { it.second > 0 }.sortedByDescending { it.second }
    if (places.size >= 3) out.put("atlas", "n" to places.size, "w" to places.take(3).map { ToyCount(it.second, it.first, it.first) })
    val brackets = titled.count { '(' in it.title || '[' in it.title }
    if (brackets >= 8) out.put("paren", "n" to brackets, "two" to titled.count { t -> t.title.count { it == '(' || it == '[' } >= 2 })
    titled.filter { it.tokens.any(DONT::contains) }.let { if (it.size >= 3) out.put("puffer", "n" to it.size, "t" to it.first().title) }
}
