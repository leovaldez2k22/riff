package com.musicglass.personal.watch

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.musicglass.personal.SharedTarget
import com.musicglass.personal.parseYouTubeLink
import kotlinx.coroutines.flow.MutableStateFlow

/** What an ordinary YouTube link asks Watch to open. */
internal sealed interface WatchLink {
    data class Video(val id: String, val startMs: Long) : WatchLink
    data class List(val id: String) : WatchLink
    data class Channel(val id: String) : WatchLink
    /** Watch itself, from its own icon. */
    data object Home : WatchLink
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
private const val ICON = "com.musicglass.personal.LauncherWatch"
/** Watch's own icon on the home screen, beside Riff's. */
internal fun secondIcon(context: Context, on: Boolean) { runCatching { context.packageManager.setComponentEnabledSetting(ComponentName(context, ICON), if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP) } }
internal fun openedByWatch(intent: Intent?) {
    // A tap on the notification of a new video opens it in Watch, whatever the settings say about links from elsewhere.
    // Once: turning the phone, or coming back from the list of recent apps, hands over the same tap again.
    if (intent?.action == WatchNews.OPEN) { if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) watchLinkOf(intent.dataString)?.let { WatchInbox.value = it }; intent.action = null }
    if (intent?.component?.className == ICON) WatchInbox.value = WatchLink.Home }

/** @return true when Watch takes the link, so that Listen leaves it alone. */
internal fun takeLink(context: Context, text: String?): Boolean {
    val choices = WatchChoices(context); if (!choices.on(WatchSwitch.Links) || choices.onlySide == AppSide.Listen) return false
    WatchInbox.value = watchLinkOf(text) ?: return false
    return true
}
