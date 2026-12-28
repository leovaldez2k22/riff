package com.musicglass.personal.watch

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.musicglass.personal.SharedTarget
import com.musicglass.personal.parseYouTubeLink
import java.net.URLDecoder
import kotlinx.coroutines.flow.MutableStateFlow

/** What an ordinary YouTube link asks Watch to open. */
internal sealed interface WatchLink {
    data class Video(val id: String, val startMs: Long) : WatchLink
    /** A Short, which opens among the Shorts. */
    data class Short(val id: String) : WatchLink
    data class List(val id: String, val start: String = "") : WatchLink
    data class Channel(val id: String) : WatchLink
    /** A channel by a name of its own, "@name" or one of the older kinds; only YouTube knows whose it is. */
    data class Named(val path: String) : WatchLink
    /** One of the smaller pages: a hashtag, a sound, a game. */
    data class Page(val route: WatchRoute.More) : WatchLink
    /** A few seconds of a video, by the id of the clip. */
    data class Clip(val id: String) : WatchLink
    /** Words to be searched for. */
    data class Search(val words: String) : WatchLink
    /** Watch itself, from its own icon. */
    data object Home : WatchLink
    /** One of the tabs. */
    data class Tab(val root: WatchRoot) : WatchLink
}

/** A link waiting for Watch: the activity puts it here, and Watch takes it once it shows. */
internal val WatchInbox = MutableStateFlow<WatchLink?>(null)

private val PLAIN = Regex("https?://(?:(?:www\\.|m\\.)?youtube\\.com|youtu\\.be)/", RegexOption.IGNORE_CASE)
/** The link in [text] when it is YouTube's own; YouTube Music's stay with Listen, also inside a song.link address. */
internal fun watchLinkOf(text: String?): WatchLink? {
    if (text == null || "music.youtube.com" in text.lowercase() || !PLAIN.containsMatchIn(text)) return null
    shortIn(text)?.let { return WatchLink.Short(it) }
    return when (val target = parseYouTubeLink(text)) {
        is SharedTarget.Song -> WatchLink.Video(target.videoId, target.startMs)
        is SharedTarget.Collection -> target.browseId.let { if (it.startsWith("UC")) WatchLink.Channel(it) else if (it.startsWith("VL")) WatchLink.List(it.removePrefix("VL")) else null }
        null -> tabOf(text) ?: pageLinkOf(text)
    }
}
private val SHORT = Regex("youtube\\.com/shorts/([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])", RegexOption.IGNORE_CASE)
/** The Short that the first address in [text] leads to; only the address says that it is one. */
internal fun shortIn(text: String): String? = SHORT.find(text)?.takeIf { found -> PLAIN.find(text).let { it == null || it.range.last >= found.range.first } }?.groupValues?.get(1)
private val TAB = Regex("https?://(?:www\\.|m\\.)?youtube\\.com/?(feed/subscriptions|feed/you|results|shorts)?/?(?:\\?[^\\s]*)?", RegexOption.IGNORE_CASE)
/** An address that names one of the tabs and nothing in it. */
private fun tabOf(text: String): WatchLink? = TAB.matchEntire(text.trim())?.let { when (it.groupValues[1].lowercase()) { "" -> WatchLink.Home; "feed/subscriptions" -> WatchLink.Tab(WatchRoot.Subs); "feed/you" -> WatchLink.Tab(WatchRoot.You)
    "shorts" -> WatchLink.Tab(WatchRoot.Shorts); else -> wordsIn(text)?.let(WatchLink::Search) ?: WatchLink.Tab(WatchRoot.Search) } }
private val SOUGHT = Regex("[?&](?:search_query|q)=([^&\\s#]+)")
private fun wordsIn(text: String): String? = SOUGHT.find(text)?.groupValues?.get(1)?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }?.trim()?.takeIf { it.isNotEmpty() }
private val PLAIN_CLIP = Regex("https?://(?:www\\.|m\\.)?youtube\\.com/clip/[A-Za-z0-9_-]+", RegexOption.IGNORE_CASE)
private val PAGE = Regex("https?://(?:www\\.|m\\.)?youtube\\.com/([^\\s?#<>\"]+)", RegexOption.IGNORE_CASE)
/** The addresses of YouTube's smaller pages. A word in one is written in percent signs where it is not plain. */
private fun pageLinkOf(text: String): WatchLink? { clipIdOf(PLAIN_CLIP.find(text)?.value)?.let { return WatchLink.Clip(it) }
    val parts = PAGE.find(text)?.groupValues?.get(1)?.split('/')?.filter { it.isNotEmpty() }?.map { one -> runCatching { URLDecoder.decode(one, "UTF-8") }.getOrDefault(one) } ?: return null
    channelPath(parts)?.let { return WatchLink.Named(it) }
    val what = parts.getOrNull(1); val route = when (parts.firstOrNull()?.lowercase()) {
        "hashtag" -> what?.let { hashtagRoute(it, shorts = parts.getOrNull(2) == "shorts") }
        "source" -> what?.takeIf(::isVideoId)?.let { WatchRoute.More(WatchPageKind.Sound, it) }
        "playables" -> if (what == null) WatchRoute.More(WatchPageKind.Games) else what.takeIf(::isGameId)?.let { WatchRoute.More(WatchPageKind.Game, it) }
        "gaming" -> PlaceKind.Gaming.route(); "podcasts" -> PlaceKind.Podcasts.route()
        "feed" -> when (what) { "storefront" -> PlaceKind.Movies.route(); "news_destination" -> PlaceKind.News.route(); "podcasts_destination" -> PlaceKind.Podcasts.route(); "courses_destination" -> PlaceKind.Learning.route(); "explore" -> WatchRoute.More(WatchPageKind.Explore); else -> null }
        else -> null }
    return route?.let { WatchLink.Page(it) }
}
/** "@name", "c/name" and "user/name", whatever page of the channel comes after it. */
private fun channelPath(parts: List<String>): String? { fun plain(name: String) = name.length in 1..100 && name.all { it.isLetterOrDigit() || it.category == CharCategory.NON_SPACING_MARK || it.category == CharCategory.COMBINING_SPACING_MARK || it in "._-\u00b7" }
    val first = parts.firstOrNull() ?: return null; if (first.startsWith("@")) return first.takeIf { plain(it.drop(1)) }
    return if (first.lowercase() in setOf("c", "user")) parts.getOrNull(1)?.takeIf(::plain)?.let { "${first.lowercase()}/$it" } else null }
internal const val WATCH_ICON = "com.musicglass.personal.LauncherWatch"
/** Watch's own icon on the home screen, beside Riff's. */
internal fun secondIcon(context: Context, on: Boolean) { runCatching { context.packageManager.setComponentEnabledSetting(ComponentName(context, WATCH_ICON), if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP) } }
internal fun openedByWatch(intent: Intent?) {
    // A tap on the notification of a new video opens it in Watch, whatever the settings say about links from elsewhere.
    // Once: turning the phone, or coming back from the list of recent apps, hands over the same tap again.
    if (intent?.action == WatchNews.OPEN) { if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) watchLinkOf(intent.dataString)?.let { WatchInbox.value = it }; intent.action = null }
    if (intent?.component?.className == WATCH_ICON) WatchInbox.value = WatchLink.Home }

/** @return true when Watch takes the link, so that Listen leaves it alone. */
internal fun takeLink(context: Context, text: String?): Boolean {
    val choices = WatchChoices(context); if (!choices.on(WatchSwitch.Links) || choices.onlySide == AppSide.Listen) return false
    WatchInbox.value = watchLinkOf(text) ?: return false
    return true
}
