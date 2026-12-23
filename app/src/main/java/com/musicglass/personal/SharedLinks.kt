package com.musicglass.personal

import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull

/**
 * Feature 13: YouTube Music and YouTube links opened in Riff, by tapping one (once the owner allows it in Android's
 * settings) or with Share → Riff. Only these forms are read, and only their ids, each checked against what YouTube
 * sends; anything else is ignored. Links come from outside the app, so nothing else from them is used.
 */
internal sealed interface SharedTarget {
    /** A song (or a video, played as audio like any song in Riff), from [startMs] in. */
    data class Song(val videoId: String, val startMs: Long = 0) : SharedTarget
    /** A playlist ("VL…"), album ("MPRE…") or artist ("UC…"), opened as a collection. */
    data class Collection(val browseId: String) : SharedTarget
}

private val VIDEO_ID = PLAYABLE_ID
private val LIST_ID = Regex("[A-Za-z0-9_-]{2,200}")
private val URL_IN_TEXT = Regex("https?://[^\\s\"'<>]+")
private val YOUTUBE_HOSTS = setOf("music.youtube.com", "www.youtube.com", "m.youtube.com", "youtube.com", "youtu.be")

/** The first YouTube Music or YouTube link in [text] (a share often puts a title before it), or null. */
internal fun parseYouTubeLink(text: String?): SharedTarget? {
    if (text.isNullOrBlank()) return null
    for (match in URL_IN_TEXT.findAll(text)) {
        val raw = match.value.trimEnd { it in ".,!?;:)]}>'\"" }
        parseSingleYouTubeUrl(raw)?.let { return it }
        // Riff's own universal song.link share wraps the YouTube Music URL after "song.link/".
        val embedded = raw.indexOf("https://", startIndex = 8).takeIf { it > 0 }
            ?: raw.indexOf("http://", startIndex = 8).takeIf { it > 0 }
        if (embedded != null) parseSingleYouTubeUrl(raw.substring(embedded))?.let { return it }
    }
    return null
}

private fun parseSingleYouTubeUrl(raw: String): SharedTarget? {
    val uri = runCatching { Uri.parse(raw) }.getOrNull() ?: return null
    val host = uri.host?.lowercase() ?: return null
    if (host !in YOUTUBE_HOSTS) return null
    val path = uri.pathSegments.orEmpty()
    val start = startOf(uri.getQueryParameter("t"))
    if (host == "youtu.be") return path.firstOrNull()?.takeIf(VIDEO_ID::matches)?.let { SharedTarget.Song(it, start) }
    return when {
        path.firstOrNull() == "watch" -> uri.getQueryParameter("v")?.takeIf(VIDEO_ID::matches)?.let { SharedTarget.Song(it, start) }
        path.firstOrNull() == "shorts" -> path.getOrNull(1)?.takeIf(VIDEO_ID::matches)?.let { SharedTarget.Song(it, start) }
        path.firstOrNull() == "playlist" -> uri.getQueryParameter("list")?.takeIf(LIST_ID::matches)?.let { SharedTarget.Collection("VL$it") }
        path.firstOrNull() == "browse" -> path.getOrNull(1)?.takeIf { LIST_ID.matches(it) && (it.startsWith("MPRE") || it.startsWith("VL") || it.startsWith("UC")) }
            ?.let { SharedTarget.Collection(it) }
        path.firstOrNull() == "channel" -> path.getOrNull(1)?.takeIf { LIST_ID.matches(it) && it.startsWith("UC") }?.let { SharedTarget.Collection(it) }
        else -> null
    }
}

/** "90", "90s", "1m30s", "1h2m3s" → milliseconds; anything else → 0. */
internal fun startOf(value: String?): Long {
    if (value.isNullOrBlank()) return 0
    value.toLongOrNull()?.let { return (it * 1000).coerceIn(0, 24 * 3_600_000L) }
    val match = Regex("^(?:(\\d+)h)?(?:(\\d+)m)?(?:(\\d+)s)?$").matchEntire(value) ?: return 0
    val (h, m, s) = match.destructured
    return ((h.toLongOrNull() ?: 0) * 3600 + (m.toLongOrNull() ?: 0) * 60 + (s.toLongOrNull() ?: 0)).times(1000).coerceIn(0, 24 * 3_600_000L)
}

/** What a VIEW or SEND intent asks Riff to open, or null when it isn't a YouTube link. */
internal fun sharedTargetOf(intent: Intent?): SharedTarget? = when (intent?.action) {
    Intent.ACTION_VIEW -> parseYouTubeLink(intent.dataString)
    Intent.ACTION_SEND -> parseYouTubeLink(intent.getStringExtra(Intent.EXTRA_TEXT))
    else -> null
}

/** Links waiting for the shell; MainActivity puts them here and RiffApp takes them. */
internal object SharedLinkInbox {
    val pending = MutableStateFlow<SharedTarget?>(null)
    /** Feature 27: an app shortcut or the Quick Settings tile asked for this. */
    val shortcut = MutableStateFlow<AppShortcut?>(null)
    /** One-Tap Wi-Fi Sync QR link (`riff-sync://pair?...`) opened via system camera or in-app scanner. */
    val syncPair = MutableStateFlow<com.musicglass.sync.SyncPairingQr?>(null)
}

/**
 * Takes each request put in [inbox] and handles it to the end. The owner's bug (8 Nov): a tapped song link opened Riff
 * and then sometimes stayed on Home. The shell emptied the inbox and then resolved the song, but emptying it changed the
 * LaunchedEffect's key, which cancelled the resolving; only a song that resolved within a frame played. Here the empty
 * inbox is never seen, so only a newer request cancels one still being handled.
 */
internal suspend fun <T : Any> drainInbox(inbox: MutableStateFlow<T?>, handle: suspend (T) -> Unit) {
    inbox.filterNotNull().collectLatest { request ->
        inbox.compareAndSet(request, null)
        handle(request)
    }
}

/** What MainActivity reads from any intent it is started or brought forward with. */
internal fun deliverIntent(intent: Intent?, context: android.content.Context? = null) {
    if (context != null) Edition.opened(intent)
    intent?.dataString?.let { com.musicglass.sync.parseSyncPairingQr(it) }?.let { SharedLinkInbox.syncPair.value = it }
    val link = when (intent?.action) { Intent.ACTION_VIEW -> intent.dataString; Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT); else -> null }
    if (context != null && link != null && Edition.takesLink(context, link)) return
    sharedTargetOf(intent)?.let { SharedLinkInbox.pending.value = it }
    appShortcutOf(intent)?.let { SharedLinkInbox.shortcut.value = it }
}

/**
 * Feature 8 (owner, Q8): the text both song menus share. The YouTube Music link as before, or with [universal] the
 * song.link landing page for it, built here without asking any service: a recipient who opens it sees the song on
 * their own app. Null for anything that isn't a public song id (a phone-only file has no page to share).
 */
internal fun songShareText(title: String, artist: String, videoId: String, universal: Boolean = false): String? {
    if (!VIDEO_ID.matches(videoId)) return null
    val link = "https://music.youtube.com/watch?v=$videoId"
    return "$title · $artist\n" + if (universal) "https://song.link/$link" else link
}
