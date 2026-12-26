package com.musicglass.personal.watch

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color.Companion.White
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.musicglass.personal.GlassMotion
import com.musicglass.personal.LocalMotionPolicy
import com.musicglass.personal.LyricLine
import com.musicglass.personal.LyricsDocument
import com.musicglass.personal.LyricsRepository
import com.musicglass.personal.LyricsTrack
import com.musicglass.personal.ProviderTrack
import com.musicglass.personal.R
import com.musicglass.personal.SharedLinkInbox
import com.musicglass.personal.SharedTarget
import com.musicglass.personal.SongActionItem
import com.musicglass.personal.YouTubeMusicProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import com.musicglass.personal.mediaIdOf
import com.musicglass.personal.string
import com.musicglass.personal.uiHaptic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.put

/*
 * Where Watch and Listen touch. YouTube Music says of a video whether it is music, and which kind; what is music can go on in Listen at the
 * same second, stand in a playlist there, and show its words while it plays.
 */

/** What YouTube Music calls a video; what it does not know as music is [None]. */
internal enum class MusicKind(val key: String) { Official("OMV"), Song("ATV"), Fan("UGC"), Episode("PODCAST_EPISODE"), None("") ;
    val music get() = this == Official || this == Song || this == Fan }
/** Its player answer alone tells the truth: the answer for what comes next calls everything the work of a fan. */
internal fun readMusicKind(answer: JsonElement?): MusicKind { val said = answer["videoDetails"]["musicVideoType"].string?.removePrefix("MUSIC_VIDEO_TYPE_") ?: return MusicKind.None
    return MusicKind.entries.firstOrNull { it != MusicKind.None && it.key == said } ?: if (said.startsWith("PODCAST")) MusicKind.Episode else MusicKind.Fan }
/** The recording an album has of the video [id], as YouTube Music pairs the two; null when there is none. */
internal fun readAlbumSong(answer: JsonElement?, id: String): String? = answer.every("playlistPanelVideoWrapperRenderer").firstNotNullOfOrNull { pair ->
    fun one(of: JsonElement?) = of["playlistPanelVideoRenderer"] ?: of
    fun kind(of: JsonElement?) = of["navigationEndpoint"].first("musicVideoType").string.orEmpty().removePrefix("MUSIC_VIDEO_TYPE_")
    val both = listOf(one(pair["primaryRenderer"])) + pair["counterpart"].list.map { one(it["counterpartRenderer"]) }
    if (both.none { it["videoId"].string == id }) null else both.firstOrNull { it["videoId"].string != id && kind(it) == MusicKind.Song.key }?.get("videoId").string?.takeIf(::isVideoId) }

internal suspend fun WatchCatalog.musicKind(id: String): Result<MusicKind> = music("player", { VideoTopics.learn(it); readMusicKind(it) }) { put("videoId", id); put("contentCheckOk", true); put("racyCheckOk", true) }
internal suspend fun WatchCatalog.albumSong(id: String): Result<String> = music("next", { readAlbumSong(it, id).orEmpty() }) { put("videoId", id); put("playlistId", "RDAMVM$id"); put("isAudioOnly", true) }

/** Whether a video is music, asked once for each that is watched for a moment, and the way over to Listen. */
@Stable internal class ToMusic(private val scope: CoroutineScope, private val kind: suspend (String) -> Result<MusicKind>, private val song: suspend (String) -> Result<String>) {
    private val kinds = mutableStateMapOf<String, MusicKind>()
    fun of(id: String): MusicKind? = kinds[id]
    suspend fun look(id: String) { if (id !in kinds) kind(id).onSuccess { if (kinds.size > MOST) kinds.clear(); kinds[id] = it } }
    /** Goes on in Listen from [atMs]. The crossing to Listen begins by itself once something waits there. */
    fun play(id: String, atMs: Long) { SharedLinkInbox.pending.value = SharedTarget.Song(id, atMs.coerceAtLeast(0)) }
    /** The recording of the album, from its beginning: it is seldom as long as the video. [none]: there is no other. */
    fun playAlbum(id: String, none: () -> Unit) { scope.launch { song(id).fold({ found -> if (found.isEmpty()) none() else play(found, 0) }, { none() }) } }
    private companion object { const val MOST = 200 }
}

