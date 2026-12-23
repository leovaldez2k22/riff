package com.musicglass.personal.watch

import android.content.Context
import com.musicglass.personal.SharedTarget
import com.musicglass.personal.parseYouTubeLink
import kotlinx.coroutines.flow.MutableStateFlow

/** What an ordinary YouTube link asks Watch to open. */
internal sealed interface WatchLink {
    data class Video(val id: String, val startMs: Long) : WatchLink
    data class List(val id: String) : WatchLink
    data class Channel(val id: String) : WatchLink
}

/** A link waiting for Watch: the activity puts it here, and Watch takes it once it shows. */
internal val WatchInbox = MutableStateFlow<WatchLink?>(null)

private val PLAIN = Regex("https?://(?:(?:www\\.|m\\.)?youtube\\.com|youtu\\.be)/", RegexOption.IGNORE_CASE)
/** The link in [text] when it is YouTube's own; YouTube Music's stay with Listen, also inside a song.link address. */
internal fun watchLinkOf(text: String?): WatchLink? {
    if (text == null || "music.youtube.com" in text.lowercase() || !PLAIN.containsMatchIn(text)) return null
    return when (val target = parseYouTubeLink(text)) {
        is SharedTarget.Song -> WatchLink.Video(target.videoId, target.startMs)
        is SharedTarget.Collection -> target.browseId.let { if (it.startsWith("UC")) WatchLink.Channel(it) else if (it.startsWith("VL")) WatchLink.List(it.removePrefix("VL")) else null }
        null -> null
    }
}
/** @return true when Watch takes the link, so that Listen leaves it alone. */
internal fun takeLink(context: Context, text: String?): Boolean {
    if (!WatchChoices(context).on(WatchSwitch.Links)) return false
    WatchInbox.value = watchLinkOf(text) ?: return false
    return true
}
