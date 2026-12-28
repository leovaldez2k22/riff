package com.musicglass.personal.watch

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import com.musicglass.personal.R

/** The lists a video can stand in, for what is hidden in one and not in another. */
internal enum class WatchIn { Home, Subs, Search, Next, Channel, History }

/** What the user never wants to see (settings, Hide videos). Lengths in seconds; 0 is no limit. */
internal data class WatchSieve(val live: Boolean = false, val members: Boolean = false, val mixes: Boolean = false, val shorts: Boolean = false, val shorter: Int = 0, val longer: Int = 0, val fewer: Int = 0, val made: MadeChannels? = null, val words: List<String> = emptyList()) {
    private fun named(vararg names: String) = words.any { word -> names.any { it.holds(word) } }
    fun keeps(item: WatchItem): Boolean = when (item) {
        is WatchShort -> !shorts && !named(item.title)
        is WatchChannel -> made?.has(item.id) != true
        is WatchPlaylist -> !(mixes && item.mix) && !named(item.title)
        is WatchVideo -> !(shorts && item.short) && !(live && item.live) && !(members && item.members) && (item.seconds <= 0 || (item.seconds >= shorter && (longer == 0 || item.seconds <= longer))) &&
            (fewer == 0 || (countOf(item.views) ?: Long.MAX_VALUE) >= fewer) && (made == null || item.channelId?.let(made::has) != true) && !named(item.title, item.channel)
        else -> true
    }
}
/** A whole word or several of [this], so that "ai" does not hide a video about rain. */
internal fun String.holds(word: String): Boolean { var at = indexOf(word, ignoreCase = true); while (at >= 0) { if (getOrNull(at - 1)?.isLetterOrDigit() != true && getOrNull(at + word.length)?.isLetterOrDigit() != true) return true; at = indexOf(word, at + 1, ignoreCase = true) }; return false }
internal fun WatchPage.sifted(sieve: WatchSieve): WatchPage = if (sieve == WatchSieve()) this else copy(shelves = shelves.map { it.copy(items = it.items.filter(sieve::keeps)) }.filter { it.items.isNotEmpty() })

private val COUNT = Regex("([\\d.,]+)\\s*([KMB])?", RegexOption.IGNORE_CASE)
/** "6.9K views" as a number; null when YouTube wrote none. */
internal fun countOf(text: String): Long? {
    val (digits, unit) = COUNT.find(text)?.destructured ?: return null
    val times = when (unit.uppercase()) { "K" -> 1_000.0; "M" -> 1_000_000.0; "B" -> 1_000_000_000.0; else -> 1.0 }
    return (if (times == 1.0) digits.filter(Char::isDigit) else digits.replace(",", "")).toDoubleOrNull()?.let { (it * times).toLong() }
}
/** How many of those who said something disliked it, "3%"; null when the likes are not known. */
internal fun dislikedPart(likes: String, dislikes: Long): String? = countOf(likes)?.takeIf { it + dislikes > 0 }?.let { "${Math.round(dislikes * 100.0 / (it + dislikes))}%" }

private val WORD = Regex("\\p{L}[\\p{L}'’]*")
/** A TITLE THAT SHOUTS, calmed; short words such as USA, and titles that do not shout, stay as they are. */
internal fun calmed(title: String): String {
    val letters = title.count(Char::isLetter); if (letters < 6 || title.count(Char::isUpperCase) * 10 < letters * 6) return title
    return WORD.replace(title) { word -> word.value.takeIf { it.length <= 3 && it.length > 1 && title.count(Char::isLowerCase) > 0 } ?: word.value.lowercase().replaceFirstChar(Char::titlecase) }
}

/** The headings over the newest videos of the channels followed. */
internal enum class WatchDay(val label: Int, val before: Long) { Today(R.string.watch_day_today, 1_440), Yesterday(R.string.watch_day_yesterday, 2_880), Week(R.string.watch_day_week, 10_080), Month(R.string.watch_day_month, 43_800), Earlier(R.string.watch_day_earlier, Long.MAX_VALUE) }
internal fun dayOf(video: WatchVideo): WatchDay = if (video.live || video.upcoming) WatchDay.Today else dayAt(video.age)
internal fun dayAt(age: String): WatchDay = ageOf(age).let { old -> WatchDay.entries.first { old < it.before } }

/** The settings, for the cards, which stand in every list. */
internal val LocalWatchChoices = staticCompositionLocalOf<WatchChoices?> { null }
/** How far each video was watched on this phone, in hundredths. */
internal val LocalWatchPlaces = compositionLocalOf<Map<String, Int>> { emptyMap() }
/** A title as the user wants titles. */
@Composable internal fun shownTitle(id: String, title: String): String { val choices = LocalWatchChoices.current ?: return title
    val theirs = if (choices.on(WatchSwitch.ViewerTitles) && isVideoId(id)) { LaunchedEffect(id) { ViewerTitles.shared.learn(id) }; ViewerTitles.shared.of(id) } else null
    return theirs ?: if (choices.on(WatchSwitch.Calm)) calmed(title) else title }
private val MUSIC = Regex("official (music |lyrics? |hd |4k )?(video|audio|visuali[sz]er)|lyrics? video|\\(audio\\)", RegexOption.IGNORE_CASE)
/** YouTube does not say here what is music, but its channels and titles nearly always do. */
internal fun soundsLikeMusic(video: WatchVideo) = video.channel.endsWith(" - Topic") || video.channel.endsWith("VEVO") || MUSIC.containsMatchIn(video.title)