/** The kind of the video that plays, once its page has stood for a moment. [MusicKind.None] while nobody knows, and where Listen is turned off. */
@Composable internal fun musicKind(model: WatchModel, video: WatchVideo): MusicKind {
    if (!isVideoId(video.id) || LocalWatchChoices.current?.onlySide == AppSide.Watch) return MusicKind.None
    LaunchedEffect(video.id) { delay(SETTLES_MS); model.music.look(video.id) }
    return model.music.of(video.id) ?: MusicKind.None
}
internal fun WatchVideo.asTrack() = ProviderTrack(id, title, channel, durationMs = seconds.takeIf { it > 0 }?.let { it * 1000L }, artistId = channelId)

// ---- the words of a song under its video

/** The line that is sung at [ms]: the last that has begun. -1 before the first, and for words without times. */
internal fun lyricAt(lines: List<LyricLine>, ms: Long): Int = lines.indexOfLast { it.startMs in 0..ms }
/** What a music video calls itself, without what only says that it is a video: "Name (Official Music Video)" finds no words. */
internal fun songName(title: String): String = title.replace(EXTRAS, " ").replace(Regex("\\s{2,}"), " ").trim().trimEnd('-', '|', '·').trim().ifBlank { title }
private val EXTRAS = Regex("[(\\[][^)\\]]*\\b(official|video|audio|lyrics?|visuali[sz]er|remaster(ed)?|4k|hd|hq|mv)\\b[^)\\]]*[)\\]]|\\bofficial (music )?video\\b", RegexOption.IGNORE_CASE)
/** The song and who sings it: a video is often called "Artist - Song", and its channel is not always the artist's. */
internal fun songOf(video: WatchVideo): Pair<String, String> { val name = songName(video.title); val cut = name.split(Regex("\\s[-–—]\\s"), 2)
    return if (cut.size == 2 && cut.all { it.isNotBlank() }) cut[1].trim() to cut[0].trim() else name to video.channel.removeSuffix(" - Topic").removeSuffix("VEVO").trim() }

/** The words of the song [video] has. Null until they are there, or for good when nobody has them. */
@Composable internal fun rememberSongWords(model: WatchModel, video: WatchVideo, wanted: Boolean): LyricsDocument? {
    val context = LocalContext.current; var words by remember(video.id) { mutableStateOf<LyricsDocument?>(null) }; val length = model.playback.state.durationMs.takeIf { model.playback.state.mediaId == mediaIdOf(video.id) } ?: 0L
    if (wanted && length > 0) LaunchedEffect(video.id, length) { val (song, artist) = songOf(video)
        LyricsRepository.get(context).observe(LyricsTrack(mediaIdOf(video.id), song, artist, "", length)) { model.provider.lyricsFor(video.id, length) }.collect { words = it.document } }
    return words?.takeIf { it.lines.isNotEmpty() && !it.instrumental }
}

/** Under a music video: the line that is sung and the one after it. A tap opens all of them. */
@Composable internal fun LyricStrip(model: WatchModel, words: LyricsDocument, onOpen: () -> Unit) {
    var now by remember(words) { mutableStateOf(-1) }; val motion = LocalMotionPolicy.current
    LaunchedEffect(words) { while (true) { now = lyricAt(words.lines, model.playback.currentPositionMs()); delay(LINE_MS) } }
    Row(Modifier.fillMaxWidth().padding(horizontal = WatchLook.edge).padding(bottom = WatchLook.badgeEdge).clip(RoundedCornerShape(WatchLook.badgeEdge)).background(WatchLook.pill).clickable(role = Role.Button) { uiHaptic(); onOpen() }.heightIn(min = WatchLook.touch).padding(WatchLook.badgeEdge).testTag("watch_lyrics"), Arrangement.spacedBy(WatchLook.badgeEdge), Alignment.CenterVertically) {
        Icon(WatchSigns.Note, string(R.string.watch_lyrics), tint = WatchLook.accent, modifier = Modifier.size(WatchLook.menuIcon))
        if (!words.timed) Text(string(R.string.watch_lyrics_show), color = White, style = WatchLook.button)
        else AnimatedContent(now, Modifier.weight(1f), transitionSpec = { fadeIn(GlassMotion.timed(GlassMotion.selectionMs, motion)) togetherWith fadeOut(GlassMotion.timed(GlassMotion.selectionMs, motion)) }, label = "watch lyric") { at -> Column {
            Text(words.lines.getOrNull(at)?.text?.ifBlank { "♪" } ?: "♪", color = White, style = WatchLook.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
            words.lines.getOrNull(at + 1)?.text?.takeIf { it.isNotBlank() }?.let { Text(it, color = WatchLook.dim, style = WatchLook.small, maxLines = 1, overflow = TextOverflow.Ellipsis) } } }
    }
}
/** All of them; the line that is sung is lit and stays in the middle, and a tap goes to a line. */
@Composable internal fun LyricSheet(model: WatchModel, words: LyricsDocument, onClose: () -> Unit) = WatchPanel(onClose, full = true) {
    val list = rememberLazyListState(); var now by remember(words) { mutableStateOf(-1) }
    LaunchedEffect(words) { while (true) { val at = lyricAt(words.lines, model.playback.currentPositionMs()); if (at != now) { now = at; if (at >= 0 && !list.isScrollInProgress) list.animateScrollToItem(maxOf(0, at - BEFORE)) }; delay(LINE_MS) } }
    LazyColumn(Modifier.fillMaxWidth().testTag("watch_lyrics_all"), list) {
        itemsIndexed(words.lines) { at, line -> Text(line.text.ifBlank { "♪" }, color = if (at == now || !words.timed) White else WatchLook.dim, style = if (words.timed) WatchLook.heading else WatchLook.body,
            modifier = Modifier.fillMaxWidth().clickable(enabled = line.startMs >= 0, role = Role.Button) { uiHaptic(); model.playback.seekTo(line.startMs) }.padding(horizontal = WatchLook.card, vertical = WatchLook.headingTop)) }
        item { Text(string(R.string.watch_lyrics_from, words.source), color = WatchLook.dim, style = WatchLook.small, modifier = Modifier.padding(WatchLook.card)) }
    }
}
/** A video that is left after a moment is not asked about. */
private const val SETTLES_MS = 1_500L
private const val LINE_MS = 200L
private const val BEFORE = 3

// ---- from Listen

/** The video of a song, at the second it plays; a song without one is looked for in Watch. */
internal suspend fun watchLinkFor(track: ProviderTrack, atMs: Long, video: suspend (ProviderTrack) -> Result<String?>): Result<WatchLink> = if (!track.isMusic) Result.success(WatchLink.Video(track.videoId, atMs)) else video(track).map { id ->
    // The film is seldom as long as the recording, so a song goes on at its second only when it is the video itself.
    if (id != null) WatchLink.Video(id, if (id == track.videoId) atMs else 0) else WatchLink.Search(listOf(track.title, track.artist).filter { it.isNotBlank() }.joinToString(" ")) }

/** The rows Listen's menus have of Watch. */
@Composable internal fun SongWatchActions(track: ProviderTrack?, artistId: String?, atMs: () -> Long, onDone: () -> Unit) {
    val context = LocalContext.current; if (WatchChoices(context).onlySide == AppSide.Listen) return
    if (track != null && isVideoId(track.videoId) && !track.isLive) SongActionItem(string(if (track.isMusic) R.string.watch_the_video else R.string.watch_in_watch)) { onDone(); val at = atMs(); crossing.launch {
        // Without an answer the song itself is shown there: it has at least its cover.
        WatchInbox.value = watchLinkFor(track, at, YouTubeMusicProvider.shared(context)::videoFor).getOrDefault(WatchLink.Video(track.videoId, at)) } }
    artistId?.takeIf { it.startsWith("UC") }?.let { id -> SongActionItem(string(R.string.watch_artist_channel)) { onDone(); WatchInbox.value = WatchLink.Channel(id) } }
}
/** The menu is gone before the answer is there. */
private val crossing by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }

/** Looks for a song that a video uses, and plays it in Listen. */
internal fun WatchModel.findSong(one: WatchNamedOne) = inBackground { provider.search("${one.name} ${one.about.substringBefore(" · ")}".trim()).getOrNull()?.firstOrNull()?.let { music.play(it.videoId, 0) } ?: notice(string(R.string.watch_song_not_found)) }
